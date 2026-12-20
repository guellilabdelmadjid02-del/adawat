package com.motalim.adawat.pdf

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.platform.LocalLayoutDirection
import com.motalim.adawat.core.L10n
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
    fun resize(width:Float?){
        val c=edit ?: return
        edit=typing.record(c to field,c.copy(wrap=width) to field).first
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
            panel!=""->panel=""
            removal->removal=false
            edit!=null->edit=null
            tool!=null->tool=null
            selected>=0->selected=-1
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
        return Change(Span(-index-1,book!!.current,m.value,m.box,baseline,m.style.family,m.style,false,rotation=m.rotation),parts=m.parts)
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
        }else if(c!=(b.page.edits[c.span.id] ?: c.span.initialChange())){
            val page=if(c.span.scan!=null && c==c.span.initialChange())b.page.copy(edits=b.page.edits-c.span.id-c.span.members.map {it.id}.toSet()) else b.page.withEdit(c)
            change(b.update(page))
        }
        edit=null
    }
    val recognized=mutableStateMapOf<Int,Detection>()
    var saving by mutableStateOf(false)
    lateinit var source:File
    var book by mutableStateOf<Book?>(null)
    var tool by mutableStateOf<Tool?>(null)
    var zoom by mutableFloatStateOf(1f)
    internal var tileZoom by mutableFloatStateOf(0f)
    internal var offset=Pt(0f,0f)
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
                CompositionLocalProvider(LocalContentColor provides Color.White, LocalLayoutDirection provides if(L10n.isArabic)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Column(Modifier.fillMaxSize().background(Color(0xff07090f)).statusBarsPadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding()){
                        s.book?.let { Editor(s,it) }
                        if(s.book==null && !s.opening)Action(com.motalim.adawat.core.L10n.t("Back")){finish()}
                        if(s.book==null)Text(tr(s.message),Modifier.padding(horizontal=10.dp,vertical=4.dp),fontSize=12.sp,maxLines=1)
                    }
                }
            }
        }
    }

    private fun write(uri:Uri){
        val snapshot=s.book ?: return
        if(s.saving)return
        val cache=s.recognized.mapValues {(_,d)->d.spans.filter {it.scan!=null}}
        val flat=s.flatten
        s.saving=true
        s.work {
            try {
                withContext(Dispatchers.IO){
                    val tmp=File.createTempFile("save",".pdf",cacheDir)
                    try {
                        PdfEngine.save(s.source,snapshot,tmp,flat,recognize=cache.isNotEmpty(),review=cache)
                        requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { out ->
                            tmp.inputStream().use { it.copyTo(out) }
                        }
                    } finally { tmp.delete() }
                }
                s.saved=snapshot
                s.message="Saved PDF"
            } finally {s.saving=false}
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
            if(s.saving)return
            s.commit()
            warnings=s.book!!.warnings { it.family in listOf("DejaVu","Arabic Sans") || Fonts.file(it)!=null }
            if(warnings.isEmpty())launch(false)
        }
        if(s.saving)AlertDialog(onDismissRequest={},confirmButton={},
            title={Text(tr(if(s.recognized.isEmpty())"Saving PDF…" else "Making scans searchable…"))},
            text={LinearProgressIndicator(Modifier.fillMaxWidth())})
        if(warnings.isNotEmpty())AlertDialog(onDismissRequest={warnings=emptySet()},title={Text(tr("Preflight"))},
            text={Text(warnings.joinToString("\n",transform=::tr))},confirmButton={TextButton(onClick={launch(false)}){Text(tr("Save"))}},
            dismissButton={if(b.pages.any {it.redacted})TextButton(onClick={launch(true)}){Text(tr("Flatten redactions"))}})
        if(s.find)Search(s,b)
        s.target?.let { Removal(s,b,it) }
        CommandBar(s,b,{if(!s.cancel())finish()},::save)
        if(s.removal || b.pages.any {it.redacted} && s.saved!=b)Text(
            (if(s.removal)tr("Redact · Tap text")+"   " else "")+(if(b.pages.any {it.redacted}&&s.saved!=b)tr("Redactions pending save") else ""),
            Modifier.fillMaxWidth().background(Color(0xff851634)).padding(horizontal=12.dp,vertical=6.dp),fontSize=12.sp)
        LaunchedEffect(s.saveRequest){if(s.saveRequest>0){s.saveRequest=0;save()}}
        BackHandler(s.removal || s.panel!="" || s.tool!=null || s.edit!=null || s.selected>=0){s.cancel()}
        val page=b.page
        val mark=page.marks.getOrNull(s.selected)
        val style=s.edit?.at(s.field.selection.min) ?: mark?.takeIf {it.value.isNotEmpty()}?.let {it.parts.firstOrNull()?.style ?: it.style}
        // A rotated text run is shown upright only while editing. The original
        // page orientation and overlay coordinate systems are retained on save.
        val sheet=s.edit?.let {page.sheet.copy(rotation=it.span.rotation)} ?: page.sheet
        var detection by remember(page.index){mutableStateOf(Detection(emptyList(),emptySet()))}
        val recognized=s.recognized
        var scanning by remember(page.index){mutableStateOf(false)}
        var guides by remember(page.index){mutableStateOf(true)}
        val scanned=recognized[page.index]
        LaunchedEffect(page.index,scanning,scanned){
            if(scanned!=null){
                detection=scanned
                return@LaunchedEffect
            }
            if(scanning){
                val words=withContext(Dispatchers.IO){
                    runCatching { PdfEngine.open(s.source).use { ScanText.detect(it.getPage(page.index),page.index) } }
                        .getOrDefault(emptyList())
                }
                if(words.isEmpty())s.message="No isolated words found"
                else {
                    recognized[page.index]=Detection(detection.spans+words,emptySet())
                }
                scanning=false
                return@LaunchedEffect
            }
            detection=withContext(Dispatchers.IO){
                runCatching { PdfEngine.open(s.source).use { Inline.detect(it,page.index) } }
                    .getOrElse { Detection(emptyList(),setOf("Unable to read text")) }
            }
        }
        var hover by remember(page,s.tool,s.edit?.span,s.removal,s.find,s.panel,s.mode){mutableStateOf<Bounds?>(null)}
        val masked=s.edit?.span?.let { span->
            if(span.id<0)page.copy(marks=page.marks.filterIndexed {i,_->i != -span.id-1})
            else page.withEdit(Change(span,""))
        } ?: page
        val mask=masked.copy(sheet=sheet)
        var bitmap by remember(mask,b.enhanced){ mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(mask,b.enhanced){
            try { bitmap=withContext(Dispatchers.IO){PdfEngine.preview(s.source,mask,if(b.enhanced)2600 else 1800)} }
            catch(e:CancellationException){throw e}
            catch(_:Exception){s.message="Page could not be rendered"}
        }

        // After typing settles, render the actual PDF change beneath a transparent
        // selection/caret layer. Keep the mask for immediate input between renders.
        val change=s.edit?.takeIf {it.span.id>=0 && it.value.isNotBlank()}
        var proof by remember(change,mask){mutableStateOf<Bitmap?>(null)}
        var matched by remember(change){mutableStateOf(false)}
        val proofPage=change?.let {
            if(it==it.span.initialChange())page.copy(sheet=sheet,edits=page.edits-it.span.id)
            else page.withEdit(it).copy(sheet=sheet)
        }
        LaunchedEffect(change,mask){
            if(proofPage==null)return@LaunchedEffect
            delay(180)
            var fallback=false
            try {
                proof=withContext(Dispatchers.IO){
                    PdfEngine.preview(s.source,proofPage,2200){ if(it.id==change.span.id)fallback=true }
                }
                matched=fallback && change.style==change.span.style &&
                    !change.span.fontName.contains(change.style.family,true)
            }catch(e:CancellationException){ throw e }
            catch(_:Exception){s.message="Page could not be rendered"}
        }
        val trace=remember { mutableStateListOf<Pt>() }
        // Canvas coordinates are physical pixels, independent of the chrome language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr){
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()){
                val editing=s.edit
                val width=constraints.maxWidth
                val height=constraints.maxHeight
                val gutter=with(LocalDensity.current){8.dp.toPx()}
                var pan by remember(b.current,width,sheet,editing?.span){ mutableStateOf(Offset.Zero) }
                val view=sheet.viewport(width,height,gutter,s.zoom,editing?.span)
                val scope=key(page,s.tool,s.edit?.span){rememberCoroutineScope()}
                var hud by remember {mutableStateOf(false)}
                LaunchedEffect(s.zoom,height){
                    pan=Offset(pan.x.coerceIn(-view.dx,view.dx),pan.y.coerceIn(-view.dy,view.dy))
                    hud=s.zoom>1f
                    delay(1450)
                    hud=false
                }
                fun current()=sheet.viewport(width,height,gutter,s.zoom,editing?.span)
                fun zoomTo(target:Float,from:Offset,to:Offset,old:Viewport=current(),origin:Offset=pan){
                    s.zoom=target.coerceIn(1f,6f)
                    val anchor=old.anchor(current(),Pt(origin.x,origin.y),Pt(from.x,from.y),Pt(to.x,to.y))
                    pan=Offset(anchor.x,anchor.y)
                }
                val scale=view.scale
                val left=view.left+pan.x
                val top=view.top+pan.y
                fun point(o:Offset)=Pt((o.x-left)/scale,(o.y-top)/scale)
                fun place(){
                    val mark=Mark.place(s.tool ?: return,if(b.enhanced)trace.map { it.snap(sheet,6/scale) } else trace,sheet)
                    when {
                        mark.tool==Tool.Image->{s.pending=mark;image.launch("image/*")}
                        mark.tool.textual && mark.path.isEmpty()->s.pending=mark
                        else->s.add(mark)
                    }
                }
                fun Span.inRun(pt:Pt)=sheet.copy(rotation=rotation).display(sheet.pdf(pt))
                val boxes=remember(detection,page,sheet){
                    detection.spans.mapNotNull {run->
                        val c=page.edits[run.id]
                        if(c?.value=="")null else run to Mark(Tool.Text,c?.liveBox() ?: run.bounds,rotation=run.rotation).onSheet(sheet)
                    }
                }
                val radius=with(LocalDensity.current){9.dp.toPx()}
                fun hit(pt:Pt)=boxes.nearest(pt,(if(s.removal)2f else radius)/current().scale)
                fun select(span:Span,pt:Pt):Pair<Bounds,TextRange>{
                    val c=page.edits[span.id] ?: span.initialChange()
                    val box=if(page.edits.containsKey(span.id))c.liveBox() else span.bounds
                    val fraction=((span.inRun(pt).x-box.x)/box.w).coerceIn(0f,1f)
                    val layout=c.hitLayout(c.wrap)
                    val line=if(c.wrap==null)0 else (((span.inRun(pt).y-box.y)/box.h)*layout.lineCount).toInt().coerceIn(0,layout.lineCount-1)
                    val total=if(c.wrap!=null)layout.width.toFloat() else layout.getLineWidth(0).coerceAtLeast(.001f)
                    val origin=if(c.wrap!=null)0f else layout.getLineLeft(line)
                    val offset=layout.getOffsetForHorizontal(line,origin+fraction*total)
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
                    return Mark(Tool.Text,box.copy(x=x,w=max(1f,end-start)),rotation=span.rotation).onSheet(sheet) to TextRange(range.first,range.last+1)
                }
                val bmp=proof ?: bitmap
                val region=view.visible(sheet,width,height,Pt(pan.x,pan.y))
                val rendered=if(proof!=null)proofPage!! else mask
                var tile by remember(region,rendered,scale){mutableStateOf<Bitmap?>(null)}
                LaunchedEffect(region,rendered,scale,s.zoom){
                    s.tileZoom=0f
                    s.offset=Pt(pan.x,pan.y)
                    if(s.zoom<=1f || region.w<1 || region.h<1)return@LaunchedEffect
                    delay(190)
                    try {
                        tile=withContext(Dispatchers.IO){PdfEngine.preview(s.source,rendered,0,region,scale*1.25f)}
                        s.tileZoom=s.zoom
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){ /* Base bitmap remains available. */ }
                }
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
                    }.pointerInput(page,s.tool,width,height,detection,s.edit?.span,b.enhanced){
                    var pending:Job?=null
                    var lastTap=Offset.Unspecified
                    var lastTime=0L
                    var motion:Job?=null
                    fun local(o:Offset):Pt{
                        val v=current()
                        return Pt((o.x-v.left-pan.x)/v.scale,(o.y-v.top-pan.y)/v.scale)
                    }
                    awaitEachGesture {
                        val first=awaitFirstDown()
                        motion?.cancel()
                        trace.clear()
                        val start=local(first.position)
                        val onPage=Bounds(0f,0f,sheet.w,sheet.h).has(start)
                        if(onPage)trace.add(start)
                        var multi=false
                        var pivot=Offset.Unspecified
                        var startView=current()
                        var startPan=pan
                        var moved=false
                        var end=first
                        do {
                            val event=awaitPointerEvent()
                            end=event.changes.first()
                            if(event.changes.size>1){
                                multi=true
                                trace.clear()
                                pending?.cancel()
                                val from=event.calculateCentroid(useCurrent=false)
                                val to=event.calculateCentroid()
                                if(event.changes.count {it.previousPressed && it.pressed}>=2 &&
                                    from.isSpecified && to.isSpecified){
                                    // Keep the PDF point from gesture start, even across frames
                                    // where the fitted page was too small to pan on one axis.
                                    if(!pivot.isSpecified){
                                        pivot=from
                                        startView=current()
                                        startPan=pan
                                    }
                                    zoomTo(s.zoom*event.calculateZoom(),pivot,to,startView,startPan)
                                }else pivot=Offset.Unspecified
                            }else if(!multi){
                                val delta=end.position-end.previousPosition
                                if((first.position-end.position).getDistance()>viewConfiguration.touchSlop)moved=true
                                if(s.tool==null && s.edit==null && s.zoom>1f && moved)
                                    zoomTo(s.zoom,end.previousPosition,end.position)
                                else if(onPage && s.tool!=null && delta.getDistance()>0)trace.add(local(end.position))
                            }
                            event.changes.forEach {it.consume()}
                        }while(event.changes.any {it.pressed})
                        if(multi || !onPage){trace.clear();return@awaitEachGesture}
                        if(s.tool!=null)place()
                        else if(!moved){
                            if(s.edit!=null){s.commit();s.panel=""}
                            else if(pending?.isActive==true && first.uptimeMillis-lastTime<=viewConfiguration.doubleTapTimeoutMillis &&
                                (first.position-lastTap).getDistance()<viewConfiguration.touchSlop*4){
                                pending?.cancel()
                                val target=if(s.zoom>1f)1f else 2.2f
                                motion=scope.launch {
                                    val old=current()
                                    val origin=pan
                                    animate(s.zoom,target,animationSpec=tween(210)){v,_->zoomTo(v,first.position,first.position,old,origin)}
                                }
                            }else {
                                pending?.cancel()
                                lastTap=first.position
                                lastTime=end.uptimeMillis
                                val timeout=viewConfiguration.doubleTapTimeoutMillis
                                pending=scope.launch {
                                    delay(timeout)
                                    if(s.book?.page!=page || s.tool!=null || s.edit!=null)return@launch
                                    s.selected=page.marks.indexOfLast { it.hit(sheet.copy(rotation=it.rotation).display(sheet.pdf(start)),5/current().scale) }
                                    if(s.selected<0 || s.removal)hit(start)?.let {
                                        val span=it.scanSelection(detection.spans,s.mode,page)
                                        if(s.removal)s.target=span else {
                                            val c=page.edits[span.id] ?: span.initialChange()
                                            s.begin(c,select(span,start).second)
                                        }
                                    }
                                }
                            }
                        }
                        trace.clear()
                    }
                }){
                    drawImage(bmp.asImageBitmap(),dstOffset=IntOffset(left.roundToInt(),top.roundToInt()),
                        dstSize=IntSize((sheet.w*scale).roundToInt(),(sheet.h*scale).roundToInt()))
                    tile?.let {
                        drawImage(it.asImageBitmap(),dstOffset=IntOffset((left+region.x*scale).roundToInt(),(top+region.y*scale).roundToInt()),
                            dstSize=IntSize((region.w*scale).roundToInt(),(region.h*scale).roundToInt()))
                    }
                    fun at(p:Pt)=Offset(left+p.x*scale,top+p.y*scale)
                    if(b.enhanced && trace.isNotEmpty()){
                        drawLine(Red,at(Pt(sheet.w/2,0f)),at(Pt(sheet.w/2,sheet.h)),1f)
                        drawLine(Red,at(Pt(0f,sheet.h/2)),at(Pt(sheet.w,sheet.h/2)),1f)
                    }
                    if(guides && (s.edit?.span?.scan==null) && showBoxes(s.tool,s.find)){
                        val stroke=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(),
                            pathEffect=PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(),3.dp.toPx())))
                        for((run,rect) in boxes){
                            if(s.edit?.span?.id==run.id)continue
                            drawRoundRect(Color(0x6683495d),at(Pt(rect.x,rect.y)),Size(rect.w*scale,rect.h*scale),
                                CornerRadius(2.dp.toPx()),style=stroke)
                        }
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
                if(bmp!=null)s.edit?.let { Input(s,it,left,top,scale,proof!=null) }
                androidx.compose.animation.AnimatedVisibility(hud,Modifier.align(Alignment.TopCenter).padding(8.dp)){
                    Text((s.zoom*100).roundToInt().toString()+"%",Modifier.clip(RoundedCornerShape(50))
                        .background(SurfaceInk).clickable {s.zoom=1f}.padding(14.dp,8.dp))
                }
                if(matched || change?.span?.scan!=null)Text(tr(if(change?.span?.scan!=null)"OCR · estimated font" else "Matched font")+" · "+change!!.style.family,
                    Modifier.align(Alignment.BottomCenter).background(SurfaceInk,RoundedCornerShape(12.dp)).padding(8.dp),fontSize=12.sp)
            }
        }
        if(s.panel.isEmpty() && s.edit==null){
            val issue=detection.notices.firstOrNull()
            val mapped=scanned ?: detection.takeIf { it.spans.any {word->word.scan!=null} }
            val message=s.message.takeIf {it!=s.source.name && it!="Opening PDF…"}
            val tool=s.tool
            if(message==null && tool==null && (issue=="Image-only scan" || detection.editedScan || mapped!=null)){
                ScanBar(scanning,detection.editedScan,mapped?.spans?.size,guides,{scanning=true},{guides=!guides},{s.removal=false;s.selected=-1;s.tool=Tool.Text})
            }else if(issue!=null || message!=null || tool!=null){
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(tr(tool?.title ?: message ?: issue.orEmpty()),Modifier.weight(1f),fontSize=12.sp)
                    if(tool!=null)Action("Close"){s.tool=null}
                    else if(message!=null)Action("Close"){s.message=s.source.name}
                    else Action("Add text box"){s.selected=-1;s.removal=false;s.tool=Tool.Text}
                }
            }
        }
        MobileDock(s,b,style,mark,detection.spans.any {it.scan!=null},::save)
        s.pending?.takeIf { it.tool.textual }?.let { mark->
            var value by remember(mark){mutableStateOf("")}
            AlertDialog(onDismissRequest={s.pending=null},title={Text(tr(mark.tool.title))},
                text={OutlinedTextField(value,{value=it},singleLine=true)},
                confirmButton={TextButton(onClick={if(value.isNotBlank())s.add(mark.copy(value=value,style=mark.style.direction(value)));s.pending=null}){Text(tr("Add"))}})
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Strip(content:@Composable FlowRowScope.()->Unit){
    FlowRow(Modifier.fillMaxWidth().padding(4.dp),horizontalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterHorizontally),
        verticalArrangement=Arrangement.spacedBy(5.dp),content=content)
}

