package com.motalim.adawat.pdf

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.motalim.adawat.core.L10n
import com.motalim.adawat.ui.Look

internal fun tr(label:String)=L10n.t(label)
private val chrome=Color(0xff131620)
private val rose=Color(0xffff8ca6)

@Composable
private fun Symbol(icon:String,label:String="",active:Boolean=false){
    Text(icon,Modifier.semantics { if(label.isNotEmpty())contentDescription=tr(label) },
        fontFamily=Look.Icons,fontSize=23.sp,lineHeight=25.sp,color=if(active)rose else Color.White)
}

private fun Session.toggle(name:String){
    commit()
    if(name!="Annotate")tool=null
    removal=false
    if(name!="Edit")selected=-1
    panel=if(panel==name)"" else name
}

@Composable
internal fun CommandBar(s:Session,b:Book,back:()->Unit,save:()->Unit){
    Row(Modifier.fillMaxWidth().background(chrome).padding(horizontal=4.dp,vertical=3.dp),
        verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick=back){Symbol(if(L10n.isArabic)"\ue5c8" else "\ue5c4","Back")}
        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable {s.toggle("Pages")}
            .heightIn(min=48.dp).padding(horizontal=3.dp),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.Center){
            Text(s.source.name,fontWeight=FontWeight.SemiBold,fontSize=13.sp,lineHeight=17.sp,
                maxLines=1,overflow=TextOverflow.Ellipsis)
            Text("${b.current+1} / ${b.pages.size}",fontSize=12.sp,lineHeight=16.sp,color=rose)
        }
        IconButton(onClick={s.undo(false)}){Symbol("\ue166","Undo")}
        IconButton(onClick={s.undo(true)}){Symbol("\ue15a","Redo")}
        Action("Save",true,save)
        IconButton(onClick={s.toggle("More")}){Symbol("\ue5d4","More",s.panel=="More")}
    }
}

private val tools=listOf("\ue25f","\ue249","\ue246","\ue3c9","\ue0b9","\ue262","\ue3f4","\ue150")

@Composable
private fun Annotations(s:Session){
    val config=LocalConfiguration.current
    val columns=when {
        config.screenHeightDp<500 && config.screenWidthDp>=690 && config.fontScale<=1.15f->8
        config.fontScale>1.15f && config.screenWidthDp<480->2
        else->4
    }
    Tool.entries.chunked(columns).forEach {row->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(5.dp)){
            for(tool in row){
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                    .background(if(s.tool==tool)Red else SurfaceInk)
                    .clickable {s.selected=-1;s.removal=false;s.tool=tool;s.panel=""}
                    .heightIn(min=72.dp).padding(horizontal=2.dp,vertical=6.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        Text("0"+(tool.ordinal+1),color=rose,fontSize=11.sp)
                        Symbol(tools[tool.ordinal])
                    }
                    Text(tr(tool.title),textAlign=TextAlign.Center,fontSize=12.sp,lineHeight=16.sp)
                }
            }
        }
    }
}

