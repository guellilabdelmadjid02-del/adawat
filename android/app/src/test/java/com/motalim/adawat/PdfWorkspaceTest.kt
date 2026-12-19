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
}
