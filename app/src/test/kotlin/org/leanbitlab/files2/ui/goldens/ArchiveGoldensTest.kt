package org.leanbitlab.files2.ui.goldens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.data.model.ArchiveCompressionLevel
import org.leanbitlab.files2.data.model.ArchiveFormat
import org.leanbitlab.files2.ui.dialogs.ArchiveCreateDialog
import org.leanbitlab.files2.ui.dialogs.ArchiveExtractDialog
import org.leanbitlab.files2.ui.state.ArchiveDialogType
import org.leanbitlab.files2.ui.state.ArchiveUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArchiveGoldensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleCreateState = ArchiveUiState(
        dialogType = ArchiveDialogType.CREATE,
        createName = "project_assets.zip",
        createFormat = ArchiveFormat.ZIP,
        createLevel = ArchiveCompressionLevel.DEFAULT,
        createItems = listOf(
            "/storage/emulated/0/DCIM/photo1.jpg",
            "/storage/emulated/0/DCIM/photo2.jpg",
        ),
        createDestDir = "/storage/emulated/0/Download",
    )

    private val sampleExtractState = ArchiveUiState(
        dialogType = ArchiveDialogType.EXTRACT,
        extractArchivePath = "/storage/emulated/0/Download/source_code.tar.gz",
        extractDestDir = "/storage/emulated/0/Download/source_code",
    )

    private fun renderCreateDialog(
        fileName: String,
        isDark: Boolean = false,
        fontScale: Float = 1.0f,
        isRtl: Boolean = false,
    ) {
        composeTestRule.setContent {
            val density = Density(density = 2.0f, fontScale = fontScale)
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalLayoutDirection provides layoutDirection,
            ) {
                PaperInkTheme(darkTheme = isDark) {
                    val colors = LocalPaperInkColors.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.bg),
                        contentAlignment = Alignment.Center,
                    ) {
                        ArchiveCreateDialog(
                            state = sampleCreateState,
                            onNameChange = {},
                            onSelectFormat = {},
                            onSelectLevel = {},
                            onConfirm = {},
                            onCancel = {},
                        )
                    }
                }
            }
        }

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/$fileName.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.0f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.0f),
                ),
            ),
        )
    }

    private fun renderExtractDialog(
        fileName: String,
        isDark: Boolean = false,
        fontScale: Float = 1.0f,
        isRtl: Boolean = false,
    ) {
        composeTestRule.setContent {
            val density = Density(density = 2.0f, fontScale = fontScale)
            val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalDensity provides density,
                LocalLayoutDirection provides layoutDirection,
            ) {
                PaperInkTheme(darkTheme = isDark) {
                    val colors = LocalPaperInkColors.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.bg),
                        contentAlignment = Alignment.Center,
                    ) {
                        ArchiveExtractDialog(
                            state = sampleExtractState,
                            onDestChange = {},
                            onConfirm = {},
                            onCancel = {},
                        )
                    }
                }
            }
        }

        composeTestRule.onRoot().captureRoboImage(
            filePath = "src/test/snapshots/$fileName.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.0f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.0f),
                ),
            ),
        )
    }

    // 1. Archive Create Dialog Variants
    @Test fun archive_create_light() = renderCreateDialog("archive_create_light")
    @Test fun archive_create_dark() = renderCreateDialog("archive_create_dark", isDark = true)
    @Test fun archive_create_font200() = renderCreateDialog("archive_create_font200", fontScale = 2.0f)
    @Test fun archive_create_rtl() = renderCreateDialog("archive_create_rtl", isRtl = true)

    // 2. Archive Extract Dialog Variants
    @Test fun archive_extract_light() = renderExtractDialog("archive_extract_light")
    @Test fun archive_extract_dark() = renderExtractDialog("archive_extract_dark", isDark = true)
    @Test fun archive_extract_font200() = renderExtractDialog("archive_extract_font200", fontScale = 2.0f)
    @Test fun archive_extract_rtl() = renderExtractDialog("archive_extract_rtl", isRtl = true)
}
