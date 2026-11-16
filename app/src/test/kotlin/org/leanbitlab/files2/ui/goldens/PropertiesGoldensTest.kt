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
import org.leanbitlab.files2.data.model.DirectoryStats
import org.leanbitlab.files2.data.model.ExifSummary
import org.leanbitlab.files2.data.model.FileProperties
import org.leanbitlab.files2.ui.dialogs.PropertiesDialog
import org.leanbitlab.files2.ui.state.PropertiesUiState
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PropertiesGoldensTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val sampleFileProps = FileProperties(
        path = "/storage/emulated/0/DCIM/Camera/IMG_20261116_142010.jpg",
        displayName = "IMG_20261116_142010.jpg",
        isDir = false,
        isSymlink = false,
        hasExif = true,
        sizeBytes = 4_194_304L,
        allocatedBytes = 4_198_400L,
        uid = 1000,
        gid = 1000,
        mtimeSec = 1763300000L,
        atimeSec = 1763300000L,
        ctimeSec = 1763300000L,
        modeOctal = "0644",
        symlinkTarget = "",
        mimeType = "image/jpeg",
        isSaf = false,
    )

    private val sampleExif = ExifSummary(
        cameraModel = "Google Pixel 8",
        dimensions = "4032 x 3024",
        dateTime = "2026:11:16 14:20:10",
        iso = "ISO 100",
        exposureTime = "1/250s",
        fNumber = "f/1.68",
        focalLength = "6.9mm",
        gpsCoordinates = "37.42200, -122.08400",
    )

    private val sampleFileState = PropertiesUiState(
        isLoading = false,
        properties = sampleFileProps,
        hash = "af1349b9f5f9a1a6a0404dea36dcc9499bcb25c9adc112b7cc9a93cae41f3262",
        isHashLoading = false,
        exif = sampleExif,
    )

    private val sampleDirProps = FileProperties(
        path = "/storage/emulated/0/Documents",
        displayName = "Documents",
        isDir = true,
        isSymlink = false,
        hasExif = false,
        sizeBytes = 4096L,
        allocatedBytes = 4096L,
        uid = 1000,
        gid = 1000,
        mtimeSec = 1763300000L,
        atimeSec = 1763300000L,
        ctimeSec = 1763300000L,
        modeOctal = "0755",
        symlinkTarget = "",
        mimeType = "inode/directory",
        isSaf = false,
    )

    private val sampleDirStats = DirectoryStats(
        totalBytes = 157_286_400L,
        fileCount = 142L,
        dirCount = 18L,
    )

    private val sampleDirState = PropertiesUiState(
        isLoading = false,
        properties = sampleDirProps,
        dirStats = sampleDirStats,
        isDirStatsLoading = false,
    )

    private fun renderDialog(
        fileName: String,
        state: PropertiesUiState,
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
                        PropertiesDialog(
                            state = state,
                            onDismiss = {},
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

    // 1. File Properties Variants
    @Test fun properties_file_light() = renderDialog("properties_file_light", sampleFileState)
    @Test fun properties_file_dark() = renderDialog("properties_file_dark", sampleFileState, isDark = true)
    @Test fun properties_file_font200() = renderDialog("properties_file_font200", sampleFileState, fontScale = 2.0f)
    @Test fun properties_file_rtl() = renderDialog("properties_file_rtl", sampleFileState, isRtl = true)

    // 2. Directory Properties Variants
    @Test fun properties_dir_light() = renderDialog("properties_dir_light", sampleDirState)
    @Test fun properties_dir_dark() = renderDialog("properties_dir_dark", sampleDirState, isDark = true)
    @Test fun properties_dir_font200() = renderDialog("properties_dir_font200", sampleDirState, fontScale = 2.0f)
    @Test fun properties_dir_rtl() = renderDialog("properties_dir_rtl", sampleDirState, isRtl = true)
}
