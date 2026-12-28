package org.leanbitlab.files2.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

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
    bg = Color(0xFF121212),
    surface = Color(0xFF1B1B1B),
    surfaceRaised = Color(0xFF252525),
    surfaceSubtle = Color(0xFF303030),
    ink = Color(0xFFF0F0F0),
    inkMuted = Color(0xFFA0A0A0),
    inkFaint = Color(0xFF707070),
    hairline = Color(0xFF2A2A2A),
    inverseBg = Color(0xFFEAEAEA),
    inverseInk = Color(0xFF121212),
    scrim = Color(0x8F000000),
    hatch = Color(0xFF242424),
    isDark = true,
)

object PaperInkType {
    val display = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Normal)
    val title = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
    val bodyStrong = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    val meta = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
    // File contents, line numbers and hex, where columns must line up.
    val code = meta.copy(fontFamily = FontFamily.Monospace)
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

/** One fade for every disabled control. */
const val PaperInkDisabledAlpha = 0.4f

/** Two shadow levels: floating bars, strips and chips; dialogs, menus and banners. */
object PaperInkElevation {
    val bar = 6.dp
    val overlay = 10.dp
}

/** One enter and one exit duration for every transition. */
object PaperInkMotion {
    const val EnterMs = 160
    const val ExitMs = 140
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

private data class PaperInkIndication(private val pressColor: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return PaperInkIndicationNode(interactionSource, pressColor)
    }
}

private class PaperInkIndicationNode(
    private val interactionSource: InteractionSource,
    private val pressColor: Color,
) : Modifier.Node(), DrawModifierNode {
    private var isPressed = false

    override fun onAttach() {
        coroutineScope.launch {
            var pressCount = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressCount++
                    is PressInteraction.Release,
                    is PressInteraction.Cancel,
                    -> pressCount = (pressCount - 1).coerceAtLeast(0)
                }
                val next = pressCount > 0
                if (next != isPressed) {
                    isPressed = next
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (isPressed) {
            drawRect(color = pressColor)
        }
    }
}

val LocalPaperInkColors = staticCompositionLocalOf { LightPalette }

/** True when the window is under 480 dp tall (phone landscape, split screen): bars and buttons shrink to leave room for the list. */
val LocalCompactHeight = staticCompositionLocalOf { false }

@Composable
fun barDp(regular: Dp, compact: Dp): Dp = if (LocalCompactHeight.current) compact else regular

@Composable
fun PaperInkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkPalette else LightPalette
    CompositionLocalProvider(
        LocalPaperInkColors provides colors,
        LocalCompactHeight provides (LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP),
        LocalIndication provides PaperInkIndication(colors.ink.copy(alpha = 0.06f)),
        content = content,
    )
}

private const val COMPACT_HEIGHT_DP = 480
