package com.motalim.adawat.pdf

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.motalim.adawat.AdawatApp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.*

object Fonts {
    val families by lazy { listOf("Sans","Serif","Mono","DejaVu","Arabic Sans")+listOf("Naskh").filter {file(Style(it))!=null} }
    private val faces=android.util.LruCache<String,Typeface>(24)
    fun file(s: Style): File? {
        val variant = when {
            s.bold && s.italic -> "BoldItalic"
            s.bold -> "Bold"
            s.italic -> "Italic"
            else -> "Regular"
        }
        val name = when (s.family) {
            "Serif" -> "NotoSerif-$variant.ttf"
            "Mono" -> if(variant=="Regular") "DroidSansMono.ttf" else return null
            "Sans" -> "Roboto-$variant.ttf"
            "Naskh" -> if(s.bold)"NotoNaskhArabic-Bold.ttf" else "NotoNaskhArabic-Regular.ttf"
            else -> return null
        }
        return File("/system/fonts",name).takeIf { it.isFile }
    }
    fun paint(s: Style) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        val path=file(s)?.absolutePath
        val resolved=path?.let { faces.get(it) ?: runCatching {Typeface.createFromFile(it)}.getOrNull()?.also {face->faces.put(it,face)} }
        val flags=(if(s.bold)1 else 0) or (if(s.italic)2 else 0)
        typeface = if(s.family=="DejaVu")AdawatApp.instance.resources.getFont(
            if(s.bold)com.motalim.adawat.R.font.dejavu_bold else com.motalim.adawat.R.font.dejavu_regular)
        else if(s.family=="Arabic Sans")AdawatApp.instance.resources.getFont(
            if(s.bold)com.motalim.adawat.R.font.noto_arabic_bold else com.motalim.adawat.R.font.noto_arabic_regular)
        else if(resolved!=null)Typeface.create(resolved,flags) else Typeface.create(when(s.family) {
            "Serif" -> "serif"
            "Mono" -> "monospace"
            else -> "sans-serif"
        },flags)
        if(s.family in listOf("DejaVu","Arabic Sans") && s.italic)textSkewX=-.2f
        if(s.weight!=400 && s.bold==(s.weight>=600))typeface=Typeface.create(typeface,s.weight.coerceIn(1,1000),s.italic)
        if(s.outlineWidth>0f){
            style=Paint.Style.FILL_AND_STROKE
            strokeWidth=s.outlineWidth
            strokeJoin=Paint.Join.ROUND
        }
        textScaleX=s.stretch
        letterSpacing=s.tracking/(s.size*s.stretch)
        textSize=s.size
        color=s.ink
    }
}

// PDFBox resolves inherited CropBox (or MediaBox) and clips it to the media bounds.
internal fun PDPage.visibleSheet():Sheet {
    val crop=cropBox
    require(crop.width.isFinite() && crop.height.isFinite() && crop.width>0 && crop.height>0)
    return Sheet(crop.width,crop.height,rotation)
}

