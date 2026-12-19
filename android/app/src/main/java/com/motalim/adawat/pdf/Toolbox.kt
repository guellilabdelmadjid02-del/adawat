package com.motalim.adawat.pdf

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import kotlin.math.*

class History<T>{
    private val past=ArrayDeque<T>()
    private val future=ArrayDeque<T>()
    fun record(before:T,after:T):T {
        if(before!=after){
            past.addLast(before)
            if(past.size>150)past.removeFirst()
            future.clear()
        }
        return after
    }
    fun step(now:T,redo:Boolean):T {
        val from=if(redo)future else past
        if(from.isEmpty())return now
        (if(redo)past else future).addLast(now)
        return from.removeLast()
    }
}

fun Style.polish():Style {
    fun luminance(rgb:Int):Double {
        fun channel(shift:Int):Double{
            val c=((rgb shr shift) and 255)/255.0
            return if(c<=.04045)c/12.92 else ((c+.055)/1.055).pow(2.4)
        }
        return .2126*channel(16)+.7152*channel(8)+.0722*channel(0)
    }
    val bg=luminance(if(fill==0)-1 else fill)
    val fg=luminance(ink)
    if((max(bg,fg)+.05)/(min(bg,fg)+.05)>=4.5)return this
    return copy(ink=if(bg>.179)0xff000000.toInt() else -1)
}
fun Book.polish()=copy(enhanced=true,pages=pages.map { page->
    page.copy(edits=page.edits.mapValues { (_,c)->c.copy(style=c.style.polish(),parts=c.parts.map {it.copy(style=it.style.polish())}) },
        marks=page.marks.map { if(it.tool.textual)it.copy(style=it.style.polish(),parts=it.parts.map {r->r.copy(style=r.style.polish())}) else it })
})
fun Pt.snap(sheet:Sheet,range:Float)=Pt(if(abs(x-sheet.w/2)<range)sheet.w/2 else x,
    if(abs(y-sheet.h/2)<range)sheet.h/2 else y)

@Composable
private fun ColorPicker(label:String,value:Int,source:Int?,canClear:Boolean=false,apply:(Int)->Unit){
    var expanded by remember {mutableStateOf(false)}
    val palette=listOfNotNull(source,0xff151821.toInt(),0xff1b365d.toInt(),0xff2b2b2b.toInt(),
        0xffbe1944.toInt(),0xff164aad.toInt(),0xffffec72.toInt(),-1).distinct()
    val shape=RoundedCornerShape(10.dp)
    Box {
        Row(Modifier.clip(shape).background(SurfaceInk).clickable {expanded=true}
            .heightIn(min=48.dp).padding(horizontal=12.dp),
            horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.size(20.dp).background(Color(value),CircleShape).border(1.dp,Color.LightGray,CircleShape))
            Text(tr(if(canClear && value==0)"No fill" else label),fontSize=13.sp)
            Text("▾",color=Color.LightGray)
        }
        DropdownMenu(expanded,{expanded=false}){
            palette.filter {it!=0}.forEach {rgb->
                DropdownMenuItem(text={Text("#"+rgb.toUInt().toString(16).takeLast(6).uppercase())},
                    leadingIcon={Box(Modifier.size(22.dp).background(Color(rgb),CircleShape).border(1.dp,Color.LightGray,CircleShape))},
                    trailingIcon={if(rgb==value)Text("✓")},onClick={apply(rgb);expanded=false})
            }
            if(canClear)DropdownMenuItem(text={Text(tr("No fill"))},onClick={apply(0);expanded=false})
        }
    }
}

@Composable
fun Inspector(style:Style,label:String,source:Span?,apply:(Style)->Unit){
    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text(tr(label)+"  ·  "+tr("Format"),fontSize=12.sp,color=Color(0xffffa2b6))
            if(source!=null)Text(source.fontName.substringAfter('+'),fontSize=13.sp,
                maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if(source!=null && style!=source.style)Action("Original style"){apply(source.style)}
    }
    Strip {
        Fonts.families.forEach { Action(it,it==style.family){apply(style.copy(family=it))} }
        fun size(n:Float){if(n.isFinite())apply(style.copy(size=n.coerceIn(1f,512f)))}
        Action("−"){size(style.size-1)}
        var number by remember(style.size){mutableStateOf(style.size.toString().removeSuffix(".0"))}
        OutlinedTextField(number,{number=it},Modifier.width(96.dp),label={Text("pt")},singleLine=true)
        Action("Set"){number.toFloatOrNull()?.let(::size)}
        Action("+"){size(style.size+1)}
        Action("B",style.bold){apply(style.copy(bold=!style.bold))}
        Action("I",style.italic){apply(style.copy(italic=!style.italic))}
        Action("U",style.underline){apply(style.copy(underline=!style.underline))}
    }
    Strip {
        ColorPicker("Ink",style.ink,source?.style?.ink){apply(style.copy(ink=it))}
        ColorPicker("Fill",style.fill,source?.style?.fill,true){apply(style.copy(fill=it))}
    }
    Strip {
        Align.entries.forEach { Action(it.name,style.align==it){apply(style.copy(align=it))} }
        Action("RTL",style.rtl){apply(style.copy(rtl=true,align=Align.Right))}
        Action("LTR",!style.rtl){apply(style.copy(rtl=false,align=Align.Left))}
    }
}
