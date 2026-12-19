package com.motalim.adawat.pdf

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.geometry.*
import android.graphics.Bitmap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalConfiguration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import com.motalim.adawat.work.Inputs
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*

val Red=Color(0xffb51f46)
val SurfaceInk=Color(0xff242632)

class Session:ViewModel(){
    var mode by mutableStateOf(Mode.Word)
    var panel by mutableStateOf("")
    var removal by mutableStateOf(false)
    var find by mutableStateOf(false)
    var target by mutableStateOf<Span?>(null)
    var flatten=false
    var saved by mutableStateOf<Book?>(null)
    private val history=History<Book>()
    private var typing=History<Pair<Change,TextFieldValue>>()
    var selected by mutableIntStateOf(-1)
    var saveRequest by mutableIntStateOf(0)
    var focused by mutableStateOf(false)
    fun change(next:Book){book=history.record(book ?: return,next)}
    fun type(next:TextFieldValue){
        val c=edit ?: return
        val after=c.retype(next.text,field.selection.min,field.selection.max)
        if(after!=c)typing.record(c to field,after to next)
        field=next
        edit=after
    }
    fun format(style:Style){
        val c=edit
        if(c!=null){
            edit=typing.record(c to field,c.formatRange(field.selection.min,field.selection.max,style) to field).first
            return
        }
        val b=book ?: return
        val list=b.page.marks.toMutableList()
        val original=list.getOrNull(selected) ?: return
        if(original.parts.isNotEmpty()){
            val rich=overlay(selected,original).formatRange(0,original.value.length,style)
            list[selected]=original.copy(style=rich.style,parts=rich.parts)
            change(b.update(b.page.copy(marks=list)))
            return
        }
        val paint=Fonts.paint(style)
        val box=original.box
        val width=max(box.w,paint.measureText(original.value))
        val bounds=Bounds(style.left(box,width),box.y,width,max(box.h,paint.descent()-paint.ascent()))
        list[selected]=original.copy(style=style,box=bounds)
        change(b.update(b.page.copy(marks=list)))
    }
    fun undo(redo:Boolean){
        val c=edit
        if(c!=null && !focused){
            commit()
            undo(redo)
            return
        }
        if(c!=null){
            val pair=typing.step(c to field,redo)
            edit=pair.first
            field=pair.second
        } else {
            selected=-1
            book=history.step(book ?: return,redo)
        }
    }
    fun cancel():Boolean {
        when {
            find->find=false
            target!=null->target=null
            removal->removal=false
            edit!=null->edit=null
            tool!=null->tool=null
            selected>=0->selected=-1
            panel!=""->panel=""
            else->return false
        }
        return true
    }
    var edit by mutableStateOf<Change?>(null)
    var field by mutableStateOf(TextFieldValue())
    fun begin(change:Change,range:TextRange=TextRange(0,change.value.length)){
        selected=-1
        typing=History()
        edit=change
        field=TextFieldValue(change.value,range)
    }
    fun overlay(index:Int,m:Mark):Change{
        val baseline=m.baseline ?: (m.box.y-Fonts.paint(m.style).ascent())
        return Change(Span(-index-1,book!!.current,m.value,m.box,baseline,m.style.family,m.style,false),parts=m.parts)
    }
    fun commit(){
        val c=edit ?: return
        val b=book ?: return
        if(c.span.id<0){
            val index=-c.span.id-1
            val list=b.page.marks.toMutableList()
            val m=list[index]
            if(c.value.isEmpty())list.removeAt(index)
            else if(c!=overlay(index,m)){
                val bounds=c.liveBox()
                list[index]=m.copy(value=c.value,style=c.style,parts=c.parts,baseline=c.span.baseline,
                    box=if(bounds.w>m.box.w)bounds else m.box)
            }
            change(b.update(b.page.copy(marks=list)))
        }else if(c!=(b.page.edits[c.span.id] ?: Change(c.span))) change(b.update(b.page.withEdit(c)))
        edit=null
    }
    lateinit var source:File
    var book by mutableStateOf<Book?>(null)
    var tool by mutableStateOf<Tool?>(null)
    var zoom by mutableFloatStateOf(1f)
    var pending by mutableStateOf<Mark?>(null)
    var opening by mutableStateOf(false)
    var message by mutableStateOf("Opening PDF…")
    fun work(block:suspend ()->Unit) = viewModelScope.launch {
        try { block() }
        catch(e:CancellationException){throw e}
        catch(_:Exception){message="Unable to complete PDF operation"}
    }
    fun add(mark:Mark){
        val b=book ?: return
        change(b.update(b.page.copy(marks=b.page.marks+mark)))
        selected=b.page.marks.size
    }
}

