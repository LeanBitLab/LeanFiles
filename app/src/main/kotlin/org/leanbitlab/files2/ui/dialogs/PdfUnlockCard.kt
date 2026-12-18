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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.leanbitlab.files2.data.model.PdfViewerState
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkDisabledAlpha
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun PdfUnlockCard(
    state: PdfViewerState,
    onUnlock: (String) -> Unit,
    onOpenExternal: () -> Unit,
) {
    val colors = LocalPaperInkColors.current
    val btnPal = FileCategoryColors.uiAccentPalette(colors.isDark)
    var password by remember(state.path) { mutableStateOf("") }
    var showPassword by remember(state.path) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val canSubmit = password.isNotEmpty() && !state.unlocking

    Column(
        modifier = Modifier
            .padding(24.dp)
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .background(colors.surface, PaperInkShapes.dialog)
            .border(1.dp, colors.hairline, PaperInkShapes.dialog)
            .padding(20.dp),
    ) {
        BasicText("PASSWORD REQUIRED", style = PaperInkType.label.copy(color = colors.ink))
        Spacer(Modifier.height(4.dp))
        BasicText(
            text = state.name,
            style = PaperInkType.meta.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .background(colors.surfaceRaised, PaperInkShapes.button)
                .border(1.dp, colors.hairline, PaperInkShapes.button)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (password.isEmpty()) {
                    BasicText("Enter PDF password", style = PaperInkType.body.copy(color = colors.inkMuted))
                }
                BasicTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .semantics { contentDescription = "PDF password" },
                    textStyle = PaperInkType.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    singleLine = true,
                    enabled = !state.unlocking,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canSubmit) onUnlock(password) }),
                )
            }
            Box(
                modifier = Modifier
                    .clip(PaperInkShapes.button)
                    .clickable(role = Role.Button) { showPassword = !showPassword }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                BasicText(
                    text = if (showPassword) "HIDE" else "SHOW",
                    style = PaperInkType.meta.copy(color = colors.inkMuted),
                )
            }
        }
        val pwErr = state.passwordError
        if (pwErr != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(pwErr, style = PaperInkType.meta.copy(color = colors.ink))
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(PaperInkShapes.button)
                    .border(1.dp, colors.hairline, PaperInkShapes.button)
                    .clickable(role = Role.Button, onClick = onOpenExternal)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("OPEN EXTERNALLY", style = PaperInkType.meta.copy(color = colors.inkMuted))
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(PaperInkShapes.button)
                    .alpha(if (canSubmit) 1f else PaperInkDisabledAlpha)
                    .background(btnPal.bg)
                    .clickable(enabled = canSubmit, role = Role.Button) { onUnlock(password) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (state.unlocking) "UNLOCKING" else "UNLOCK",
                    style = PaperInkType.label.copy(color = btnPal.text),
                )
            }
        }
    }
    LaunchedEffect(state.path, state.isEncrypted) {
        if (state.isEncrypted) runCatching { focusRequester.requestFocus() }
    }
}
