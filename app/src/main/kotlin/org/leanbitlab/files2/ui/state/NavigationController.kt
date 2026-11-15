package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.leanbitlab.files2.data.model.Bookmark
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.data.repo.MetadataRepository
import java.io.File

class NavigationController(
    private val repo: MetadataRepository?,
    private val appFilesDir: File,
    private val externalRootDir: File?,
    private val volumeProvider: (() -> List<StorageVolume>)? = null,
) {
    private val _isDrawerOpen = MutableStateFlow(false)
    val isDrawerOpen: StateFlow<Boolean> = _isDrawerOpen.asStateFlow()

    private val _volumes = MutableStateFlow<List<StorageVolume>>(emptyList())
    val volumes: StateFlow<List<StorageVolume>> = _volumes.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    init {
        detectVolumes()
        initBookmarks()
    }

    fun openDrawer() {
        detectVolumes()
        refreshBookmarks()
        _isDrawerOpen.value = true
    }

    fun closeDrawer() {
        _isDrawerOpen.value = false
    }

    fun detectVolumes() {
        if (volumeProvider != null) {
            _volumes.value = volumeProvider.invoke()
            return
        }
        val list = ArrayList<StorageVolume>()
        val primaryPath = externalRootDir?.absolutePath ?: "/storage/emulated/0"
        val primaryFile = File(primaryPath)
        list.add(
            StorageVolume(
                id = "primary",
                name = "PRIMARY STORAGE",
                path = primaryPath,
                isAvailable = primaryFile.exists() && primaryFile.canRead()
            )
        )

        val storageDir = File("/storage")
        val sdCardDir = if (storageDir.exists() && storageDir.isDirectory) {
            storageDir.listFiles()?.firstOrNull { f ->
                f.isDirectory && f.name != "emulated" && f.name != "self" && f.name != "knox" && !f.name.startsWith(".")
            }
        } else null

        if (sdCardDir != null) {
            list.add(
                StorageVolume(
                    id = "sdcard",
                    name = "SD CARD",
                    path = sdCardDir.absolutePath,
                    isAvailable = sdCardDir.canRead()
                )
            )
        } else {
            list.add(
                StorageVolume(
                    id = "sdcard",
                    name = "SD CARD",
                    path = "/storage/sdcard1",
                    isAvailable = false
                )
            )
        }

        list.add(
            StorageVolume(
                id = "app_private",
                name = "APP PRIVATE",
                path = appFilesDir.absolutePath,
                isAvailable = true
            )
        )
        _volumes.value = list
    }

    private fun initBookmarks() {
        val root = externalRootDir ?: File("/storage/emulated/0")
        repo?.preseedStandardBookmarks(root)
        refreshBookmarks()
    }

    fun refreshBookmarks() {
        val bms = repo?.getBookmarks() ?: emptyList()
        _bookmarks.value = bms
    }
}
