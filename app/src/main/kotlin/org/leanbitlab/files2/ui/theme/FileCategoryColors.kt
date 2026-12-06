package org.leanbitlab.files2.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import org.leanbitlab.files2.data.model.FileCategory

@Immutable
data class CategoryPalette(
    val bg: Color,
    val border: Color,
    val text: Color,
)

object FileCategoryColors {

    // Light Theme Palettes: Soft pastel backgrounds, crisp muted borders, high-contrast ink
    private val LIGHT_IMAGES = CategoryPalette(
        bg = Color(0xFFE2F0D9),
        border = Color(0xFF88A890),
        text = Color(0xFF1E3A25),
    )
    private val LIGHT_VIDEO = CategoryPalette(
        bg = Color(0xFFFCE4D6),
        border = Color(0xFFD68A82),
        text = Color(0xFF4A201C),
    )
    private val LIGHT_AUDIO = CategoryPalette(
        bg = Color(0xFFEADDF7),
        border = Color(0xFFA38EC4),
        text = Color(0xFF321F4B),
    )
    private val LIGHT_DOCUMENTS = CategoryPalette(
        bg = Color(0xFFDDEBF7),
        border = Color(0xFF7D9BC4),
        text = Color(0xFF1B3454),
    )
    private val LIGHT_ARCHIVES = CategoryPalette(
        bg = Color(0xFFFFF2CC),
        border = Color(0xFFC8A367),
        text = Color(0xFF473611),
    )
    private val LIGHT_APPS = CategoryPalette(
        bg = Color(0xFFFDE2D2),
        border = Color(0xFFDC946E),
        text = Color(0xFF4D2612),
    )
    private val LIGHT_CODE = CategoryPalette(
        bg = Color(0xFFD7EFEA),
        border = Color(0xFF6FAFA6),
        text = Color(0xFF133E39),
    )
    private val LIGHT_OTHER = CategoryPalette(
        bg = Color(0xFFEFEFEF),
        border = Color(0xFFB5B5B5),
        text = Color(0xFF2A2A2A),
    )
    private val LIGHT_FOLDER = CategoryPalette(
        bg = Color(0xFFF9F0D9),
        border = Color(0xFFC7B280),
        text = Color(0xFF3D3118),
    )

    // Dark Theme Palettes: Muted dark-tinted backgrounds, soft accents, bright legible ink
    private val DARK_IMAGES = CategoryPalette(
        bg = Color(0xFF1E2E21),
        border = Color(0xFF4E7856),
        text = Color(0xFFBCE3C2),
    )
    private val DARK_VIDEO = CategoryPalette(
        bg = Color(0xFF331F1E),
        border = Color(0xFF8F544F),
        text = Color(0xFFF2BCB7),
    )
    private val DARK_AUDIO = CategoryPalette(
        bg = Color(0xFF281F36),
        border = Color(0xFF785E9E),
        text = Color(0xFFDEC7F7),
    )
    private val DARK_DOCUMENTS = CategoryPalette(
        bg = Color(0xFF1C2736),
        border = Color(0xFF526F96),
        text = Color(0xFFBDD7F5),
    )
    private val DARK_ARCHIVES = CategoryPalette(
        bg = Color(0xFF302717),
        border = Color(0xFF8A7346),
        text = Color(0xFFEBD8A9),
    )
    private val DARK_APPS = CategoryPalette(
        bg = Color(0xFF332217),
        border = Color(0xFF915F41),
        text = Color(0xFFF2C8B1),
    )
    private val DARK_CODE = CategoryPalette(
        bg = Color(0xFF192E2B),
        border = Color(0xFF4F7E77),
        text = Color(0xFFB7E4DD),
    )
    private val DARK_OTHER = CategoryPalette(
        bg = Color(0xFF242424),
        border = Color(0xFF5E5E5E),
        text = Color(0xFFD1D1D1),
    )
    private val DARK_UI_ACCENT = CategoryPalette(
        bg = Color(0xFF3A3218),
        border = Color(0xFFA08A3C),
        text = Color(0xFFF5E6A8),
    )
    private val LIGHT_UI_ACCENT = CategoryPalette(
        bg = Color(0xFFFAEBA3),
        border = Color(0xFFCDAA3F),
        text = Color(0xFF4A3A0C),
    )
    private val DARK_FOLDER = CategoryPalette(
        bg = Color(0xFF2D2619),
        border = Color(0xFF7D6A45),
        text = Color(0xFFE6D5B3),
    )

    fun paletteFor(category: FileCategory, isDark: Boolean): CategoryPalette {
        return if (isDark) {
            when (category) {
                FileCategory.IMAGES -> DARK_IMAGES
                FileCategory.VIDEO -> DARK_VIDEO
                FileCategory.AUDIO -> DARK_AUDIO
                FileCategory.DOCUMENTS -> DARK_DOCUMENTS
                FileCategory.ARCHIVES -> DARK_ARCHIVES
                FileCategory.APPS -> DARK_APPS
                FileCategory.CODE -> DARK_CODE
                FileCategory.OTHER -> DARK_OTHER
            }
        } else {
            when (category) {
                FileCategory.IMAGES -> LIGHT_IMAGES
                FileCategory.VIDEO -> LIGHT_VIDEO
                FileCategory.AUDIO -> LIGHT_AUDIO
                FileCategory.DOCUMENTS -> LIGHT_DOCUMENTS
                FileCategory.ARCHIVES -> LIGHT_ARCHIVES
                FileCategory.APPS -> LIGHT_APPS
                FileCategory.CODE -> LIGHT_CODE
                FileCategory.OTHER -> LIGHT_OTHER
            }
        }
    }

    fun folderPalette(isDark: Boolean): CategoryPalette = if (isDark) DARK_FOLDER else LIGHT_FOLDER

    fun uiAccentPalette(isDark: Boolean): CategoryPalette = if (isDark) DARK_UI_ACCENT else LIGHT_UI_ACCENT

    fun iconStroke(palette: CategoryPalette, isDark: Boolean): Color = if (isDark) palette.text else palette.border

    fun closeStroke(isDark: Boolean): Color = iconStroke(paletteFor(FileCategory.VIDEO, isDark), isDark)
}
