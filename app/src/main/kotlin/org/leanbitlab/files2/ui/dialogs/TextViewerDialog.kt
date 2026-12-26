package org.leanbitlab.files2.ui.dialogs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.TextViewerState
import org.leanbitlab.files2.data.repo.TextPager
import org.leanbitlab.files2.ui.state.TextViewerController
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun TextViewerDialog(
    state: TextViewerState,
    controller: TextViewerController,
    onDismiss: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    var showDiscardDialog by remember { mutableStateOf(false) }
    /** Discarding from the VIEW toggle goes back to reading; from close it leaves the viewer. */
    var discardCloses by remember { mutableStateOf(true) }
    val tryDismiss = {
        if (state.isEditing && state.isModified) {
            discardCloses = true
            showDiscardDialog = true
        } else {
            onDismiss()
        }
    }
    val keepEditing = {
        showDiscardDialog = false
        controller.answerHeld(discard = false)
    }
    val asking = showDiscardDialog || state.discardAsked
    BackHandler(onBack = { if (asking) keepEditing() else tryDismiss() })
    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bg)
                .statusBarsPadding()
                .imePadding(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val error = state.error
                when {
                    error != null && !state.isEditing -> CenteredNote("Cannot open file: $error")
                    !state.isEditing && state.loading && state.lines.isEmpty() && state.hexBytes == null -> CenteredNote("LOADING...")
                    state.isEditing -> Column(modifier = Modifier.fillMaxSize()) {
                        if (error != null) {
                            BasicText(error, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), PaperInkType.meta.copy(color = colors.ink))
                        }
                        EditorContent(state.editorText, controller::updateEditorText)
                    }
                    state.hexMode -> HexContent(state, listState)
                    else -> TextContent(state, listState)
                }
            }
            TextViewerBottomBar(
                state = state,
                onDismiss = tryDismiss,
                onToggleHex = controller::toggleHex,
                onToggleEdit = {
                    if (state.isEditing && state.isModified) {
                        discardCloses = false
                        showDiscardDialog = true
                    } else {
                        controller.toggleEdit()
                    }
                },
                onSave = { controller.saveText() },
                onPrev = controller::previousPage,
                onNext = controller::nextPage,
            )
        }

        if (asking) {
            DiscardConfirmOverlay(
                onKeep = keepEditing,
                onDiscard = {
                    showDiscardDialog = false
                    if (state.discardAsked) return@DiscardConfirmOverlay controller.answerHeld(discard = true)
                    if (state.isEditing) controller.toggleEdit(false)
                    if (discardCloses) onDismiss()
                },
            )
        }
    }
}

@Composable
private fun EditorContent(
    text: String,
    onTextChange: (String) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val scrollState = rememberScrollState()

    BasicTextField(
        value = text,
        onValueChange = onTextChange,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        textStyle = PaperInkType.body.copy(
            color = colors.ink,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        ),
        cursorBrush = SolidColor(colors.ink),
    )
}

@Composable
private fun DiscardConfirmOverlay(
    onKeep: () -> Unit,
    onDiscard: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val discardPal = FileCategoryColors.paletteFor(FileCategory.VIDEO, colors.isDark)
    val keepPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onKeep,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(280.dp)
                .clip(PaperInkShapes.dialog)
                .background(colors.surface, PaperInkShapes.dialog)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = false,
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            BasicText("DISCARD EDITS?", style = PaperInkType.title.copy(color = colors.ink))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(
                "You have unsaved changes that will be lost.",
                style = PaperInkType.body.copy(color = colors.inkMuted),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier
                        .clip(PaperInkShapes.button)
                        .background(discardPal.bg, PaperInkShapes.button)
                        .clickable(onClick = onDiscard)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicText("DISCARD", style = PaperInkType.label.copy(color = discardPal.text))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(PaperInkShapes.button)
                        .background(keepPal.bg, PaperInkShapes.button)
                        .clickable(onClick = onKeep)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    BasicText("KEEP", style = PaperInkType.label.copy(color = keepPal.text))
                }
            }
        }
    }
}

@Composable
private fun CenteredNote(text: String) {
    val colors = LocalPaperInkColors.current
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        BasicText(text = text, style = PaperInkType.body.copy(color = colors.inkMuted))
    }
}

/** Scrolls to the top of a new page, or to its end when it was reached with Prev. */
@Composable
private fun PageScrollEffect(state: TextViewerState, listState: LazyListState, itemCount: Int) {
    LaunchedEffect(state.pageOffset, state.hexMode, state.loading, itemCount) {
        if (!state.loading) listState.scrollToItem(if (state.anchorEnd) maxOf(itemCount - 1, 0) else 0)
    }
}

@Composable
private fun TextContent(state: TextViewerState, listState: LazyListState) {
    val colors = LocalPaperInkColors.current
    val digits = state.nextFirstLine.toString().length
    val blank = " ".repeat(digits)
    val lines = state.lines
    PageScrollEffect(state, listState, lines.size)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        items(count = lines.size) { i ->
            val line = lines[i]
            Row(modifier = Modifier.fillMaxWidth()) {
                BasicText(
                    text = line.number?.toString()?.padStart(digits) ?: blank,
                    style = PaperInkType.meta.copy(color = colors.inkFaint),
                )
                Spacer(modifier = Modifier.width(10.dp))
                BasicText(
                    text = line.text,
                    style = PaperInkType.meta.copy(color = colors.ink),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HexContent(state: TextViewerState, listState: LazyListState) {
    val colors = LocalPaperInkColors.current
    val page = state.hexBytes ?: return
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val bytesPerRow = if (maxWidth >= 600.dp) 16 else 8
        val rows = TextPager.hexRowCount(page.length, bytesPerRow)
        val style = PaperInkType.meta.copy(color = colors.ink, fontSize = 12.sp, lineHeight = 17.sp)
        PageScrollEffect(state, listState, rows)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            items(count = rows) { row ->
                BasicText(
                    text = TextPager.hexRow(page.bytes, page.length, row, bytesPerRow, state.pageOffset),
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}
