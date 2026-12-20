package com.motalim.adawat.pdf

import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.util.Matrix
import java.io.*

/** Keep OCR in a separate final stream. Dropping it before a rewrite also
 * drops the old word map, so erased content cannot survive as stale OCR. */
internal object ScanLayer {
    private val key=COSName.getPDFName("AdawatWordMap1")
    fun read(page:PDPage,index:Int,detach:Boolean=false):List<Span>? {
        val streams=page.cosObject.getDictionaryObject(COSName.CONTENTS) as? COSArray ?: return null
        if(streams.size()<2)return null
        val last=streams.getObject(streams.size()-1) as? COSStream ?: return null
        val map=last.getDictionaryObject(key) as? COSString ?: return null
        val words=DataInputStream(map.bytes.inputStream()).use { d->
            val count=d.readInt()
            require(count in 1..20000)
            List(count){
                val id=d.readInt()
                val text=d.readUTF()
                val rect=Bounds(d.readFloat(),d.readFloat(),d.readFloat(),d.readFloat())
                val base=d.readFloat()
                val style=Style(d.readUTF(),d.readFloat(),d.readBoolean(),ink=d.readInt(),
                    stretch=d.readFloat(),outlineWidth=d.readFloat()).direction(text)
                val word=ScanWord(d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readInt(),d.readFloat(),d.readInt())
                require(id>=1000000 && text.isNotBlank() && rect.w>0 && rect.h>0 &&
                    rect.right.isFinite() && rect.bottom.isFinite() && base.isFinite() &&
                    style.size in .1f..1024f && style.stretch in .01f..10f && style.outlineWidth in 0f..100f)
                Span(id,index,text,rect,base,"OCR",style,false,scan=word)
            }
        }
        if(detach){
            val kept=COSArray()
            for(i in 0 until streams.size()-1)kept.add(streams.get(i))
            page.cosObject.setItem(COSName.CONTENTS,kept)
        }
        return words
    }

    fun append(doc:PDDocument,page:PDPage,search:SearchText,words:List<Span>){
        if(words.isEmpty())return
        val data=ByteArrayOutputStream()
        DataOutputStream(data).use { d->
            d.writeInt(words.size)
            for(s in words){
                d.writeInt(s.id)
                d.writeUTF(s.text)
                with(s.bounds){d.writeFloat(x);d.writeFloat(y);d.writeFloat(w);d.writeFloat(h)}
                d.writeFloat(s.baseline)
                with(s.style){
                    d.writeUTF(family);d.writeFloat(size);d.writeBoolean(bold);d.writeInt(ink)
                    d.writeFloat(stretch);d.writeFloat(outlineWidth)
                }
                with(requireNotNull(s.scan)){
                    d.writeInt(left);d.writeInt(top);d.writeInt(right);d.writeInt(bottom)
                    d.writeInt(paper);d.writeFloat(thickness);d.writeInt(line)
                }
            }
        }
        val crop=page.cropBox
        PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,false).use { c->
            c.saveGraphicsState()
            c.transform(Matrix.getTranslateInstance(crop.lowerLeftX,crop.lowerLeftY))
            for(row in words.groupBy { it.scan!!.line }.toSortedMap().values){
                val size=row.map {it.style.size}.sorted()[row.size/2]
                val base=row.map {it.baseline}.sorted()[row.size/2]
                val visual=row.sortedBy {it.bounds.x}
                // Feed each Arabic group in visual order but emit directional
                // groups in reading order. Explicit gutters keep numbers separate.
                val rtl=visual.sumOf {if(it.style.rtl)it.text.length else 0} > visual.sumOf {if(it.style.rtl)0 else it.text.count(Char::isLetter)}
                val groups=mutableListOf<MutableList<Span>>()
                for(s in visual){
                    // A trailing Arabic comma ends the preceding logical
                    // phrase. MuPDF otherwise joins the next word to its start.
                    if(groups.lastOrNull()?.last()?.style?.rtl!=s.style.rtl ||
                        s.text.endsWith('،') && s.style.rtl)groups.add(mutableListOf())
                    groups.last().add(s)
                }
                for(group in if(rtl)groups.asReversed() else groups)for(s in group){
                    val i=visual.indexOf(s)
                    val gutter=rtl && !s.style.rtl
                    val left=if(gutter && i==0)size*.25f else if(gutter)minOf(size*.28f,(s.bounds.x-visual[i-1].bounds.right)*.6f).coerceAtLeast(0f) else 0f
                    val right=if(gutter && i<visual.lastIndex && visual[i+1].style.rtl)
                        minOf(size*.28f,(visual[i+1].bounds.x-s.bounds.right)*.6f).coerceAtLeast(0f) else 0f
                    search.scan(c,s,size,crop.height-base,left,right)
                }
            }
            c.restoreGraphicsState()
        }
        val streams=page.cosObject.getDictionaryObject(COSName.CONTENTS) as COSArray
        (streams.getObject(streams.size()-1) as COSStream).setItem(key,COSString(data.toByteArray()))
    }
}
