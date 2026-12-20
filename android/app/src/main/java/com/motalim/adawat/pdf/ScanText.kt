package com.motalim.adawat.pdf

import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.RectF
import com.motalim.adawat.ops.Recognition
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.util.Matrix
import org.jsoup.Jsoup

data class ScanWord(val left:Int,val top:Int,val right:Int,val bottom:Int,val paper:Int,val thickness:Float=0f,val line:Int=0)

internal object ScanText {
    private val editedScan=COSName.getPDFName("AdawatEditedScan")
    fun hasScan(page:PDPage)=page.resources?.let { res->
        val images=res.cosObject.getDictionaryObject(COSName.XOBJECT) as? COSDictionary
        images?.keySet()?.any { (images.getDictionaryObject(it) as? COSStream)?.getBoolean(editedScan,false)==true }==true
    } ?: false

    private data class Image(val name:COSName,val image:PDImageXObject,val area:Bounds)

    // Limit destructive pixel edits to a single, opaque, axis-aligned RGB scan.
    private fun image(page:PDPage):Image? {
        if(page.rotation!=0)return null
        val parser=PDFStreamParser(page)
        parser.parse()
        val stack=ArrayDeque<Matrix>()
        var m=Matrix()
        var found:Image?=null
        val tokens=parser.tokens
        for((i,op) in tokens.withIndex())when((op as? Operator)?.name){
            "q"->stack.addLast(m.clone())
            "Q"->m=stack.removeLast()
            "cm"->{
                fun n(j:Int)=(tokens[i-6+j] as COSNumber).floatValue()
                m.concatenate(Matrix(n(0),n(1),n(2),n(3),n(4),n(5)))
            }
            "W","W*","BI","gs"->return null
            "Do"->{
                if(found!=null || m.shearX!=0f || m.shearY!=0f || m.scaleX<=0 || m.scaleY<=0)return null
                val name=tokens[i-1] as COSName
                val im=page.resources.getXObject(name) as? PDImageXObject ?: return null
                val d=im.cosObject
                if(im.width.toLong()*im.height !in 1..5000000L || im.bitsPerComponent!=8 ||
                    d.getDictionaryObject(COSName.COLORSPACE)!=COSName.DEVICERGB ||
                    listOf(COSName.MASK,COSName.SMASK,COSName.DECODE).any {d.containsKey(it)})return null
                val crop=page.cropBox
                found=Image(name,im,Bounds(m.translateX-crop.lowerLeftX,crop.upperRightY-m.translateY-m.scaleY,m.scaleX,m.scaleY))
            }
        }
        return found
    }

    private val bbox=Regex("""bbox (\d+) (\d+) (\d+) (\d+)""")
    data class Candidate(val rect:List<Int>,val line:Int,val text:String)

