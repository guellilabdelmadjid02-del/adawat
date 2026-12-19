package com.motalim.adawat.pdf

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.PathSegment.Type
import androidx.compose.ui.graphics.PathIterator
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import java.text.Bidi

// Convert the platform shaper's outlines to PDF paths, retaining contour winding and holes.
internal fun PDPageContentStream.outline(paint:Paint,text:String,x:Float,y:Float):Boolean {
    val path=Path()
    paint.getTextPath(text,0,text.length,0f,0f,path)
    if(path.isEmpty)return false
    if(paint.style==Paint.Style.FILL_AND_STROKE){
        val filled=Path()
        if(paint.getFillPath(path,filled))path.set(filled)
    }
    val segments=path.asComposePath().iterator(PathIterator.ConicEvaluation.AsQuadratics,.01f)
    val points=FloatArray(8)
    fun px(i:Int)=x+points[i]
    fun py(i:Int)=y-points[i]
    while(segments.hasNext()){
        when(segments.next(points,0)){
            Type.Move->moveTo(px(0),py(1))
            Type.Line->lineTo(px(2),py(3))
            Type.Quadratic->curveTo((px(0)+2*px(2))/3,(py(1)+2*py(3))/3,
                (px(4)+2*px(2))/3,(py(5)+2*py(3))/3,px(4),py(5))
            Type.Cubic->curveTo(px(2),py(3),px(4),py(5),px(6),py(7))
            Type.Close->closePath()
            Type.Done->break
            Type.Conic->error("Unconverted conic")
        }
    }
    fill()
    return true
}

internal fun Mark.visualParts():List<Part>{
    val bidi=Bidi(value,if(style.rtl)Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT)
    val ranges=parts.ifEmpty {listOf(Part(0,value.length,style))}
    val order=Array(bidi.runCount){it}
    Bidi.reorderVisually(ByteArray(order.size){bidi.getRunLevel(it).toByte()},0,order,0,order.size)
    return order.flatMap {i->
        val rtl=bidi.getRunLevel(i)%2==1
        val runs=ranges.mapNotNull {r->
            val a=maxOf(r.start,bidi.getRunStart(i))
            val b=minOf(r.end,bidi.getRunLimit(i))
            if(b<=a)null else Part(a,b,r.style.copy(align=Align.Left,rtl=rtl))
        }
        if(rtl)runs.reversed() else runs
    }
}

// Layout at a multiple of PDF points so small font sizes retain fractional precision.
internal fun Change.hitLayout(wrapWidth:Float?=null):android.text.StaticLayout {
    val text=android.text.SpannableString(value)
    val paint=android.text.TextPaint(Fonts.paint(style))
    paint.textSize=style.size*4
    for(part in parts){
        val metrics=Fonts.paint(part.style)
        val face=object:android.text.style.MetricAffectingSpan(){
            override fun updateMeasureState(p:android.text.TextPaint){
                p.typeface=metrics.typeface
                p.textSize=metrics.textSize*4
            }
            override fun updateDrawState(p:android.text.TextPaint)=updateMeasureState(p)
        }
        text.setSpan(face,part.start,part.end,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    val width=wrapWidth?.let {(it*4).toInt().coerceIn(1,1000000)} ?: kotlin.math.ceil(android.text.Layout.getDesiredWidth(text,paint)).toInt().coerceIn(1,1000000)+4
    return android.text.StaticLayout.Builder.obtain(text,0,text.length,paint,width)
        .setTextDirection(if(style.rtl)android.text.TextDirectionHeuristics.RTL else android.text.TextDirectionHeuristics.LTR)
        .setMaxLines(if(wrapWidth==null)1 else Int.MAX_VALUE).setIncludePad(false).build()
}
