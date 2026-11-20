package org.leanbitlab.files2.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.repo.BatchRenamer
import org.leanbitlab.files2.data.repo.CaseMode
import org.leanbitlab.files2.data.repo.RenamePlan
import org.leanbitlab.files2.data.repo.RenamePreview
import org.leanbitlab.files2.data.repo.RenameRule
import org.leanbitlab.files2.data.repo.RenameSource
import org.leanbitlab.files2.data.repo.RenameStatus
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun BatchRenameDialog(
    sources: List<RenameSource>,
    existingLower: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (RenamePlan) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var ignoreCase by remember { mutableStateOf(false) }
    var template by remember { mutableStateOf("{name}") }
    var start by remember { mutableStateOf("1") }
    var caseMode by remember { mutableStateOf(CaseMode.KEEP) }
    val rule = RenameRule(find, replace, useRegex, ignoreCase, template, start.toIntOrNull() ?: 1, caseMode)
    val plan = remember(rule, sources, existingLower) { BatchRenamer.plan(sources, rule, existingLower) }

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.ink, PaperInkShapes.dialog)
                .background(colors.surface, PaperInkShapes.dialog)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            BasicText("BATCH RENAME · ${sources.size} ITEMS", style = PaperInkType.label.copy(color = colors.ink))
            Spacer(modifier = Modifier.height(12.dp))
            LabeledField("FIND", find) { find = it }
            LabeledField("REPLACE WITH", replace) { replace = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleChip("REGEX", useRegex) { useRegex = it }
                ToggleChip("IGNORE CASE", ignoreCase) { ignoreCase = it }
                ToggleChip("CASE · ${caseLabel(caseMode)}", caseMode != CaseMode.KEEP) {
                    caseMode = CaseMode.entries[(caseMode.ordinal + 1) % CaseMode.entries.size]
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Box(modifier = Modifier.weight(1f)) { LabeledField("TEMPLATE", template) { template = it } }
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.width(72.dp)) {
                    LabeledField("START", start, KeyboardType.Number) { v -> start = v.filter { it.isDigit() }.take(6) }
                }
            }
            BasicText("{name} {ext} {n} {nn} {nnn}", style = PaperInkType.meta.copy(color = colors.inkFaint))
            Spacer(modifier = Modifier.height(12.dp))
            val summary = plan.error ?: "${plan.changeCount} TO RENAME · ${plan.blockedCount} BLOCKED"
            BasicText(summary, style = PaperInkType.meta.copy(color = if (plan.error != null || plan.blockedCount > 0) colors.ink else colors.inkMuted))
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .border(1.dp, colors.hairline, PaperInkShapes.button),
            ) {
                items(plan.items, key = { it.id }) { PreviewRow(it) }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ActionButton(label = "CANCEL", filled = false, enabled = true, onClick = onDismiss)
                Spacer(modifier = Modifier.width(10.dp))
                ActionButton(label = "RENAME ${plan.changeCount}", filled = true, enabled = plan.canApply) { onConfirm(plan) }
            }
        }
    }
}

private fun caseLabel(mode: CaseMode): String = when (mode) {
    CaseMode.KEEP -> "KEEP"
    CaseMode.LOWER -> "lower"
    CaseMode.UPPER -> "UPPER"
    CaseMode.TITLE -> "Title"
}

private fun statusTag(status: RenameStatus): String = when (status) {
    RenameStatus.UNCHANGED -> "="
    RenameStatus.OK -> "→"
    RenameStatus.INVALID -> "INVALID"
    RenameStatus.DUPLICATE -> "DUPLICATE"
    RenameStatus.EXISTS -> "EXISTS"
}

@Composable
private fun PreviewRow(p: RenamePreview) {
    val colors = LocalPaperInkColors.current
    val blocked = p.status != RenameStatus.OK && p.status != RenameStatus.UNCHANGED
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        BasicText(p.oldName, style = PaperInkType.meta.copy(color = colors.inkFaint), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                p.newName,
                modifier = Modifier.weight(1f),
                style = PaperInkType.meta.copy(color = if (p.status == RenameStatus.UNCHANGED) colors.inkMuted else colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicText(statusTag(p.status), style = PaperInkType.label.copy(color = if (blocked) colors.ink else colors.inkMuted))
        }
    }
}

@Composable
private fun LabeledField(
    label: String,
    value: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        BasicText(label, style = PaperInkType.meta.copy(color = colors.inkMuted))
        Spacer(modifier = Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .border(1.dp, colors.hairline, PaperInkShapes.button)
                .background(colors.bg, PaperInkShapes.button)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            textStyle = PaperInkType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false),
        )
    }
}

@Composable
private fun ToggleChip(label: String, on: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = if (on) Modifier.background(colors.inverseBg, PaperInkShapes.button) else Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .then(mod)
            .toggleable(value = on, role = Role.Switch, onValueChange = onToggle)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(label, style = PaperInkType.label.copy(color = if (on) colors.inverseInk else colors.ink))
    }
}

@Composable
private fun ActionButton(label: String, filled: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val mod = when {
        filled && enabled -> Modifier.background(colors.inverseBg, PaperInkShapes.button)
        else -> Modifier.border(1.dp, colors.hairline, PaperInkShapes.button)
    }
    val textColor = when {
        !enabled -> colors.inkFaint
        filled -> colors.inverseInk
        else -> colors.ink
    }
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .then(mod)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = label, style = PaperInkType.label.copy(color = textColor))
    }
}
