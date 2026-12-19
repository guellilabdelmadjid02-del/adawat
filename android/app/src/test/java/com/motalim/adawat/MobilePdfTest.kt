package com.motalim.adawat

import com.motalim.adawat.pdf.*
import org.junit.Assert.*
import org.junit.Test

class MobilePdfTest {
    @Test fun fitCentersBothAxesAndLocksPan(){
        for((width,height) in listOf(786 to 1430,1746 to 466,1600 to 1920,720 to 1050,824 to 1140)){
            for(angle in listOf(0,90,180,270)){
                val page=Sheet(460f,660f,angle)
                val view=page.viewport(width,height,16f,1f)
                assertEquals(view.left,width-view.left-page.w*view.scale,.001f)
                assertEquals(view.top,height-view.top-page.h*view.scale,.001f)
                assertEquals(0f,view.dx,0f)
                assertEquals(0f,view.dy,0f)
                assertTrue(view.left>=15.99f && view.top>=15.99f)
            }
        }
    }
    @Test fun zoomOnlyPermitsPanAcrossOverflow(){
        val view=Sheet(400f,400f).viewport(600,1400,0f,2f)
        assertEquals(300f,view.dx,0f)
        assertEquals(0f,view.dy,0f)
    }
    @Test fun distinguishVectorsScansAndText(){
        assertEquals("Image-only scan",diagnosis(0,1,0))
        assertEquals("Vector-outlined text",diagnosis(0,0,128))
        assertEquals("Unsupported PDF text encoding or transform",diagnosis(5,1,50))
        assertEquals("No text objects",diagnosis(0,0,0))
    }
    @Test fun normalizeFormsWithoutReversingDescendingGlyphs(){
        assertEquals("بحث","ﺑﺤﺚ".decodedRun(false,false))
        assertEquals("بحث","ﺚﺤﺑ".decodedRun(false,true))
        assertEquals("لا","ﻻ".decodedRun(false,true))
        assertEquals("بحث","ثحب".decodedRun(true,true))
    }
    @Test fun rotatedCropHitBoxAndRedaction(){
        val span=Span(0,0,"بحث",Bounds(66f,104f,50f,24f),124f,"CID",Style(),false)
        val page=Page(0,Sheet(460f,660f,90))
        val cover=page.redact(span,true).marks.single()
        assertEquals(Bounds(532f,66f,24f,50f),cover.onSheet(page.sheet))
        assertEquals(span.bounds,cover.onSheet(page.sheet.copy(rotation=0)))
    }
}
