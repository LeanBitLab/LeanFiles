package org.leanbitlab.files2.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.state.DualPaneController
import org.leanbitlab.files2.ui.state.PaneState
import org.leanbitlab.files2.ui.state.PathCrumb
import org.leanbitlab.files2.ui.state.RowDecoder
import org.leanbitlab.files2.ui.state.ViewMode
import org.leanbitlab.files2.ui.state.joinPath
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

/**
 * Two panes split by a draggable hairline. The active pane renders [activeBody] (the full listing);
 * the passive pane browses folders or Home on its own, and tapping a file or its header moves focus to it.
 */
@Composable
fun DualPaneBody(
    model: DirScreenModel,
    activeCrumbs: List<PathCrumb>,
    activeBody: @Composable () -> Unit,
) {
    val activeState by model.state.collectAsState()
    val pane by model.dualPane.pane.collectAsState()
    val activeOnLeft by model.dualPane.activeOnLeft.collectAsState()
    val volumes by model.navigationController.volumes.collectAsState()
    var fraction by rememberSaveable { mutableFloatStateOf(0.5f) }
    var widthPx by remember { mutableIntStateOf(1) }
    val dragState = remember { DualPaneDragState() }
    dragState.activeOnLeft = activeOnLeft
    dragState.activePath = activeState.currentPathDisplay
    dragState.passivePath = pane.pathBytes.decodeToString()

    val active: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize()) {
            PaneHeader(activeCrumbs, active = true, volumes, model::navigateToPath, onUp = { model.navigateUp() }, onFocus = {})
            Box(Modifier.weight(1f).fillMaxWidth()) { activeBody() }
        }
    }
    val passive: @Composable () -> Unit = { PassivePane(model, pane, dragState) }

    CompositionLocalProvider(LocalDualPaneDrag provides dragState) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { dragState.rootOffset = it.positionInRoot() },
        ) {
            Row(Modifier.fillMaxSize().onSizeChanged { widthPx = it.width.coerceAtLeast(1) }) {
                PaneSlot(
                    modifier = Modifier
                        .weight(fraction)
                        .fillMaxHeight()
                        .onGloballyPositioned { dragState.leftBounds = it.boundsInRoot() },
                    isLeft = true,
                    dragState = dragState,
                ) { if (activeOnLeft) active() else passive() }
                PaneDivider { dx -> fraction = (fraction + dx / widthPx).coerceIn(MIN_FRACTION, 1f - MIN_FRACTION) }
                PaneSlot(
                    modifier = Modifier
                        .weight(1f - fraction)
                        .fillMaxHeight()
                        .onGloballyPositioned { dragState.rightBounds = it.boundsInRoot() },
                    isLeft = false,
                    dragState = dragState,
                ) { if (activeOnLeft) passive() else active() }
            }
            DualPaneDragOverlay(dragState)
            dragState.pendingDrop?.let { drop ->
                DualPaneDropDialog(
                    drop = drop,
                    onCopy = {
                        dragState.pendingDrop = null
                        model.dualPane.transferItems(isCut = false, drop.pairs, drop.sizes, model::reload)
                    },
                    onMove = {
                        dragState.pendingDrop = null
                        model.dualPane.transferItems(isCut = true, drop.pairs, drop.sizes, model::reload)
                    },
                    onDismiss = { dragState.pendingDrop = null },
                )
            }
        }
    }
}

@Composable
private fun PaneSlot(
    modifier: Modifier,
    isLeft: Boolean,
    dragState: DualPaneDragState,
    content: @Composable () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val highlighted = dragState.isTargetHighlighted(isLeft)
    val allowed = dragState.canDropOn(isLeft)
    val pal = FileCategoryColors.uiAccentPalette(colors.isDark)
    val borderMod = if (highlighted) Modifier.border(2.dp, if (allowed) pal.border else colors.inkFaint) else Modifier
    Box(modifier = modifier.then(borderMod)) {
        content()
        if (highlighted) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp)
                    .background(if (allowed) pal.bg else colors.surfaceRaised, PaperInkShapes.chip)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                BasicText(
                    if (allowed) "DROP TO COPY / MOVE" else "CANNOT DROP HERE",
                    style = PaperInkType.label.copy(color = if (allowed) pal.text else colors.inkMuted),
                )
            }
        }
    }
}

