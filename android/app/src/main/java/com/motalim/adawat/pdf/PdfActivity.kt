package com.motalim.adawat.pdf

import android.graphics.Bitmap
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
    lateinit var source:File
    var book by mutableStateOf<Book?>(null)
    var tool by mutableStateOf<Tool?>(null)
    var zoom by mutableFloatStateOf(1f)
    var pending by mutableStateOf<Mark?>(null)
    var message by mutableStateOf("Opening PDF…")
    fun work(block:suspend ()->Unit) = viewModelScope.launch {
        try { block() }
        catch(e:CancellationException){throw e}
        catch(_:Exception){message="Unable to complete PDF operation"}
    }
    fun add(mark:Mark){
        val b=book ?: return
        book=b.update(b.page.copy(marks=b.page.marks+mark))
    }
}

class PdfActivity:ComponentActivity(){
    private val s by lazy { ViewModelProvider(this)[Session::class.java] }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        if(s.book==null) s.work {
            s.book=withContext(Dispatchers.IO){
                s.source=intent.getStringExtra("staged")?.let { File(it) }
                    ?: Inputs.stage(applicationContext,listOf(requireNotNull(intent.data))).single()
                PdfEngine.read(s.source)
            }
            s.message=s.source.name
        }
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=Red,surface=SurfaceInk)){
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Column(Modifier.fillMaxSize().background(Color(0xff07090f)).safeDrawingPadding().imePadding()){
                        s.book?.let { Editor(s,it) }
                        Text(s.message,Modifier.padding(8.dp),fontSize=12.sp,maxLines=1)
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
                    PdfEngine.save(s.source,snapshot,tmp)
                    requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { out ->
                        tmp.inputStream().use { it.copyTo(out) }
                    }
                } finally { tmp.delete() }
            }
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
        fun save()=output.launch(s.source.nameWithoutExtension+"-edited.pdf")
        var tools by remember { mutableStateOf(true) }
        BackHandler(s.tool!=null){s.tool=null}
        Strip {
            Action("Save",true){save()}
            Action("Export"){save()}
            Action("Toolbox",tools){tools=!tools}
            Action("−"){s.zoom=max(.5f,s.zoom-.25f)}
            Action((s.zoom*100).toInt().toString()+"%"){s.zoom=1f}
            Action("+"){s.zoom=min(4f,s.zoom+.25f)}
            Action("‹"){if(b.current>0)s.book=b.copy(current=b.current-1)}
            Action((b.current+1).toString()+" / "+b.pages.size){}
            Action("›"){if(b.current<b.pages.lastIndex)s.book=b.copy(current=b.current+1)}
        }
        if(tools) Strip {
            Action("Select",s.tool==null){s.tool=null}
            Tool.entries.forEach { t->Action("0"+(t.ordinal+1)+" "+t.title,s.tool==t){s.tool=t} }
        }
        val page=b.page
        val sheet=page.sheet
        var bitmap by remember(page){ mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(page){
            try { bitmap=withContext(Dispatchers.IO){PdfEngine.preview(s.source,page,1800)} }
            catch(e:CancellationException){throw e}
            catch(_:Exception){s.message="Page could not be rendered"}
        }
        var pan by remember(b.current,s.zoom){mutableStateOf(Offset.Zero)}
        val trace=remember { mutableStateListOf<Pt>() }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()){
            val scale=min(constraints.maxWidth/sheet.w,constraints.maxHeight/sheet.h)*s.zoom
            val left=(constraints.maxWidth-sheet.w*scale)/2+pan.x
            val top=(constraints.maxHeight-sheet.h*scale)/2+pan.y
            fun point(o:Offset)=Pt((o.x-left)/scale,(o.y-top)/scale)
            fun place(){
                val mark=Mark.place(s.tool ?: return,trace,sheet)
                when {
                    mark.tool==Tool.Image->{s.pending=mark;image.launch("image/*")}
                    mark.tool.textual && mark.path.isEmpty()->s.pending=mark
                    else->s.add(mark)
                }
            }
            val bmp=bitmap
            if(bmp==null) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else Canvas(Modifier.fillMaxSize().pointerInput(page,s.tool,scale){
                awaitEachGesture {
                    val first=awaitFirstDown()
                    trace.clear()
                    val start=point(first.position)
                    if(!Bounds(0f,0f,sheet.w,sheet.h).has(start))return@awaitEachGesture
                    trace.add(start)
                    var end=first
                    while(end.pressed){
                        end=awaitPointerEvent().changes.first()
                        val delta=end.position-end.previousPosition
                        if(s.tool==null)pan+=delta
                        else if(delta.getDistance()>0)trace.add(point(end.position))
                        end.consume()
                    }
                    if(s.tool!=null)place()
                    trace.clear()
                }
            }){
                drawImage(bmp.asImageBitmap(),dstOffset=IntOffset(left.roundToInt(),top.roundToInt()),
                    dstSize=IntSize((sheet.w*scale).roundToInt(),(sheet.h*scale).roundToInt()))
                fun at(p:Pt)=Offset(left+p.x*scale,top+p.y*scale)
                if(s.tool!=null)trace.zipWithNext().forEach { (a,c)->drawLine(Red,at(a),at(c),2*scale) }
            }
        }
        s.pending?.takeIf { it.tool.textual }?.let { mark->
            var value by remember(mark){mutableStateOf("")}
            AlertDialog(onDismissRequest={s.pending=null},title={Text(mark.tool.title)},
                text={OutlinedTextField(value,{value=it},singleLine=true)},
                confirmButton={TextButton(onClick={if(value.isNotBlank())s.add(mark.copy(value=value));s.pending=null}){Text("Add")}})
        }
    }
}

@Composable
fun Strip(content:@Composable RowScope.()->Unit){
    Row(Modifier.fillMaxWidth().background(Color(0xff161821)).horizontalScroll(rememberScrollState()).padding(3.dp),
        horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically,content=content)
}

@Composable
fun Action(text:String,on:Boolean=false,click:()->Unit){
    Box(Modifier.background(if(on)Red else SurfaceInk).clickable(onClick=click).heightIn(min=42.dp).padding(horizontal=10.dp),
        contentAlignment=Alignment.Center){Text(text,fontSize=13.sp,maxLines=1)}
}
