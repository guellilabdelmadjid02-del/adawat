package com.motalim.adawat

import com.motalim.adawat.core.Catalog
import com.motalim.adawat.core.Operation
import com.motalim.adawat.core.WheelMode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The wheel offers what Tests/wheel-choices.json says, in that order. The Mac, Windows and Linux tests read the same file. */
class WheelChoicesTest : AdawatTest() {
    private val spec = JSONObject(File("../../Tests/wheel-choices.json").readText())

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun JSONObject.names(key: String) = optJSONArray(key)?.strings() ?: emptyList()

    @Test
    fun everyCase() {
        val cases = spec.getJSONArray("cases")
        var checked = 0
        for (number in 0 until cases.length()) {
            val case = cases.getJSONObject(number)
            if ("android" in case.names("not")) continue
            val home = File(folder, "case $number").apply { mkdirs() }
            val files = case.getJSONArray("files").strings().map { File(home, it).apply { writeText("") } }
            val name = case.getString("name")
            check(name, "Convert", case.getJSONArray("convert"), Catalog.forMode(WheelMode.Convert, files))
            check(name, "Tools", case.getJSONArray("tools"), Catalog.forMode(WheelMode.Tools, files))
            check(name, "Actions", spec.getJSONArray("actions"), Catalog.forMode(WheelMode.Actions, files))
            checked++
        }
        assertTrue("only $checked cases were for Android", checked > 20)
    }

    private fun check(name: String, wheel: String, expected: JSONArray, offered: List<Operation>) {
        val required = mutableListOf<String>()
        val optional = mutableSetOf<String>()
        for (index in 0 until expected.length()) {
            val entry = expected.get(index)
            if (entry is String) { required += entry; continue }
            entry as JSONObject
            // The shared fixture predates Android's editor. Require its existing desktop slot.
            if (entry.getString("id") != Catalog.PDF_EDITOR && entry.has("only") && "android" !in entry.names("only")) continue
            if ("android" in entry.names("not")) continue
            // optional is true, or the platforms where the choice depends on the machine.
            val mayBeMissing = entry.opt("optional") == true || "android" in entry.names("optional")
            if (mayBeMissing) optional += entry.getString("id") else required += entry.getString("id")
        }
        // Choices that depend on the phone may be there or not; everything else has to match, in petal order.
        assertEquals("$name: the $wheel wheel", required, offered.map { it.id }.filter { it !in optional })
        assertEquals("$name: the $wheel wheel repeats a choice", offered.size, offered.map { it.id }.toSet().size)
    }

    @Test
    fun printIsForPhotosAndPdfsOnly() {
        fun actions(vararg names: String) = Catalog.forMode(WheelMode.Actions, names.map { file(it) }).map { it.id }
        assertTrue("action.print" in actions("photo.jpg"))
        assertTrue("action.print" in actions("report.pdf"))
        assertTrue("action.print" in actions("photo.jpg", "report.pdf"))
        assertTrue("action.print" !in actions("clip.mp4"))
        assertTrue("action.print" !in actions("photo.jpg", "note.md"))
    }

    @Test fun pdfEditorLeadsOnlyRealPdfSelections() {
        val first = file("Annual.PDF")
        val other = file("second.pdf")
        for (files in listOf(listOf(first), listOf(first, other))) {
            val tools = Catalog.forMode(WheelMode.Tools, files)
            assertEquals(Catalog.PDF_EDITOR, tools.first().id)
            assertEquals("PDF Editor", tools.first().title)
            assertEquals("pdf-editor", tools.first().window)
            assertEquals(Catalog.Icons.Pdf, tools.first().icon)
            assertEquals(first, Catalog.editorSource(files))
            assertEquals(1, WheelMode.entries.flatMap { Catalog.forMode(it, files) }.count { it.id == Catalog.PDF_EDITOR })
            assertEquals("pdf.compress", tools[1].id)
        }
        for (files in listOf(emptyList(), listOf(file("image.png"), first),
            listOf(File(folder, "missing.pdf")), listOf(File(folder, "folder.pdf").apply { mkdir() }))) {
            assertEquals(null, Catalog.editorSource(files))
            assertTrue(Catalog.forMode(WheelMode.Tools, files).none { it.id == Catalog.PDF_EDITOR })
        }
    }

    @Test fun wheelCenterAndTouchTargetsNeverOverlap() {
        val center = androidx.compose.ui.geometry.Offset(150f,150f)
        val geometry = com.motalim.adawat.wheel.WheelGeometry
        for (count in 1..15) {
            assertEquals(null, geometry.index(center,count))
            assertTrue(geometry.isCenter(center))
            for (i in 0 until count) {
                val point = geometry.position(i,count)
                assertEquals(i,geometry.index(point,count))
                assertTrue(!geometry.isCenter(point))
            }
            assertTrue(geometry.position(0,count).y < center.y)
        }
    }
}