    private fun recognize(bmp:Bitmap):List<Candidate>{
        fun parse(html:String)=Jsoup.parse(html).select(".ocrx_word").mapNotNull {node->
            val text=node.text().replace(Regex("[\u200e\u200f\u202a-\u202e]"),"").trim()
            val raw=bbox.find(node.attr("title"))?.groupValues?.drop(1)?.map(String::toInt) ?: return@mapNotNull null
            val line=bbox.find(node.parent()?.attr("title").orEmpty())?.groupValues?.get(2)?.toInt() ?: raw[1]
            if(text.isBlank())null else Candidate(raw,line,text)
        }
        // Automatic layout sometimes drops entire short lines. Retry as one
        // block and keep non-overlapping words, retaining the primary line IDs.
        val primary=parse(Recognition.words(bmp))
        val extra=parse(Recognition.words(bmp,true)).mapNotNull {candidate->
            val (l,t,r,b)=candidate.rect
            val row=primary.filter {it.rect[1]<(b+t)/2 && it.rect[3]>(b+t)/2}
            if(row.any {it.rect[0]<r && it.rect[2]>l})null
            else candidate.copy(line=row.firstOrNull()?.line ?: candidate.line)
        }
        val known=(primary+extra).filter {
            isolate(it.rect,bmp.width,bmp.height,bmp::getPixel)!=null
        }
        val rows=missingRows(bmp,known)
        val arabic=known.count {it.text.hasArabic()}>known.size/2
        val recovered=Recognition.lines(bmp,rows,arabic).flatMapIndexed {i,raw->
            val box=rows[i]
            val tokens=raw.replace(Regex("[\u200e\u200f\u202a-\u202e]"),"")
                .trim().split(Regex("\\s+")).filter {it.isNotBlank()}
            // Only infer gaps on isolated lines with a uniform margin.
            val paper=bmp.getPixel(box.left,box.top)
            val columns=(box.left until box.right).filter {x->
                (box.top until box.bottom).any {y->bmp.getPixel(x,y)!=paper}
            }
            val gaps=columns.zipWithNext().filter {(l,r)->r-l>=3}
                .sortedByDescending {(l,r)->r-l}
            if(tokens.isEmpty() || columns.isEmpty() || gaps.size<tokens.size-1)return@flatMapIndexed emptyList()
            val cuts=gaps.take(tokens.size-1).sortedBy {it.first}
            val spans=(listOf(columns.first())+cuts.map {it.second})
                .zip(cuts.map {it.first+1}+listOf(columns.last()+1))
            tokens.zip(if(tokens.joinToString(" ").rightToLeft())spans.asReversed() else spans).map { (value,x)->
                Candidate(listOf(x.first,box.top,x.second,box.bottom),box.top,value)
            }
        }
        // Some OCR runs include their separate list number inside the
        // neighbouring word box. Split at the intervening paper before masking.
        return (known+recovered).groupBy {it.line}.values.flatMap {row->
            row.map {word->
                val (l,t,r,b)=word.rect
                val prefix=row.firstOrNull { other->
                    other!==word && other.rect[0]>l && other.rect[2]>=r-2 &&
                        other.rect[0]<r && other.text.firstOrNull()?.isDigit()==true
                }
                if(prefix==null)word else {
                    val gap=(prefix.rect[0]-1 downTo l+3).firstOrNull {x->
                        (t until b).all {y->bmp.getPixel(x,y)==bmp.getPixel(0,0)}
                    }
                    if(gap==null)word else word.copy(rect=listOf(l,t,gap,b))
                }
            }
        }
    }

    // Project foreground rows only on uniform scans. Skip rules and occupied
    // lines, keeping a small margin around disconnected accents and dots.
    private fun missingRows(bmp:Bitmap,known:List<Candidate>):List<android.graphics.Rect>{
        val pixels=IntArray(bmp.width)
        val bg=bmp.getPixel(0,0)
        val rows=mutableListOf<android.graphics.Rect>()
        for(y in 0 until bmp.height){
            bmp.getPixels(pixels,0,bmp.width,0,y,bmp.width,1)
            val start=pixels.indexOfFirst {it!=bg}
            if(start<0 || pixels.count {it!=bg}>bmp.width*.78)continue
            val end=pixels.indexOfLast {it!=bg}+1
            val row=rows.lastOrNull()
            if(row!=null && y-row.bottom<=5)row.union(start,y,end,y+1)
            else rows.add(android.graphics.Rect(start,y,end,y+1))
        }
        return rows.filter {r->
            r.height() in 7..bmp.height/6 && r.width()>4 &&
                known.none {it.rect[1]<r.centerY() && it.rect[3]>r.centerY()}
        }.take(64).onEach {
            it.inset(-8,-5)
            it.intersect(0,0,bmp.width,bmp.height)
        }
    }

    fun detect(page:PDPage,index:Int,review:List<Candidate>?=null):List<Span> {
        val src=image(page) ?: return emptyList()
        val bmp=src.image.image
        val dx=src.area.w/bmp.width
        val dy=src.area.h/bmp.height
        try {
            val words=review ?: recognize(bmp)
            return words.mapIndexedNotNull {i,record->
                val raw=record.rect
                var text=record.text
                if(text.isBlank())return@mapIndexedNotNull null
                val word=isolate(raw,bmp.width,bmp.height,bmp::getPixel) ?: return@mapIndexedNotNull null
                val (l,t,r,b)=word
                val tile=Bitmap.createBitmap(bmp,l,t,r-l,b-t)

                val box=Bounds(src.area.x+l*dx,src.area.y+t*dy,(r-l)*dx,(b-t)*dy)
                val ink:Ink
                val style:Style
                try {
                    ink=tile.ink() ?: return@mapIndexedNotNull null
                    val normal=tileStyle(tile,text,box,ink,dy,word.paper)
                    // Single-word segmentation can return visual order. Only
                    // reverse plain Arabic if the ink independently confirms it.
                    style=if(review==null && text.length>2 && text.all {it.isArabic() && it.isLetter()} &&
                        words.count {it.line==record.line}==1){
                        val flipped=tileStyle(tile,text.reversed(),box,ink,dy,word.paper)
                        if(flipped.second<normal.second*.75){
                            text=text.reversed()
                            flipped.first
                        }else normal.first
                    }else normal.first
                } finally {tile.recycle()}
                val bullet=text in listOf("*","٠","•") && r-l in (b-t-2)..(b-t+2) &&
                    words.any {it.line==record.line && it.rect[2]<l && it.text.hasArabic()}
                val span=Span(1000000+i,index,if(bullet)"•" else text,box,box.y+box.h,"OCR",style,false,scan=word.copy(line=record.line,thickness=ink.thickness*dy))
                val mark=fit(Change(span))
                span.copy(style=mark.style,baseline=mark.baseline!!)
            }
        } finally {bmp.recycle()}
    }

