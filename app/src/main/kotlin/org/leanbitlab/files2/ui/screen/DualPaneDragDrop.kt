package org.leanbitlab.files2.ui.screen

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.leanbitlab.files2.ui.state.DualPaneController
import org.leanbitlab.files2.ui.state.joinPath
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType
import kotlin.math.roundToInt

data class PaneDragPayload(
    val label: String,
    val fromLeft: Boolean,
    val fromActivePane: Boolean,
    val items: List<Pair<String, ByteArray>>,
    val sizes: List<Long>,
    val pointerInRoot: Offset,
)

data class PendingPaneDrop(
    val label: String,
    val destDisplay: String,
    val pairs: List<Pair<String, String>>,
    val sizes: List<Long>,
)

@Stable
class DualPaneDragState {
    var activeDrag by mutableStateOf<PaneDragPayload?>(null)
    var pendingDrop by mutableStateOf<PendingPaneDrop?>(null)
    var leftBounds by mutableStateOf(Rect.Zero)
    var rightBounds by mutableStateOf(Rect.Zero)
    var rootOffset by mutableStateOf(Offset.Zero)
    var activeOnLeft by mutableStateOf(true)
    var activePath by mutableStateOf("")
    var passivePath by mutableStateOf("")

    fun startDrag(
        fromActivePane: Boolean,
        items: List<Pair<String, ByteArray>>,
        sizes: List<Long>,
        pointerInRoot: Offset,
    ) {
        if (items.isEmpty()) return
        val fromLeft = if (fromActivePane) activeOnLeft else !activeOnLeft
        val label = if (items.size == 1) items.first().first else "${items.size} items"
        activeDrag = PaneDragPayload(label, fromLeft, fromActivePane, items, sizes, pointerInRoot)
    }

    fun updatePointer(pointerInRoot: Offset) {
        activeDrag = activeDrag?.copy(pointerInRoot = pointerInRoot)
    }

    fun isTargetHighlighted(isLeftPane: Boolean): Boolean {
        val drag = activeDrag ?: return false
        if (drag.fromLeft == isLeftPane) return false
        val targetRect = if (isLeftPane) leftBounds else rightBounds
        return targetRect.contains(drag.pointerInRoot)
    }

    fun canDropOn(isLeftPane: Boolean): Boolean {
        val drag = activeDrag ?: return false
        if (drag.fromLeft == isLeftPane) return false
        val srcPath = if (drag.fromActivePane) activePath else passivePath
        val dstPath = if (drag.fromActivePane) passivePath else activePath
        return srcPath.isNotEmpty() && dstPath.isNotEmpty() &&
            srcPath != dstPath &&
            !DualPaneController.isVirtualPath(srcPath) &&
            !DualPaneController.isVirtualPath(dstPath)
    }

    fun finishDrag() {
        val drag = activeDrag ?: return
        val targetIsLeft = !drag.fromLeft
        val overTarget = isTargetHighlighted(targetIsLeft)
        activeDrag = null
        if (!overTarget) return
        val srcPath = if (drag.fromActivePane) activePath else passivePath
        val dstPath = if (drag.fromActivePane) passivePath else activePath
        if (srcPath.isEmpty() || dstPath.isEmpty() || srcPath == dstPath ||
            DualPaneController.isVirtualPath(srcPath) || DualPaneController.isVirtualPath(dstPath)
        ) return
        val dstBytes = dstPath.encodeToByteArray()
        val pairs = drag.items.map { (name, srcBytes) ->
            srcBytes.decodeToString() to joinPath(dstBytes, name.encodeToByteArray()).decodeToString()
        }
        pendingDrop = PendingPaneDrop(drag.label, dstPath.substringAfterLast('/').ifEmpty { dstPath }, pairs, drag.sizes)
    }

    fun cancelDrag() {
        activeDrag = null
    }
}

val LocalDualPaneDrag = staticCompositionLocalOf<DualPaneDragState?> { null }

@Composable
fun Modifier.dualPaneDraggable(
    dragState: DualPaneDragState?,
    fromActivePane: Boolean,
    key: Any,
    resolveItems: () -> Pair<List<Pair<String, ByteArray>>, List<Long>>,
): Modifier {
    if (dragState == null) return this
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentItems by rememberUpdatedState(resolveItems)
    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(dragState, fromActivePane, key) {
            detectHorizontalDragGestures(
                onDragStart = { offset ->
                    val (items, sizes) = currentItems()
                    val rootPt = coords?.takeIf { it.isAttached }?.localToRoot(offset) ?: offset
                    dragState.startDrag(fromActivePane, items, sizes, rootPt)
                },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    val rootPt = coords?.takeIf { it.isAttached }?.localToRoot(change.position) ?: change.position
                    dragState.updatePointer(rootPt)
                },
                onDragEnd = { dragState.finishDrag() },
                onDragCancel = { dragState.cancelDrag() },
            )
        }
}

@Composable
internal fun DualPaneDragOverlay(dragState: DualPaneDragState) {
    val drag = dragState.activeDrag ?: return
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val relX = (drag.pointerInRoot.x - dragState.rootOffset.x).roundToInt()
    val relY = (drag.pointerInRoot.y - dragState.rootOffset.y - 48f).roundToInt()
    Box(
        modifier = Modifier
            .offset { IntOffset(relX, relY) }
            .clip(PaperInkShapes.chip)
            .background(pal.bg)
            .border(1.dp, pal.border, PaperInkShapes.chip)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        BasicText(drag.label, style = PaperInkType.label.copy(color = pal.text))
    }
}

@Composable
internal fun DualPaneDropDialog(
    drop: PendingPaneDrop,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.uiAccentPalette(colors.isDark)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .clip(PaperInkShapes.dialog)
                .background(colors.bg)
                .padding(18.dp),
        ) {
            BasicText("TRANSFER TO ${drop.destDisplay.uppercase()}", style = PaperInkType.label.copy(color = colors.inkMuted))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText("${drop.label} -> ${drop.destDisplay}", style = PaperInkType.bodyStrong.copy(color = colors.ink))
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DropChoiceButton("CANCEL", colors.surfaceRaised, colors.ink, Modifier.weight(1f), onDismiss)
                DropChoiceButton("COPY", colors.surfaceRaised, colors.ink, Modifier.weight(1f), onCopy)
                DropChoiceButton("MOVE", pal.bg, pal.text, Modifier.weight(1f), onMove)
            }
        }
    }
}

@Composable
private fun DropChoiceButton(
    label: String,
    bg: androidx.compose.ui.graphics.Color,
    ink: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(PaperInkShapes.button)
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = ink))
    }
}
