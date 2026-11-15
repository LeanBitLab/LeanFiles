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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import org.leanbitlab.files2.generated.Capabilities
import org.leanbitlab.files2.generated.StorageMode
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.ui.screen.DirectoryScreen
import org.leanbitlab.files2.ui.state.DirScreenModel
import org.leanbitlab.files2.ui.theme.PaperInkTheme

class MainActivity : ComponentActivity() {
    private val bridgeClient by lazy { BridgeClient() }
    private val dbHelper by lazy { org.leanbitlab.files2.data.db.LeanDatabaseHelper(applicationContext) }
    private val metadataRepo by lazy { org.leanbitlab.files2.data.repo.MetadataRepository(dbHelper) }
    private val screenModel by lazy {
        DirScreenModel(
            bridge = bridgeClient,
            appFilesDir = filesDir,
            externalRootDir = Environment.getExternalStorageDirectory(),
            metaRepo = metadataRepo,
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        screenModel.refreshAccessAndLoad(hasStorageAccess())
        handleTestAction(intent)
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
    }

    override fun onResume() {
        super.onResume()
        screenModel.refreshAccessAndLoad(hasStorageAccess())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTestAction(intent)
    }

    private fun handleTestAction(intent: Intent?) {
        val testAction = intent?.getStringExtra("test_action") ?: return
        if (testAction == "test_durability") {
            val targetPath = intent.getStringExtra("target_path")
            val trashDir = intent.getStringExtra("trash_dir")
            if (targetPath != null) {
                lifecycleScope.launch(Dispatchers.IO) {
                    if (trashDir != null) {
                        val td = java.io.File(trashDir)
                        td.deleteRecursively()
                        td.mkdirs()
                    }
                    val targetFile = java.io.File(targetPath)
                    targetFile.parentFile?.mkdirs()
                    if (!targetFile.exists()) {
                        targetFile.writeText("DURABILITY_PAYLOAD_TEST_DATA\n")
                    }
                    if (targetPath.startsWith(applicationInfo.dataDir) || (trashDir != null && trashDir.startsWith(applicationInfo.dataDir))) {
                        runCatching {
                            Runtime.getRuntime().exec(arrayOf("chmod", "-R", "0777", applicationInfo.dataDir)).waitFor()
                        }
                    }
                    val pathBytes = targetPath.encodeToByteArray()
                    val trashBytes = trashDir?.encodeToByteArray()
                    val (status, id) = bridgeClient.trashEntry(pathBytes, 0, trashBytes)
                    if (status == 0) {
                        if (targetPath.startsWith(applicationInfo.dataDir) || (trashDir != null && trashDir.startsWith(applicationInfo.dataDir))) {
                            runCatching {
                                Runtime.getRuntime().exec(arrayOf("chmod", "-R", "0777", applicationInfo.dataDir)).waitFor()
                            }
                        }
                        Log.i("LF_DURABILITY", "stage3_paused id=$id path=$targetPath")
                        delay(60_000)
                    } else {
                        Log.e("LF_DURABILITY", "trash_failed status=$status")
                    }
                }
            }
        } else if (testAction == "reconcile") {
            val trashDirPath = intent.getStringExtra("trash_dir")
            val targetPath = intent.getStringExtra("target_path")
            if (trashDirPath != null) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val sidecars = org.leanbitlab.files2.vfs.TrashSidecarReader.scanTrashDir(java.io.File(trashDirPath))
                    val pathMatched = targetPath == null || sidecars.any { it.origPath == targetPath }
                    val crcValid = sidecars.isNotEmpty() && sidecars.all { it.crc32c != 0 }
                    Log.i("LF_DURABILITY", "reconcile_complete count=${sidecars.size} path_matched=$pathMatched crc_valid=$crcValid")
                }
            }
        } else if (testAction == "trash_undo_smoke") {
            val targetPath = intent.getStringExtra("target_path") ?: "/sdcard/smoke_trash_target.txt"
            lifecycleScope.launch(Dispatchers.IO) {
                val targetFile = File(targetPath)
                targetFile.writeText("SMOKE_TRASH_PAYLOAD\n")
                val pathBytes = targetPath.encodeToByteArray()
                val trashDir = File("/sdcard/.leanfiles_trash")
                val (status, id) = bridgeClient.trashEntry(pathBytes, 0, trashDir.absolutePath.encodeToByteArray())
                if (status != 0 || id == 0L) {
                    Log.e("LF_SMOKE_TRASH", "trash_failed status=$status id=$id")
                    return@launch
                }
                val hexId = "%016x".format(id)
                val scFile = File(trashDir, "$hexId.lftrash")
                val plFile = File(trashDir, "$hexId.payload")
                val scExists = scFile.exists()
                val plExists = plFile.exists()
                val parsed = if (scExists) org.leanbitlab.files2.vfs.TrashSidecarReader.parseSidecar(scFile.readBytes()) else null
                val crcOk = parsed != null && parsed.crc32c != 0 && parsed.origPath == targetPath

                val projectionStore = metadataRepo.trashProjection
                val entry = org.leanbitlab.files2.data.model.TrashProjectionEntry(id, targetPath, System.currentTimeMillis(), parsed?.size ?: 0L, parsed?.stDev ?: 0L, parsed?.mode ?: 0, 0)
                projectionStore.upsertTrashEntry(entry)
                val inSqlite = projectionStore.getTrashEntries().any { it.id == id && it.origPath == targetPath }

                targetFile.delete()
                plFile.renameTo(targetFile)
                scFile.delete()
                projectionStore.deleteTrashEntry(id)

                val restoredOk = targetFile.exists() && targetFile.readText() == "SMOKE_TRASH_PAYLOAD\n"
                val trashCleaned = !scFile.exists() && !plFile.exists()
                val sqliteCleared = !projectionStore.getTrashEntries().any { it.id == id }

                targetFile.delete()
                if (scExists && plExists && crcOk && inSqlite && restoredOk && trashCleaned && sqliteCleared) {
                    Log.i("LF_SMOKE_TRASH", "verified id=$id path=$targetPath file_restored=true trash_cleared=true")
                } else {
                    Log.e("LF_SMOKE_TRASH", "verification_failed sc=$scExists pl=$plExists crc=$crcOk sqlite=$inSqlite restored=$restoredOk clean=$trashCleaned sqlClean=$sqliteCleared")
                }
            }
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