@Composable
fun Action(text:String,on:Boolean=false,click:()->Unit){

    val shape=RoundedCornerShape(8.dp)
    var focused by remember {mutableStateOf(false)}
    val primary=text=="Save" || text=="Apply"
    Box(Modifier.clip(shape).background(when {primary->Red;on->Color(0xff471626);else->SurfaceInk})
        .border(1.dp,when {focused->Color.White;on->Color(0xffff6385);else->Color(0xff373a49)},shape)
        .onFocusChanged {focused=it.isFocused}.clickable(onClick=click)
        .heightIn(min=48.dp).widthIn(min=48.dp).padding(horizontal=9.dp),
        contentAlignment=Alignment.Center){
        Text(tr(text),color=if(on&&!primary)Color(0xffffb4c1) else Color.White,
            fontWeight=if(primary||text=="B")FontWeight.Bold else FontWeight.Medium,
            fontStyle=if(text=="I")FontStyle.Italic else FontStyle.Normal,
            textDecoration=if(text=="U")TextDecoration.Underline else TextDecoration.None,
            fontSize=13.sp)
    }
}

fun Change.liveBox():Bounds {
    if(span.id>=0 && wrap==null && value==span.text && style==span.style &&
        parts.all {it.style.size==style.size && it.style.family==style.family})return span.bounds
    val runs=ranges().map {it to Fonts.paint(it.style)}
    val measured=runs.sumOf {(r,p)->p.measureText(value,r.start,r.end).toDouble()}.toFloat()
    val width=max(style.size*.6f,measured)
    val ascent=runs.minOf {it.second.ascent()}
    if(wrap!=null){
        val lines=hitLayout(wrap).lineCount
        val leading=span.original?.let {abs(it.leading*it.scaleY/it.fontSize)}?.takeIf {it>=style.size*.8f} ?: style.size*1.22f
        return Bounds(style.left(span.bounds,wrap),span.baseline+ascent,wrap,
            runs.maxOf {it.second.descent()}-ascent+leading*(lines-1))
    }
    return Bounds(style.left(span.bounds,width),span.baseline+ascent,width,runs.maxOf {it.second.descent()}-ascent)
}

