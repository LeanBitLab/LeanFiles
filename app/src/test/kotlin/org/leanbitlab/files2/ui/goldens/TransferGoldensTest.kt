package org.leanbitlab.files2.ui.goldens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import org.leanbitlab.files2.data.model.ItemStatus
import org.leanbitlab.files2.data.model.TransferItem
import org.leanbitlab.files2.ui.screen.TransferQueueSheet
import org.leanbitlab.files2.ui.screen.TransferStrip
import org.leanbitlab.files2.ui.state.ActiveTransferProgress
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransferGoldensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleProgress = ActiveTransferProgress(
        jobId = 42L,
        activeItemIndex = 2,
        totalItems = 5,
        currentFileName = "presentation_final.pdf",
        transferredBytes = 14_680_064L,
        totalBytes = 33_554_432L,
        speedBytesPerSec = 4_500_000L,
        etaSeconds = 4L,
        isRunning = true,
        isPaused = false,
    )

    private val sampleQueueItems = listOf(
        TransferItem(
            id = 1L,
            jobId = 42L,
            srcPath = "/storage/emulated/0/Documents/report.pdf",
            dstPath = "/storage/emulated/0/Download/report.pdf",
            size = 10_485_760L,
            status = ItemStatus.COMPLETED,
            errorCode = 0,
            displayOrder = 0,
        ),
        TransferItem(
            id = 2L,
            jobId = 42L,
            srcPath = "/storage/emulated/0/Documents/presentation_final.pdf",
            dstPath = "/storage/emulated/0/Download/presentation_final.pdf",
            size = 33_554_432L,
            status = ItemStatus.RUNNING,
            errorCode = 0,
            displayOrder = 1,
        ),
        TransferItem(
            id = 3L,
            jobId = 42L,
            srcPath = "/storage/emulated/0/Documents/archive.tar.gz",
            dstPath = "/storage/emulated/0/Download/archive.tar.gz",
            size = 104_857_600L,
            status = ItemStatus.FAILED,
            errorCode = 28,
            displayOrder = 2,
        ),
        TransferItem(
            id = 4L,
            jobId = 42L,
            srcPath = "/storage/emulated/0/Documents/backup.iso",
            dstPath = "/storage/emulated/0/Download/backup.iso",
            size = 524_288_000L,
            status = ItemStatus.QUEUED,
            errorCode = 0,
            displayOrder = 3,
        ),
    )

    private fun renderStrip(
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
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        TransferStrip(
                            progress = sampleProgress,
                            onPauseResume = {},
                            onCancel = {},
                            onExpand = {},
                            modifier = Modifier.fillMaxWidth(),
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

    private fun renderSheet(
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
                    TransferQueueSheet(
                        items = sampleQueueItems,
                        isPaused = false,
                        onPauseResumeAll = {},
                        onRetryItem = {},
                        onDismiss = {},
                    )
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

    // 1. TransferStrip Variants
    @Test fun transfer_strip_light() = renderStrip("transfer_strip_light")
    @Test fun transfer_strip_dark() = renderStrip("transfer_strip_dark", isDark = true)
    @Test fun transfer_strip_font200() = renderStrip("transfer_strip_font200", fontScale = 2.0f)
    @Test fun transfer_strip_rtl() = renderStrip("transfer_strip_rtl", isRtl = true)

    // 2. TransferQueueSheet Variants
    @Test fun transfer_queue_sheet_light() = renderSheet("transfer_queue_sheet_light")
    @Test fun transfer_queue_sheet_dark() = renderSheet("transfer_queue_sheet_dark", isDark = true)
    @Test fun transfer_queue_sheet_font200() = renderSheet("transfer_queue_sheet_font200", fontScale = 2.0f)
    @Test fun transfer_queue_sheet_rtl() = renderSheet("transfer_queue_sheet_rtl", isRtl = true)
}
