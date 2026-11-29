package org.leanbitlab.files2.ui.dialogs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.HtmlBlock
import org.leanbitlab.files2.data.model.HtmlBlockKind
import org.leanbitlab.files2.data.model.HtmlDocument
import org.leanbitlab.files2.data.model.HtmlFormats
import org.leanbitlab.files2.data.model.HtmlSpan
import org.leanbitlab.files2.data.model.HtmlViewerState
import org.leanbitlab.files2.data.model.HtmlWireParser
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.HtmlViewerController
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class HtmlViewerTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun htmlFilenameDetectionMatchesExpectedExtensions() {
        assertTrue(HtmlFormats.isHtmlFilename("index.html"))
        assertTrue(HtmlFormats.isHtmlFilename("PAGE.HTM"))
        assertTrue(HtmlFormats.isHtmlFilename("doc.xhtml"))
        assertTrue(HtmlFormats.isDocxFilename("report.DOCX"))
        assertTrue(HtmlFormats.isDocumentFilename("report.docx"))
        assertTrue(HtmlFormats.isDocumentFilename("page.html"))
        assertFalse(HtmlFormats.isHtmlFilename("notes.txt"))
        assertFalse(HtmlFormats.isDocxFilename("notes.txt"))
        assertFalse(HtmlFormats.isHtmlFilename("html"))
    }

    @Test
    fun wireParserDecodesMultibyteUtf8OffsetsAndSpansAccurately() {
        val text = "Hi \uD83D\uDE80 link"
        val utf8 = text.encodeToByteArray()
        val linkStartByte = "Hi \uD83D\uDE80 ".encodeToByteArray().size
        val linkEndByte = utf8.size
        val wire = encodeSampleWire(title = "Test", blockKind = 3, blockText = utf8, linkStart = linkStartByte, linkEnd = linkEndByte, href = "https://lean.test")

        val doc = HtmlWireParser.parse(wire)
        assertNotNull(doc)
        assertEquals("Test", doc!!.title)
        assertTrue(doc.truncated)
        assertEquals(1, doc.blocks.size)
        val span = doc.blocks[0].spans.single()
        assertEquals("link", doc.blocks[0].text.substring(span.start, span.end))
        assertEquals("https://lean.test", span.linkHref)
        assertNull(HtmlWireParser.parse(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun controllerLoadsAndTogglesSearchScaleAndLinkState() = runTest {
        val disp = StandardTestDispatcher(testScheduler)
        val text = "Paragraph".encodeToByteArray()
        val wire = encodeSampleWire(title = "Manual", blockKind = 0, blockText = text, linkStart = 0, linkEnd = 0, href = "")
        var sawDocxFlag = false
        val bridge = object : FakeBridgeClient() {
            override suspend fun parseHtml(input: ByteArray, isRawBytes: Boolean, isDocx: Boolean): Pair<Int, ByteArray?> {
                sawDocxFlag = isDocx
                return Errors.OK to wire
            }
        }
        val ctrl = HtmlViewerController(bridge, null, CoroutineScope(disp), disp)
        ctrl.open("/tmp/manual.html")
        advanceUntilIdle()
        assertFalse(sawDocxFlag)
        assertFalse(ctrl.state.value.isDocx)

        ctrl.open("/tmp/spec.docx")
        advanceUntilIdle()
        assertTrue(sawDocxFlag)
        assertTrue(ctrl.state.value.isDocx)

        assertEquals("Manual", ctrl.state.value.document?.title)
        ctrl.stepTextScale(0.30f)
        assertEquals(1.30f, ctrl.state.value.textScale, 0.001f)
        ctrl.toggleSearch()
        ctrl.updateSearchQuery("Para")
        assertTrue(ctrl.state.value.searchActive)
        ctrl.selectLink("https://lean.test")
        assertEquals("https://lean.test", ctrl.state.value.selectedHref)
        ctrl.dismissLink()
        assertNull(ctrl.state.value.selectedHref)
    }

    @Test
    fun htmlDialogRendersHeaderBlocksAndActions() {
        var sourceClicked = false
        val ctrl = HtmlViewerController(FakeBridgeClient(), null, CoroutineScope(Dispatchers.Main))
        val doc = HtmlDocument(
            title = "Zig Notes",
            blocks = listOf(
                HtmlBlock(HtmlBlockKind.H1, "Heading One"),
                HtmlBlock(HtmlBlockKind.PARAGRAPH, "Body code line", listOf(HtmlSpan(5, 9, code = true))),
                HtmlBlock(HtmlBlockKind.LIST_ITEM, "Bullet item"),
                HtmlBlock(HtmlBlockKind.QUOTE, "Quoted text"),
                HtmlBlock(HtmlBlockKind.PRE, "fn main() {}"),
            ),
        )
        val state = HtmlViewerState(
            path = "/storage/emulated/0/notes.html",
            name = "notes.html",
            document = doc,
            searchActive = true,
            searchQuery = "code",
            selectedHref = "https://example.org",
        )
        var dismissClicked = false
        rule.setContent {
            PaperInkTheme(darkTheme = false) {
                HtmlViewerDialog(state = state, controller = ctrl, onViewSource = { sourceClicked = true }, onDismiss = { dismissClicked = true })
            }
        }
        rule.onNodeWithText("Zig Notes").assertIsDisplayed()
        rule.onNodeWithText("Heading One").assertIsDisplayed()
        rule.onNodeWithText("Bullet item").assertIsDisplayed()
        rule.onNodeWithText("LINK: https://example.org").assertIsDisplayed()
        rule.onNodeWithText("SOURCE").performClick()
        rule.onNodeWithContentDescription("Close HTML viewer").performClick()
        assertTrue(sourceClicked && dismissClicked)
    }

    @Test
    fun docxDialogShowsDocxBadgeAndExternalOpen() {
        var openClicked = false
        val ctrl = HtmlViewerController(FakeBridgeClient(), null, CoroutineScope(Dispatchers.Main))
        val doc = HtmlDocument(title = "Spec Doc", blocks = listOf(HtmlBlock(HtmlBlockKind.H1, "Overview")))
        val state = HtmlViewerState(path = "/storage/emulated/0/spec.docx", name = "spec.docx", isDocx = true, document = doc)
        rule.setContent {
            PaperInkTheme(darkTheme = false) {
                HtmlViewerDialog(state = state, controller = ctrl, onViewSource = {}, onOpenExternal = { openClicked = true }, onDismiss = {})
            }
        }
        rule.onNodeWithText("DOCX").assertIsDisplayed()
        rule.onNodeWithText("OPEN").performClick()
        assertTrue(openClicked)
    }

    private fun encodeSampleWire(
        title: String,
        blockKind: Int,
        blockText: ByteArray,
        linkStart: Int,
        linkEnd: Int,
        href: String,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val hdr = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN)
        val tBytes = title.encodeToByteArray()
        hdr.putInt(0x4C464854).putInt(1).putInt(1).putShort(tBytes.size.toShort())
        out.write(hdr.array())
        out.write(tBytes)

        val hasLink = linkEnd > linkStart
        val bh = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
        bh.put(blockKind.toByte()).putShort(if (hasLink) 1 else 0).putInt(blockText.size)
        out.write(bh.array())
        out.write(blockText)
        if (hasLink) {
            val hBytes = href.encodeToByteArray()
            val sh = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
            sh.putInt(linkStart).putInt(linkEnd).put(8.toByte()).putShort(hBytes.size.toShort())
            out.write(sh.array())
            out.write(hBytes)
        }
        return out.toByteArray()
    }
}
