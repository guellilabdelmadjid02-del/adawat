package com.motalim.adawat.pdf

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.color.*
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.*
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import java.text.Bidi
import kotlin.math.*

data class Span(val id:Int,val page:Int,val text:String,val bounds:Bounds,val baseline:Float,
                val fontName:String,val style:Style,val direct:Boolean,val spacing:Float=0f,val rotation:Int=0)
data class Detection(val spans:List<Span>,val notices:Set<String>)
data class Change(val span:Span,val value:String=span.text,val style:Style=span.style,val parts:List<Part> = emptyList()){
    fun mark()=Mark(Tool.Text,span.bounds,value,style,baseline=span.baseline,parts=parts,rotation=span.rotation)
}

fun String.rightToLeft() = isNotEmpty() && !Bidi(this,Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight()
fun Style.direction(text:String):Style {
    val right=text.rightToLeft()
    return if(rtl==right || text.isBlank()) this else copy(rtl=right,align=if(right)Align.Right else Align.Left)
}

private data class Entry(val span:Span,val font:PDFont,val advance:Float,val outlined:Boolean=false)
private val operators=setOf("Tj","TJ","'","\"")

// Each invocation has its own operator sequence, even for reused form resources.
private class Invocation {
    val forms=mutableListOf<Invocation?>()
    val shows=mutableListOf<Int>()
    val marked=mutableListOf<Int>()
}
private data class Content(val first:Int,val actual:String?,val outlined:Boolean,val marker:Int)

private class UnicodeFallback {
    // Some PDF producers subset OpenType/CFF without a cmap, retaining only
    // PostScript names such as uni0644.init. Parse once per font per scan.
    private val charsets=mutableMapOf<PDType0Font,com.tom_roush.fontbox.cff.CFFCharset?>()
    private fun glyph(font:PDType0Font,code:Int):String? {
        if(font !in charsets)charsets[font]=runCatching {
            val embedded=font.fontDescriptor?.fontFile3
            if(embedded?.cosObject?.getNameAsString("Subtype")=="OpenType"){
                embedded.createInputStream().use {input->
                    com.tom_roush.fontbox.ttf.OTFParser(true,true).parse(input).use {it.getCFF().font.charset}
                }
            }else (font.descendantFont as? PDCIDFontType0)?.getCFFFont()?.charset
        }.getOrNull()
        val charset=charsets[font] ?: return null
        val cid=font.codeToCID(code)
        val gid=if(charset.isCIDFont)charset.getGIDForCID(cid) else cid
        val name=charset.getNameForGID(gid)?.substringBefore('.') ?: return null
        return com.tom_roush.pdfbox.pdmodel.font.encoding.GlyphList.getAdobeGlyphList().toUnicode(name)
    }

    fun decode(font:PDFont,code:Int,unicode:String?):String {
        fun valid(s:String?)=s!=null && s.isNotEmpty() && s.none { it=='\uFFFD' || it=='\u0000' || it in '\uE000'..'\uF8FF' }
        if(valid(unicode))return unicode!!
        val fallback=runCatching {
            when(font){
                is PDSimpleFont->font.glyphList.toUnicode(font.encoding.getName(code))
                is PDType0Font->{
                    // Identity-H codes are CIDs, not Unicode. Only trust the embedded cmap.
                    val tt=(font.descendantFont as? PDCIDFontType2)?.trueTypeFont
                    if(tt==null)glyph(font,code) else if(font.isEmbedded)tt.unicodeCmapLookup.getCharCodes(font.codeToGID(code))
                        ?.firstOrNull { Character.isValidCodePoint(it) }?.let {String(Character.toChars(it))} else null
                }
                else->null
            }
        }.getOrNull()
        return fallback?.takeIf(::valid) ?: "\uFFFD"
    }
}

private class Scanner(val pageNumber:Int,val page:PDPage):PDFTextStripper(){
    val entries=mutableListOf<Entry>()
    val notices=linkedSetOf<String>()
    private val decoder=UnicodeFallback()
    val root=Invocation()
    private var stream=root
    private val stack=mutableListOf<Content>()
    private val active=mutableSetOf<COSStream>()
    private var marker=0
    val actualMarkers=mutableMapOf<Int,Int>()
    val members=mutableMapOf<Int,List<Int>>()
    val raw=mutableMapOf<Int,Entry>()
    var images=0
    var paths=0
    val shows get()=ordinal
    private var minX=0f
    private var lastX=0f
    private var before:Matrix?=null
    private val crop=page.cropBox
    private var sheet=page.visibleSheet()
    private val orientation get()=sheet.rotation
    private fun point(x:Float,y:Float)=sheet.display(Pt(x-crop.lowerLeftX,y-crop.lowerLeftY))
    private var ordinal=0
    private var inside=false
    private val value=StringBuilder()
    private var start:Matrix?=null
    private var endX=0f
    private var face:PDFont?=null
    init {
        startPage=pageNumber+1
        endPage=pageNumber+1
        addOperator(SetNonStrokingDeviceRGBColor())
        addOperator(SetNonStrokingDeviceGrayColor())
        addOperator(SetNonStrokingDeviceCMYKColor())
        addOperator(SetNonStrokingColorSpace())
        addOperator(SetNonStrokingColor())
        addOperator(SetNonStrokingColorN())
    }
    private fun draw(name:COSName){
        val obj=resources.getXObject(name)
        if(obj !is PDFormXObject){
            stream.forms.add(null)
            if(obj is com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject)images++
            return
        }
        if(active.size>=32 || !active.add(obj.cosObject)){
            notices+="Recursive or deeply nested form"
            stream.forms.add(null)
            return
        }
        val parent=stream
        val tm=textMatrix?.clone()
        val line=textLineMatrix?.clone()
        stream=Invocation().also { parent.forms.add(it) }
        try { super.showForm(obj) } finally {
            textMatrix=tm
            textLineMatrix=line
            stream=parent
            active.remove(obj.cosObject)
        }
    }
    override fun showGlyph(m:Matrix,font:PDFont,code:Int,unicode:String?,displacement:Vector){
        if(!inside)return
        if(start==null){
            start=m.clone()
            face=font
            before=textMatrix?.clone()
            sheet=sheet.copy(rotation=((atan2(m.shearY,m.scaleX)/(PI/2)).roundToInt()*90+360)%360)
            minX=Float.POSITIVE_INFINITY
            endX=Float.NEGATIVE_INFINITY
        }
        val x=point(m.translateX,m.translateY).x
        minX=min(minX,x)
        lastX=x
        endX=max(endX,x+m.scalingFactorX*displacement.x)
        value.append(decoder.decode(font,code,unicode))
    }

    private fun closeContent(){
        val tag=stack.removeLastOrNull() ?: return
        val text=tag.actual?.takeIf { it.isNotBlank() } ?: return
        val runs=entries.filter {it.span.id>=tag.first}
        if(runs.isEmpty())return
        val first=runs.first()
        val span=first.span
        entries.removeAll(runs.toSet())
        if(runs.size!=ordinal-tag.first || runs.any {it.outlined || it.span.rotation!=span.rotation ||
                    abs(it.span.baseline-span.baseline)>span.style.size*.5f}){
            notices+="Unsupported multi-line ActualText"
            return
        }
        val bounds=Bounds.around(runs.flatMap {val b=it.span.bounds;listOf(Pt(b.x,b.y),Pt(b.right,b.bottom))})
        members[span.id]=runs.map { it.span.id }
        actualMarkers[tag.marker]=span.id
        entries+=first.copy(span=span.copy(text=text,bounds=bounds,direct=false,style=span.style.direction(text)))
    }

    override fun processOperator(op:Operator,operands:MutableList<COSBase>?){
        val args=operands ?: mutableListOf()
        if(inside){super.processOperator(op,args);return}
        when(op.name){
            "Do"->{draw(args.first() as COSName);return}
            "BI"->images++
            "l","c","v","y","re"->paths++
            "BMC","BDC"->{
                val props=if(op.name=="BDC")when(val a=args.lastOrNull()){
                    is COSDictionary->a
                    is COSName->resources.getProperties(a)?.cosObject
                    else->null
                } else null
                stream.marked.add(marker)
                stack+=Content(ordinal,props?.getString("ActualText"),args.firstOrNull()==arabicTag,marker++)
                return
            }
            "EMC"->{closeContent();return}
        }
        if(op.name !in operators){super.processOperator(op,args);return}
        val id=ordinal++
        stream.shows.add(id)
        start=null
        face=null
        value.clear()
        inside=true
        try {super.processOperator(op,args)} finally {inside=false}
        val m=start ?: return
        val font=face ?: return
        val before=before ?: return
        val actual=stack.any { !it.actual.isNullOrBlank() }
        if(value.isBlank() && !actual)return
        val origin=point(m.translateX,m.translateY)
        val horizontal=point(m.translateX+m.scaleX,m.translateY+m.shearY)
        val vertical=point(m.translateX+m.shearX,m.translateY+m.scaleY)
        if(abs(horizontal.y-origin.y)>.02f || abs(vertical.x-origin.x)>.02f || vertical.y>=origin.y || font.isVertical){
            notices+="Unsupported PDF text transform"
            return
        }
        val state=graphicsState.textState
        val searchable=stack.any {it.outlined} && state.renderingMode==com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER
        if((!state.renderingMode.isFill && !state.renderingMode.isStroke && !searchable) || state.renderingMode.isClip){
            notices+="Invisible or clipping text"
            return
        }
        if(!actual && '\uFFFD' in value){
            notices+="Unsupported PDF text encoding"
            return
        }
        val text=value.toString().decodedRun(searchable, lastX>origin.x)
        val size=m.scalingFactorY
        val base=origin.y
        val x=minX
        val name=font.name.orEmpty()
        val color=runCatching {graphicsState.nonStrokingColor.toRGB()}.getOrDefault(0)
        val family=when {
            (searchable || name.contains("Naskh",true)) && "Naskh" in Fonts.families->"Naskh"
            name.contains("Times",true)||name.contains("Serif",true)->"Serif"
            name.contains("Courier",true)||name.contains("Mono",true)->"Mono"
            else->"Sans"
        }
        val style=Style(family,size,name.contains("Bold",true),name.contains("Italic",true)||name.contains("Oblique",true),
            ink=color or 0xff000000.toInt()).direction(text)
        val canEncode=!actual && !font.isEmbedded && '+' !in name && state.characterSpacing==0f && state.wordSpacing==0f
        val dx=textMatrix.translateX-before.translateX
        val dy=textMatrix.translateY-before.translateY
        val denominator=(before.scaleX.pow(2)+before.shearY.pow(2))*state.fontSize*state.horizontalScaling/100
        val advance=1000f*(dx*before.scaleX+dy*before.shearY)/denominator
        if(!advance.isFinite() || size !in 1f..1000f || endX<=x){
            notices+="Unsupported PDF text transform"
            return
        }
        val bounds=Bounds(x,base-size*.82f,endX-x,size*1.08f)
        val entry=Entry(Span(id,pageNumber,text,bounds,base,name,style,canEncode,state.characterSpacing,orientation),font,advance,searchable)
        entries+=entry
        raw[id]=entry
    }
}

object Inline {
    private fun scan(doc:PDDocument,index:Int)=Scanner(index,doc.getPage(index)).apply { getText(doc) }
    fun detect(doc:PDDocument,index:Int):Detection {
        val scanner=scan(doc,index)
        if(scanner.entries.isEmpty() && scanner.notices.isEmpty())
            scanner.notices+=diagnosis(scanner.shows,scanner.images,scanner.paths)
        return Detection(scanner.entries.map { it.span }.lines().flatten(),scanner.notices)
    }

    // An empty TJ with the original advance removes the bytes while preserving the
    // text matrix for the next operator. Direct replacement compensates its own width.
    fun rewrite(doc:PDDocument,page:Page):List<Mark>{
        if(page.edits.isEmpty())return emptyList()
        val scanner=scan(doc,page.index)
        val entries=scanner.entries.associateBy { it.span.id }
        val changes=mutableMapOf<Int,Change>()
        for((id,c) in page.edits){
            require(entries.getValue(id).span==c.span)
            changes[id]=c
            scanner.members[id]?.drop(1)?.forEach { changes[it]=Change(scanner.raw.getValue(it).span,"") }
        }
        val source=doc.getPage(page.index)
        val draw=mutableListOf<Mark>()
        var count=0
        fun patch(content:com.tom_roush.pdfbox.contentstream.PDContentStream,plan:Invocation,inherited:PDResources):Pair<PDStream,PDResources>?{
            val original=content.resources ?: inherited
            val resources=PDResources(COSDictionary(original.cosObject))
            for(key in listOf(COSName.XOBJECT,COSName.PROPERTIES)){
                original.cosObject.getCOSDictionary(key)?.let { resources.cosObject.setItem(key,COSDictionary(it)) }
            }
            val parser=PDFStreamParser(content)
            parser.parse()
            val tokens=parser.tokens.toMutableList()
            val remove=mutableListOf<IntRange>()
            val replaced=mutableSetOf<COSName>()
            val prefix=mutableMapOf<Int,List<Any>>()
            var modified=false
            var show=0
            var form=0
            var tag=0
            for(i in tokens.indices){
                val op=tokens[i] as? Operator ?: continue
                if(op.name=="Do"){
                    val child=plan.forms[form++] ?: continue
                    val name=tokens[i-1] as COSName
                    val obj=original.getXObject(name) as PDFormXObject
                    val (body,res)=patch(obj,child,original) ?: continue
                    for(key in obj.cosObject.keySet()){
                        if(key.name !in setOf("Length","Filter","DecodeParms","Resources"))
                            body.cosObject.setItem(key,obj.cosObject.getItem(key))
                    }
                    val clone=PDFormXObject(body)
                    clone.resources=res
                    tokens[i-1]=resources.add(clone)
                    replaced+=name
                    modified=true
                    continue
                }
                if(op.name=="BDC" || op.name=="BMC"){
                    if(scanner.actualMarkers[plan.marked[tag++]] in changes.keys){
                        val prop=tokens[i-1]
                        val dict=if(prop is COSName)original.getProperties(prop).cosObject else prop as COSDictionary
                        tokens[i-1]=COSDictionary(dict).apply { removeItem(COSName.getPDFName("ActualText")) }
                        modified=true
                    }
                    continue
                }
                if(op.name !in operators)continue
                val id=plan.shows[show++]
                val change=changes[id] ?: continue
                val entry=scanner.raw.getValue(id)
                modified=true
                // Expand the quote shorthand while preserving line motion and spacing state.
                if(op.name=="'")prefix[i-1]=listOf(Operator.getOperator("T*"))
                if(op.name=="\""){
                    prefix[i-1]=listOf(tokens[i-3],Operator.getOperator("Tw"),tokens[i-2],Operator.getOperator("Tc"),Operator.getOperator("T*"))
                    remove+=(i-3)..(i-2)
                }
                if(entry.outlined){
                    // The visible curves and the Unicode operator form one editable object.
                    val open=(i-1 downTo 1).first { (tokens[it] as? Operator)?.name=="BMC" }
                    val close=(i+1..tokens.lastIndex).first { (tokens[it] as? Operator)?.name=="EMC" }
                    require(tokens[open-1]==arabicTag && (open+1 until close).count {
                        (tokens[it] as? Operator)?.name in operators
                    }==1)
                    remove+=(open-1)..close
                    if(change.value.isNotEmpty())draw+=change.mark()
                    count++
                    continue
                }
                val replacement=COSArray()
                val bytes=if(change.compatible())runCatching {entry.font.encode(change.value)}.getOrNull() else null
                var width=0f
                if(bytes!=null){
                    width=entry.font.getStringWidth(change.value)
                    replacement.add(COSString(bytes))
                }else if(change.value.isNotEmpty())draw+=change.mark()
                replacement.add(COSFloat(width-entry.advance))
                tokens[i-1]=replacement
                tokens[i]=Operator.getOperator("TJ")
                count++
            }
            if(!modified)return null
            for(name in replaced){
                if(tokens.indices.none { it>0 && (tokens[it] as? Operator)?.name=="Do" && tokens[it-1]==name })
                    resources.cosObject.getCOSDictionary(COSName.XOBJECT)?.removeItem(name)
            }
            val removed=remove.flatMap { it.toList() }.toSet()
            val result=mutableListOf<Any>()
            for((pos,token) in tokens.withIndex())if(pos !in removed){
                prefix[pos]?.let {result.addAll(it)}
                result.add(token)
            }
            val stream=PDStream(doc)
            stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(result) }
            return stream to resources
        }
        val (body,res)=requireNotNull(patch(source,scanner.root,source.resources ?: PDResources()))
        require(count==changes.size)
        source.setContents(body)
        source.resources=res
        return draw
    }
}
fun Change.compatible()=parts.isEmpty() && span.direct && style==span.style && !style.rtl &&
    value.isNotEmpty() && value.all {it.code in 32..126}
fun Page.withEdit(change:Change)=copy(edits=edits+(change.span.id to change))
