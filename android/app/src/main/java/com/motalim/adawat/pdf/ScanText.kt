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

data class ScanWord(val left:Int,val top:Int,val right:Int,val bottom:Int,val paper:Int,val thickness:Float=0f)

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
    fun detect(page:PDPage,index:Int):List<Span> {
        val src=image(page) ?: return emptyList()
        val bmp=src.image.image
        val dx=src.area.w/bmp.width
        val dy=src.area.h/bmp.height
        try {
            val words=Jsoup.parse(Recognition.words(bmp)).select(".ocrx_word")
            return words.mapIndexedNotNull { i,node->
                val text=node.text().replace(Regex("[\u200e\u200f\u202a-\u202e]"),"").trim()
                val raw=bbox.find(node.attr("title"))?.destructured?.toList()?.map(String::toInt) ?: return@mapIndexedNotNull null
                if(text.isBlank())return@mapIndexedNotNull null
                val word=isolate(raw,bmp.width,bmp.height,bmp::getPixel) ?: return@mapIndexedNotNull null
                val (l,t,r,b)=word
                val tile=Bitmap.createBitmap(bmp,l,t,r-l,b-t)
                val ink=try {tile.ink()} finally {tile.recycle()} ?: return@mapIndexedNotNull null
                val box=Bounds(src.area.x+l*dx,src.area.y+t*dy,(r-l)*dx,(b-t)*dy)
                val style=Style(if(text.hasArabic())"Naskh" else "Sans",box.h,bold=ink.thickness*dy>1.1f,ink=ink.rgb).direction(text)
                val span=Span(1000000+i,index,text,box,box.y+box.h,"OCR",style,false,scan=word.copy(thickness=ink.thickness*dy))
                val mark=fit(Change(span))
                span.copy(style=mark.style,baseline=mark.baseline!!)
            }
        } finally {bmp.recycle()}
    }

    private fun fit(c:Change):Mark {
        val mark=c.mark()
        if(c.style!=c.span.style || c.parts.isNotEmpty() || c.value.isBlank())return mark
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
        val stroke=if(text.hasArabic() && c.style.bold)
            (requireNotNull(c.span.scan).thickness-box.h*.060f).coerceIn(0f,box.h*.09f) else 0f
        val scale=((box.h-stroke)/rect.height()).coerceIn(.06f,2f)
        val stretch=((box.w-stroke)/(rect.width()*scale)).coerceIn(.55f,2.1f)
        val width=paint.measureText(text)*scale*stretch
        return mark.copy(box=box.copy(x=box.x+stroke/2-rect.left*scale*stretch,w=width),
            style=c.style.copy(size=64*scale,stretch=stretch,outlineWidth=stroke),baseline=box.y+stroke/2-rect.top*scale)
    }

    fun replace(doc:PDDocument,page:PDPage,changes:List<Change>):List<Mark> {
        if(changes.isEmpty())return emptyList()
        val src=requireNotNull(image(page))
        val im=src.image
        val pixels=ByteArray(im.width*im.height*3)
        im.cosObject.createInputStream().use { java.io.DataInputStream(it).readFully(pixels) }
        for(c in changes){
            val w=requireNotNull(c.span.scan)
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
