package com.motalim.adawat.pdf

import android.app.*
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.text.input.TextFieldValue
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

// Run on an isolated AVD. -e ui audit also captures live Compose states.
class PdfChecks:Instrumentation(){
    private var mode=""
    private val log=StringBuilder()
    private fun file(name:String)=File(targetContext.filesDir,name)
    override fun onCreate(arguments:Bundle?){
        super.onCreate(arguments)
        mode=arguments?.getString("ui").orEmpty()
        start()
    }
    override fun onStart(){
        var result=Activity.RESULT_CANCELED
        try {
            val src=file("Editorial.pdf")
            com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(targetContext)
            PDDocument().use { doc->
                val page=PDPage(PDRectangle(360f,480f))
                doc.addPage(page)
                PDPageContentStream(doc,page).use { c->
                    fun line(text:String,y:Float,size:Float){
                        c.beginText()
                        c.setFont(PDType1Font.HELVETICA,size)
                        c.newLineAtOffset(28f,480f-y)
                        c.showText(text)
                        c.endText()
                    }
                    line("Adawat Editorial",56f,26f)
                    line("Review 2026/12/18",92f,16f)
                    line("Project ID-027    /    Page 01",119f,13f)
                }
                doc.addPage(PDPage(PDRectangle(360f,480f)))
                doc.save(src)
            }
            val spans=PdfEngine.open(src).use { Inline.detect(it,0).spans }
            check(spans.size==3 && spans[0].baseline==56f)
            log.appendLine("PASS detection")
            if(mode!="")audit(src,spans)
            else verify(src,spans)
            result=Activity.RESULT_OK
        } catch(t:Throwable){
            log.appendLine(t.javaClass.name)
            t.stackTrace.take(8).forEach {log.appendLine(it)}
        }
        finish(result,Bundle().apply { putString("stream",log.toString()) })
    }

    private fun verify(src:File,spans:List<Span>){
        val book=PdfEngine.read(src)
        val page=book.page
        val png=file("sample.png")
        val sample=Bitmap.createBitmap(60,20,Bitmap.Config.ARGB_8888)
        sample.eraseColor(Color.BLUE)
        png.outputStream().use {sample.compress(Bitmap.CompressFormat.PNG,100,it)}
        val marks=Tool.entries.mapIndexed {i,tool->
            val y=148f+i*38
            val mark=Mark.place(tool,listOf(Pt(28f,y),Pt(148f,y+20)),page.sheet)
            when(tool){
                Tool.Image->mark.copy(image=png)
                Tool.Text->mark.copy(value="Embedded",style=Style("Serif"))
                Tool.Comment->mark.copy(value="مرحبا",style=Style(rtl=true))
                else->mark
            }
        }
        val edited=page.copy(marks=marks).withEdit(Change(spans[0],"Revised"))
        val saved=file("export.pdf")
        PdfEngine.save(src,book.update(edited),saved)
        check(saved.inputStream().use { String(it.readBytes().take(8).toByteArray()) }=="%PDF-1.7")
        PdfEngine.open(saved).use { doc->
            val text=PDFTextStripper().getText(doc)
            check("Revised" in text && "Editorial" !in text && "Review" in text)
            val subset=Inline.detect(doc,0).spans.first { it.text=="Embedded" }
            check(!subset.direct)
            val other=file("fallback.pdf")
            PdfEngine.save(saved,PdfEngine.read(saved).update(Page(0,page.sheet).withEdit(Change(subset,"Updated"))),other)
            PdfEngine.open(other).use { check("Embedded" !in PDFTextStripper().getText(it)) }
        }
        log.appendLine("PASS header/direct/subset")
        val bmp=PdfEngine.render(saved,0,1440)
        fun ink(x:Int,y:Int)=bmp.getPixel(x,y)!=Color.WHITE
        marks.forEach { m->
            val b=m.box
            val y=(b.y*3).toInt()
            val pixels=(y-2..y+70).sumOf { row->(84 until 444).count {x->ink(x,row)} }
            log.appendLine(m.tool.name+" pixels="+pixels)
            check(pixels>50)
            if(m.tool==Tool.Underline)check((84 until 444).all { x->ink(x,y) })
            if(m.tool==Tool.Comment)check((y..y+60).any { row->(84 until 444).any {x->Color.red(bmp.getPixel(x,row))<120} })
        }
        val redacted=book.update(page.redact(spans[0],true))
        for(flat in listOf(false,true)){
            val dest=file(if(flat)"flattened.pdf" else "removed.pdf")
            PdfEngine.save(src,redacted,dest,flat)
            PdfEngine.open(dest).use {
                val text=PDFTextStripper().getText(it).trim()
                check("Editorial" !in text && text.isEmpty()==flat)
                log.appendLine("PASS flat=$flat characters="+text.length)
            }
        }
    }