@Composable
private fun Commands(labels:List<String>,icons:List<String>,active:Int=-1,choose:(Int)->Unit){
    val config=LocalConfiguration.current
    val columns=(config.screenWidthDp/(154*config.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1,4)
    labels.indices.chunked(columns).forEach { row->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            for(i in row){
                Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if(i==active)Red else SurfaceInk).clickable {choose(i)}
                    .heightIn(min=48.dp).padding(8.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Symbol(icons[i])
                    Text(labels[i],fontSize=13.sp,lineHeight=17.sp)
                }
            }
            repeat(columns-row.size){ Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun MobileDock(s:Session,b:Book,style:Style?,mark:Mark?,scan:Boolean,save:()->Unit){
    val panel=s.panel
    val editing=s.edit!=null
    val config=LocalConfiguration.current
    val compact=config.screenHeightDp<500
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val density=androidx.compose.ui.platform.LocalDensity.current
    val available=config.screenHeightDp.dp-with(density){WindowInsets.ime.getBottom(density).toDp()}
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=8.dp,vertical=5.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)){
        if(panel.isNotEmpty()){
            Column(Modifier.widthIn(max=760.dp).fillMaxWidth()
                .heightIn(max=(available*(if(compact).46f else .43f)).coerceAtLeast(96.dp))
                .background(chrome,RoundedCornerShape(18.dp)).verticalScroll(key(panel){rememberScrollState()})
                .padding(horizontal=10.dp,vertical=if(compact)3.dp else 8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text(tr(panel),Modifier.weight(1f).padding(start=6.dp),fontSize=16.sp,fontWeight=FontWeight.SemiBold)
                    IconButton(onClick={s.panel=""}){Symbol("\ue5cf","Close")}
                }
                when(panel){
                    "Edit"->{
                        if(!editing)Strip {
                            Action("Select",s.tool==null){s.tool=null;s.selected=-1;s.panel=""}
                            for(mode in Mode.entries)if(mode!=Mode.Block || scan)Action(mode.name,mode==s.mode){s.mode=mode;s.panel=""}
                        }
                        if(style!=null){
                            if(!editing && mark!=null && mark.rotation==b.page.sheet.rotation)
                                Action("Edit text"){s.begin(s.overlay(s.selected,mark));s.panel=""}
                            s.edit?.takeIf {it.span.id>=0}?.let { c->
                                Strip {
                                    Action("Wrap",c.wrap!=null){s.resize(if(c.wrap==null)c.span.bounds.w else null)}
                                    if(c.wrap!=null){
                                        Action("− 12 pt"){s.resize(maxOf(c.style.size,c.wrap-12))}
                                        Action("+ 12 pt"){s.resize(minOf(b.page.sheet.w,c.wrap+12))}
                                    }
                                }
                            }
                            key(s.selected,s.edit?.span){
                                Inspector(style,when { !editing->mark!!.tool.title; !s.field.selection.collapsed->"Selection";else->"Inline"},s.edit?.span,s::format)
                            }
                        }
                    }
                    "Annotate"->Annotations(s)
                    "Pages","Objects"->Panels(s,b)
                    "More"->Commands(listOf("Export","Find & Replace","Enhance","Redact","Rotate","Zoom","Objects").map(::tr),
                        listOf("\ue2c4","\ue8b6","\ue3ae","\ue14c","\ue41a","\ue8ff","\ue53b"),if(b.enhanced)2 else -1){
                        s.panel=""
                        when(it){
                            0->save()
                            1->s.find=true
                            2->s.change(b.polish())
                            3->s.removal=true
                            4->s.panel="Rotate"
                            5->s.panel="Zoom"
                            6->s.panel="Objects"
                        }
                    }
                    "Rotate"->Strip {
                        fun turn(n:Int){
                            val page=b.page
                            s.change(b.update(page.copy(sheet=page.sheet.copy(rotation=(page.sheet.rotation+n+360)%360),turned=true)))
                            s.panel=""
                        }
                        Action("↶ 90°"){turn(-90)}
                        Action("↷ 90°"){turn(90)}
                        Action("180°"){turn(180)}
                    }
                    "Zoom"->Strip {
                        Action("−"){s.zoom=maxOf(1f,s.zoom-.25f)}
                        Action((s.zoom*100).toInt().toString()+"%"){s.zoom=1f}
                        Action("+"){s.zoom=minOf(6f,s.zoom+.25f)}
                        Action("Fit"){s.zoom=1f;s.panel=""}
                    }
                }
            }
        }
        if(editing)Strip {
            Action("Cancel"){s.edit=null;s.panel=""}
            Action("Format",panel=="Edit"){
                if(panel=="Edit"){s.panel="";keyboard?.show()}
                else {keyboard?.hide();s.panel="Edit"}
            }
            Action("Apply",true){s.commit();s.panel=""}
        } else {
            val names=listOf("Edit","Annotate","Pages","More")
            val icons=listOf("\ue3c9","\ue150","\ue53b","\ue5d3")
            Row(Modifier.widthIn(max=560.dp).fillMaxWidth().background(chrome,RoundedCornerShape(22.dp)).padding(4.dp)){
                names.forEachIndexed {i,name->
                    val active=panel==name || panel.isEmpty() && when(i){
                        0->s.tool==null&&!s.removal
                        1->s.tool!=null
                        3->s.removal
                        else->false
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .background(if(active)Color(0xff49162a) else Color.Transparent)
                        .clickable { s.toggle(name) }.heightIn(min=56.dp).padding(vertical=4.dp),
                        verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
                        Symbol(icons[i],active=active)
                        Text(tr(name),fontSize=12.sp,lineHeight=16.sp,color=if(active)rose else Color.White,textAlign=TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ScanBar(busy:Boolean,edited:Boolean,count:Int?,guides:Boolean,start:()->Unit,toggle:()->Unit,add:()->Unit){
    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=5.dp)
        .background(chrome,RoundedCornerShape(16.dp)).padding(horizontal=10.dp,vertical=6.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(busy)CircularProgressIndicator(Modifier.size(20.dp),color=rose,strokeWidth=2.dp)
        Column(Modifier.weight(1f)){
            Text(when {
                busy->tr("Reading page…")
                count!=null->"$count "+tr("editable words")
                edited->tr("Scanned background")
                else->tr("Image-only scan")
            },fontWeight=FontWeight.SemiBold,fontSize=13.sp,lineHeight=17.sp)
            Text(tr(if(count==null)"Offline OCR · all pages on save" else "Tap a word to edit"),color=rose,fontSize=12.sp,lineHeight=16.sp)
        }
        if(!busy){
            if(count==null)Action("Recognize",true,start)
            else Action(if(guides)"Hide boxes" else "Show boxes",guides,toggle)
            IconButton(onClick=add){Symbol("\ue262","Add text box")}
        }
    }
}
