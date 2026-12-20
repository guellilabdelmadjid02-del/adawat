package com.motalim.adawat.pdf

import android.app.*
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.models.selection.SelectionBoundary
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
            if(mode=="automatic"){
                val input=file("Law.pdf")
                val saved=file("Automatic.pdf")
                PdfEngine.save(input,PdfEngine.read(input),saved,recognize=true)
                PdfEngine.open(saved).use {doc->
                    for(i in 0..2){
                        val words=Inline.detect(doc,i).spans
                        log.appendLine("Page $i automatic "+words.size)
                        check(words.isNotEmpty())
                    }
                }
            }else if(mode=="fullscan"){fullScan()}else if(mode=="law"){law()}else if(mode=="word"){word()}else if(mode=="swap"){swaps()}else if(mode=="pinch"){pinch(src)}else if(mode=="forms"){verifyForms()}else if(mode=="wheel"){
                verifyWheel(src)
            }else if(mode=="reopen"){
                val saved=file("arabic-vector.pdf")
                val reopened=PdfEngine.open(saved).use {Inline.detect(it,0).spans}
                audit(saved,reopened)
            }else if(mode!="")audit(src,spans)
            else verify(src,spans)
            result=Activity.RESULT_OK
        } catch(t:Throwable){
            log.appendLine(t.javaClass.name)
            t.stackTrace.take(8).forEach {log.appendLine(it)}
        }
        finish(result,Bundle().apply { putString("stream",log.toString()) })
    }

    @Suppress("DEPRECATION")
    private fun verifyForms(){
        val src=file("Nested.pdf")
        PDDocument().use {doc->
            val pg=PDPage(PDRectangle(480f,700f))
            doc.addPage(pg)
            pg.cropBox=PDRectangle(10f,20f,460f,660f)
            pg.rotation=90
            val form=com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject(doc)
            form.bBox=PDRectangle(300f,180f)
            form.resources=PDResources()
            val face=targetContext.resources.openRawResource(com.motalim.adawat.R.font.noto_arabic_regular).use {
                com.tom_roush.pdfbox.pdmodel.font.PDType0Font.load(doc,it,true)
            }
            PDPageContentStream(doc,form,form.cosObject.createOutputStream()).use {c->
                c.beginText()
                c.setFont(face,20f)
                c.newLineAtOffset(30f,130f)
                c.showText("بحث")
                c.setFont(PDType1Font.HELVETICA,16f)
                c.appendRawCommands("\n25 TL (alpha) ' 0 0 (beta) \"\n/Span << /ActualText <FEFF0628062D062B> >> BDC (x) Tj [(y)] TJ EMC\n")
                c.endText()
            }
            PDPageContentStream(doc,pg).use {c->
                c.transform(com.tom_roush.pdfbox.util.Matrix(1.2f,0f,0f,1.2f,40f,400f))
                c.drawForm(form)
                c.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(0f,-200f))
                c.drawForm(form)
            }
            doc.save(src)
        }
        val b=PdfEngine.read(src)
        val runs=PdfEngine.open(src).use {Inline.detect(it,0).spans}
        log.appendLine("Nested "+runs.map {it.text+"@"+it.bounds.x+","+it.baseline})
        check(runs.size==8 && runs.count {it.text=="بحث"}==4)
        val first=runs.first {it.id==0}
        check(kotlin.math.abs(first.bounds.x-66f)<.05f && kotlin.math.abs(first.baseline-124f)<.05f)
        val changed=runs.filter {it.id<=3}.fold(b.page){pg,r->pg.redact(r,false)}
        val out=file("Nested-edited.pdf")
        PdfEngine.save(src,b.update(changed),out)
        val remaining=PdfEngine.open(out).use { Inline.detect(it,0).spans }
        log.appendLine("Remaining "+remaining.map {it.text})
        check(remaining.size==4 && remaining.count {it.text=="بحث"}==2)
        check(remaining.any {it.text=="alpha"} && remaining.any {it.text=="beta"})
        log.appendLine("PASS reused Form CID crop CTM ActualText quotes removal")
        for((name,expected) in mapOf("Scan" to "Image-only scan","Vector" to "Vector-outlined text","Skew" to "Unsupported PDF text transform")){
            val sample=file("$name.pdf")
            if(sample.exists()){
                val result=PdfEngine.open(sample).use { Inline.detect(it,0) }
                check(result.spans.isEmpty() && expected in result.notices)
                log.appendLine("PASS $expected")
            }
        }
        if(file("Form.pdf").isFile){
            val f=file("Form.pdf")
            val result=PdfEngine.open(f).use {Inline.detect(it,0)}
            log.appendLine("Fixture "+result.spans.map {it.text+"@"+it.bounds.x+","+it.baseline}+" "+result.notices)
            check(result.notices.isEmpty() && result.spans.map {it.text}.containsAll(listOf("بحث","حول","القانون","مرحبا","بالعالم")))
            val word=result.spans.first {it.text=="بحث"}
            val book=PdfEngine.read(f)
            val saved=file("Form-edited.pdf")
            PdfEngine.save(f,book.update(book.page.withEdit(Change(word,"نص"))),saved)
            val reopened=PdfEngine.open(saved).use {Inline.detect(it,0).spans}
            check(reopened.none {it.text=="بحث"} && reopened.any {it.text=="نص"})
            log.appendLine("PASS four nested form edit and reopen")
        }
    }

    // Local Word-export fixture, kept outside source control like Style.pdf.
    @android.annotation.TargetApi(35)
    private fun fullScan(){
        val src=file("Law.pdf")
        val book=PdfEngine.read(src)
        val reviewed=PdfEngine.open(src).use { doc->
            (0..2).associateWith {i->
                val words=file("review$i.tsv").readLines()
                val runs=ScanText.detect(doc.getPage(i),i,words.map {row->
                    val f=row.split('\t')
                    ScanText.Candidate(f.take(4).map(String::toInt),f[4].toInt(),f[5])
                })
                log.appendLine("Page $i "+runs.size+"/"+words.size+" missing "+words.indices.filter {id->runs.none {it.id==1000000+id}})
                check(runs.size==words.size)
                runs
            }
        }
        val out=file("Searchable.pdf")
        PdfEngine.save(src,book,out,review=reviewed)
        val all=PdfEngine.open(out).use { doc->
            (0..2).map {i->
                val spans=Inline.detect(doc,i).spans
                check(spans.toSet()==reviewed.getValue(i).toSet())
                spans
            }
        }
        val b=PdfEngine.read(out)
        val title=all.first().single {it.text=="بحث"}
        log.appendLine("title "+title.style)
        log.appendLine("Faces "+all.flatten().groupingBy {it.style.family+it.style.bold}.eachCount())
        PdfEngine.save(out,b.update(b.page.withEdit(Change(title,"عرض"))),file("Edited.pdf"))
        val erased=file("Removed.pdf")
        PdfEngine.save(out,b.update(b.page.redact(title,false)),erased)
        PdfEngine.open(erased).use {doc->
            val left=Inline.detect(doc,0).spans
            check(left.size==all[0].size-1 && left.none {it.text=="بحث"})
        }
        val line=title.scanSelection(all[0],Mode.Line,b.page)
        check(line.text=="بحث حول القانون 30-90 المتعلق بالأملاك")
        val region=file("Region.pdf")
        PdfEngine.save(out,b.update(b.page.redact(line,true)),region)
        PdfEngine.open(region).use {doc->
            check(Inline.detect(doc,0).spans.size==all[0].size-line.members.size)
        }
        val swaps=listOf("بحث" to "عرض","أنواع" to "أقسام","أهمية" to "قيمة")
        val edited=b.copy(pages=b.pages.mapIndexed {i,page->
            val (from,to)=swaps[i]
            page.withEdit(Change(all[i].first {it.text==from},to))
        })
        val proof=file("ThreeEdits.pdf")
        PdfEngine.save(out,edited,proof)
        PdfEngine.open(proof).use {doc->
            for(i in 0..2){
                val words=Inline.detect(doc,i).spans
                check(words.size==all[i].size && words.any {it.text==swaps[i].second})
            }
        }
        log.appendLine("PASS all-page edits, reopen, word and line redaction")
        val queries=listOf(listOf("بحث","بحث حول القانون","30-90","التشريع الجزائري","القانون 30-90"),
            listOf("أنواع","الأملاك الوطنية","المرافق","سند قانوني"),
            listOf("أهمية","14-08","قائمة المراجع","الجريدة الرسمية","52","1990","العدد 52","لسنة 1990"))
        var errors=0
        ParcelFileDescriptor.open(out,ParcelFileDescriptor.MODE_READ_ONLY).use {fd->
            PdfRenderer(fd).use {reader->
                for(i in 0..2)reader.openPage(i).use {page->
                    for(term in queries[i]){
                        val start=page.searchText(term).firstOrNull()?.textStartIndex
                        val copy=start?.let {page.selectContent(SelectionBoundary(it),SelectionBoundary(it+term.length))}
                            ?.selectedTextContents?.joinToString("") {it.text}
                        log.appendLine("$i $term = $copy")
                        if(copy?.trim()!=term)errors++
                    }
                }
            }
        }
        check(errors==0)
        log.appendLine("PASS all three pages, native search and selection")
    }

    private fun law(){
        val src=file("Law.pdf")
        val book=PdfEngine.read(src)
        val runs=PdfEngine.open(src).use { doc->
            check(Inline.detect(doc,0).spans.isEmpty())
            for(i in 1..2){
                val words=ScanText.detect(doc.getPage(i),i)
                check(words.isNotEmpty() && words.all {it.page==i})
                log.appendLine("Page "+(i+1)+" editable words="+words.size)
            }
            ScanText.detect(doc.getPage(0),0)
        }
        log.appendLine("Page 1 editable words="+runs.size)
        check(runs.size>=80)
        check(runs.any {it.text=="30-90"})
        val title=runs.first {it.text=="بحث" && it.bounds.y<120f}
        log.appendLine(title.style.toString())
        val saved=file("Law-edited.pdf")
        PdfEngine.save(src,book.update(book.page.withEdit(Change(title,"عرض"))),saved)
        PdfEngine.open(saved).use {
            check(it.numberOfPages==3)
            val detection=Inline.detect(it,0)
            check(detection.editedScan && detection.spans.any {span->"عرض" in span.text})
            val remaining=ScanText.detect(it.getPage(0),0)
            check(remaining.any {word->word.text=="حول"} && remaining.none {word->word.text=="بحث" && word.bounds.y<120f})
        }
        log.appendLine("PASS scan edit")
    }

    private fun word(){
        val file=file("Word.pdf")
        val book=PdfEngine.read(file)
        fun detect(f:File)=PdfEngine.open(f).use {Inline.detect(it,0)}
        val detection=detect(file)
        log.appendLine(detection.spans.map {it.text}.toString())
        check(detection.notices.isEmpty())
        val title=detection.spans.single {it.text.trim()=="بحث حول القانون"}
        check(title.style.bold && title.style.rtl && title.style.family=="Naskh")
        val change=Change(title,title.text.replace("بحث","بيت"))
        val saved=file("Word-edited.pdf")
        PdfEngine.save(file,book.update(book.page.withEdit(change)),saved)
        val after=detect(saved).spans
        log.appendLine(after.map {it.text}.toString())
        check(after.none {"بحث" in it.text})
        val replacement=after.single {"بيت" in it.text}
        val preserved=after.single {"حول القانون" in it.text}
        check(preserved.fontName==title.fontName && preserved.style.ink==title.style.ink)
        check(kotlin.math.abs(title.baseline-replacement.baseline)<.5f)
        check(after.any {"نموذج" in it.text} && after.any {"لاختبار" in it.text})
        val tinted=Change(title).formatRange(0,3,title.style.copy(ink=0xffbe1944.toInt()))
        val colored=file("Word-colored.pdf")
        PdfEngine.save(file,book.update(book.page.withEdit(tinted)),colored)
        val formatted=detect(colored).spans
        check(formatted.any {it.text.trim()=="حول القانون" && it.fontName==title.fontName})
        check(formatted.any {it.text=="بحث" && it.style.ink==0xffbe1944.toInt()})
        log.appendLine("PASS Word Arabic cluster order, fallback, adjacent original font and baseline")
    }

    private fun swaps(){
        val src=file("Style.pdf")
        val book=PdfEngine.read(src)
        fun detect(f:File)=PdfEngine.open(f).use {Inline.detect(it,0).spans}
        val runs=detect(src)
        log.appendLine(runs.map { it.text+" "+it.fontName+" "+it.style.ink.toUInt().toString(16) }.toString())
        val changes=mapOf("BUDGET 2025" to "BUDGET 2026",
            "Review the final amount of 5600." to "Review the final amount of 6500.",
            "Project ID-852" to "Project ID-258","30" to "90","Approval 4520" to "Approval 5420")
        val approval=runs.single {it.text=="Approval 4520"}
        check(approval.original!!.horizontal==92f && approval.original.character==.7f)
        check(approval.style.ink ushr 24 in 193..195)
        val edits=changes.map {(before,after)->Change(runs.single {it.text==before},after)}
        val page=edits.fold(book.page){p,c->p.withEdit(c)}
        val exact=file("Exact.pdf")
        val fallbacks=mutableListOf<String>()
        PdfEngine.save(src,book.update(page),exact){fallbacks.add(it.text)}
        log.appendLine("Fallbacks "+fallbacks)
        check(fallbacks.isEmpty())
        val replaced=detect(exact)
        for(c in edits){
            val match=replaced.first {it.text==c.value && kotlin.math.abs(it.bounds.x-c.span.bounds.x)<1}
            check(match.fontName==c.span.fontName && match.style.ink==c.span.style.ink)
            check(kotlin.math.abs(match.baseline-c.span.baseline)<=.5f)
            log.appendLine("PASS "+c.value+" baseline "+match.baseline+" ink "+match.style.ink.toUInt().toString(16))
        }
        val missing=runs.single {it.text=="بحث"}
        val target=file("Arabic.pdf")
        PdfEngine.save(src,book.update(book.page.withEdit(Change(missing,"بيت"))),target){fallbacks.add(it.text)}
        val newWord=detect(target).single {it.text=="بيت"}
        check(fallbacks==listOf("بحث") && kotlin.math.abs(newWord.baseline-missing.baseline)<.5f)
        log.appendLine("PASS Arabic fallback "+newWord.text+" "+newWord.baseline)
        val body=runs.single {it.text.startsWith("Review")}
        val line=Change(body,"The quick brown fox crosses the river and returns to the safety of home.",wrap=180f)
        val wrapped=file("Wrapped.pdf")
        PdfEngine.save(src,book.update(book.page.withEdit(line)),wrapped)
        check(detect(wrapped).any {it.text.startsWith("The quick")})
        log.appendLine("PASS wrap")
    }

    private fun pinch(src:File){
        val activity=startActivitySync(Intent(targetContext,PdfActivity::class.java)
            .putExtra("staged",src.absolutePath).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as PdfActivity
        lateinit var s:Session
        runOnMainSync {s=ViewModelProvider(activity)[Session::class.java]}
        fun shot(name:String){
            val bmp=requireNotNull(uiAutomation.takeScreenshot())
            file(name+".png").outputStream().use {bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
            bmp.recycle()
        }
        fun waitUntil(ok:()->Boolean){
            repeat(100){if(ok())return;Thread.sleep(130)}
            check(ok())
        }
        waitUntil {s.book!=null}
        Thread.sleep(2400)
        shot("Fit")
        runOnMainSync {s.tool=Tool.Pen}
        waitForIdleSync()
        Thread.sleep(450)
        val frame=requireNotNull(uiAutomation.takeScreenshot())
        val white=(0 until frame.height).filter {frame.getPixel(35,it)==Color.WHITE && frame.getPixel(frame.width-35,it)==Color.WHITE}
        val centerY=(white.first()+white.last()+1)/2f
        frame.recycle()
        val expectedY=(centerY-480f)*1.5f+30f
        log.appendLine("Center Y "+centerY+" expected vertical pan "+expectedY)
        var down=android.os.SystemClock.uptimeMillis()
        fun event(action:Int,x:Float,y:Float,radius:Float=0f){
            val count=if(radius>0)2 else 1
            val props=Array(count){i->android.view.MotionEvent.PointerProperties().apply {id=i;toolType=1}}
            val coords=Array(count){i->android.view.MotionEvent.PointerCoords().apply {
                this.x=x+if(i==0)-radius else radius
                this.y=y;pressure=1f;size=1f
            }}
            if(action==0)down=android.os.SystemClock.uptimeMillis()
            val ev=android.view.MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,count,props,coords,
                0,0,1f,1f,0,0,android.view.InputDevice.SOURCE_TOUCHSCREEN,0)
            check(uiAutomation.injectInputEvent(ev,true))
            ev.recycle()
        }
        event(0,320f,480f)
        event(5 or 256,400f,480f,80f)
        for(i in 1..10){event(2,400f+i*2,480f+i*3,80f+i*12);Thread.sleep(22)}
        event(6 or 256,420f,510f,200f)
        event(1,220f,510f)
        Thread.sleep(300)
        log.appendLine("Zoom "+s.zoom+" offset "+s.offset)
        check(s.book!!.page.marks.isEmpty())
        waitUntil {kotlin.math.abs(s.tileZoom-2.5f)<.03f}
        check(kotlin.math.abs(s.offset.x-50f)<3)
        check(kotlin.math.abs(s.offset.y-expectedY)<4)
        val anchored=s.offset
        shot("Pinch")
        runOnMainSync {s.tool=null}
        Thread.sleep(1600)
        check(s.offset==anchored && s.tileZoom>2.45f)
        shot("Tile")
        fun twice(){
            repeat(2){event(0,420f,780f);event(1,420f,780f);Thread.sleep(45)}
        }
        twice()
        waitUntil {s.zoom==1f}
        Thread.sleep(500)
        check(s.book!!.page.marks.isEmpty() && s.edit==null)
        shot("Reset")
        twice()
        waitUntil {kotlin.math.abs(s.zoom-2.2f)<.01f}
        log.appendLine("PASS pinch, anchored pan, crisp tile, no pen dot, double tap reset and zoom")
    }

    private fun featured(c:Change)=c.formatRange(0,6,c.style.copy(family="Serif",bold=true,
        ink=0xffbc163e.toInt(),underline=true,size=31f,fill=0xffffedb0.toInt()))

    @android.annotation.TargetApi(35)
    private fun searchable(file:File,query:String){
        val image=PdfEngine.render(file,0,1440)
        val canvas=Canvas(image)
        val highlight=Paint().apply {color=0x66ffcf36}
        ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use {fd->
            PdfRenderer(fd).use {reader->
                reader.openPage(0).use {page->
                    for(term in listOf(query)+query.split(" ").distinct()){
                        val hits=page.searchText(term)
                        log.appendLine("Android search $term hits="+hits.size)
                        val hit=hits.single()
                        check(hit.bounds.isNotEmpty() && hit.bounds.all {it.width()>0 && it.height()>0})
                        val start=hit.textStartIndex
                        val selection=requireNotNull(page.selectContent(SelectionBoundary(start),
                            SelectionBoundary(start+term.length)))
                        val copied=selection.selectedTextContents.joinToString("") {it.text}
                        log.appendLine("Android selection [$copied]")
                        check(copied.trim()==term)
                        if(term==query){
                            canvas.save()
                            canvas.scale(image.width.toFloat()/page.width,image.height.toFloat()/page.height)
                            for(box in hit.bounds)canvas.drawRect(box,highlight)
                            canvas.restore()
                        }
                    }
                }
            }
        }
        file(file.nameWithoutExtension+"-search.png").outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)}
        image.recycle()
    }

    private fun verifyRemoval(pdf:File,span:Span){
        val book=PdfEngine.read(pdf)
        val dest=file("arabic-removed.pdf")
        PdfEngine.save(pdf,book.update(book.page.redact(span,false)),dest)
        PdfEngine.open(dest).use {
            val text=PDFTextStripper().getText(it)
            check("مرحبا" !in text && "بالعالم" !in text && "Review" in text)
        }
        val image=PdfEngine.render(dest,0,1440)
        check((60..200).all {y->(250..690).all {x->image.getPixel(x,y)==Color.WHITE}})
        image.recycle()
        log.appendLine("PASS Arabic text and outline removal")
    }

    private fun verifyRich(src:File,spans:List<Span>,book:Book){
        val base=book.page
        val arabic=Change(spans[0],"مرحبا بالعالم",Style("Naskh",23f,rtl=true,align=Align.Right))
        val rich=featured(Change(spans[0]))
        val caption=Change(spans[1],"تجربة عربية",Style("Naskh",18f,rtl=true,align=Align.Right))
        val captionRich=caption.formatRange(0,5,caption.style.copy(ink=0xffbc163e.toInt(),bold=true))
        for((name,page) in listOf("arabic-vector" to base.withEdit(arabic),
            "mixed" to base.withEdit(rich).withEdit(captionRich))){
            val pdf=file("$name.pdf")
            PdfEngine.save(src,book.update(page),pdf)
            PdfEngine.open(pdf).use { doc->
                val pg=doc.getPage(0)
                val stream=com.tom_roush.pdfbox.pdfparser.PDFStreamParser(pg)
                stream.parse()
                val ops=stream.tokens.filterIsInstance<com.tom_roush.pdfbox.contentstream.operator.Operator>()
                val curves=ops.count {it.name=="c"}
                check(curves>10 && ops.none {it.name=="Do" || it.name=="BI"})
                check(!pg.resources.xObjectNames.iterator().hasNext())
                val text=PDFTextStripper().getText(doc)
                check((if(name=="mixed")"تجربة عربية" else arabic.value) in text)
                if(name=="mixed"){
                    check("Adawat" in text && "Editorial" in text && "Review" !in text)
                    val detected=Inline.detect(doc,0).spans
                    val first=detected.first {it.text=="Adawat"}
                    val second=detected.first {it.text.contains("Editorial")}
                    check(first.style.size==31f && second.style.size==26f && first.style.ink!=second.style.ink)
                }else check("Editorial" !in text)
                log.appendLine("PASS $name curves=$curves images=0")
            }
            val query=if(name=="mixed")"تجربة عربية" else arabic.value
            if(android.os.Build.VERSION.SDK_INT>=35)searchable(pdf,query)
            if(name!="mixed"){
                val span=PdfEngine.open(pdf).use {doc->
                    val detected=Inline.detect(doc,0)
                    log.appendLine("Reopened "+detected.spans.map {it.text})
                    detected.spans.single {it.text==query}
                }
                verifyRemoval(pdf,span)
            }
            val rendered=PdfEngine.render(pdf,0,1440)
            file("$name.png").outputStream().use {rendered.compress(Bitmap.CompressFormat.PNG,100,it)}
            rendered.recycle()
        }
    }

    private fun verify(src:File,spans:List<Span>){
        val book=PdfEngine.read(src)
        val page=book.page
        verifyRich(src,spans,book)
        val multilingual=file("bidi.pdf")
        val labels=listOf("العربية 2048","السّلام عليكم","مرحبا (بكم)","تقرير ID-852")
        val rows=labels.mapIndexed {index,text->
            Mark(Tool.Text,Bounds(20f,150f+index*55,310f,36f),text,Style("Naskh",20f,rtl=true,align=Align.Right))
        }
        PdfEngine.save(src,Book(listOf(book.pages[1].copy(marks=rows))),multilingual)
        val samplePage=PdfEngine.render(multilingual,0,1440)
        file("bidi.png").outputStream().use {samplePage.compress(Bitmap.CompressFormat.PNG,100,it)}
        samplePage.recycle()
        PdfEngine.open(multilingual).use {
            val text=PDFTextStripper().getText(it)
            log.appendLine("BiDi extraction "+text.trim())
            check(listOf("العربية","2048","السّلام","عليكم","مرحبا","بكم","تقرير","ID-852").all {q->q in text})
        }
        if(android.os.Build.VERSION.SDK_INT>=35)searchable(multilingual,"السّلام عليكم")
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
        val header=ByteArray(8)
        saved.inputStream().use { check(it.read(header)==8) }
        check(String(header)=="%PDF-1.7")
        PdfEngine.open(saved).use { doc->
            val text=PDFTextStripper().getText(doc)
            check("Revised" in text && "Editorial" !in text && "Review" in text)
            val subset=Inline.detect(doc,0).spans.first { it.text=="Embedded" }
            check(!subset.direct)
            val other=file("fallback.pdf")
            PdfEngine.save(saved,PdfEngine.read(saved).update(Page(0,page.sheet).withEdit(Change(subset,"Updated"))),other)
            PdfEngine.open(other).use { val fallbackText=PDFTextStripper().getText(it)
                check("Embedded" !in fallbackText && "Updated" in fallbackText) }
        }
        log.appendLine("PASS header/direct/subset")
        val bmp=PdfEngine.render(saved,0,1440)
        file("export.png").outputStream().use {bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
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
        val formatted=Change(spans.first(),"Aligned",Style("Serif",19f,underline=true,align=Align.Center))
        val typography=file("typography.pdf")
        PdfEngine.save(src,book.update(page.withEdit(formatted)),typography)
        PdfEngine.open(typography).use { doc->
            val detected=Inline.detect(doc,0).spans.single {it.text=="Aligned"}
            check(kotlin.math.abs(detected.style.size-19f)<.05f)
            check(kotlin.math.abs(detected.baseline-spans.first().baseline)<.05f)
        }
        val full=PdfEngine.render(typography,0,1440)
        val width=Fonts.paint(formatted.style).measureText(formatted.value)
        val left=formatted.style.left(formatted.span.bounds,width)
        val row=((formatted.span.baseline+19f*.07f)*3).toInt()+1
        check(((left*3).toInt()+1 until ((left+width)*3).toInt()-1).all {x->full.getPixel(x,row)!=Color.WHITE})
        log.appendLine("PASS PDF points and formatted underline")
        val redacted=book.update(page.redact(spans[0],true))
        for(flat in listOf(false,true)){
            val dest=file(if(flat)"flattened.pdf" else "removed.pdf")
            PdfEngine.save(src,redacted,dest,flat)
            val image=PdfEngine.render(dest,0,960)
            check(image.getPixel(80,94)==Color.BLACK)
            PdfEngine.open(dest).use {
                val text=PDFTextStripper().getText(it).trim()
                check("Editorial" !in text && text.isEmpty()==flat)
                log.appendLine("PASS flat=$flat characters="+text.length)
            }
        }
    }

    // Coordinates are for the isolated 840 x 1680, 320 dpi portrait audit fixture.
    private fun touch(s:Session){
        fun tap(x:Float,y:Float){
            val time=android.os.SystemClock.uptimeMillis()
            for(action in 0..1){
                val e=android.view.MotionEvent.obtain(time,android.os.SystemClock.uptimeMillis(),action,x,y,0)
                e.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                sendPointerSync(e)
                e.recycle()
            }
            waitForIdleSync()
            Thread.sleep(550)
        }
        fun expect(condition:()->Boolean){
            repeat(80){
                if(condition())return
                Thread.sleep(150)
            }
            check(condition())
        }
        tap(230f,430f)
        expect { s.edit!=null && s.focused }
        check(s.field.selection.length==6)
        log.appendLine("PASS touch word")
        sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
        expect { s.edit==null }
        Thread.sleep(2200)
        fun control(label:String){
            var bounds:Rect?=null
            expect {
                fun find(node:android.view.accessibility.AccessibilityNodeInfo?):android.view.accessibility.AccessibilityNodeInfo? {
                    if(node==null)return null
                    if(node.isVisibleToUser && (node.text?.toString()==label || node.contentDescription?.toString()==label))return node
                    for(i in 0 until node.childCount)find(node.getChild(i))?.let {return it}
                    return null
                }
                val node=find(uiAutomation.rootInActiveWindow)
                if(node!=null)bounds=Rect().also {node.getBoundsInScreen(it)}
                bounds!=null
            }
            val rect=requireNotNull(bounds)
            tap(rect.exactCenterX(),rect.exactCenterY())
        }
        control("Annotate")
        control("Highlight")
        expect { s.tool==Tool.Highlight }
        tap(230f,430f)
        expect { s.book!!.page.marks.singleOrNull()?.tool==Tool.Highlight && s.edit==null }
        log.appendLine("PASS overlay priority")
        sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
        expect { s.tool==null }
        control("More")
        control("Enhance")
        expect { s.book!!.enhanced && s.book!!.page.marks.size==1 }
        log.appendLine("PASS enhance")
        control("Undo")
        expect { !s.book!!.enhanced }
        control("Redo")
        expect { s.book!!.enhanced }
        log.appendLine("PASS touch undo redo")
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

    // Isolated portrait fixture, same 840 x 1680 / 320 dpi viewport as touch().
    private fun verifyWheel(src:File){
        val intent=Intent(targetContext,com.motalim.adawat.WheelActivity::class.java)
            .setAction(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.fromFile(src),"application/pdf")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val wheel=startActivitySync(intent) as com.motalim.adawat.WheelActivity
        lateinit var model:com.motalim.adawat.WheelModel
        runOnMainSync {model=ViewModelProvider(wheel)[com.motalim.adawat.WheelModel::class.java]}
        fun expect(ready:()->Boolean){
            repeat(100){ if(ready())return; Thread.sleep(100) }
            check(ready())
        }
        fun pointer(action:Int,y:Float,start:Long){
            val event=android.view.MotionEvent.obtain(start,android.os.SystemClock.uptimeMillis(),action,420f,y,0)
            event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            try {sendPointerSync(event)} finally {event.recycle()}
        }
        fun tap(y:Float){
            val start=android.os.SystemClock.uptimeMillis()
            pointer(0,y,start)
            pointer(1,y,start)
            waitForIdleSync()
        }
        fun capture(name:String):Bitmap {
            val bmp=requireNotNull(uiAutomation.takeScreenshot())
            file("wheel-"+name+".png").outputStream().use {bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
            val crop=Bitmap.createBitmap(bmp,340,1220,160,120)
            bmp.recycle()
            return crop
        }
        expect {model.files.value!=null}
        Thread.sleep(1200)
        tap(1280f)
        expect {model.mode.value==com.motalim.adawat.core.WheelMode.Tools}
        Thread.sleep(600)
        val active=capture("tools")
        val start=android.os.SystemClock.uptimeMillis()
        pointer(0,1280f,start)
        Thread.sleep(160)
        check(active.sameAs(capture("held")))
        pointer(1,1280f,start)
        log.appendLine("PASS stable Tools tab during held press")
        repeat(6){tap(852f)}
        expect {model.mode.value==com.motalim.adawat.core.WheelMode.Tools}
        val staged=model.files.value!!.single()
        repeat(2){i->
            val monitor=addMonitor(PdfActivity::class.java.name,null,false)
            val time=android.os.SystemClock.uptimeMillis()
            pointer(0,if(i==0)852f else 650f,time)
            pointer(2,650f,time)
            Thread.sleep(350)
            capture("active-"+i)
            pointer(1,650f,time)
            val editor=requireNotNull(waitForMonitorWithTimeout(monitor,12000)) as PdfActivity
            lateinit var session:Session
            runOnMainSync {session=ViewModelProvider(editor)[Session::class.java]}
            expect {session.book!=null}
            check(session.source==staged)
            Thread.sleep(1000)
            capture("editor-"+i)
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            expect {editor.isDestroyed && wheel.hasWindowFocus() && !model.awaitingResult}
            check(!wheel.isFinishing && model.mode.value==com.motalim.adawat.core.WheelMode.Tools)
            check(model.files.value!!.single()==staged && model.job.value==null)
            Thread.sleep(500)
            check(active.sameAs(capture("return-"+i)))
        }
        log.appendLine("PASS wheel drag, tap, editor launch twice and Back to unchanged Tools")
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
        if(mode=="reopen"){
            val query="مرحبا بالعالم"
            val item=spans.single {it.text==query}
            val matches=s.book!!.matches(spans,query,"نص جديد")
            check(matches.size==1 && item.style.rtl)
            shot("reopened"){s.begin(Change(item))}
            shot("selected-arabic")
            val range=s.field.selection
            check(s.field.text.substring(range.min,range.max)==query)
            log.appendLine("PASS reopened selection")
            return
        }
        if(mode=="rich"){
            shot("selection"){s.begin(Change(spans[0]),androidx.compose.ui.text.TextRange(0,6))}
            shot("formatted"){
                s.format(featured(Change(spans[0])).at(0))
                s.type(s.field.copy(selection=androidx.compose.ui.text.TextRange(6)))
            }
            check(s.edit!!.parts.size==2)
            shot("committed"){s.commit()}
            shot("preview")
            shot("rtl"){
                s.begin(Change(spans[1],"تجربة عربية",Style("Naskh",18f,rtl=true,align=Align.Right)),
                    androidx.compose.ui.text.TextRange(0,5))
                s.format(s.edit!!.style.copy(ink=0xffbc163e.toInt(),bold=true))
                s.type(s.field.copy(selection=androidx.compose.ui.text.TextRange(5)))
            }
            shot("rtl-focus")
            shot("combined"){s.commit()}
            shot("complete")
            check(s.book!!.page.edits.values.all {it.parts.size==2})
            shot("overlay"){
                val bounds=Bounds(28f,160f,210f,28f)
                s.add(Mark(Tool.Text,bounds,"Review approved",Style(size=19f)))
                s.begin(s.overlay(0,s.book!!.page.marks.single()),androidx.compose.ui.text.TextRange(7,15))
                s.format(Style("Serif",20f,bold=true,ink=0xff156854.toInt(),underline=true))
                s.commit()
            }
            shot("overlay-final")
            check(s.book!!.page.marks.single().parts.size==2)
            val file=file("editor-session.pdf")
            PdfEngine.save(src,s.book!!,file)
            PdfEngine.open(file).use {doc->
                val text=PDFTextStripper().getText(doc)
                check("approved" in text && "Editorial" in text)
                val pg=doc.getPage(0)
                check(!pg.resources.xObjectNames.iterator().hasNext())
            }
            val rendered=PdfEngine.render(file,0,1440)
            file("editor-session.png").outputStream().use {rendered.compress(Bitmap.CompressFormat.PNG,100,it)}
            rendered.recycle()
            log.appendLine("PASS mixed overlay and inline export")
            return
        }
        if(mode=="touch"){touch(s);return}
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
