package org.leanbitlab.files2.ui.dialogs

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.host.CrashReport
import org.leanbitlab.files2.host.ExternalOpener
import org.leanbitlab.files2.ui.theme.FileCategoryColors
import org.leanbitlab.files2.ui.theme.LocalPaperInkColors
import org.leanbitlab.files2.ui.theme.PaperInkType

// The same links as README.md. A "Source code" row waits until the GitHub repo exists.
internal const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
internal const val SPONSORS_URL = "https://github.com/sponsors/LeanBitLab"
internal const val OPEN_COLLECTIVE_URL = "https://opencollective.com/leanbitlab-org"
private val SOCIAL_LINKS = listOf(
    "Discord" to "https://discord.gg/StrXS7PZqm",
    "Telegram" to "https://t.me/LeanBitLab",
    "YouTube" to "https://www.youtube.com/@LeanBitLab",
    "Reddit" to "https://www.reddit.com/r/LeanBitLab_/",
    "X (Twitter)" to "https://x.com/LeanBitLab",
)

/** The version the APK was built with (build.gradle.kts versionName). */
@Suppress("DEPRECATION")
internal fun appVersionName(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

/** A settings row that opens [url] in the browser and says so when no browser exists. */
@Composable
internal fun LinkRow(label: String, url: String) {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    CompactActionRow(label, if (noBrowser) "NO BROWSER" else "OPEN") {
        noBrowser = !ExternalOpener.openUrl(context, url)
    }
}

@Composable
internal fun AboutSettingsContent() {
    val colors = LocalPaperInkColors.current
    val pal = FileCategoryColors.paletteFor(FileCategory.CODE, colors.isDark)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.fillMaxWidth().clip(SettingsCardShape).background(pal.bg).padding(14.dp)) {
            BasicText("LeanFiles", style = PaperInkType.title.copy(color = pal.text))
            BasicText("by LeanBitLab", style = PaperInkType.body.copy(color = pal.text.copy(alpha = 0.8f)))
            Spacer(modifier = Modifier.height(4.dp))
            BasicText("A small, fast, offline file manager.", style = PaperInkType.body.copy(color = pal.text))
            Spacer(modifier = Modifier.height(4.dp))
            BasicText(
                "Version ${appVersionName(LocalContext.current)}",
                style = PaperInkType.meta.copy(color = pal.text.copy(alpha = 0.72f)),
            )
        }
        LinkRow("GNU General Public License v3.0", LICENSE_URL)
        CompactActionRow("Share log", "SHARE") {
            scope.launch { context.startActivity(withContext(Dispatchers.IO) { CrashReport.logShareIntent(context) }) }
        }
        BasicText("COMMUNITY & SOCIALS", style = PaperInkType.label.copy(color = colors.inkMuted))
        SOCIAL_LINKS.forEach { (name, url) -> LinkRow(name, url) }
    }
}
