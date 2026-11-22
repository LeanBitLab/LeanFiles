package org.leanbitlab.files2.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Immutable
data class PaperInkColors(
    val bg: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val surfaceSubtle: Color = surfaceRaised,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val hairline: Color,
    val inverseBg: Color,
    val inverseInk: Color,
    val scrim: Color,
    val hatch: Color,
    val isDark: Boolean,
)

private val LightPalette = PaperInkColors(
    bg = Color(0xFFF6F7F9),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFECEEF2),
    surfaceSubtle = Color(0xFFE2E5EB),
    ink = Color(0xFF14161A),
    inkMuted = Color(0xFF686E78),
    inkFaint = Color(0xFF9CA2AE),
    hairline = Color(0xFFE2E5EB),
    inverseBg = Color(0xFF1E2127),
    inverseInk = Color(0xFFFFFFFF),
    scrim = Color(0x520A0A0A),
    hatch = Color(0xFFECEEF2),
    isDark = false,
)

private val DarkPalette = PaperInkColors(
    bg = Color(0xFF101216),
    surface = Color(0xFF181B20),
    surfaceRaised = Color(0xFF22262E),
    surfaceSubtle = Color(0xFF2D323C),
    ink = Color(0xFFF0F2F5),
    inkMuted = Color(0xFF9EA5B0),
    inkFaint = Color(0xFF6B7280),
    hairline = Color(0xFF262A33),
    inverseBg = Color(0xFFE8EAEE),
    inverseInk = Color(0xFF101216),
    scrim = Color(0x8F000000),
    hatch = Color(0xFF22262E),
    isDark = true,
)

object PaperInkType {
    val display = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Normal)
    val title = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
    val bodyStrong = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    val meta = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
    val label = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.10.em, fontWeight = FontWeight.Medium)
}

object PaperInkShapes {
    val row: Shape = RectangleShape
    val chip: Shape = RoundedCornerShape(8.dp)
    val button: Shape = RoundedCornerShape(12.dp)
    val dialog: Shape = RoundedCornerShape(20.dp)
    val sheetTop: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val pill: Shape = RoundedCornerShape(percent = 50)
    val bar: Shape = RoundedCornerShape(18.dp)
}

enum class ThemeChoice {
    SYSTEM,
    DARK,
    LIGHT;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        DARK -> true
        LIGHT -> false
    }
}

private object NoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return object : Modifier.Node() {}
    }
    override fun hashCode(): Int = -1
    override fun equals(other: Any?): Boolean = other === this
}

val LocalPaperInkColors = staticCompositionLocalOf { LightPalette }

@Composable
fun PaperInkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkPalette else LightPalette
    CompositionLocalProvider(
        LocalPaperInkColors provides colors,
        LocalIndication provides NoIndication,
        content = content,
    )
}
