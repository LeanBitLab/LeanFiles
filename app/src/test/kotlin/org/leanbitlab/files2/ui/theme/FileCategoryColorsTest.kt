package org.leanbitlab.files2.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leanbitlab.files2.data.model.FileCategory

class FileCategoryColorsTest {

    private fun channelToLinear(c: Float): Double {
        return if (c <= 0.04045f) (c / 12.92).toDouble() else Math.pow(((c + 0.055) / 1.055), 2.4)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = channelToLinear(color.red)
        val g = channelToLinear(color.green)
        val b = channelToLinear(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun contrastRatio(c1: Color, c2: Color): Double {
        val l1 = relativeLuminance(c1)
        val l2 = relativeLuminance(c2)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun allCategoriesHaveValidPalettesInLightAndDarkThemes() {
        for (isDark in listOf(false, true)) {
            for (category in FileCategory.values()) {
                val palette = FileCategoryColors.paletteFor(category, isDark)
                assertNotNull("Palette for $category (isDark=$isDark) must not be null", palette)
                assertTrue("Background must be opaque", palette.bg.alpha >= 0.99f)
                assertTrue("Border must be opaque", palette.border.alpha >= 0.99f)
                assertTrue("Text must be opaque", palette.text.alpha >= 0.99f)

                val ratio = contrastRatio(palette.text, palette.bg)
                assertTrue(
                    "Contrast ratio for $category (isDark=$isDark) was $ratio, must be >= 4.5",
                    ratio >= 4.5,
                )
            }
        }
    }

    @Test
    fun folderPaletteHasValidContrastInLightAndDarkThemes() {
        for (isDark in listOf(false, true)) {
            val folder = FileCategoryColors.folderPalette(isDark)
            assertTrue("Folder bg must be opaque", folder.bg.alpha >= 0.99f)
            assertTrue("Folder border must be opaque", folder.border.alpha >= 0.99f)
            assertTrue("Folder text must be opaque", folder.text.alpha >= 0.99f)

            val ratio = contrastRatio(folder.text, folder.bg)
            assertTrue("Folder contrast ratio (isDark=$isDark) was $ratio, must be >= 4.5", ratio >= 4.5)
        }
    }
}