    private fun fit(c:Change):Mark {
        val mark=c.mark()
        if(c.span.members.isNotEmpty() || c.style!=c.span.style || c.parts.isNotEmpty() || c.value.isBlank())return mark
        val paint=Fonts.paint(c.style.copy(size=64f,stretch=1f))
        val path=Path()
        val text=if(c.value.hasArabic() && c.value.length<=c.span.text.length+1)c.value else c.span.text
        paint.getTextPath(text,0,text.length,0f,0f,path)
        val rect=RectF()
        @Suppress("DEPRECATION")
        path.computeBounds(rect,true)
        if(rect.isEmpty)return mark
        val box=mark.box
        // Compensate for thin Naskh strokes on heavy raster headings.
        val stroke=if(c.style.family!="DejaVu" && text.hasArabic() && c.style.bold)
            (requireNotNull(c.span.scan).thickness-box.h*.060f).coerceIn(0f,box.h*.09f) else 0f
        // Preserve the source baseline and em on replacement. Different
        // letters have different ascenders, dots and descending strokes.
        val changed=c.value!=c.span.text
        val scale=if(changed)c.style.size/64 else ((box.h-stroke)/rect.height()).coerceIn(.06f,2f)
        val stretch=((box.w-stroke)/(rect.width()*scale)).coerceIn(.55f,2.1f)
        val width=paint.measureText(text)*scale*stretch
        return mark.copy(box=box.copy(x=box.x+stroke/2-rect.left*scale*stretch,w=width),
            style=c.style.copy(size=64*scale,stretch=stretch,outlineWidth=stroke),baseline=if(changed)c.span.baseline else box.y+stroke/2-rect.top*scale)
    }

    fun replace(doc:PDDocument,page:PDPage,changes:List<Change>):List<Mark> {
        if(changes.isEmpty())return emptyList()
        val src=requireNotNull(image(page))
        val im=src.image
        val pixels=ByteArray(im.width*im.height*3)
        im.cosObject.createInputStream().use { java.io.DataInputStream(it).readFully(pixels) }
        for(c in changes){
            val w=requireNotNull(c.span.scan)
            require(w.left>=0 && w.top>=0 && w.right<=im.width && w.bottom<=im.height &&
                w.left<w.right && w.top<w.bottom)
            for(y in w.top until w.bottom)for(x in w.left until w.right){
                val j=(y*im.width+x)*3
                pixels[j]=(w.paper shr 16).toByte()
                pixels[j+1]=(w.paper shr 8).toByte()
                pixels[j+2]=w.paper.toByte()
            }
        }
        val stream=doc.document.createCOSStream()
        stream.addAll(im.cosObject)
        stream.setBoolean(editedScan,true)
        stream.removeItem(COSName.DECODE_PARMS)
        stream.createOutputStream(COSName.FLATE_DECODE).use { it.write(pixels) }
        // Clone both dictionaries so a shared resource on another page stays intact.
        val res=COSDictionary(page.resources.cosObject)
        val objects=COSDictionary(res.getDictionaryObject(COSName.XOBJECT) as COSDictionary)
        objects.setItem(src.name,stream)
        res.setItem(COSName.XOBJECT,objects)
        page.resources=PDResources(res)
        return changes.filter {it.value.isNotEmpty()}.flatMap {
            if(it.wrap!=null || '\n' in it.value)it.matchedMarks {null} else listOf(fit(it))
        }
    }
}
