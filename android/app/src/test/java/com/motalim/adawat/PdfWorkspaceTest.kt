package com.motalim.adawat

import com.motalim.adawat.pdf.*
import org.junit.Assert.*
import org.junit.Test

class PdfWorkspaceTest {
    val page=Sheet(500f,700f)
    @Test fun allEightToolsKeepDisplayGeometry(){
        assertEquals(8,Tool.entries.size)
        for(r in listOf(0,90,180,270))for(tool in Tool.entries){
            val sheet=page.copy(rotation=r)
            val mark=Mark.place(tool,listOf(Pt(32f,50f),Pt(180f,70f)),sheet)
            assertEquals(Bounds(32f,50f,148f,20f),mark.box)
            val p=Pt(32f,50f)
            assertEquals(p,sheet.display(sheet.pdf(p)))
            assertTrue(mark.hit(if(tool==Tool.Strike) Pt(32f,60f) else p,1f))
            assertFalse(mark.hit(Pt(32f,450f),2f))
        }
        assertEquals(Pt(32f,650f),page.pdf(Pt(32f,50f)))
    }
    @Test fun underlineEveryColumn(){
        val m=Mark(Tool.Underline,Bounds(10.5f,20f,144f,8f))
        for(x in 11 until 154) assertTrue(m.hit(Pt(x+.5f,20f),0f))
        assertFalse(m.hit(Pt(155f,20f),0f))
    }

    @Test fun replacementOrRedraw(){
        val span=Span(1,0,"One",Bounds(2f,4f,40f,15f),15f,"Helvetica",Style(),true)
        assertTrue(Change(span,"Two").compatible())
        assertFalse(Change(span,"").compatible())
        assertFalse(Change(span.copy(direct=false),"Two").compatible())
        assertFalse(Change(span,"مرحبا").compatible())
        assertEquals("",Page(0,page).withEdit(Change(span,"")).edits[1]?.value)
    }
    @Test fun typingSwitchesBaseDirection(){
        val rtl=Style().direction("مرحبا 123")
        assertTrue(rtl.rtl)
        assertEquals(Align.Right,rtl.align)
        assertEquals(Align.Left,rtl.direction("abc").align)
    }

    @Test fun branchAndRestoreEverything(){
        val marks=Tool.entries.map {Mark.place(it,listOf(Pt(10f,10f)),page)}
        val span=Span(1,1,"One",Bounds(2f,4f,40f,15f),15f,"Helvetica",Style(),true)
        val a=Book(listOf(Page(0,page),Page(1,page,marks).withEdit(Change(span,"Two"))),1)
        val b=a.polish().copy(current=0)
        val stack=History<Book>()
        stack.record(a,b)
        assertEquals(a,stack.step(b,false))
        assertEquals(b,stack.step(a,true))
        stack.step(b,false)
        val c=stack.record(a,a.copy(current=0))
        assertEquals(c,stack.step(c,true))
    }
    @Test fun enhanceDoesNotScalePoints(){
        val style=Style(size=19f,ink=-1)
        assertEquals(19f,style.polish().size)
        assertNotEquals(-1,style.polish().ink)
        assertEquals(Pt(250f,50f),Pt(249f,50f).snap(page,3f))
    }

    @Test fun numericAndSentenceModes(){
        val text="ID-11 2026/12/18 31.20. Next!"
        assertEquals("ID-11",text.substring(Mode.Word.range(text,2)))
        assertEquals("2026/12/18",text.substring(Mode.Word.range(text,8)))
        assertEquals("31.20",text.substring(Mode.Word.range(text,19)))
        assertEquals("ID-11 2026/12/18 31.20.",text.substring(Mode.Sentence.range(text,4)))
        assertEquals(text.indices,Mode.Line.range(text,2))
    }
    @Test fun groupsAndOrdersArabic(){
        val a=Span(0,0,"نص",Bounds(5f,8f,30f,14f),20f,"Arabic",Style(rtl=true),false)
        val b=a.copy(id=1,bounds=a.bounds.copy(x=40f),baseline=21f)
        val other=b.copy(bounds=b.bounds.copy(x=200f))
        assertEquals(3,listOf(a,b,other,a.copy(page=1)).lines().size)
        val mixed=(0..4).map {i->a.copy(id=i,bounds=a.bounds.copy(x=i*31f),style=Style(rtl=i !in 1..2))}
        assertEquals(listOf(4,3,1,2,0),mixed.lines().single().map {it.id})
        assertEquals(listOf(b,a),listOf(a,b,a.copy(baseline=50f)).lines().first())
    }
    @Test fun previewReplaceAndRedact(){
        val a=Span(0,0,"draft",Bounds(5f,8f,30f,14f),20f,"Arial",Style(),true)
        val book=Book(listOf(Page(0,page),Page(1,page)))
        val matches=book.matches(listOf(a,a.copy(page=1)),"DRAFT","نص")
        assertEquals(2,matches.size)
        assertTrue(book.page.edits.isEmpty())
        val revised=book.replace(matches)
        assertEquals(2,revised.warnings {false}.size)
        val black=revised.page.redact(a,true)
        assertTrue(black.redacted)
        assertEquals("",black.edits[0]?.value)
        assertEquals(a.bounds,black.marks.single().box)
        assertTrue(revised.page.redact(a,false).marks.isEmpty())
    }

