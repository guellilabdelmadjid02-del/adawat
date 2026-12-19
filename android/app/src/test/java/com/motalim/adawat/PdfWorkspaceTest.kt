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
}
