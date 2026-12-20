package com.motalim.adawat.pdf

import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.Path
import kotlin.math.*

internal data class Ink(val rgb:Int,val height:Int,val thickness:Float)

// Estimate paper from the most frequent local color, then measure foreground
// pixels away from it. Never copy or repaint the paper.
internal fun Bitmap.ink():Ink? {
    val pixels=IntArray(width*height)
    getPixels(pixels,0,width,0,0,width,height)
    val colors=IntArray(32768)
    fun bucket(c:Int)=((c shr 9) and 31744) or ((c shr 6) and 992) or ((c shr 3) and 31)
    var paper=0
    for(c in pixels)if(++colors[bucket(c)]>colors[bucket(paper)])paper=c
    fun distance(c:Int)=maxOf(abs((c and 255)-(paper and 255)),
        abs(((c shr 8) and 255)-((paper shr 8) and 255)),
        abs(((c shr 16) and 255)-((paper shr 16) and 255)))
    val threshold=max(12,pixels.maxOf(::distance)/2)
    var top=height
    var bottom=-1
    var ink=paper
    var count=0
    var perimeter=0
    for((i,c) in pixels.withIndex())if(distance(c)>threshold){
        top=min(top,i/width)
        bottom=max(bottom,i/width)
        if(ink==paper || colors[bucket(c)]>colors[bucket(ink)])ink=c
        count++
        perimeter+=4
        if(i%width!=0 && distance(pixels[i-1])>threshold)perimeter-=2
        if(i>=width && distance(pixels[i-width])>threshold)perimeter-=2
    }
    return if(bottom<top)null else Ink(ink,bottom-top+1,2f*count/perimeter)
}

internal fun Change.matchedMarks(sample:(Span)->Bitmap?):List<Mark>{
    val state=span.original
    var matched=style
    if(state!=null && parts.isEmpty() && style.copy(ink=span.style.ink,fill=span.style.fill,underline=span.style.underline)==span.style){
        val p=Fonts.paint(style)
        val ratio=64f/style.size
        p.textSize=64f
        // Compare shaped contours, not the nominal line box. For a same-length
        // Arabic substitution match the new joining forms to the available ink
        // footprint. Longer words keep natural advances and can be reflowed.
        val fit=value.length==span.text.length && value.hasArabic() && span.text.hasArabic()
        val reference=if(fit)value else span.text
        val path=Path()
        p.getTextPath(reference,0,reference.length,0f,0f,path)
        val bounds=RectF()
        @Suppress("DEPRECATION")
        path.computeBounds(bounds,true)
        val src=sample(span)
        val height=src?.height ?: 1
        val width=src?.width ?: 1
        val measured=try {src?.ink()} finally {src?.recycle()}
        val target=measured?.let {it.height*span.bounds.h/height}
        val optical=if(target!=null && bounds.height()>0)(target*ratio/bounds.height()).coerceIn(.70f,1.22f) else 1f
        val advance=p.measureText(reference)/ratio
        val stretch=if(advance>0)(span.bounds.w/(advance*optical)).coerceIn(.72f,1.32f) else 1f
        matched=style.copy(size=style.size*optical,stretch=style.stretch*stretch,
            ink=if(state.sample && style.ink==span.style.ink && measured!=null)measured.rgb else style.ink,
            bold=style.bold || state.rendering==2 && state.strokeWidth>style.size*.018f)
        // Compare actual shaped ink on the same raster grid. Only thicken a
        // measurably lighter bold Arabic substitute, without stroking its holes.
        if(fit && matched.bold && measured!=null && width>8 && height>8){
            val test=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            val thickness=try {
                test.eraseColor(android.graphics.Color.WHITE)
                val face=Fonts.paint(matched).apply {color=android.graphics.Color.BLACK}
                val contours=Path()
                face.getTextPath(value,0,value.length,0f,0f,contours)
                android.graphics.Canvas(test).apply {
                    scale(width/span.bounds.w,height/span.bounds.h)
                    translate(matched.left(span.bounds,face.measureText(value))-span.bounds.x,span.baseline-span.bounds.y)
                    drawPath(contours,face)
                }
                test.ink()?.thickness
            }finally{test.recycle()}
            if(thickness!=null && measured.thickness>thickness*1.04f){
                val extra=((measured.thickness-thickness)*span.bounds.h/height).coerceAtMost(matched.size*.035f)
                matched=matched.copy(outlineWidth=extra,size=matched.size*(1-extra/target!!.coerceAtLeast(1f)).coerceAtLeast(.96f))
            }
        }
    }
    val mark=mark().copy(style=matched)
    if(wrap==null && '\n' !in value)return listOf(mark)
    val width=wrap ?: span.bounds.w
    val lines=copy(style=matched).hitLayout(width)
    val leading=state?.let {abs(it.leading*it.scaleY/it.fontSize)}?.takeIf {it>=matched.size*.8f} ?: matched.size*1.22f
    return (0 until lines.lineCount).mapNotNull {i->
        val start=lines.getLineStart(i)
        val end=lines.getLineVisibleEnd(i)
        if(end<=start)return@mapNotNull null
        val ranges=parts.mapNotNull {
            val a=max(start,it.start)
            val b=min(end,it.end)
            if(a<b)Part(a-start,b-start,it.style) else null
        }
        mark.copy(value=value.substring(start,end),parts=ranges,baseline=span.baseline+leading*i,
            box=span.bounds.copy(w=width,x=style.left(span.bounds,width),y=span.bounds.y+leading*i))
    }
}

