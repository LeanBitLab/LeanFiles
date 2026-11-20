package org.leanbitlab.files2

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.util.Log
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.leanbitlab.files2.generated.Capabilities
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.ui.screen.DirectoryScreen
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.theme.PaperInkTheme

class MainActivity : ComponentActivity() {
    private val bridgeClient by lazy { BridgeClient(applicationContext.contentResolver) }
    private val dbHelper by lazy { org.leanbitlab.files2.data.db.LeanDatabaseHelper(applicationContext) }
    private val metadataRepo by lazy { org.leanbitlab.files2.data.repo.MetadataRepository(dbHelper) }
    private val archiveRepo by lazy { org.leanbitlab.files2.data.repo.ArchiveRepository(bridgeClient, applicationContext, applicationContext.contentResolver) }
    private val screenModel by lazy {
        DirScreenModel(
            bridge = bridgeClient,
            appFilesDir = filesDir,
            externalRootDir = Environment.getExternalStorageDirectory(),
            metaRepo = metadataRepo,
            volumeProvider = { org.leanbitlab.files2.ui.state.VolumeDetector.detectVolumes(applicationContext) },
            archiveRepo = archiveRepo,
            context = applicationContext,
        )
    }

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
            metadataRepo.saveSafRoot(safPath, uri.lastPathSegment ?: "SAF")
            screenModel.navigationController.detectVolumes()
            screenModel.navigateToPath(safPath)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        screenModel.refreshAccessAndLoad(hasStorageAccess())
        lifecycleScope.launch {
            val echoReply = bridgeClient.echo(byteArrayOf(1, 2, 3, 4))
            val statsReply = bridgeClient.stats()
            screenModel.state.collect { st ->
                val snap = st.snapshot
                if (snap != null && echoReply.status == 0 && statsReply.status == 0) {
                    val modeStr = when (st.storageMode) {
                        StorageMode.ALL_FILES -> "posix_allfiles"
                        StorageMode.SAF_TREE -> "saf"
                        StorageMode.APP_SCOPED -> "app_scoped"
                    }
                    Log.i("LF_SMOKE", "ready mode=$modeStr gen=${snap.generation} entries=${snap.count} path=${st.currentPathDisplay}")
                    cancel()
                }
            }
        }
        setContent {
            PaperInkTheme {
                DirectoryScreen(
                    model = screenModel,
                    onRequestStorageAccess = ::requestStorageAccess,
                )
            }
        }
        handleViewerIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewerIntent(intent)
    }

    private fun handleViewerIntent(intent: Intent?) {
        val path = intent?.getStringExtra("open_image") ?: intent?.data?.path
        if (path != null) {
            screenModel.dialogCoordinator.showImageViewerDialog(path)
        }
        when (intent?.getStringExtra("viewer_action")) {
            "next" -> screenModel.imageViewerController?.next()
            "prev" -> screenModel.imageViewerController?.previous()
            "close" -> screenModel.dialogCoordinator.dismissDialog()
        }
    }

    override fun onResume() {
        super.onResume()
        if (screenModel.state.value.snapshot == null || screenModel.state.value.hasAllFilesAccess != hasStorageAccess()) {
            screenModel.refreshAccessAndLoad(hasStorageAccess())
        }
    }

    override fun onDestroy() {
        screenModel.close()
        bridgeClient.close()
        dbHelper.close()
        super.onDestroy()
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
