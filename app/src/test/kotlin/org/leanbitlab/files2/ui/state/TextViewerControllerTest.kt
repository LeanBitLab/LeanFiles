package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class TextViewerControllerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Test
    fun openFile_andEditAndSave_updatesContentOnDisk() = testScope.runTest {
        val file = tempFolder.newFile("sample.txt")
        file.writeText("Line 1\nLine 2\n")

        val controller = TextViewerController(resolver = null, scope = this, ioDispatcher = testDispatcher)
        controller.open(file.absolutePath)
        advanceUntilIdle()

        val state1 = controller.state.value
        assertEquals("sample.txt", state1.name)
        assertFalse(state1.isEditing)
        assertFalse(state1.isModified)
        assertTrue(state1.canEdit)

        controller.toggleEdit(true)
        advanceUntilIdle()

        val state2 = controller.state.value
        assertTrue(state2.isEditing)
        assertFalse(state2.isModified)
        assertEquals("Line 1\nLine 2\n", state2.editorText)

        controller.updateEditorText("Line 1\nEdited Line 2\nLine 3\n")
        val state3 = controller.state.value
        assertTrue(state3.isModified)
        assertEquals("Line 1\nEdited Line 2\nLine 3\n", state3.editorText)

        var saved = false
        controller.saveText { success -> saved = success }
        advanceUntilIdle()

        assertTrue(saved)
        val state4 = controller.state.value
        assertFalse(state4.isModified)
        assertEquals(File(file.absolutePath).readText(), "Line 1\nEdited Line 2\nLine 3\n")

        controller.toggleEdit(false)
        advanceUntilIdle()

        val state5 = controller.state.value
        assertFalse(state5.isEditing)
        assertEquals(3, state5.lines.size)
        controller.close()
    }

    @Test
    fun failedReadDoesNotOpenAnEmptyEditor() = testScope.runTest {
        val file = tempFolder.newFile("gone.txt").apply { writeText("keep") }
        val controller = TextViewerController(resolver = null, scope = this, ioDispatcher = testDispatcher)
        controller.open(file.absolutePath)
        advanceUntilIdle()
        file.delete()

        controller.toggleEdit(true)
        advanceUntilIdle()

        assertFalse(controller.state.value.isEditing)
    }

    private fun editorFor(bytes: ByteArray, check: (org.leanbitlab.files2.data.model.TextViewerState) -> Unit) = testScope.runTest {
        val file = tempFolder.newFile("f.txt").apply { writeBytes(bytes) }
        val controller = TextViewerController(resolver = null, scope = this, ioDispatcher = testDispatcher)
        controller.open(file.absolutePath)
        advanceUntilIdle()
        controller.toggleEdit(true)
        advanceUntilIdle()
        check(controller.state.value)
        assertTrue(bytes.contentEquals(file.readBytes()))
        controller.close()
    }

    /** Latin-1 "caf\u00e9": saving the replaced character would damage the file. */
    @Test
    fun textThatIsNotUtf8CannotBeEdited() = editorFor(byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())) {
        assertFalse(it.isEditing)
        assertTrue(it.error.orEmpty().contains("UTF-8"))
    }

    @Test
    fun anEmptyFileCanBeEdited() = editorFor(ByteArray(0)) { assertTrue(it.isEditing); assertEquals("", it.editorText) }

    @Test
    fun aByteOrderMarkSurvivesEditing() = editorFor("\uFEFFhi \u00e9".encodeToByteArray()) { assertEquals("\uFEFFhi \u00e9", it.editorText) }
}
