package org.leanbitlab.files2.ui.dialogs

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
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
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.data.repo.ArchiveRepository
import org.leanbitlab.files2.generated.Errors
import org.leanbitlab.files2.test.FakeBridgeClient
import org.leanbitlab.files2.ui.state.ArchiveController
import org.leanbitlab.files2.ui.state.ArchiveDialogType
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZipEncryptionUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun createDialogShowsOptionalPasswordOnlyForZip() {
        var typedPw = ""
        val zipState = ArchiveUiState(
            dialogType = ArchiveDialogType.CREATE,
            createName = "secret.zip",
            createFormat = ArchiveFormat.ZIP,
        )
        composeTestRule.setContent {
            PaperInkTheme {
                ArchiveCreateDialog(
                    state = zipState,
                    onNameChange = {},
                    onSelectFormat = {},
                    onSelectLevel = {},
                    onPasswordChange = { typedPw = it },
                    onConfirm = {},
                    onCancel = {},
                )
            }
        }
        composeTestRule.onNodeWithText("PASSWORD (OPTIONAL)").assertExists()
        composeTestRule.onNodeWithContentDescription("Optional ZIP password").performTextInput("MyZipKey")
        assertEquals("MyZipKey", typedPw)
    }

    @Test
    fun extractDialogAndPasswordDialogPromptAndSubmit() {
        var retried = false
        var pwInput = ""
        val exState = ArchiveUiState(
            dialogType = ArchiveDialogType.EXTRACT,
            extractArchivePath = "/storage/emulated/0/locked.zip",
            extractPassword = "abc",
            needsExtractPassword = true,
            extractPasswordError = "Incorrect password",
        )
        composeTestRule.setContent {
            PaperInkTheme {
                ArchiveExtractDialog(
                    state = exState,
                    onPasswordChange = { pwInput = it },
                    onUnlockExtract = { retried = true },
                    onCancel = {},
                )
            }
        }
        composeTestRule.onNodeWithText("PASSWORD REQUIRED").assertExists()
        composeTestRule.onNodeWithText("Incorrect password").assertExists()
        composeTestRule.onNodeWithContentDescription("EXTRACT").performClick()
        assertTrue(retried)
    }

    @Test
    fun entryPasswordDialogTogglesVisibilityAndUnlocks() {
        var unlockedPw: String? = null
        composeTestRule.setContent {
            PaperInkTheme {
                ArchivePasswordDialog(
                    archiveName = "bank.zip",
                    entryName = "statement.pdf",
                    errorMessage = null,
                    onDismiss = {},
                    onUnlock = { unlockedPw = it },
                )
            }
        }
        composeTestRule.onNodeWithText("bank.zip · statement.pdf").assertExists()
        composeTestRule.onNodeWithText("SHOW").performClick()
        composeTestRule.onNodeWithText("HIDE").assertExists()
        composeTestRule.onNodeWithContentDescription("Archive password").performTextInput("ENTRY99")
        composeTestRule.onNodeWithContentDescription("UNLOCK").performClick()
        assertEquals("ENTRY99", unlockedPw)
    }

    @Test
    fun controllerForwardsCreatePasswordAndPromptsOnErrAcces() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        var capturedCreatePw: String? = null
        var extractAttempt = 0
        var capturedExtractPw: String? = null

        val bridge = object : FakeBridgeClient() {
            override suspend fun archiveCreate(
                format: Int,
                level: Int,
                destPathBytes: ByteArray,
                items: List<ByteArray>,
                onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
                passwordBytes: ByteArray?,
            ): Pair<Int, Long> {
                capturedCreatePw = passwordBytes?.decodeToString()
                return Errors.OK to 512L
            }

            override suspend fun archiveExtract(
                archiveBytes: ByteArray,
                destDirBytes: ByteArray,
                onProgress: ((Long, Long, Long, Long, Int) -> Unit)?,
                passwordBytes: ByteArray?,
            ): Pair<Int, Long> {
                extractAttempt += 1
                capturedExtractPw = passwordBytes?.decodeToString()
                return if (capturedExtractPw == "OPEN") Errors.OK to 100L else Errors.ERR_ACCES to 0L
            }
        }

        val repo = ArchiveRepository(bridge, ctx, null)
        val ctrl = ArchiveController(repo, scope, dispatcher)

        ctrl.openCreate(listOf("/storage/doc.txt"), "/storage")
        ctrl.updateCreatePassword("LOCK123")
        ctrl.confirmCreate()
        advanceUntilIdle()
        assertEquals("LOCK123", capturedCreatePw)
        assertEquals(ArchiveDialogType.NONE, ctrl.uiState.value.dialogType)

        // A real folder: ERR_ACCES asks for a password only when the destination can be written.
        ctrl.openExtract("/storage/locked.zip", ctx.cacheDir.absolutePath)
        ctrl.confirmExtract()
        advanceUntilIdle()
        assertTrue(ctrl.uiState.value.needsExtractPassword)
        assertEquals(null, ctrl.uiState.value.extractPasswordError)

        ctrl.updateExtractPassword("WRONG")
        ctrl.retryExtractWithPassword()
        advanceUntilIdle()
        assertTrue(ctrl.uiState.value.needsExtractPassword)
        assertEquals("Incorrect password", ctrl.uiState.value.extractPasswordError)

        ctrl.updateExtractPassword("OPEN")
        ctrl.retryExtractWithPassword()
        advanceUntilIdle()
        assertFalse(ctrl.uiState.value.needsExtractPassword)
        assertEquals(ArchiveDialogType.NONE, ctrl.uiState.value.dialogType)
    }
}
