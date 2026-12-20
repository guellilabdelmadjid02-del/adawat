package com.motalim.adawat.pdf

import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import java.io.ByteArrayInputStream
import kotlin.math.*

// Snapshot values only. PDFont and its embedded streams belong to the source
// document and must never outlive it. Page and show ordinal locate them again.
data class Original(
    val weight:Int,val italicAngle:Float,val flags:Int,val ascent:Float,val descent:Float,
    val cap:Float,val xHeight:Float,val program:String?,val fontSize:Float,val horizontal:Float,
    val character:Float,val word:Float,val leading:Float,val rise:Float,
    val rendering:Int,val strokeWidth:Float,val stroke:Int,val fill:Int,val sample:Boolean,
    val scaleX:Float,val scaleY:Float,val bidi:Boolean,val descending:Boolean,
    val redrawn:Boolean
)

internal fun familyFor(name:String,naskh:Boolean):String {
    val n=name.lowercase().substringAfter('+')
    return when {
        "dejavusans" in n && "mono" !in n->"DejaVu"
        listOf("mono","courier","consolas").any(n::contains)->"Mono"
        listOf("sans","cairo","tajawal","segoe","arial","calibri","helvetica","kufi").any(n::contains)->"Sans"
        listOf("naskh","amiri","traditionalarabic","traditional arabic","scheherazade").any(n::contains)->if(naskh)"Naskh" else "Serif"
        listOf("times","serif","garamond","georgia","cambria","roman").any(n::contains)->"Serif"
        else->"Sans"
    }
}
internal fun fontWeight(name:String,descriptor:Float,force:Boolean):Int {
    val n=name.lowercase().replace("-","")
    return when {
        "black" in n || "heavy" in n->900
        "extrabold" in n || "ultrabold" in n->800
        "semibold" in n || "demi" in n->600
        force || "bold" in n->700
        "medium" in n->500
        descriptor in 100f..1000f->descriptor.toInt()
        "light" in n->300
        else->400
    }
}
internal fun argb(rgb:Int,alpha:Double)=((alpha.coerceIn(0.0,1.0)*255).roundToInt() shl 24) or (rgb and 0xffffff)

internal data class Code(val bytes:ByteArray,val width:Float)
internal class Encoding {
    val known=mutableMapOf<String,Code>()
    // Keep actual source bytes. In a subset, a CID is not necessarily a glyph id.
    fun observe(font:PDFont,operand:COSBase?,glyphs:List<String>){
        var index=0
        fun read(s:COSString){
            val data=s.bytes
            val input=ByteArrayInputStream(data)
            while(input.available()>0){
                val pos=data.size-input.available()
                val code=font.readCode(input)
                val end=data.size-input.available()
                if(end<=pos)return
                val value=glyphs.getOrNull(index++) ?: return
                if(value.length==1 && value!="�" && value !in known)
                    known[value]=Code(data.copyOfRange(pos,end),font.getDisplacement(code).x*1000f)
            }
        }
        when(operand){
            is COSString->read(operand)
            is COSArray->operand.filterIsInstance<COSString>().forEach(::read)
        }
    }
    private fun encode(font:PDFont,char:Char):Code? {
        val key=char.toString()
        known[key]?.let {return it}
        return runCatching {
            val bytes=font.encode(key)
            val input=ByteArrayInputStream(bytes)
            val code=font.readCode(input)
            if(input.available()!=0 || font.toUnicode(code)!=key || code==0)null
            else Code(bytes,font.getDisplacement(code).x*1000f)
        }.getOrNull()
    }

    // Reuse the exact font, rendering mode, color space, transparency, matrix
    // and spacing. Preserve TJ kerning at surviving glyph boundaries.
    fun replace(font:PDFont,change:Change,operand:COSBase,advance:Float):COSArray? {
        val span=change.span
        val state=span.original ?: return null
        if(change.parts.isNotEmpty() || change.style!=span.style || change.value.isEmpty() ||
            state.redrawn || change.wrap!=null || '\n' in change.value)return null
        val value=change.value
        val source=span.text
        val text=if(value.hasArabic()){
            // Contextual shaping must be represented in this PDF's encoding.
            // Never emit isolated Unicode letters in an Arabic joining run.
            val shaped=contextual(value) ?: return null
            if(state.bidi || shaped.length!=source.length)return null
            if(state.descending)shaped else shaped.reversed()
        } else value
        val codes=text.map {encode(font,it) ?: return null}
        val shifts=mutableMapOf<Int,Float>()
        if(operand is COSArray){
            var at=0
            for(item in operand)when(item){
                is COSString->{
                    val bytes=ByteArrayInputStream(item.bytes)
                    while(bytes.available()>0){font.readCode(bytes);at++}
                }
                is COSNumber->{
                    val to=when{
                        text.length==source.length || at==0->at
                        at>=source.length->text.length
                        text.startsWith(source.take(at+1))->at
                        text.endsWith(source.drop(at-1))->at+text.length-source.length
                        else->continue
                    }
                    shifts[to]=(shifts[to] ?: 0f)+item.floatValue()
                }
            }
            if(at!=source.length)return null
        }
        val out=COSArray()
        var width=0f
        val bytes=java.io.ByteArrayOutputStream()
        fun flush(){
            if(bytes.size()>0){out.add(COSString(bytes.toByteArray()));bytes.reset()}
        }
        for((i,g) in codes.withIndex()){
            shifts[i]?.let {flush();out.add(COSFloat(it));width-=it}
            bytes.write(g.bytes)
            val word=if(g.bytes.size==1 && g.bytes[0].toInt()==32)state.word else 0f
            width+=g.width+(state.character+word)*1000f/state.fontSize
        }
        flush()
        if(!width.isFinite())return null
        val difference=width-advance
        val shift=when(span.style.align){Align.Left->0f;Align.Center->difference/2;Align.Right->difference}
        if(shift!=0f)out.add(0,COSFloat(shift))
        out.add(COSFloat(difference-shift))
        return out
    }
}

