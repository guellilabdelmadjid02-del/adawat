package com.motalim.adawat

import com.motalim.adawat.pdf.*
import org.junit.Assert.*
import org.junit.Test

class FidelityTest {
    @Test fun scannedLineRetainsWordMasksAndHistory(){
        val page=Page(0,Sheet(600f,800f))
        fun word(id:Int,x:Int,value:String,line:Int)=Span(id,0,value,Bounds(x.toFloat(),line.toFloat(),32f,12f),
            line+10f,"OCR",Style(rtl=true),false,scan=ScanWord(x,line,x+32,line+12,-1,line=line))
        val a=word(1000000,120,"بحث",20)
        val b=word(1000001,85,"حول",20)
        val c=word(1000002,120,"القانون",38)
        val list=listOf(a,b,c)
        assertEquals(a,a.scanSelection(list,Mode.Word,page))
        val line=a.scanSelection(list,Mode.Line,page)
        assertEquals("بحث حول",line.text)
        assertEquals(3,a.scanSelection(list,Mode.Block,page).members.size)
        val edited=page.withEdit(Change(line,"عرض حول"))
        assertEquals(setOf(a.id,b.id),edited.edits.keys)
        assertEquals("",edited.edits[b.id]?.value)
        assertEquals(a,a.scanSelection(list,Mode.Line,edited))
        assertEquals(2,page.redact(line,false).edits.size)
        assertTrue(page.edits.isEmpty())
    }
    @Test fun digitalFaceResolution(){
        assertEquals("DejaVu",familyFor("ABCDEF+DejaVuSans-Bold",true))
        assertEquals("Mono",familyFor("DejaVuSansMono",true))
    }

    @Test fun scanRetainsTintAndFindsAntialiasing(){
        val paper=0xfffaf5ee.toInt()
        assertEquals(ScanWord(6,8,21,16,paper),isolate(listOf(7,8,20,16),32,32){x,y->
            if(x in 6..20 && y in 8..15)0 else paper
        })
    }
    @Test fun scanRejectsTextureAndPageEdges(){
        assertNull(isolate(listOf(10,10,20,20),32,32){x,y->x+y})
        assertNull(isolate(listOf(0,0,10,10),32,32){_,_->error("outside")})
    }
    @Test fun scanRejectsBlankAndTrimsWhitespace(){
        assertNull(isolate(listOf(4,5,12,14),20,20){_,_->1})
        assertEquals(ScanWord(6,7,11,12,1),isolate(listOf(4,5,12,14),20,20){x,y->
            if(x in 6..10 && y in 7..11)0 else 1
        })
    }

    @Test fun alphaRetainsNavyAndGray(){
        assertEquals(0xff1b365d.toInt(),argb(0x1b365d,1.0))
        assertEquals(0x802b2b2b.toInt(),argb(0x2b2b2b,.5))
    }
    @Test fun weightsAndFamilies(){
        assertEquals("Sans",familyFor("ABCDEF+Cairo-ExtraBold",true))
        assertEquals("Naskh",familyFor("Amiri",true))
        assertEquals("Serif",familyFor("TimesNewRoman",true))
        assertEquals(800,fontWeight("Tajawal-ExtraBold",0f,false))
        assertEquals(500,fontWeight("Cairo Medium",0f,false))
        assertEquals(600,fontWeight("Custom",600f,false))
    }
    @Test fun anchorTracksMovingCentroid(){
        val sheet=Sheet(400f,600f)
        val old=sheet.viewport(840,1400,16f,1f)
        val next=sheet.viewport(840,1400,16f,2.5f)
        val anchor=old.anchor(next,Pt(0f,0f),Pt(400f,650f),Pt(420f,680f))
        assertEquals(50f,anchor.x,.01f)
        assertEquals(105f,anchor.y,.01f)
        assertEquals(Pt(0f,0f).x,next.anchor(old,anchor,Pt(0f,0f),Pt(0f,0f)).x,.001f)
        val region=next.visible(sheet,840,1400,anchor)
        assertEquals(840f,region.w*next.scale,.01f)
        assertEquals(1400f,region.h*next.scale,.01f)
    }
    @Test fun closestBoxWinsAndAllDrawingToolsHideGuides(){
        val a=Span(0,0,"Navy",Bounds(15f,12f,40f,16f),24f,"Heading",Style(),true)
        val b=a.copy(id=1,bounds=a.bounds.copy(y=36f))
        val boxes=listOf(a to a.bounds,b to b.bounds)
        assertEquals(a,boxes.nearest(Pt(20f,29f),10f))
        assertEquals(b,boxes.nearest(Pt(20f,35f),10f))
        assertNull(boxes.nearest(Pt(20f,72f),10f))
        assertTrue(showBoxes(null,false))
        Tool.entries.forEach {assertFalse(showBoxes(it,false))}
        assertFalse(showBoxes(null,true))
        assertEquals(24f,Change(a,"Title").mark().baseline!!,0f)
    }
    @Test fun contextualArabicForms(){
        assertEquals("ﺑﺤﺚ",contextual("بحث"))
        assertNull(contextual("بحث ID"))
    }
    @Test fun visualGlyphsKeepLigaturesAndNumbers(){
        assertEquals("بحث حول",logicalArabic(listOf("ل","و","ح"," ","ث","بح")))
        assertEquals("بحث 30-90",logicalArabic(listOf("3","0","-","9","0"," ","ث","بح")))
        assertEquals("لاختبار",logicalArabic(listOf("ر","ا","ب","ت","خ","لا")))
    }
}