// Compare the entire ink mask, including dots, bowls and descenders. Mapping
// candidate paths to the same grid separates typeface from nominal point size.
internal fun tileStyle(tile:Bitmap,text:String,box:Bounds,ink:Ink,dy:Float,paper:Int):Pair<Style,Long> {
    val base=Style("DejaVu",box.h,bold=ink.thickness*dy>1.1f,ink=ink.rgb).direction(text)
    if(!text.hasArabic() || tile.width*tile.height>120000)return base to Long.MAX_VALUE
    val source=IntArray(tile.width*tile.height)
    tile.getPixels(source,0,tile.width,0,0,tile.width,tile.height)
    fun luma(c:Int)=((c shr 16 and 255)*3+(c shr 8 and 255)*6+(c and 255))/10
    val bg=luma(paper)
    val contrast=luma(ink.rgb)-bg
    if(abs(contrast)<15)return base to Long.MAX_VALUE
    for(i in source.indices)source[i]=((luma(source[i])-bg)*255/contrast).coerceIn(0,255)
    val test=Bitmap.createBitmap(tile.width,tile.height,Bitmap.Config.ARGB_8888)
    val sample=IntArray(source.size)
    var best=base
    var error=Long.MAX_VALUE
    try {
        for(family in listOf("DejaVu","Naskh","Arabic Sans"))for(bold in listOf(false,true)){
            val candidate=base.copy(family=family,bold=bold)
            val paint=Fonts.paint(candidate.copy(size=64f,ink=android.graphics.Color.BLACK))
            val path=Path()
            paint.getTextPath(text,0,text.length,0f,0f,path)
            val bounds=RectF()
            @Suppress("DEPRECATION")
            path.computeBounds(bounds,true)
            if(bounds.isEmpty)continue
            test.eraseColor(0)
            android.graphics.Canvas(test).apply {
                scale(tile.width/bounds.width(),tile.height/bounds.height())
                translate(-bounds.left,-bounds.top)
                drawPath(path,paint)
            }
            test.getPixels(sample,0,tile.width,0,0,tile.width,tile.height)
            var score=0L
            for(i in source.indices)score+=abs(source[i]-(sample[i] ushr 24))
            if(score<error){best=candidate;error=score}
        }
    } finally {test.recycle()}
    return best to error
}
