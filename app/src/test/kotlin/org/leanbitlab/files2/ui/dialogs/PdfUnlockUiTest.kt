package org.leanbitlab.files2.ui.dialogs

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.PdfViewerState
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.PdfViewerController
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUnlockUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun unlockCardSubmitsPasswordShowsErrorAndTogglesVisibility() {
        var unlockedPw: String? = null
        var openedExt = false
        val state = PdfViewerState(
            path = "/storage/emulated/0/Download/statement.pdf",
            name = "statement.pdf",
            isEncrypted = true,
            passwordError = "Incorrect password",
        )

        composeTestRule.setContent {
            PaperInkTheme {
                PdfUnlockCard(
                    state = state,
                    onUnlock = { unlockedPw = it },
                    onOpenExternal = { openedExt = true },
                )
            }
        }

        composeTestRule.onNodeWithText("PASSWORD REQUIRED").assertExists()
        composeTestRule.onNodeWithText("statement.pdf").assertExists()
        composeTestRule.onNodeWithText("Incorrect password").assertExists()
        composeTestRule.onNodeWithText("SHOW").performClick()
        composeTestRule.onNodeWithText("HIDE").assertExists()

        composeTestRule.onNodeWithContentDescription("PDF password").performTextInput("PAN1234")
        composeTestRule.onNodeWithText("UNLOCK").performClick()
        assertEquals("PAN1234", unlockedPw)

        composeTestRule.onNodeWithText("OPEN EXTERNALLY").performClick()
        assertTrue(openedExt)
    }

    @Test
    fun controllerUnlockCallsBridgeOnPreApi35AndReportsWrongPassword(): Unit = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val srcFile = File(ctx.cacheDir, "locked_stmt.pdf").apply { writeText("%PDF-1.7\n") }
        var capturedSrc = ""
        var capturedDst = ""
        var capturedPw = ""
        val bridge = object : FakeBridgeClient() {
            override suspend fun decryptPdf(
                srcPathBytes: ByteArray,
                dstPathBytes: ByteArray,
                passwordBytes: ByteArray,
            ): Pair<Int, Long> {
                capturedSrc = srcPathBytes.decodeToString()
                capturedDst = dstPathBytes.decodeToString()
                capturedPw = passwordBytes.decodeToString()
                return Errors.ERR_ACCES to 0L
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = PdfViewerController(ctx, scope, fileBridge = bridge, sdkInt = 34)
        controller.seedEncryptedStateForTest(srcFile.absolutePath, "locked_stmt.pdf")

        controller.unlock("WRONG_PW")
        val deadline = System.currentTimeMillis() + 3000L
        while (controller.state.value.unlocking && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(10)
        }

        assertEquals(srcFile.absolutePath, capturedSrc)
        assertTrue(capturedDst.contains("pdf_unlock"))
        assertEquals("WRONG_PW", capturedPw)
        assertEquals("Incorrect password", controller.state.value.passwordError)
        assertTrue(controller.state.value.isEncrypted)
        controller.close()
        srcFile.delete()
        Unit
    }

    @Test
    fun viewerDialogShowsLockedMetaAndUnlockCardWhenEncrypted() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = PdfViewerController(ctx, scope, fileBridge = FakeBridgeClient(), sdkInt = 34)
        controller.seedEncryptedStateForTest("/tmp/bank.pdf", "bank.pdf")

        composeTestRule.setContent {
            PaperInkTheme {
                PdfViewerDialog(
                    state = controller.state.value,
                    controller = controller,
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithText("LOCKED PDF").assertExists()
        composeTestRule.onNodeWithText("PASSWORD REQUIRED").assertExists()
        composeTestRule.onNodeWithText("UNLOCK").assertExists()
    }
}