object PdfEngine {
    private val ready by lazy { PDFBoxResourceLoader.init(AdawatApp.instance); true }
    internal fun open(file: File): PDDocument {
        check(ready)
        return PDDocument.load(file,MemoryUsageSetting.setupTempFileOnly())
    }
    fun read(file: File) = open(file).use { doc ->
        require(doc.numberOfPages>0 && doc.currentAccessPermission.canModify())
        Book(doc.pages.mapIndexed { i, pg ->
            Page(i,pg.visibleSheet())
        })
    }
    fun render(file: File,index: Int,side: Int): Bitmap =
        ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                renderer.openPage(index).use { page ->
                    val scale=side.toFloat()/max(page.width,page.height)
                    val bitmap=Bitmap.createBitmap(max(1,(page.width*scale).roundToInt()),
                        max(1,(page.height*scale).roundToInt()),Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }

    // Bound the allocation by the visible rectangle, never by the full zoomed page.
    fun tile(file:File,index:Int,region:Bounds,sheet:Sheet,scale:Float):Bitmap =
        ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd->
            PdfRenderer(fd).use {renderer->renderer.openPage(index).use {pg->
                val factor=minOf(scale,2560f/max(region.w,region.h),sqrt(3000000f/(region.w*region.h)))
                val w=ceil(region.w*factor).toInt().coerceIn(1,2560)
                val h=ceil(region.h*factor).toInt().coerceIn(1,2560)
                val bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                val transform=android.graphics.Matrix().apply {
                    setScale(sheet.w/pg.width*w/region.w,sheet.h/pg.height*h/region.h)
                    postTranslate(-region.x*w/region.w,-region.y*h/region.h)
                }
                pg.render(bmp,null,transform,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }}
        }

    fun preview(file: File,page: Page,side: Int,region:Bounds?=null,scale:Float=1f,
                fallback:(Span)->Unit={}): Bitmap {
        val tmp=File.createTempFile("preview",".pdf",AdawatApp.instance.cacheDir)
        try {
            save(file,Book(listOf(page)),tmp,previewOnly=true,onFallback=fallback)
            return if(region==null)render(tmp,0,side) else tile(tmp,0,region,page.sheet,scale)
        } finally { tmp.delete() }
    }

    fun save(file: File,book: Book,dest: File,flatten:Boolean=false,recognize:Boolean=false,review:Map<Int,List<Span>> = emptyMap(),previewOnly:Boolean=false,onFallback:(Span)->Unit={}) {
        require(book.pages.isNotEmpty() && file != dest)
        open(file).use { original ->
            PDDocument().use { out ->
                out.document.version=1.7f
                val fonts=mutableMapOf<File,PDType0Font>()
                val search=SearchText(out)
                for(page in book.pages) {
                    if(flatten && page.redacted){
                        val bmp=preview(file,page,3000)
                        try {
                            val size=com.tom_roush.pdfbox.pdmodel.common.PDRectangle(page.sheet.w,page.sheet.h)
                            val flat=PDPage(size)
                            out.addPage(flat)
                            PDPageContentStream(out,flat).use { c->
                                c.drawImage(LosslessFactory.createFromImage(out,bmp),0f,0f,page.sheet.w,page.sheet.h)
                            }
                        } finally {bmp.recycle()}
                        continue
                    }
                    val source=original.getPage(page.index)
                    val stored=ScanLayer.read(source,page.index,detach=true)
                    val words=review[page.index] ?: stored ?: if(recognize &&
                        Inline.detect(original,page.index).notices.contains("Image-only scan"))
                        ScanText.detect(source,page.index) else emptyList()
                    val scans=page.edits.values.filter { it.span.scan!=null }
                    val native=if(scans.isEmpty())page else page.copy(edits=page.edits.filterValues { it.span.scan==null })
                    val draw=ScanText.replace(original,source,scans)+Inline.rewrite(original,native){ span->
                        onFallback(span)
                        if(source.rotation!=span.rotation)null else runCatching {
                            tile(file,page.index,span.bounds,source.visibleSheet(),min(8f,1200f/span.bounds.w))
                        }.getOrNull()
                    }
                    val target=out.importPage(source)
                    target.resources=source.resources ?: PDResources()
                    target.rotation=page.sheet.rotation
                    for(group in (draw+page.marks).runs()){
                        Writer(out,target,page.sheet.copy(rotation=group.first().rotation),fonts,search).append(group)
                    }
                    if(!previewOnly)ScanLayer.append(out,target,search,words.filterNot {it.id in page.edits})
                }
                out.save(dest)
            }
        }
    }

    private class Writer(val doc: PDDocument,val page: PDPage,val sheet: Sheet,
                         val fonts: MutableMap<File,PDType0Font>,val search:SearchText) {
        // Map display-space bottom-left to the unrotated crop box, including nonzero origins.
        fun append(marks: List<Mark>) {
            if (marks.isEmpty()) return
            val crop=page.cropBox
            val x=crop.lowerLeftX
            val y=crop.lowerLeftY
            PDPageContentStream(doc,page,PDPageContentStream.AppendMode.APPEND,true,true).use { c ->
                c.transform(when(sheet.rotation) {
                    90 -> Matrix(0f,1f,-1f,0f,x+sheet.width,y)
                    180 -> Matrix(-1f,0f,0f,-1f,x+sheet.width,y+sheet.height)
                    270 -> Matrix(0f,-1f,1f,0f,x,y+sheet.height)
                    else -> Matrix.getTranslateInstance(x,y)
                })
                for(m in marks) {
                    c.saveGraphicsState()
                    val b=m.box
                    when {
                        m.path.isNotEmpty() -> {
                            c.setLineWidth(2f)
                            c.setLineCapStyle(1)
                            c.setLineJoinStyle(1)
                            c.setStrokingColor(27f/255,57f/255,139f/255)
                            val first=m.path.first()
                            c.moveTo(first.x,sheet.h-first.y)
                            for(pt in m.path) c.lineTo(pt.x,sheet.h-pt.y)
                            c.stroke()
                        }
                        m.tool == Tool.Highlight -> {
                            c.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant=.47f })
                            c.fillBox(b,0xffffeb3b.toInt())
                        }
                        m.tool == Tool.Underline || m.tool == Tool.Strike -> {
                            c.setLineWidth(2f)
                            if(m.tool==Tool.Underline)c.setStrokingColor(0f,191f/255,1f) else c.setStrokingColor(220f/255,25f/255,47f/255)
                            c.moveTo(b.x,sheet.h-m.lineY)
                            c.lineTo(b.right,sheet.h-m.lineY)
                            c.stroke()
                        }
                        m.tool == Tool.Image -> {
                            val file=requireNotNull(m.image)
                            val bmp=ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d,info,_ ->
                                d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                                d.setTargetSampleSize(max(1,ceil(max(info.size.width,info.size.height)/2048.0).toInt()))
                            }
                            val scale=min(b.w/bmp.width,b.h/bmp.height)
                            val w=bmp.width*scale
                            val h=bmp.height*scale
                            c.drawImage(LosslessFactory.createFromImage(doc,bmp),b.x,sheet.h-b.y-h,w,h)
                            bmp.recycle()
                        }
                        m.tool.textual -> text(c,m)
                    }
                    c.restoreGraphicsState()
                }
            }
        }
        fun PDPageContentStream.fillBox(b: Bounds,rgb: Int) {
            setNonStrokingColor(Color.red(rgb)/255f,Color.green(rgb)/255f,Color.blue(rgb)/255f)
            addRect(b.x,sheet.h-b.bottom,b.w,b.h)
            fill()
        }
        private fun text(c: PDPageContentStream,m: Mark) {
            if(m.parts.isNotEmpty() || m.value.hasArabic() || java.text.Bidi.requiresBidi(m.value.toCharArray(),0,m.value.length)){
                val runs=m.visualParts().flatMap {search.segments(m,it)}
                val widths=runs.map {Fonts.paint(it.style).measureText(m.value,it.start,it.end)}
                val line=m.baseline ?: (m.box.y-runs.minOf {Fonts.paint(it.style).ascent()})
                var left=m.style.left(m.box,widths.sum())
                runs.forEachIndexed {i,r->
                    val paint=Fonts.paint(r.style)
                    val box=Bounds(left,line+paint.ascent(),widths[i],paint.descent()-paint.ascent())
                    piece(c,m.copy(value=search.display(m,r),style=r.style,
                        baseline=line,box=box,parts=emptyList()),widths[i])
                    left+=widths[i]
                }
            }else piece(c,m,null)
        }
        private fun piece(c:PDPageContentStream,m:Mark,targetWidth:Float?){
            val s=m.style
            val b=m.box
            val paint=Fonts.paint(s)
            val base=m.baseline ?: (b.y-paint.ascent())
            // Naskh may have no Latin glyphs. Match Android's fallback for identifiers.
            val latin=if(s.family=="Naskh" && m.value.all {it.code<=255})s.copy(family="Sans") else s
            val face=Fonts.file(latin) ?: if(s.family=="Naskh")Fonts.file(latin.copy(family="Serif")) else null
            val font=if(s.rtl || m.value.any { it.code>255 }) null else face?.let {
                runCatching { fonts.getOrPut(it) { PDType0Font.load(doc,it) } }.getOrNull()
            }
            val advance=font?.let { runCatching { it.getStringWidth(m.value)*s.size/1000 }.getOrNull() }
            val width=targetWidth ?: advance?.let {it*s.stretch+s.tracking*m.value.length} ?: paint.measureText(m.value)
            val left=s.left(b,width)
            val arabic=m.value.hasArabic()
            if(m.value.isBlank() && s.fill==0)return
            if(arabic)c.beginMarkedContent(arabicTag)
            if(s.fill!=0) c.fillBox(Bounds(min(b.x,left),b.y,max(b.w,width),max(b.h,s.size*1.2f)),s.fill)
            if(m.value.isBlank()) return
            val alpha=Color.alpha(s.ink)/255f
            c.saveGraphicsState()
            if(alpha<1f)c.setGraphicsStateParameters(PDExtendedGraphicsState().apply {nonStrokingAlphaConstant=alpha})
            if(font!=null && advance!=null) {
                c.beginText()
                c.setFont(font,s.size)
                if(s.tracking!=0f)c.setCharacterSpacing(s.tracking/s.stretch)
                c.setHorizontalScaling(if(advance>0)100f*(width-s.tracking*m.value.length)/advance else 100f)
                c.setNonStrokingColor(Color.red(s.ink)/255f,Color.green(s.ink)/255f,Color.blue(s.ink)/255f)
                c.newLineAtOffset(left,sheet.h-base)
                c.showText(m.value)
                c.endText()
            } else {
                c.setNonStrokingColor(Color.red(s.ink)/255f,Color.green(s.ink)/255f,Color.blue(s.ink)/255f)
                if(!c.outline(paint,m.value,left,sheet.h-base)){
                    // Color bitmap fonts can lack monochrome outlines.
                    val h=paint.fontMetrics.bottom-paint.fontMetrics.top+4
                    val scale=min(4f,4096f/max(h,width+4))
                    val bitmap=Bitmap.createBitmap(ceil((width+4)*scale).toInt().coerceAtLeast(1),
                        ceil(h*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).apply { scale(scale,scale); drawText(m.value,2f,2-paint.fontMetrics.top,paint) }
                    c.drawImage(LosslessFactory.createFromImage(doc,bitmap),left-2,sheet.h-base-paint.fontMetrics.bottom-2,width+4,h)
                    bitmap.recycle()
                }
            }
            if(arabic)search.write(c,m,left,sheet.h-base,width)
            if(s.underline) c.fillBox(Bounds(left,base+s.size*.07f,width,max(.6f,s.size/16)),s.ink)
            c.restoreGraphicsState()
            if(arabic)c.endMarkedContent()
        }
    }
}


private fun List<Mark>.runs():List<List<Mark>>{
    val groups=mutableListOf<MutableList<Mark>>()
    for(mark in this){
        if(groups.lastOrNull()?.last()?.rotation!=mark.rotation)groups.add(mutableListOf())
        groups.last().add(mark)
    }
    return groups
}
