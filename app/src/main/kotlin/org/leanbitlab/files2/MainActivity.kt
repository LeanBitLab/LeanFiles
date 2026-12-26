package org.leanbitlab.files2

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import android.util.Log
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.leanbitlab.files2.generated.Capabilities
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.AppShortcuts
import org.leanbitlab.files2.host.CrashReport
import org.leanbitlab.files2.host.ExternalUriResolver
import org.leanbitlab.files2.host.ExternalViewKind
import org.leanbitlab.files2.ui.screen.DirectoryScreen
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.theme.PaperInkTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val bridgeClient by lazy { org.leanbitlab.files2.host.BridgeHolder.get(applicationContext) }
    private val holder by lazy {
        androidx.lifecycle.ViewModelProvider(this, org.leanbitlab.files2.ui.state.ScreenHolder.Factory)[org.leanbitlab.files2.ui.state.ScreenHolder::class.java]
    }
    private val metadataRepo get() = holder.metadataRepo
    private val screenModel get() = holder.model
    private val shareImporter by lazy { org.leanbitlab.files2.data.repo.ShareImporter(applicationContext.contentResolver, packageName) }

    /** False while the crash dialog is up: nothing may load the native bridge before it. */
    private var started = false

    private val shareCrashLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { start(null) }

    private val legacyPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        screenModel.refreshAccessAndLoad(hasStorageAccess())
    }

    private val manageFilesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        screenModel.refreshAccessAndLoad(hasStorageAccess())
    }

    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
            val safPath = "saf:$uri"
            metadataRepo.saveSafRoot(safPath, org.leanbitlab.files2.ui.state.PathCrumbBuilder.treeName(uri.toString()))
            screenModel.navigationController.detectVolumes()
            screenModel.navigateToPath(safPath)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CrashReport.watch(this)
        val crash = CrashReport.pending(this)
        if (crash == null) {
            start(savedInstanceState)
        } else {
            CrashReport.ask(this, crash, shareCrashLauncher::launch) { start(savedInstanceState) }
        }
    }

    private fun start(savedInstanceState: Bundle?) {
        started = true
        if (!holder.started) {
            holder.started = true
            screenModel.refreshAccessAndLoad(hasStorageAccess())
        }
        AppShortcuts.publish(this, Environment.getExternalStorageDirectory().path)
        lifecycleScope.launch {
            val echoReply = bridgeClient.echo(byteArrayOf(1, 2, 3, 4))
            val statsReply = bridgeClient.stats()
            screenModel.state.collect { st ->
                if (echoReply.status == 0 && statsReply.status == 0) {
                    val modeStr = when (st.storageMode) {
                        StorageMode.ALL_FILES -> "posix_allfiles"
                        StorageMode.SAF_TREE -> "saf"
                        StorageMode.APP_SCOPED -> "app_scoped"
                    }
                    val snap = st.snapshot
                    if (snap != null) {
                        Log.i("LF_SMOKE", "ready mode=$modeStr gen=${snap.generation} entries=${snap.count} path=${st.currentPathDisplay}")
                        cancel()
                    } else if (st.isHome && !st.isLoading) {
                        val probeRoot = if (st.hasAllFilesAccess) Environment.getExternalStorageDirectory() else filesDir
                        val (_, probeSnap) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            bridgeClient.listDir(probeRoot.absolutePath.encodeToByteArray(), 1L, 1, 0)
                        }
                        if (probeSnap != null) {
                            Log.i("LF_SMOKE", "ready mode=$modeStr gen=${probeSnap.generation} entries=${probeSnap.count} path=${st.currentPathDisplay}")
                            cancel()
                        }
                    }
                }
            }
        }
        setContent {
            val choice by screenModel.themeChoice.collectAsState()
            val dark = choice.isDark(isSystemInDarkTheme())
            val insetsController = androidx.compose.runtime.remember {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            }
            androidx.compose.runtime.SideEffect {
                window.decorView.setBackgroundColor(if (dark) 0xFF121212.toInt() else 0xFFF6F7F9.toInt())
                insetsController.isAppearanceLightStatusBars = !dark
                insetsController.isAppearanceLightNavigationBars = !dark
            }
            PaperInkTheme(darkTheme = dark) {
                DirectoryScreen(
                    model = screenModel,
                    onRequestStorageAccess = ::requestStorageAccess,
                    // Some TVs ship without a document picker.
                    onAddFolder = {
                        runCatching { openDocumentTreeLauncher.launch(null) }
                            .onFailure { Log.w("LF_SAF", "no folder picker", it) }
                    },
                )
            }
        }
        handleViewerIntent(intent, fresh = savedInstanceState == null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (started) handleViewerIntent(intent, fresh = true)
    }

    private fun handleViewerIntent(intent: Intent?, fresh: Boolean) {
        if (!shouldHandleIntent(intent, fresh)) return
        val activeIntent = intent ?: return
        if (activeIntent.action == Intent.ACTION_SEND || activeIntent.action == Intent.ACTION_SEND_MULTIPLE) {
            importShared(activeIntent)
            return
        }
        val opens = activeIntent.data != null || listOf("open_image", "open_text", AppShortcuts.EXTRA_PATH).any(activeIntent::hasExtra)
        if (opens && screenModel.holdForUnsavedText { handleViewerIntent(activeIntent, fresh = true) }) return
        val explicitImage = activeIntent.getStringExtra("open_image")
        if (explicitImage != null) {
            if (org.leanbitlab.files2.host.ExternalOpener.isAllowedPath(this, explicitImage)) {
                screenModel.dialogCoordinator.showImageViewerDialog(explicitImage)
            }
        } else if (activeIntent.action == Intent.ACTION_VIEW && activeIntent.data != null) {
            val target = ExternalUriResolver.resolveViewTarget(activeIntent, contentResolver)
            if (target != null && org.leanbitlab.files2.host.ExternalOpener.isAllowedPath(this, target.path)) {
                val dc = screenModel.dialogCoordinator
                when (target.kind) {
                    ExternalViewKind.IMAGE -> dc.showImageViewerDialog(target.path, target.displayName)
                    ExternalViewKind.VIDEO -> dc.showVideoViewerDialog(target.path, target.displayName)
                    ExternalViewKind.AUDIO -> dc.showAudioPlayerDialog(target.path, target.displayName)
                    ExternalViewKind.PDF -> dc.showPdfViewerDialog(target.path, target.displayName)
                    ExternalViewKind.DOCX, ExternalViewKind.HTML -> dc.showHtmlViewerDialog(target.path, target.displayName)
                    ExternalViewKind.TEXT -> dc.showTextViewerDialog(target.path, target.displayName)
                    ExternalViewKind.ARCHIVE -> if (!target.path.startsWith("content://")) screenModel.openArchiveTab(target.path)
                    ExternalViewKind.UNSUPPORTED -> screenModel.showTransientNotice("Unsupported file type: ${target.displayName}")
                }
            }
        }
        activeIntent.getStringExtra("open_text")
            ?.takeIf { org.leanbitlab.files2.host.ExternalOpener.isAllowedPath(this, it) }
            ?.let { screenModel.dialogCoordinator.showTextViewerDialog(it) }
        activeIntent.getStringExtra(AppShortcuts.EXTRA_PATH)
            ?.takeIf { org.leanbitlab.files2.host.ExternalOpener.isAllowedPath(this, it) }
            ?.let { target ->
                when (activeIntent.getStringExtra(AppShortcuts.EXTRA_TOOL)) {
                    AppShortcuts.TOOL_ANALYZE -> screenModel.dialogCoordinator.showAnalyzer(target)
                    AppShortcuts.TOOL_GREP -> screenModel.dialogCoordinator.showGrep(target)
                    else -> {
                        screenModel.dialogCoordinator.dismissDialog()
                        screenModel.navigateToPath(target)
                    }
                }
            }
        when (activeIntent.getStringExtra("viewer_action")) {
            "next" -> screenModel.imageViewerController?.next()
            "prev" -> screenModel.imageViewerController?.previous()
            "close" -> screenModel.dialogCoordinator.dismissDialog()
        }
    }

    internal companion object {
        fun shouldHandleIntent(intent: Intent?, fresh: Boolean): Boolean {
            if (intent == null || !fresh) return false
            return (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
        }
    }

    /** ACTION_SEND / SEND_MULTIPLE: saves shared streams, or plain text, into the folder on screen. */
    private fun importShared(intent: Intent) {
        val uris = sharedUris(intent)
        val text = if (uris.isEmpty()) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        if (uris.isEmpty() && text == null) {
            Log.w("LF_SHARE", "share intent has no stream or text")
            return
        }
        val dir = shareTargetDir()
        lifecycleScope.launch {
            val saved = if (text != null) {
                if (shareImporter.importText(text, dir)) 1 else 0
            } else {
                shareImporter.importStreams(uris, dir)
            }
            Log.i("LF_SHARE", "saved $saved of ${maxOf(uris.size, 1)} to ${dir.path}")
            screenModel.reload()
        }
    }

    private fun sharedUris(intent: Intent): List<Uri> {
        val extras = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        }
        if (extras.isNotEmpty()) return extras
        val clip = intent.clipData ?: return emptyList()
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
    }

    /** The folder on screen when it is a writable filesystem path; SAF views fall back to storage roots. */
    private fun shareTargetDir(): File {
        val shown = screenModel.state.value.currentPathDisplay
        val current = if (shown.isEmpty() || shown.startsWith("saf:") || shown.startsWith("content:")) null else File(shown)
        if (current != null && current.isDirectory && current.canWrite()) return current
        val external = Environment.getExternalStorageDirectory()
        return if (external.canWrite()) external else filesDir
    }

    /** Hardware keyboard, dual pane only: F5 copies and F6 moves the selection to the other pane. */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!started) return super.onKeyUp(keyCode, event)
        val handled = when (keyCode) {
            KeyEvent.KEYCODE_F5 -> screenModel.transferToOtherPane(isCut = false)
            KeyEvent.KEYCODE_F6 -> screenModel.transferToOtherPane(isCut = true)
            else -> false
        }
        return handled || super.onKeyUp(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        if (!started) return
        val st = screenModel.state.value
        if ((!st.isHome && st.snapshot == null) || st.hasAllFilesAccess != hasStorageAccess()) {
            screenModel.refreshAccessAndLoad(hasStorageAccess())
        }
    }

    private fun hasStorageAccess(): Boolean =
        if (Capabilities.hasManageExternalStorage() && Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }

    private fun requestStorageAccess() {
        if (Capabilities.hasManageExternalStorage() && Build.VERSION.SDK_INT >= 30) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            runCatching { manageFilesLauncher.launch(intent) }.onFailure {
                manageFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}
