package com.motalim.adawat.pdf

import com.motalim.adawat.AdawatApp
import com.motalim.adawat.R
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode

internal val arabicTag=COSName.getPDFName("AdawatArabic")
internal fun Char.isArabic()=this in '\u0600'..'\u06ff' || this in '\u0750'..'\u077f' ||
    this in '\u0870'..'\u08ff' || this in '\ufb50'..'\ufdff' || this in '\ufe70'..'\ufeff'
internal fun String.hasArabic()=any {it.isArabic()}

// PDF readers reorder RTL glyphs when extracting text. Each directional span is
// written along the positive X axis, in the order in which its glyphs appear.
internal fun String.visualText(rtl:Boolean)=if(rtl)reversed() else this

internal class SearchText(private val doc:PDDocument){
    private val scanFace by lazy {
        AdawatApp.instance.resources.openRawResource(R.font.dejavu_regular).use {PDType0Font.load(doc,it,true)}
    }

    fun scan(c:PDPageContentStream,span:Span,size:Float,y:Float,left:Float,right:Float){
        val m=Change(span).mark()
        val visual=m.visualParts().joinToString("") { part->
            val piece=m.value.substring(part.start,part.end)
            if(part.style.rtl)piece.reversed().map {android.icu.lang.UCharacter.getMirror(it.code).toChar()}.joinToString("")
            else piece
        }
        val text=(if(left>0)" " else "")+visual+(if(right>0)" " else "")
        val face=scanFace
        val advance=face.getStringWidth(text)*size/1000
        if(advance<=0)return
        c.beginText()
        c.setFont(face,size)
        c.setRenderingMode(RenderingMode.NEITHER)
        c.setHorizontalScaling(100f*(span.bounds.w+left+right)/advance)
        c.newLineAtOffset(span.bounds.x-left,y)
        c.showText(text)
        c.endText()
    }

    private val faces=mutableMapOf<Int,PDType0Font>()
    private fun font(bold:Boolean):PDType0Font {
        val id=if(bold)R.font.noto_arabic_bold else R.font.noto_arabic_regular
        return faces.getOrPut(id){
            AdawatApp.instance.resources.openRawResource(id).use {PDType0Font.load(doc,it,true)}
        }
    }

    // Keep characters outside the Arabic font (for example Latin punctuation)
    // out of its subset. Never split a surrogate pair.
    fun segments(m:Mark,part:Part):List<Part>{
        val value=m.value.substring(part.start,part.end)
        if(!value.hasArabic())return listOf(part)
        val face=font(part.style.bold)
        if(runCatching {face.getStringWidth(value)}.isSuccess)return listOf(part)
        val result=mutableListOf<Part>()
        var start=part.start
        var index=start
        var prior:Boolean?=null
        while(index<part.end){
            val next=index+Character.charCount(m.value.codePointAt(index))
            val covered=runCatching {face.getStringWidth(m.value.substring(index,next))}.isSuccess
            if(prior!=null && prior!=covered){
                result+=part.copy(start=start,end=index,style=part.style.copy(rtl=prior && part.style.rtl))
                start=index
            }
            prior=covered
            index=next
        }
        result+=part.copy(start=start,style=part.style.copy(rtl=prior==true && part.style.rtl))
        return if(part.style.rtl)result.reversed() else result
    }

    fun display(m:Mark,part:Part):String {
        val value=m.value.substring(part.start,part.end)
        if(part.style.rtl || !m.style.rtl || value.none { Character.isMirrored(it) })return value
        // A bracket split from an RTL span no longer has its surrounding bidi context.
        val bidi=java.text.Bidi(m.value,java.text.Bidi.DIRECTION_RIGHT_TO_LEFT)
        return buildString {
            value.forEachIndexed {i,ch->
                append(if(bidi.getLevelAt(part.start+i)%2!=0)
                    android.icu.lang.UCharacter.getMirror(ch.code).toChar() else ch)
            }
        }
    }

    fun write(c:PDPageContentStream,m:Mark,x:Float,y:Float,width:Float){
        val face=font(m.style.bold)
        val text=m.value.visualText(m.style.rtl)
        val nominal=face.getStringWidth(text)*m.style.size/1000f
        require(nominal>0 && width>0)
        c.saveGraphicsState()
        c.beginText()
        c.setFont(face,m.style.size)
        c.setRenderingMode(RenderingMode.NEITHER)
        c.setHorizontalScaling(100f*width/nominal)
        c.newLineAtOffset(x,y)
        c.showText(text)
        c.endText()
        c.restoreGraphicsState()
    }
}
