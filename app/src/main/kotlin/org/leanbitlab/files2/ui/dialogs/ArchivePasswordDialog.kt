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
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkShapes
import org.leanbitlab.files2.ui.theme.PaperInkType

@Composable
fun ArchivePasswordField(
    password: String,
    onPasswordChange: (String) -> Unit,
    placeholder: String,
    contentDescription: String,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onDone: () -> Unit = {},
) {
    val colors = LocalPaperInkColors.current
    var showPassword by remember { mutableStateOf(false) }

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
                BasicText(placeholder, style = PaperInkType.body.copy(color = colors.inkMuted))
            }
            val fieldMod = Modifier
                .fillMaxWidth()
                .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                .semantics { this.contentDescription = contentDescription }
            BasicTextField(
                value = password,
                onValueChange = onPasswordChange,
                modifier = fieldMod,
                textStyle = PaperInkType.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                singleLine = true,
                enabled = enabled,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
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
}

@Composable
fun ArchivePasswordDialog(
    archiveName: String,
    entryName: String,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onUnlock: (String) -> Unit,
) {
    val colors = LocalPaperInkColors.current
    var password by remember(archiveName, entryName) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val canSubmit = password.isNotEmpty()

    PaperInkModal(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, PaperInkShapes.dialog)
                .padding(20.dp),
        ) {
            BasicText("PASSWORD REQUIRED", style = PaperInkType.label.copy(color = colors.ink))
            Spacer(Modifier.height(4.dp))
            BasicText(
                text = "$archiveName · $entryName",
                style = PaperInkType.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            ArchivePasswordField(
                password = password,
                onPasswordChange = { password = it },
                placeholder = "Enter archive password",
                contentDescription = "Archive password",
                focusRequester = focusRequester,
                onDone = { if (canSubmit) onUnlock(password) },
            )
            if (errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                BasicText(errorMessage, style = PaperInkType.meta.copy(color = colors.ink))
            }
            Spacer(Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ArchiveModalButton(label = "CANCEL", filled = false, onClick = onDismiss)
                Spacer(Modifier.width(10.dp))
                ArchiveModalButton(label = "UNLOCK", filled = true, enabled = canSubmit, onClick = { onUnlock(password) })
            }
        }
    }
    LaunchedEffect(archiveName, entryName) {
        runCatching { focusRequester.requestFocus() }
    }
}

@Composable
private fun ArchiveModalButton(label: String, filled: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalPaperInkColors.current
    val bg = if (filled) colors.inverseBg else colors.surfaceRaised
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .background(bg, PaperInkShapes.button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = label, style = PaperInkType.label.copy(color = if (filled) colors.inverseInk else colors.ink))
    }
}