@Composable
private fun Input(s:Session,c:Change,left:Float,top:Float,scale:Float,proof:Boolean){
    val focus=remember {FocusRequester()}
    val box=c.liveBox()
    val style=c.style
    val stretch=if(box==c.span.bounds && style.rtl && c.value.isNotBlank()){
        val natural=Fonts.paint(style).measureText(c.value)
        if(natural>0)style.stretch*(box.w/natural).coerceIn(.6f,1.6f) else style.stretch
    }else style.stretch
    with(LocalDensity.current){
        val pt=(style.size*scale).toSp()
        BasicTextField(s.field,{ next->
            s.type(next)
        },Modifier.absoluteOffset {IntOffset((left+box.x*scale).roundToInt(),(top+box.y*scale).roundToInt())}
            .requiredSize((box.w*scale+4).toDp(),(box.h*scale*(if(style.rtl)1.18f else 1f)+4).toDp())
            .focusRequester(focus).onFocusChanged {s.focused=it.isFocused}.onPreviewKeyEvent {
                if(it.type!=KeyEventType.KeyDown)false else when(it.key){
                    Key.Enter->{s.commit();true}
                    Key.Escape->{s.edit=null;true}
                    else->false
                }
            }.background(if(!proof && c.parts.isEmpty())Color(style.fill) else Color.Transparent),
            visualTransformation=androidx.compose.ui.text.input.VisualTransformation { input->
                val styled=buildAnnotatedString {
                    append(input)
                    if(!proof)for(r in c.parts){
                        val face=r.style
                        addStyle(SpanStyle(color=Color(face.ink),background=Color(face.fill),
                            fontFamily=FontFamily(Fonts.paint(face).typeface),fontSize=(face.size*scale).toSp(),
                            textDecoration=if(face.underline)TextDecoration.Underline else TextDecoration.None),
                            r.start,r.end)
                    }
                }
                androidx.compose.ui.text.input.TransformedText(styled,androidx.compose.ui.text.input.OffsetMapping.Identity)
            },
            textStyle=TextStyle(color=if(proof)Color.Transparent else Color(style.ink),textGeometricTransform=TextGeometricTransform(scaleX=stretch),fontSize=pt,
                fontFamily=FontFamily(Fonts.paint(style).typeface),
                textDirection=if(style.rtl)TextDirection.Rtl else TextDirection.Ltr,
                textAlign=if(style.rtl)TextAlign.Right else TextAlign.Left,
                textDecoration=if(style.underline)TextDecoration.Underline else TextDecoration.None,
                letterSpacing=(c.span.spacing*scale).toSp(),platformStyle=PlatformTextStyle(includeFontPadding=false)),
            singleLine=c.wrap==null,cursorBrush=SolidColor(Red))
    }
    LaunchedEffect(focus){focus.requestFocus()}
}