    private fun details(s:Session,span:Span){
        fun swipe(y:Float){
            val time=android.os.SystemClock.uptimeMillis()
            for(i in 0..16){
                val action=when(i){0->0;16->1;else->2}
                val e=android.view.MotionEvent.obtain(time,android.os.SystemClock.uptimeMillis(),action,760f-40*i,y,0)
                e.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                uiAutomation.injectInputEvent(e,true)
                e.recycle()
                Thread.sleep(12)
            }
            Thread.sleep(1100)
        }
        fun capture(name:String){
            val bmp=requireNotNull(uiAutomation.takeScreenshot())
            file("$name.png").outputStream().use {bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
            bmp.recycle()
        }
        swipe(190f)
        capture("rotation")
        runOnMainSync { s.begin(Change(span)) }
        Thread.sleep(5000)
        swipe(if(mode=="old")485f else 213f)
        capture("format")
    }

    private fun audit(src:File,spans:List<Span>){
        val activity=startActivitySync(Intent(targetContext,PdfActivity::class.java)
            .putExtra("staged",src.absolutePath).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as PdfActivity
        lateinit var s:Session
        runOnMainSync {s=ViewModelProvider(activity)[Session::class.java]}
        fun pause(){Thread.sleep(2600);waitForIdleSync()}
        fun shot(name:String,block:()->Unit={}){
            runOnMainSync(block)
            pause()
            check(!activity.isFinishing)
            val bitmap=requireNotNull(uiAutomation.takeScreenshot())
            file("$name.png").outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
            log.appendLine("Captured "+name)
        }
        pause()
        shot("home")
        if(mode=="scale")return
        if(mode=="old"||mode=="new"){details(s,spans.first());return}
        val now=android.os.SystemClock.uptimeMillis()
        val event=android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_HOVER_MOVE,210f,515f,0)
        event.source=android.view.InputDevice.SOURCE_MOUSE
        uiAutomation.injectInputEvent(event,true)
        event.setLocation(215f,523f)
        uiAutomation.injectInputEvent(event,true)
        event.recycle()
        shot("hover")
        shot("pages"){s.panel="Pages"}
        val page=s.book!!.page
        shot("objects"){
            s.panel="Objects"
            repeat(6){i->s.add(Mark.place(Tool.Text,listOf(Pt(28f,150f+i*33)),page.sheet).copy(value="Annotation "+(i+1)))}
            s.selected=0
        }
        shot("layers")
        shot("edit"){s.panel="";s.begin(Change(spans.first()))}
        shot("focus")
        shot("live"){s.type(TextFieldValue("Updated headline"))}
        shot("arabic"){s.type(TextFieldValue("تجربة عربية"))}
        fun ctrl(key:Int,shift:Boolean=false){
            runOnMainSync {
                val meta=KeyEvent.META_CTRL_ON or if(shift)KeyEvent.META_SHIFT_ON else 0
                check(activity.dispatchKeyEvent(KeyEvent(0L,0L,KeyEvent.ACTION_DOWN,key,0,meta)))
            }
        }
        ctrl(KeyEvent.KEYCODE_Z)
        check(s.field.text=="Updated headline")
        ctrl(KeyEvent.KEYCODE_Z,true)
        check(s.field.text=="تجربة عربية")
        log.appendLine("PASS input history")
        shot("clear"){s.edit=null;s.selected=-1}
        ctrl(KeyEvent.KEYCODE_Z)
        check(s.book!!.page.marks.size==5)
        ctrl(KeyEvent.KEYCODE_Y)
        check(s.book!!.page.marks.size==6)
        log.appendLine("PASS canvas history")
        shot("find"){s.find=true}
        for(key in listOf(KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_BACK)){
            runOnMainSync {s.find=true}
            pause()
            sendKeyDownUpSync(key)
            pause()
            if(s.find || activity.isFinishing){
                error("Dialog dismissal failed")
            }
            log.appendLine("PASS close "+key)
        }
        shot("confirm"){s.removal=true;s.target=spans.first()}
        shot("pending"){s.target=null;s.change(s.book!!.update(s.book!!.page.redact(spans.first(),true)))}
        ctrl(KeyEvent.KEYCODE_S)
        shot("preflight")
    }
}
