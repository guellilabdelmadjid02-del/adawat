package com.motalim.adawat.pdf

import java.io.File
import kotlin.math.*

enum class Tool(val title: String) {
    Highlight("Highlight"), Underline("Underline"), Strike("Strikeout"), Pen("Freehand pen"),
    Comment("Comment"), Text("Text box"), Image("Image"), Signature("Signature");
    val textual get() = this == Comment || this == Text || this == Signature
}

data class Pt(val x: Float, val y: Float)
data class Bounds(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    fun has(p: Pt, pad: Float = 0f) = p.x in x-pad..right+pad && p.y in y-pad..bottom+pad
    companion object {
        fun around(path: List<Pt>): Bounds {
            val x = path.minOf { it.x }
            val y = path.minOf { it.y }
            return Bounds(x, y, path.maxOf { it.x } - x, path.maxOf { it.y } - y)
        }
    }
}

// Store top-left display points. Only the PDF writer converts to bottom-left user space.
data class Sheet(val width: Float, val height: Float, val rotation: Int = 0) {
    val w get() = if (rotation % 180 == 0) width else height
    val h get() = if (rotation % 180 == 0) height else width
    fun pdf(p: Pt) = when (rotation) {
        90 -> Pt(p.y, p.x)
        180 -> Pt(width-p.x, p.y)
        270 -> Pt(width-p.y, height-p.x)
        else -> Pt(p.x, height-p.y)
    }
    fun display(p: Pt) = when (rotation) {
        90 -> Pt(p.y,p.x)
        180 -> Pt(width-p.x,p.y)
        270 -> Pt(height-p.y,width-p.x)
        else -> Pt(p.x,height-p.y)
    }
}

enum class Align { Left, Center, Right }
data class Style(
    val family: String = "Sans", val size: Float = 14f, val bold: Boolean = false,
    val italic: Boolean = false, val underline: Boolean = false,
    val ink: Int = 0xff151821.toInt(), val fill: Int = 0,
    val align: Align = Align.Left, val rtl: Boolean = false, val stretch:Float=1f, val tracking:Float=0f, val weight:Int=400, val outlineWidth:Float=0f
) {
    fun left(b: Bounds, width: Float) = when (align) {
        Align.Left -> b.x
        Align.Center -> b.x + (b.w-width)/2
        Align.Right -> b.right-width
    }
}

data class Mark(
    val tool: Tool, val box: Bounds, val value: String = "", val style: Style = Style(),
    val path: List<Pt> = emptyList(), val image: File? = null, val baseline: Float? = null,val rotation:Int=0,val parts:List<Part> = emptyList()
) {
    val lineY get() = if (tool == Tool.Underline) box.y else box.y + box.h/2
    fun hit(point: Pt, tolerance: Float): Boolean {
        if (!box.has(point,tolerance)) return false
        if (tool == Tool.Underline || tool == Tool.Strike) return abs(point.y-lineY) <= tolerance + 1
        if (path.isEmpty()) return true
        return path.zipWithNext().any { (a,b) ->
            val dx=b.x-a.x
            val dy=b.y-a.y
            val u=(((point.x-a.x)*dx+(point.y-a.y)*dy)/max(.001f,dx*dx+dy*dy)).coerceIn(0f,1f)
            hypot(point.x-a.x-dx*u,point.y-a.y-dy*u) <= tolerance + 1
        }
    }
    companion object {
        fun place(tool: Tool, points: List<Pt>, page: Sheet): Mark {
            val path = points.map { Pt(it.x.coerceIn(0f,page.w),it.y.coerceIn(0f,page.h)) }
            val a=path.first()
            val drag=Bounds.around(path)
            val pen = tool == Tool.Pen || tool == Tool.Signature && path.size > 1
            val w = min(page.w, if (drag.w>4) drag.w else if(tool.textual) 144f else 104f)
            val h = min(page.h, if (drag.h>4) drag.h else when(tool) {
                Tool.Image -> 70f
                Tool.Comment -> 34f
                Tool.Text, Tool.Signature -> 24f
                else -> 14f
            })
            val box=if(pen) drag else Bounds(min(drag.x,page.w-w), min(drag.y,page.h-h), w,h)
            val style = when(tool) {
                Tool.Comment -> Style(size=12f,bold=true,fill=0xffffea74.toInt())
                Tool.Signature -> Style("Serif",18f,italic=true)
                else -> Style()
            }
            return Mark(tool,box,style=style,rotation=page.rotation,path=if(pen) path.ifEmpty { listOf(a) } else emptyList())
        }
    }
}
data class Page(val index: Int, val sheet: Sheet, val marks: List<Mark> = emptyList(), val edits: Map<Int,Change> = emptyMap(),val redacted:Boolean=false,val turned:Boolean=false)
data class Book(val pages: List<Page>, val current: Int = 0, val enhanced: Boolean = false) {
    val page get() = pages[current]
    fun update(page: Page) = copy(pages=pages.toMutableList().apply { this[current]=page })
}

fun Mark.onSheet(sheet:Sheet):Bounds{
    val original=sheet.copy(rotation=rotation)
    return Bounds.around(listOf(Pt(box.x,box.y),Pt(box.right,box.bottom)).map { sheet.display(original.pdf(it)) })
}

internal data class Viewport(val scale:Float,val left:Float,val top:Float,val dx:Float,val dy:Float)
internal fun Sheet.viewport(width:Int,height:Int,gutter:Float,zoom:Float,editing:Span?=null):Viewport {
    val fitWidth=max(1f,width-2*gutter)/w
    val scale=(if(editing!=null)fitWidth else min(fitWidth,max(1f,height-2*gutter)/h))*zoom
    val x=(width-w*scale)/2
    val y=(height-h*scale)/2
    val dx=max(0f,-x)
    val dy=max(0f,-y)
    if(editing==null)return Viewport(scale,x,y,dx,dy)
    val focusX=width/2f-(editing.bounds.x+editing.bounds.w/2)*scale
    val focusY=height*.36f-editing.baseline*scale
    return Viewport(scale,focusX.coerceIn(x-dx,x+dx),focusY.coerceIn(y-dy,y+dy),0f,0f)
}

internal fun Viewport.anchor(next:Viewport,pan:Pt,from:Pt,to:Pt):Pt {
    val ratio=next.scale/scale
    return Pt((to.x-next.left-(from.x-left-pan.x)*ratio).coerceIn(-next.dx,next.dx),
        (to.y-next.top-(from.y-top-pan.y)*ratio).coerceIn(-next.dy,next.dy))
}
internal fun Viewport.visible(sheet:Sheet,width:Int,height:Int,pan:Pt):Bounds{
    val x=(-(left+pan.x)/scale).coerceIn(0f,sheet.w)
    val y=(-(top+pan.y)/scale).coerceIn(0f,sheet.h)
    return Bounds(x,y,((width-left-pan.x)/scale).coerceIn(x,sheet.w)-x,
        ((height-top-pan.y)/scale).coerceIn(y,sheet.h)-y)
}

internal fun Bounds.distance(pt:Pt):Float =
    hypot(pt.x-pt.x.coerceIn(x,right),pt.y-pt.y.coerceIn(y,bottom))

internal fun List<Pair<Span,Bounds>>.nearest(pt:Pt,radius:Float):Span? {
    var best=radius
    var target:Span?=null
    for((span,box) in this){
        val d=box.distance(pt)
        if(d<=best){best=d;target=span}
    }
    return target
}
internal fun showBoxes(tool:Tool?,find:Boolean)=tool==null && !find