class PdfActivity:ComponentActivity(){
    private val s by lazy { ViewModelProvider(this)[Session::class.java] }
    override fun dispatchKeyEvent(event:android.view.KeyEvent):Boolean {
        if(event.action==android.view.KeyEvent.ACTION_DOWN && s.book!=null){
            if(event.isCtrlPressed)when(event.keyCode){
                android.view.KeyEvent.KEYCODE_Z->{s.undo(event.isShiftPressed);return true}
                android.view.KeyEvent.KEYCODE_Y->{s.undo(true);return true}
                android.view.KeyEvent.KEYCODE_S->{s.saveRequest++;return true}
            }
            if(event.keyCode==android.view.KeyEvent.KEYCODE_ESCAPE && s.cancel())return true
        }
        return super.dispatchKeyEvent(event)
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        if(s.book==null && !s.opening) {
            s.opening=true
            s.work {
                try {
                    s.book=withContext(Dispatchers.IO){
                        s.source=intent.getStringExtra("staged")?.let { File(it) }
                            ?: Inputs.stage(applicationContext,listOf(requireNotNull(intent.data))).single()
                        PdfEngine.read(s.source)
                    }
                    s.message=s.source.name
                } finally { s.opening=false }
            }
        }
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xffff879f),surface=SurfaceInk,onSurface=Color.White)){
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Column(Modifier.fillMaxSize().background(Color(0xff07090f)).safeDrawingPadding().imePadding()){
                        s.book?.let { Editor(s,it) }
                        if(s.book==null && !s.opening)Action(com.motalim.adawat.core.L10n.t("Back")){finish()}
                        Text(s.message,Modifier.padding(horizontal=10.dp,vertical=4.dp),fontSize=12.sp,maxLines=1)
                    }
                }
            }
        }
    }

    private fun write(uri:Uri){
        val snapshot=s.book ?: return
        s.work {
            withContext(Dispatchers.IO){
                val tmp=File.createTempFile("save",".pdf",cacheDir)
                try {
                    PdfEngine.save(s.source,snapshot,tmp,s.flatten)
                    requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { out ->
                        tmp.inputStream().use { it.copyTo(out) }
                    }
                } finally { tmp.delete() }
            }
            s.saved=snapshot
            s.message="Saved PDF"
        }
    }

    @Composable
    private fun ColumnScope.Editor(s:Session,b:Book){
        val output=rememberLauncherForActivityResult(CreateDocument("application/pdf")) { it?.let(::write) }
        val image=rememberLauncherForActivityResult(GetContent()){ uri ->
            val mark=s.pending
            s.pending=null
            if(uri!=null && mark!=null)s.work {
                val file=withContext(Dispatchers.IO){Inputs.stage(applicationContext,listOf(uri)).single()}
                s.add(mark.copy(image=file))
            }
        }
        var warnings by remember {mutableStateOf<Set<String>>(emptySet())}
        fun launch(flatten:Boolean){
            s.flatten=flatten
            warnings=emptySet()
            output.launch(s.source.nameWithoutExtension+if(flatten)"-flat.pdf" else "-edited.pdf")
        }
        fun save(){
            s.commit()
            warnings=s.book!!.warnings { Fonts.file(it)!=null }
            if(warnings.isEmpty())launch(false)
        }
        if(warnings.isNotEmpty())AlertDialog(onDismissRequest={warnings=emptySet()},title={Text("Preflight")},
            text={Text(warnings.joinToString("\n"))},confirmButton={TextButton(onClick={launch(false)}){Text("Save")}},
            dismissButton={if(b.pages.any {it.redacted})TextButton(onClick={launch(true)}){Text("Flatten redactions")}})
        if(s.find)Search(s,b)
        s.target?.let { Removal(s,b,it) }
        if(s.removal || b.pages.any {it.redacted} && s.saved!=b)Text(
            (if(s.removal)"REDACT   /   Tap text    " else "")+(if(b.pages.any {it.redacted}&&s.saved!=b)"Redactions pending save" else ""),
            Modifier.fillMaxWidth().background(Color(0xff851634)).padding(horizontal=12.dp,vertical=6.dp),fontSize=12.sp)
        val compact=LocalConfiguration.current.screenHeightDp<500
        var tools by remember(compact) { mutableStateOf(!compact) }
        LaunchedEffect(s.saveRequest){if(s.saveRequest>0){s.saveRequest=0;save()}}
        BackHandler(s.removal || s.panel!="" || s.tool!=null || s.edit!=null || s.selected>=0){s.cancel()}
        Strip {
            if(s.edit!=null){
                Action("Apply",true){s.commit()}
                Action("Cancel"){s.edit=null}
            }
            Action("Save",true){save()}
            Action("Export"){save()}
            Action("Undo"){s.undo(false)}
            Action("Redo"){s.undo(true)}
            Action("Toolbox",tools){tools=!tools;if(!tools)s.panel=""}
            Action("Enhance",b.enhanced){s.commit();s.change(s.book!!.polish())}
            Action("−"){s.zoom=max(.5f,s.zoom-.25f)}
            Action((s.zoom*100).toInt().toString()+"%"){s.zoom=1f}
            Action("+"){s.zoom=min(4f,s.zoom+.25f)}
            Action("‹"){if(b.current>0){s.commit();s.selected=-1;s.book=s.book!!.copy(current=b.current-1)}}
            Action((b.current+1).toString()+" / "+b.pages.size,s.panel=="Pages"){s.commit();tools=true;s.panel=if(s.panel=="Pages")"" else "Pages"}
            Action("›"){if(b.current<b.pages.lastIndex){s.commit();s.selected=-1;s.book=s.book!!.copy(current=b.current+1)}}
        }
        if(tools && s.edit==null) Panels(s,b)
        if(tools && s.edit==null && s.panel.isEmpty()) Strip {
            Action("Select",s.tool==null&&!s.removal){s.tool=null;s.removal=false}
            Tool.entries.forEach { t->Action("0"+(t.ordinal+1)+" "+t.title,s.tool==t){s.commit();s.selected=-1;s.removal=false;s.tool=t} }
        }
        val page=b.page
        val mark=page.marks.getOrNull(s.selected)
        val style=s.edit?.at(s.field.selection.min) ?: mark?.takeIf {it.value.isNotEmpty()}?.let {it.parts.firstOrNull()?.style ?: it.style}
        if(style!=null && s.edit==null && mark!=null && mark.rotation==page.sheet.rotation && s.panel.isEmpty()){
            Strip { Action("Edit text"){s.tool=null;s.begin(s.overlay(s.selected,mark))} }
        }
        if(style!=null && s.panel.isEmpty())key(s.selected,s.edit?.span){ Inspector(style,when {s.edit==null->mark!!.tool.title; !s.field.selection.collapsed->"Selection"; else->"Inline"},s::format) }
        val sheet=page.sheet
        var detection by remember(page.index,sheet.rotation){mutableStateOf(Detection(emptyList(),emptySet()))}
        LaunchedEffect(page.index,sheet.rotation){
            detection=if(sheet.rotation!=0)Detection(emptyList(),setOf("Rotated text is read-only")) else withContext(Dispatchers.IO){
                runCatching { PdfEngine.open(s.source).use { Inline.detect(it,page.index) } }
                    .getOrElse { Detection(emptyList(),setOf("Text unavailable")) }
            }
            s.message=detection.notices.joinToString(" · ").ifEmpty { s.source.name }
        }
        var hover by remember(page,s.tool,s.edit?.span,s.removal,s.find,s.panel,s.mode){mutableStateOf<Bounds?>(null)}
        val mask=s.edit?.span?.let { span->
            if(span.id<0)page.copy(marks=page.marks.filterIndexed {i,_->i != -span.id-1})
            else page.withEdit(Change(span,""))
        } ?: page
        var bitmap by remember(mask,b.enhanced){ mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(mask,b.enhanced){
            try { bitmap=withContext(Dispatchers.IO){PdfEngine.preview(s.source,mask,if(b.enhanced)2600 else 1800)} }
            catch(e:CancellationException){throw e}
            catch(_:Exception){s.message="Page could not be rendered"}
        }
        var pan by remember(b.current,s.zoom){mutableStateOf(Offset.Zero)}
        val trace=remember { mutableStateListOf<Pt>() }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()){
            val editing=s.edit
            val fit=constraints.maxWidth/sheet.w
            val scale=if(editing!=null)fit*s.zoom else max(.001f,min(constraints.maxWidth/sheet.w,constraints.maxHeight/sheet.h)*s.zoom)
            val left=if(editing==null)(constraints.maxWidth-sheet.w*scale)/2+pan.x
                else (constraints.maxWidth/2-(editing.span.bounds.x+editing.span.bounds.w/2)*scale)
                    .coerceIn(min(0f,constraints.maxWidth-sheet.w*scale),max(0f,constraints.maxWidth-sheet.w*scale))
            val top=if(editing!=null)(constraints.maxHeight*.36f-editing.span.baseline*scale)
                .coerceIn(min(0f,constraints.maxHeight-sheet.h*scale),0f) else (constraints.maxHeight-sheet.h*scale)/2+pan.y
            fun point(o:Offset)=Pt((o.x-left)/scale,(o.y-top)/scale)
            fun place(){
                val mark=Mark.place(s.tool ?: return,if(b.enhanced)trace.map { it.snap(sheet,6/scale) } else trace,sheet)
                when {
                    mark.tool==Tool.Image->{s.pending=mark;image.launch("image/*")}
                    mark.tool.textual && mark.path.isEmpty()->s.pending=mark
                    else->s.add(mark)
                }
            }
            fun hit(pt:Pt)=detection.spans.lastOrNull { span->
                val c=page.edits[span.id]
                c?.value!="" && (c?.liveBox() ?: span.bounds).has(pt,3/scale)
            }
            fun select(span:Span,pt:Pt):Pair<Bounds,TextRange>{
                val c=page.edits[span.id] ?: Change(span)
                val box=if(page.edits.containsKey(span.id))c.liveBox() else span.bounds
                val fraction=((pt.x-box.x)/box.w).coerceIn(0f,1f)
                val layout=c.hitLayout()
                val total=layout.getLineWidth(0).coerceAtLeast(.001f)
                val origin=layout.getLineLeft(0)
                val offset=layout.getOffsetForHorizontal(0,origin+fraction*total)
                val mode=if(s.removal)Mode.Line else s.mode
                val range=mode.range(c.value,offset.coerceAtMost(c.value.lastIndex))
                val selection=android.graphics.Path()
                layout.getSelectionPath(range.first,range.last+1,selection)
                val rect=android.graphics.RectF()
                @Suppress("DEPRECATION")
                selection.computeBounds(rect,true)
                val start=((rect.left-origin)/total).coerceIn(0f,1f)*box.w
                val end=((rect.right-origin)/total).coerceIn(0f,1f)*box.w
                val x=box.x+start
                return box.copy(x=x,w=max(1f,end-start)) to TextRange(range.first,range.last+1)
            }
            val bmp=bitmap
            if(bmp==null) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else Canvas(Modifier.fillMaxSize()
                .pointerHoverIcon(if(hover!=null)PointerIcon.Text else PointerIcon.Default)
                .pointerInput(detection,scale,pan,s.tool,s.edit?.span){
                    awaitPointerEventScope {
                        while(true){
                            val event=awaitPointerEvent()
                            hover=if(s.tool==null && s.edit==null && !s.find && event.type in listOf(PointerEventType.Move,PointerEventType.Enter))
                                point(event.changes.first().position).let { pt->hit(pt)?.let {select(it,pt).first} } else null
                        }
                    }
                }.pointerInput(page,s.tool,scale,detection,s.edit?.span,b.enhanced){
                val initial=Offset(left,top)-pan
                fun local(o:Offset)=Pt((o.x-initial.x-pan.x)/scale,(o.y-initial.y-pan.y)/scale)
                awaitEachGesture {
                    val first=awaitFirstDown()
                    trace.clear()
                    val start=local(first.position)
                    if(!Bounds(0f,0f,sheet.w,sheet.h).has(start))return@awaitEachGesture
                    trace.add(start)
                    var end=first
                    while(end.pressed){
                        end=awaitPointerEvent().changes.first()
                        val delta=end.position-end.previousPosition
                        if(s.tool==null){if(s.edit==null)pan+=delta}
                        else if(delta.getDistance()>0)trace.add(local(end.position))
                        end.consume()
                    }
                    if(s.tool!=null)place()
                    else if((first.position-end.position).getDistance()<viewConfiguration.touchSlop){
                        if(s.edit!=null)s.commit()
                        else {
                            s.selected=page.marks.indexOfLast { it.hit(sheet.copy(rotation=it.rotation).display(sheet.pdf(start)),5/scale) }
                            if(s.selected<0 || s.removal)hit(start)?.let {
                                if(s.removal)s.target=it else {
                                    val c=page.edits[it.id] ?: Change(it)
                                    s.begin(c,select(it,start).second)
                                }
                            }
                        }
                    }
                    trace.clear()
                }
            }){
                drawImage(bmp.asImageBitmap(),dstOffset=IntOffset(left.roundToInt(),top.roundToInt()),
                    dstSize=IntSize((sheet.w*scale).roundToInt(),(sheet.h*scale).roundToInt()))
                fun at(p:Pt)=Offset(left+p.x*scale,top+p.y*scale)
                if(b.enhanced && trace.isNotEmpty()){
                    drawLine(Red,at(Pt(sheet.w/2,0f)),at(Pt(sheet.w/2,sheet.h)),1f)
                    drawLine(Red,at(Pt(0f,sheet.h/2)),at(Pt(sheet.w,sheet.h/2)),1f)
                }
                val box=s.edit?.liveBox() ?: mark?.onSheet(sheet) ?: hover
                box?.let {
                    val pad=3.dp.toPx()
                    val descent=if(s.edit?.style?.rtl==true && s.edit?.style?.family!="Naskh")it.h*scale*.14f else 0f
                    drawRoundRect(Red,at(Pt(it.x,it.y))-Offset(pad,pad),Size(it.w*scale+2*pad,it.h*scale+2*pad+descent),
                        CornerRadius(5.dp.toPx()),style=androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
                if(s.tool!=null)trace.zipWithNext().forEach { (a,c)->drawLine(Red,at(a),at(c),2*scale) }
            }
            if(bmp!=null)s.edit?.let { Input(s,it,left,top,scale) }
        }
        s.pending?.takeIf { it.tool.textual }?.let { mark->
            var value by remember(mark){mutableStateOf("")}
            AlertDialog(onDismissRequest={s.pending=null},title={Text(mark.tool.title)},
                text={OutlinedTextField(value,{value=it},singleLine=true)},
                confirmButton={TextButton(onClick={if(value.isNotBlank())s.add(mark.copy(value=value,style=mark.style.direction(value)));s.pending=null}){Text("Add")}})
        }
    }
}

@Composable
fun Strip(content:@Composable RowScope.()->Unit){
    val scroll=rememberScrollState()
    Row(Modifier.fillMaxWidth().background(Color(0xff12141d)).drawWithContent {
        drawContent()
        if(scroll.maxValue>0){
            val w=size.width*size.width/(size.width+scroll.maxValue)
            val x=(size.width-w)*scroll.value/scroll.maxValue
            val y=size.height-1.dp.toPx()
            drawLine(Color(0xff262937),Offset(0f,y),Offset(size.width,y),2.dp.toPx())
            drawLine(Color(0xff74788e),Offset(x,y),Offset(x+w,y),2.dp.toPx(),StrokeCap.Round)
        }
    }.horizontalScroll(scroll).padding(horizontal=6.dp,vertical=4.dp),
        horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically,content=content)
}

@Composable
fun Action(text:String,on:Boolean=false,click:()->Unit){

    val shape=RoundedCornerShape(8.dp)
    var focused by remember {mutableStateOf(false)}
    val primary=text=="Save" || text=="Apply"
    Box(Modifier.clip(shape).background(when {primary->Red;on->Color(0xff471626);else->SurfaceInk})
        .border(1.dp,when {focused->Color.White;on->Color(0xffff6385);else->Color(0xff373a49)},shape)
        .onFocusChanged {focused=it.isFocused}.clickable(onClick=click)
        .heightIn(min=42.dp).widthIn(min=42.dp).padding(horizontal=9.dp),
        contentAlignment=Alignment.Center){
        Text(text,color=if(on&&!primary)Color(0xffffb4c1) else Color.White,
            fontWeight=if(primary||text=="B")FontWeight.Bold else FontWeight.Medium,
            fontStyle=if(text=="I")FontStyle.Italic else FontStyle.Normal,
            textDecoration=if(text=="U")TextDecoration.Underline else TextDecoration.None,
            fontSize=13.sp,maxLines=1)
    }
}

fun Change.liveBox():Bounds {
    val runs=ranges().map {it to Fonts.paint(it.style)}
    val measured=runs.sumOf {(r,p)->p.measureText(value,r.start,r.end).toDouble()}.toFloat()
    val width=max(style.size*.6f,measured+span.spacing*max(0,value.length-1))
    val ascent=runs.minOf {it.second.ascent()}
    return Bounds(style.left(span.bounds,width),span.baseline+ascent,width,runs.maxOf {it.second.descent()}-ascent)
}

@Composable
private fun Input(s:Session,c:Change,left:Float,top:Float,scale:Float){
    val focus=remember {FocusRequester()}
    val box=c.liveBox()
    val style=c.style
    with(LocalDensity.current){
        val pt=(style.size*scale).toSp()
        BasicTextField(s.field,{ next->
            s.type(next)
        },Modifier.offset {IntOffset((left+box.x*scale).roundToInt(),(top+box.y*scale).roundToInt())}
            .requiredSize((box.w*scale+4).toDp(),(box.h*scale*(if(style.rtl)1.18f else 1f)+4).toDp())
            .focusRequester(focus).onFocusChanged {s.focused=it.isFocused}.onPreviewKeyEvent {
                if(it.type!=KeyEventType.KeyDown)false else when(it.key){
                    Key.Enter->{s.commit();true}
                    Key.Escape->{s.edit=null;true}
                    else->false
                }
            }.background(if(c.parts.isEmpty())Color(style.fill) else Color.Transparent),
            visualTransformation=androidx.compose.ui.text.input.VisualTransformation { input->
                val styled=buildAnnotatedString {
                    append(input)
                    for(r in c.parts){
                        val face=r.style
                        addStyle(SpanStyle(color=Color(face.ink),background=Color(face.fill),
                            fontFamily=FontFamily(Fonts.paint(face).typeface),fontSize=(face.size*scale).toSp(),
                            textDecoration=if(face.underline)TextDecoration.Underline else TextDecoration.None),
                            r.start,r.end)
                    }
                }
                androidx.compose.ui.text.input.TransformedText(styled,androidx.compose.ui.text.input.OffsetMapping.Identity)
            },
            textStyle=TextStyle(color=Color(style.ink),fontSize=pt,
                fontFamily=FontFamily(Fonts.paint(style).typeface),
                textDirection=if(style.rtl)TextDirection.Rtl else TextDirection.Ltr,
                textAlign=if(style.rtl)TextAlign.Right else TextAlign.Left,
                textDecoration=if(style.underline)TextDecoration.Underline else TextDecoration.None,
                letterSpacing=(c.span.spacing*scale).toSp(),platformStyle=PlatformTextStyle(includeFontPadding=false)),
            singleLine=true,cursorBrush=SolidColor(Red))
    }
    LaunchedEffect(focus){focus.requestFocus()}
}