@Composable
private fun PassivePane(model: DirScreenModel, pane: PaneState, dragState: DualPaneDragState) {
    val colors = LocalPaperInkColors.current
    val paneDisplay = pane.pathBytes.decodeToString()
    val isHome = paneDisplay == "home:"
    val isVirtual = DualPaneController.isVirtualPath(paneDisplay)
    val volumes by model.navigationController.volumes.collectAsState()
    val bookmarks by model.navigationController.bookmarks.collectAsState()
    val homeOverview by model.homeRepository.overview.collectAsState()
    // Same row style as the active pane so rows do not change shape when focus moves; this pane has no grid.
    val rowMode = model.state.collectAsState().value.viewMode.let { if (it == ViewMode.GRID) ViewMode.LIST else it }

    // Navigating in the second pane also moves focus to it, so Back, tabs and the toolbar act on what you just opened.
    fun focusAfter(action: () -> Unit) { action(); model.focusOtherPane() }

    Column(Modifier.fillMaxSize().background(colors.bg)) {
        PaneHeader(
            pane.crumbs, active = false, volumes,
            onNavigatePath = { path -> focusAfter { model.dualPane.load(path.encodeToByteArray()) } },
            onUp = { focusAfter(model.dualPane::navigateUp) },
            onFocus = model::focusOtherPane,
        )
        val snap = pane.snapshot
        val error = pane.errorMessage
        when {
            isHome -> HomePage(
                overview = homeOverview,
                volumes = volumes,
                bookmarks = bookmarks,
                rootPath = volumes.firstOrNull { it.isAvailable }?.path ?: "/storage/emulated/0",
                onOpenCategory = { cat -> focusAfter { model.dualPane.load("home:cat/${cat.routeKey}".encodeToByteArray()) } },
                onOpenPath = { path -> focusAfter { model.dualPane.load(path.encodeToByteArray()) } },
            )
            error != null -> PaneNote(error)
            snap == null -> PaneNote("READING DIRECTORY")
            snap.count == 0 -> PaneNote("EMPTY FOLDER")
            else -> key(pane.pathBytes.contentHashCode()) {
                LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState()) {
                    items(count = snap.count, key = { row -> snap.id(row) }) { row ->
                        val item = remember(snap, row) { RowDecoder.decode(row, snap) }
                        val dragMod = if (!isVirtual) {
                            Modifier.dualPaneDraggable(dragState, fromActivePane = false, key = snap.id(row)) {
                                listOf(item.name to joinPath(pane.pathBytes, snap.rawNameBytes(row))) to listOf(snap.size(row))
                            }
                        } else {
                            Modifier
                        }
                        DirectoryRow(
                            item = item,
                            permRev = snap.permRev,
                            isSelected = false,
                            onClick = { if (item.isDir) focusAfter { model.dualPane.openDirectory(row) } else model.focusOtherPane() },
                            onLongClick = model::focusOtherPane,
                            mode = rowMode,
                            modifier = dragMod,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaneHeader(
    crumbs: List<PathCrumb>,
    active: Boolean,
    volumes: List<StorageVolume>,
    onNavigatePath: (String) -> Unit,
    onUp: () -> Unit,
    onFocus: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    // Focus is marked softly: a raised surface and a thin accent line, not a coloured fill.
    val accent = FileCategoryColors.uiAccentPalette(colors.isDark).text
    Column(Modifier.fillMaxWidth().background(if (active) colors.surfaceRaised else colors.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clickable(enabled = !active, role = Role.Button, onClickLabel = "Focus this pane", onClick = onFocus),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaneVolumeButton(colors.ink, volumes, onNavigatePath)
            BreadcrumbTrail(
                crumbs = crumbs,
                fallbackPath = crumbs.lastOrNull()?.pathBytes?.decodeToString().orEmpty(),
                onNavigatePath = onNavigatePath,
                onNavigateUp = onUp,
                modifier = Modifier.weight(1f).padding(start = 6.dp, end = 10.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (active) accent else colors.surface))
    }
}

@Composable
private fun PaneDivider(onDrag: (Float) -> Unit) {
    val colors = LocalPaperInkColors.current
    Box(
        modifier = Modifier
            .width(12.dp)
            .fillMaxHeight()
            .draggable(orientation = Orientation.Horizontal, state = rememberDraggableState(onDrag)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.hairline))
        Box(Modifier.size(width = 4.dp, height = 32.dp).background(colors.inkFaint, PaperInkShapes.pill))
    }
}

@Composable
private fun PaneNote(text: String) {
    val colors = LocalPaperInkColors.current
    Box(Modifier.fillMaxSize().padding(16.dp)) {
        BasicText(text, style = PaperInkType.label.copy(color = colors.inkMuted))
    }
}

private const val MIN_FRACTION = 0.25f
