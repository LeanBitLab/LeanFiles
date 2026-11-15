package org.leanbitlab.files2.ui.state

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import org.leanbitlab.files2.data.model.StorageVolume
import java.io.File

object VolumeDetector {
    fun detectVolumes(
        context: Context,
        appFilesDir: File = context.filesDir,
        externalRootDir: File? = Environment.getExternalStorageDirectory(),
    ): List<StorageVolume> {
        val list = ArrayList<StorageVolume>()

        val primaryPath = externalRootDir?.absolutePath ?: "/storage/emulated/0"
        val primaryFile = File(primaryPath)
        list.add(
            StorageVolume(
                id = "primary",
                name = "PRIMARY STORAGE",
                path = primaryPath,
                isAvailable = primaryFile.exists() && primaryFile.canRead(),
            )
        )

        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val seenPaths = mutableSetOf(primaryPath)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && storageManager != null) {
            for (vol in storageManager.storageVolumes) {
                if (vol.isPrimary) continue
                val volDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    vol.directory
                } else {
                    null
                }
                val path = volDir?.absolutePath
                if (path != null && seenPaths.add(path)) {
                    val desc = vol.getDescription(context)
                    val label = if (desc.isNullOrBlank()) "SD CARD" else desc.uppercase()
                    list.add(
                        StorageVolume(
                            id = "sdcard",
                            name = label,
                            path = path,
                            isAvailable = vol.state == Environment.MEDIA_MOUNTED && volDir.canRead(),
                        )
                    )
                }
            }
        }

        val extDirs = ContextCompat.getExternalFilesDirs(context, null)
        for (dir in extDirs) {
            if (dir == null) continue
            val rootPath = dir.absolutePath.substringBefore("/Android/data")
            if (seenPaths.add(rootPath)) {
                val rootFile = File(rootPath)
                list.add(
                    StorageVolume(
                        id = "sdcard",
                        name = "SD CARD",
                        path = rootPath,
                        isAvailable = rootFile.exists() && rootFile.canRead(),
                    )
                )
            }
        }

        if (list.none { it.id == "sdcard" }) {
            list.add(
                StorageVolume(
                    id = "sdcard",
                    name = "SD CARD",
                    path = "/storage/sdcard1",
                    isAvailable = false,
                )
            )
        }

        list.add(
            StorageVolume(
                id = "app_private",
                name = "APP PRIVATE",
                path = appFilesDir.absolutePath,
                isAvailable = true,
            )
        )

        return list
    }
}
