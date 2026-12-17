package ru.moiassist.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PatchParserTest {
    @Test fun parsesMultipleCompleteFiles() {
        val response = """План готов.
            <MOI_PATCH>{"summary":"Add screen","files":[{"path":"app/src/Main.kt","content":"package test\\nclass Main"},{"path":"README.md","content":"hello"}]}</MOI_PATCH>
            Изменения подготовлены."""
        val patch = PatchParser.parse(response)!!
        assertEquals("Add screen", patch.summary)
        assertEquals(2, patch.files.size)
        assertEquals("package test\nclass Main", patch.files["app/src/Main.kt"])
        assertEquals("План готов.\n\nИзменения подготовлены.", PatchParser.visibleText(response))
    }

    @Test fun ignoresResponseWithoutPatch() {
        assertNull(PatchParser.parse("Просто текстовый ответ."))
    }

    @Test fun rejectsTraversalPath() {
        val response = """<MOI_PATCH>{"summary":"bad","files":[{"path":"../secrets.txt","content":"x"}]}</MOI_PATCH>"""
        assertThrows(IllegalArgumentException::class.java) { PatchParser.parse(response) }
    }
}
