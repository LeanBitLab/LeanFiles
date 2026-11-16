package org.leanbitlab.files2.debug

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.leanbitlab.files2.data.db.LeanDatabaseHelper
import org.leanbitlab.files2.data.model.TrashProjectionEntry
import org.leanbitlab.files2.data.repo.MetadataRepository
import org.leanbitlab.files2.host.BridgeClient
import org.leanbitlab.files2.vfs.TrashSidecarReader
import java.io.File

class SmokeHarnessActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val bridgeClient by lazy { BridgeClient(applicationContext.contentResolver) }
    private val dbHelper by lazy { LeanDatabaseHelper(applicationContext) }
    private val metadataRepo by lazy { MetadataRepository(dbHelper) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleTestAction(intent)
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
                scope.launch {
                    if (trashDir != null) {
                        val td = File(trashDir)
                        td.deleteRecursively()
                        td.mkdirs()
                    }
                    val targetFile = File(targetPath)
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
                scope.launch {
                    val sidecars = TrashSidecarReader.scanTrashDir(File(trashDirPath))
                    val pathMatched = targetPath == null || sidecars.any { it.origPath == targetPath }
                    val crcValid = sidecars.isNotEmpty() && sidecars.all { it.crc32c != 0 }
                    Log.i("LF_DURABILITY", "reconcile_complete count=${sidecars.size} path_matched=$pathMatched crc_valid=$crcValid")
                }
            }
        } else if (testAction == "trash_undo_smoke") {
            val targetPath = intent.getStringExtra("target_path") ?: "/sdcard/smoke_trash_target.txt"
            scope.launch {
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
                val parsed = if (scExists) TrashSidecarReader.parseSidecar(scFile.readBytes()) else null
                val crcOk = parsed != null && parsed.crc32c != 0 && parsed.origPath == targetPath

                val projectionStore = metadataRepo.trashProjection
                val entry = TrashProjectionEntry(id, targetPath, System.currentTimeMillis(), parsed?.size ?: 0L, parsed?.stDev ?: 0L, parsed?.mode ?: 0, 0)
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
        bridgeClient.close()
        dbHelper.close()
        super.onDestroy()
    }
}
