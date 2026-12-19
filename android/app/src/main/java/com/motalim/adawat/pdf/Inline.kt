package com.motalim.adawat.pdf

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.color.*
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import java.text.Bidi
import kotlin.math.*

data class Span(val id:Int,val page:Int,val text:String,val bounds:Bounds,val baseline:Float,
                val fontName:String,val style:Style,val direct:Boolean,val spacing:Float=0f)
data class Detection(val spans:List<Span>,val notices:Set<String>)
data class Change(val span:Span,val value:String=span.text,val style:Style=span.style,val parts:List<Part> = emptyList()){
    fun mark()=Mark(Tool.Text,span.bounds,value,style,baseline=span.baseline,parts=parts)
}

fun String.rightToLeft() = isNotEmpty() && !Bidi(this,Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight()
fun Style.direction(text:String):Style {
    val right=text.rightToLeft()
    return if(rtl==right || text.isBlank()) this else copy(rtl=right,align=if(right)Align.Right else Align.Left)
}

private data class Entry(val span:Span,val font:PDFont,val advance:Float,val outlined:Boolean=false)
private val operators=setOf("Tj","TJ","'","\"")

// Count only top-level show operators. Never flatten a nested form into its caller's token list.
private class Scanner(val pageNumber:Int,val page:PDPage):PDFTextStripper(){
    val entries=mutableListOf<Entry>()
    val notices=linkedSetOf<String>()
    private var outlined=false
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
    override fun showForm(form:PDFormXObject){notices+="Nested form content is read-only"}
    override fun showGlyph(m:Matrix,font:PDFont,code:Int,unicode:String?,displacement:Vector){
        if(!inside)return
        if(start==null){ start=m.clone();face=font }
        value.append(unicode ?: "\uFFFD")
        endX=m.translateX+m.scaleX*displacement.x
    }

    override fun processOperator(op:Operator,args:MutableList<COSBase>){
        if(op.name=="BMC" || op.name=="BDC")outlined=op.name=="BMC" && args.singleOrNull()==arabicTag
        if(op.name=="EMC")outlined=false
        if(inside || op.name !in operators){super.processOperator(op,args);return}
        val id=ordinal++
        start=null
        face=null
        value.clear()
        val before=textMatrix?.clone()
        inside=true
        try {super.processOperator(op,args)} finally {inside=false}
        val m=start ?: return
        val font=face ?: return
        if(value.isBlank())return
        if(page.rotation!=0 || abs(m.shearY)>.01f || abs(m.shearX)>.01f || m.scaleX<=0 || m.scaleY<=0 || font.isVertical){
            notices+="Rotated or skewed text is read-only"
            return
        }
        val state=graphicsState.textState
        val searchable=outlined && state.renderingMode==com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER
        if((!state.renderingMode.isFill && !searchable) || state.renderingMode.isClip || before==null ||
            op.name !in setOf("Tj","TJ") || '\uFFFD' in value){
            notices+="Unsupported text operator or encoding"
            return
        }
        if(searchable && value.toString().rightToLeft())value.reverse()
        val size=m.scalingFactorY
        val base=page.cropBox.upperRightY-m.translateY
        val x=m.translateX-page.cropBox.lowerLeftX
        val name=font.name.orEmpty()
        val color=runCatching {graphicsState.nonStrokingColor.toRGB()}.getOrDefault(0)
        val family=when {
            (searchable || name.contains("Naskh",true)) && "Naskh" in Fonts.families->"Naskh"
            name.contains("Times",true)||name.contains("Serif",true)->"Serif"
            name.contains("Courier",true)||name.contains("Mono",true)->"Mono"
            else->"Sans"
        }
        val style=Style(family,size,name.contains("Bold",true),name.contains("Italic",true)||name.contains("Oblique",true),
            ink=color or 0xff000000.toInt()).direction(value.toString())
        val canEncode=!font.isEmbedded && '+' !in name && state.characterSpacing==0f && state.wordSpacing==0f
        val dx=textMatrix.translateX-before.translateX
        val dy=textMatrix.translateY-before.translateY
        val denominator=(before.scaleX.pow(2)+before.shearY.pow(2))*state.fontSize*state.horizontalScaling/100
        val advance=1000f*(dx*before.scaleX+dy*before.shearY)/denominator
        if(!advance.isFinite() || size !in 1f..1000f || endX<=m.translateX)return
        val bounds=Bounds(x,base-size*.82f,endX-m.translateX,size*1.08f)
        entries+=Entry(Span(id,pageNumber,value.toString(),bounds,base,name,style,canEncode,state.characterSpacing),font,advance,searchable)
    }
}

object Inline {
    private fun scan(doc:PDDocument,index:Int)=Scanner(index,doc.getPage(index)).apply { getText(doc) }
    fun detect(doc:PDDocument,index:Int):Detection {
        val scanner=scan(doc,index)
        if(scanner.entries.isEmpty()) scanner.notices+="No editable text · scan may need OCR"
        return Detection(scanner.entries.map { it.span }.lines().flatten(),scanner.notices)
    }

    // An empty TJ with the original advance removes the bytes while preserving the
    // text matrix for the next operator. Direct replacement compensates its own width.
    fun rewrite(doc:PDDocument,page:Page):List<Mark>{
        if(page.edits.isEmpty())return emptyList()
        val entries=scan(doc,page.index).entries.associateBy { it.span.id }
        val source=doc.getPage(page.index)
        val parser=PDFStreamParser(source)
        parser.parse()
        val tokens=parser.tokens.toMutableList()
        var id=0
        var count=0
        val draw=mutableListOf<Mark>()
        val remove=mutableListOf<IntRange>()
        for(i in tokens.indices){
            val op=tokens[i] as? Operator ?: continue
            if(op.name !in operators)continue
            val change=page.edits[id++] ?: continue
            val entry=entries.getValue(change.span.id)
            require(entry.span==change.span && i>0 && op.name in setOf("TJ","Tj"))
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
        require(count==page.edits.size)
        for(range in remove.asReversed())tokens.subList(range.first,range.last+1).clear()
        val stream=PDStream(doc)
        stream.createOutputStream(COSName.FLATE_DECODE).use { ContentStreamWriter(it).writeTokens(tokens) }
        source.setContents(stream)
        return draw
    }
}
fun Change.compatible()=parts.isEmpty() && span.direct && style==span.style && !style.rtl &&
    value.isNotEmpty() && value.all {it.code in 32..126}
fun Page.withEdit(change:Change)=copy(edits=edits+(change.span.id to change))
