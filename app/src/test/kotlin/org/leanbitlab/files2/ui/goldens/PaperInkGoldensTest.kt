package org.leanbitlab.files2.ui.goldens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.ui.screen.DirectoryScreen
import org.leanbitlab.files2.ui.state.Clipboard
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DirUiState
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperInkGoldensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleSnapshot = DeterministicSnapshotFixture.buildSnapshot()
    private val crumbs = listOf(
        PathCrumb("storage", "/storage".encodeToByteArray()),
        PathCrumb("emulated", "/storage/emulated".encodeToByteArray()),
        PathCrumb("0", "/storage/emulated/0".encodeToByteArray()),
        PathCrumb("Documents", "/storage/emulated/0/Documents".encodeToByteArray()),
    )

    private val restingState = DirUiState(
        currentPathDisplay = "/storage/emulated/0/Documents",
        breadcrumbs = crumbs,
        snapshot = sampleSnapshot,
        selectedIds = emptySet(),
        clipboard = null,
        isLoading = false,
        hasAllFilesAccess = true,
    )

    private val selectionState = restingState.copy(
        selectedIds = setOf(103L, 104L),
    )

    private val clipboardState = restingState.copy(
        clipboard = Clipboard(
            isCut = false,
            items = listOf("contract_final.pdf" to "/storage/emulated/0/Documents/contract_final.pdf".encodeToByteArray()),
        ),
    )

    private fun renderAndCapture(
        fileName: String,
        state: DirUiState,
        isDark: Boolean = false,
        fontScale: Float = 1.0f,
        isRtl: Boolean = false,
    ) {
        val tempDir = File("/tmp/leanfiles_test_goldens").apply { mkdirs() }
        val model = DirScreenModel(BridgeClient(isTesting = true), tempDir, tempDir)
        model.setTestState(state)

        composeTestRule.setContent {
            val density = Density(density = 2.0f, fontScale = fontScale)
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalLayoutDirection provides layoutDirection,
            ) {
                PaperInkTheme(darkTheme = isDark) {
                    DirectoryScreen(model = model, onRequestStorageAccess = {})
                }
            }
        }

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/$fileName.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.0f),
            ),
        )
    }

    // 1. Resting Screen Variants
    @Test fun directory_resting_light() = renderAndCapture("directory_screen_resting_light", restingState)
    @Test fun directory_resting_dark() = renderAndCapture("directory_screen_resting_dark", restingState, isDark = true)
    @Test fun directory_resting_font200() = renderAndCapture("directory_screen_resting_font200", restingState, fontScale = 2.0f)
    @Test fun directory_resting_rtl() = renderAndCapture("directory_screen_resting_rtl", restingState, isRtl = true)

    // 2. Selection Mode Variants
    @Test fun directory_selection_light() = renderAndCapture("directory_screen_selection_light", selectionState)
    @Test fun directory_selection_dark() = renderAndCapture("directory_screen_selection_dark", selectionState, isDark = true)
    @Test fun directory_selection_font200() = renderAndCapture("directory_screen_selection_font200", selectionState, fontScale = 2.0f)
    @Test fun directory_selection_rtl() = renderAndCapture("directory_screen_selection_rtl", selectionState, isRtl = true)

    // 3. Clipboard Mode Variants
    @Test fun directory_clipboard_light() = renderAndCapture("directory_screen_clipboard_light", clipboardState)
    @Test fun directory_clipboard_dark() = renderAndCapture("directory_screen_clipboard_dark", clipboardState, isDark = true)
    @Test fun directory_clipboard_font200() = renderAndCapture("directory_screen_clipboard_font200", clipboardState, fontScale = 2.0f)
    @Test fun directory_clipboard_rtl() = renderAndCapture("directory_screen_clipboard_rtl", clipboardState, isRtl = true)
}
