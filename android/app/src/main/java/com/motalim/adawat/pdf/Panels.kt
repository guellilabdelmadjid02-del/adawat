package com.motalim.adawat.pdf

import androidx.compose.ui.input.key.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable
fun Panels(s:Session,b:Book){
    val page=b.page
    if(s.panel=="Pages") LazyRow(Modifier.fillMaxWidth().background(SurfaceInk)){
        items(b.pages){ pg->
            var thumb by remember(pg){ mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(pg){
                thumb=withContext(Dispatchers.IO){runCatching { PdfEngine.preview(s.source,pg,140) }.getOrNull()}
            }
            Column(Modifier.padding(4.dp).border(1.dp,if(pg==page)Red else Color.Gray).clickable {
                s.commit();s.selected=-1;s.book=s.book!!.copy(current=pg.index);s.panel=""
            }.padding(5.dp)){
                thumb?.let {Image(it.asImageBitmap(),null,Modifier.size(58.dp))}
                Text(tr("Page")+" "+(pg.index+1)+if(pg.turned||pg.marks.isNotEmpty()||pg.edits.isNotEmpty())" •" else "",fontSize=11.sp)
            }
        }
    }
    val list=rememberLazyListState()
    val maxHeight=(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp*.23f).dp.coerceAtMost(154.dp)
    if(s.panel=="Objects")LazyColumn(Modifier.fillMaxWidth().heightIn(max=maxHeight).background(Color(0xff10121b))
        .drawWithContent {
            drawContent()
            val count=list.layoutInfo.totalItemsCount
            if(count>0 && (list.canScrollForward||list.canScrollBackward)){
                val pos=size.width-4.dp.toPx()
                val step=size.height/count
                val first=list.firstVisibleItemIndex*step
                drawLine(SurfaceInk,Offset(pos,0f),Offset(pos,size.height),3.dp.toPx())
                drawLine(Color(0xff9297ac),Offset(pos,first),Offset(pos,minOf(size.height,first+step*list.layoutInfo.visibleItemsInfo.size)),3.dp.toPx(),StrokeCap.Round)
            }
        }.padding(horizontal=10.dp,vertical=5.dp),state=list,verticalArrangement=Arrangement.spacedBy(4.dp)){
        if(page.marks.isEmpty() && page.edits.isEmpty())item { Text(tr("No changes on this page"),Modifier.padding(10.dp)) }
        itemsIndexed(page.marks){i,m->
            Text((i+1).toString()+"   "+tr(m.tool.title)+"   "+m.value,Modifier.fillMaxWidth()
                .background(if(i==s.selected)Red else SurfaceInk,RoundedCornerShape(7.dp)).clickable {s.commit();s.selected=i;s.tool=null;s.panel="Edit"}
                .padding(10.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        items(page.edits.values.toList()){ c->
            Text(if(c.value.isEmpty())tr("Removed text") else tr("Edit")+"    "+c.value,Modifier.fillMaxWidth().clickable(enabled=c.value.isNotEmpty()) {
                s.commit();s.tool=null;s.begin(c);s.panel=""
            }.padding(10.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun Search(s:Session,b:Book){
    var query by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    var preview by remember(query,value,all){mutableStateOf<List<Match>?>(null)}
    var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    AlertDialog(onDismissRequest={s.find=false},title={Text(tr("Find & Replace"),fontSize=20.sp)},text={
        Column(Modifier.onPreviewKeyEvent {
            if(it.key==Key.Escape && it.type==KeyEventType.KeyDown){s.find=false;true}else false
        }.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)){
            OutlinedTextField(query,{query=it},label={Text(tr("Find"))},enabled=!busy,singleLine=true)
            OutlinedTextField(value,{value=it},label={Text(tr("Replace with"))},enabled=!busy,singleLine=true)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Action("Page",!all){if(!busy)all=false}
                Action("Document",all){if(!busy)all=true}
            }
            if(error)Text(tr("Unable to read text"))
            if(busy)LinearProgressIndicator()
            preview?.let {
                Text(it.size.toString()+" "+tr("matching runs"))
                it.take(40).forEach { m->Text("p."+(m.page+1)+"  "+m.before+" → "+m.after.value,fontSize=13.sp) }
            }
        }
    },confirmButton={
        if(preview==null)TextButton(enabled=query.isNotBlank()&&!busy,onClick={
            busy=true
            scope.launch {
                try {
                    preview=withContext(Dispatchers.IO){
                        PdfEngine.open(s.source).use { doc->
                            b.matches(b.pages.filter { all||it==b.page }
                                .flatMap { Inline.detect(doc,it.index).spans },query,value)
                        }
                    }
                }catch(e:CancellationException){throw e}
                catch(_:Exception){error=true}
                finally{busy=false}
            }
        }){Text(tr("Preview"))}
        else TextButton(enabled=preview!!.isNotEmpty(),onClick={s.change(b.replace(preview!!));s.find=false}){Text(tr("Apply"))}
    },dismissButton={TextButton(onClick={s.find=false}){Text(tr("Close"))}})
}

@Composable
fun Removal(s:Session,b:Book,span:Span){
    fun apply(black:Boolean){
        s.change(b.update(b.page.redact(span,black)))
        s.target=null
    }
    AlertDialog(onDismissRequest={s.target=null},title={Text(tr("Redact this text?"),fontSize=20.sp)},
        text={Text(span.text+"\n\n"+tr("The entire run will be removed. Black out also adds a solid cover."))},
        confirmButton={Action("Black out",true){apply(true)}},
        dismissButton={Action("Remove text"){apply(false)}})
}