// Only substitute a simple joining sequence when every required form is
// encoded. Combining marks, ligatures and mixed runs use the platform shaper.
private val arabicForms by lazy {
    (0xfe80..0xfef4).map {it.toChar()}.groupBy {
        java.text.Normalizer.normalize(it.toString(),java.text.Normalizer.Form.NFKC)
    }
}
internal fun contextual(text:String):String? {
    val forms=text.map {if(it==' ')listOf(it) else arabicForms[it.toString()] ?: return null}
    return buildString {
        for((i,variants) in forms.withIndex()){
            val prior=i>0 && forms[i-1].size==4 && variants.size>=2
            val next=variants.size==4 && i+1<forms.size && forms[i+1].size>=2
            append(variants[(if(prior)1 else 0)+(if(next)2 else 0)])
        }
    }
}

internal data class Glyph(val text:String,val left:Float,val right:Float)

// Replace a complete joining sequence in a multiword Word run. Keep all other
// bytes and all positioning adjustments. A negative TJ number advances the
// matrix by the width of a removed glyph without drawing or retaining it.
internal fun Change.patchWord(font:PDFont,operand:COSBase,glyphs:List<Glyph>):Pair<COSArray,Change>? {
    if(style!=span.style || wrap!=null || value.isBlank())return null
    val format=if(parts.isEmpty())null else parts.singleOrNull {it.style!=span.style} ?: return null
    val state=span.original ?: return null
    val source=span.text
    if(state.redrawn || glyphs.asReversed().joinToString(""){it.text}!=source)return null
    val word=Regex("""[\p{L}\p{M}]+""").findAll(source).firstOrNull {
        val prefix=source.take(it.range.first)
        val suffix=source.drop(it.range.last+1)
        (format==null || format.start==prefix.length && format.end==value.length-suffix.length) &&
            prefix.length+suffix.length<=value.length && value.startsWith(prefix) && value.endsWith(suffix)
    } ?: return null
    val replacement=value.substring(word.range.first,value.length-(source.length-word.range.last-1))
    if(!word.value.hasArabic() || replacement.any {it.isWhitespace()})return null
    var pos=source.length
    val removed=glyphs.map {
        pos-=it.text.length
        if(pos<word.range.first && pos+it.text.length>word.range.first ||
            pos<=word.range.last && pos+it.text.length>word.range.last+1)return null
        pos in word.range
    }
    val selected=glyphs.filterIndexed {i,_->removed[i]}
    if(selected.isEmpty())return null
    val box=span.bounds.copy(x=selected.minOf {it.left},w=selected.maxOf {it.right}-selected.minOf {it.left})
    if(box.w<=0f)return null
    val out=COSArray()
    var index=0
    val items=if(operand is COSArray)operand.toList() else listOf(operand)
    for(item in items){
        if(item is COSNumber){out.add(item);continue}
        if(item !is COSString)return null
        val bytes=item.bytes
        val input=ByteArrayInputStream(bytes)
        var start=0
        while(input.available()>0){
            val cursor=bytes.size-input.available()
            val code=font.readCode(input)
            if(index>=removed.size)return null
            if(removed[index++]){
                if(start<cursor)out.add(COSString(bytes.copyOfRange(start,cursor)))
                start=bytes.size-input.available()
                val width=font.getDisplacement(code).x+state.character/state.fontSize
                if(!width.isFinite())return null
                out.add(COSFloat(-1000*width))
            }
        }
        if(start<bytes.size)out.add(COSString(bytes.copyOfRange(start,bytes.size)))
    }
    if(index!=removed.size)return null
    return out to copy(span=span.copy(text=word.value,bounds=box),value=replacement,style=format?.style ?: style,parts=emptyList())
}