    @Test fun rotationKeepsExistingObjectsRegistered(){
        val mark=Mark.place(Tool.Image,listOf(Pt(50f,60f),Pt(130f,160f)),page)
        assertEquals(Bounds(540f,50f,100f,80f),mark.onSheet(page.copy(rotation=90)))
        assertEquals(Bounds(370f,540f,80f,100f),mark.onSheet(page.copy(rotation=180)))
    }
    @Test fun undoDocumentSearchTogether(){
        val span=Span(0,0,"ref-1",Bounds(3f,3f,30f,15f),14f,"Helvetica",Style(),true)
        val book=Book(listOf(Page(0,page),Page(1,page)),1)
        val matches=book.matches(listOf(span,span.copy(page=1)),"ref","ID")
        val history=History<Book>()
        val updated=history.record(book,book.replace(matches))
        assertTrue(updated.pages.all {it.edits[0]?.value=="ID-1"})
        assertEquals(book,history.step(updated,false))
        assertEquals(updated,history.step(book,true))
    }
    @Test fun preflightDistinguishesEmbeddingAndFallback(){
        val span=Span(0,0,"ref-1",Bounds(3f,3f,30f,15f),14f,"Helvetica",Style(),true)
        fun warnings(c:Change)=Book(listOf(Page(0,page).withEdit(c))).warnings {false}
        assertTrue(warnings(Change(span,"abc")).isEmpty())
        assertEquals(1,warnings(Change(span.copy(direct=false),"abc")).size)
        assertEquals(2,warnings(Change(span,"عربي",Style(rtl=true))).size)
    }

    private fun headline():Change {
        val span=Span(2,0,"Red blue",Bounds(0f,0f,200f,20f),15f,"Helvetica",Style(),true)
        return Change(span)
    }
    @Test fun formatOnlyTheSelection(){
        val c=headline()
        val rich=c.formatRange(0,3,c.style.copy(bold=true,ink=-65536))
        assertTrue(rich.at(2).bold)
        assertFalse(rich.at(3).bold)
        assertFalse(rich.compatible())
        val updated=rich.formatRange(1,6,rich.at(1).copy(underline=true))
        assertTrue(updated.at(4).underline)
        assertFalse(updated.at(4).bold)
        assertFalse(updated.at(7).underline)
        assertEquals(4,updated.parts.size)
    }
    @Test fun mixedStyleReplacementAndDeletion(){
        val rich=headline().formatRange(4,8,Style(size=27f))
        val next=rich.retype("Red sea",4,8)
        assertEquals(27f,next.at(5).size)
        assertEquals(14f,next.at(3).size)
        assertEquals("Red ",next.splice(4,7,"").value)
        assertTrue(next.splice(4,7,"").parts.isEmpty())
        assertEquals(27f,next.substitute("red","Beautiful").at(11).size)
    }
    @Test fun undoRestoresRangesAndCoalesces(){
        val c=headline()
        val history=History<Change>()
        val rich=history.record(c,c.formatRange(4,8,c.style.copy(italic=true)))
        assertEquals(c,history.step(rich,false))
        assertEquals(rich,history.step(c,true))
        assertEquals(c,rich.formatRange(4,8,c.style))
    }
    @Test fun directionAndParagraphAlignmentSurviveStyling(){
        val rtl=headline().retype("مرحبا بكم",0,8)
        val r=rtl.formatRange(0,5,rtl.style.copy(bold=true))
        assertTrue(r.at(7).rtl)
        assertEquals(Align.Right,r.at(0).align)
        assertFalse(r.at(7).bold)
        assertTrue(r.at(0).bold)
    }

    @Test fun arabicTextHasAUnicodeLayer(){
        val c=headline().retype("مرحبا بالعالم",0,8)
        assertTrue(c.value.hasArabic())
        assertTrue(c.style.rtl)
        assertEquals("ملاعلاب ابحرم",c.value.visualText(true))
        assertEquals(c.value,c.value.visualText(true).visualText(true))
        assertEquals("ID-852","ID-852".visualText(false))
        val book=Book(listOf(Page(0,page).withEdit(c)))
        assertTrue(book.warnings {true}.isEmpty())
        assertTrue(book.warnings {false}.none {it.contains("not searchable")})
    }

    @Test fun mixedArabicSelectionKeepsLogicalText(){
        val changed=headline().retype("تجربة عربية",0,8)
        val styled=changed.formatRange(0,5,changed.style.copy(bold=true))
        val visual=styled.mark().visualParts()
        assertEquals("تجربة عربية",styled.value)
        assertEquals("ةيبرع ةبرجت",visual.joinToString("") {
            styled.value.substring(it.start,it.end).visualText(it.style.rtl)
        })
        assertTrue(visual.last().style.bold)
        assertFalse(visual.first().style.bold)
    }
}
