package org.leanbitlab.files2.data.repo

import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.vfs.VirtualEntry
import org.leanbitlab.files2.vfs.VirtualSnapshotBuilder
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class HomeCategory(val routeKey: String, val label: String) {
    IMAGES("IMAGES", "Images"),
    VIDEO("VIDEO", "Video"),
    AUDIO("AUDIO", "Audio"),
    DOCUMENTS("DOCUMENTS", "Documents"),
    ARCHIVES("ARCHIVES", "Archives"),
    APPS("APPS", "Apps"),
    RECENT("RECENT", "Recent");

    companion object {
        fun fromRoute(displayPath: String): HomeCategory? {
            val key = displayPath.removePrefix("home:cat/").trim('/')
            return entries.firstOrNull { it.routeKey == key }
        }
    }
}

data class HomeCategorySummary(
    val category: HomeCategory,
    val count: Int,
    val bytes: Long,
)

data class HomeOverview(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val categories: List<HomeCategorySummary> = emptyList(),
    val scanning: Boolean = false,
)

class HomeRepository {
    private val _overview = MutableStateFlow(HomeOverview(scanning = true))
    val overview: StateFlow<HomeOverview> = _overview.asStateFlow()

    private val cachedFiles = ConcurrentHashMap<HomeCategory, List<File>>()
    private val idToPath = ConcurrentHashMap<Long, String>()

    fun refresh(rootDir: File, scope: CoroutineScope) {
        _overview.value = _overview.value.copy(scanning = true)
        scope.launch {
            val result = withContext(Dispatchers.IO) { scanSync(rootDir) }
            _overview.value = result
        }
    }

    suspend fun loadCategorySnapshot(displayPath: String, rootDir: File): DirSnapshot {
        val cat = HomeCategory.fromRoute(displayPath) ?: return VirtualSnapshotBuilder.buildSnapshot(emptyList())
        if (cachedFiles.isEmpty()) {
            val result = withContext(Dispatchers.IO) { scanSync(rootDir) }
            _overview.value = result
        }
        val files = cachedFiles[cat].orEmpty()
        val entries = files.mapIndexed { idx, f ->
            val id = 900_000_000L + cat.ordinal * 1_000_000L + idx
            idToPath[id] = f.absolutePath
            VirtualEntry(
                id = id,
                name = f.name,
                isDir = false,
                size = f.length(),
                mtime = f.lastModified(),
                meta = "${TransferFormatters.formatBytes(f.length())} · ${f.parentFile?.name.orEmpty()}",
            )
        }
        return VirtualSnapshotBuilder.buildSnapshot(entries)
    }

    fun resolvePath(id: Long): String? = idToPath[id]

    private fun scanSync(rootDir: File): HomeOverview {
        val (total, free) = readStatFs(rootDir)
        val buckets = HomeCategory.entries.associateWith { ArrayList<File>() }
        val allFiles = ArrayList<File>(512)

        walkDir(rootDir, rootDir, buckets, allFiles)

        allFiles.sortByDescending { it.lastModified() }
        val recent = allFiles.take(100)
        buckets[HomeCategory.RECENT]?.addAll(recent)

        HomeCategory.entries.forEach { cat ->
            cachedFiles[cat] = buckets[cat].orEmpty()
        }

        val summaries = HomeCategory.entries.map { cat ->
            val list = buckets[cat].orEmpty()
            HomeCategorySummary(
                category = cat,
                count = list.size,
                bytes = list.sumOf { it.length() },
            )
        }
        return HomeOverview(
            totalBytes = total,
            freeBytes = free,
            categories = summaries,
            scanning = false,
        )
    }

    private fun walkDir(
        rootDir: File,
        dir: File,
        buckets: Map<HomeCategory, ArrayList<File>>,
        allFiles: ArrayList<File>,
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                val rel = child.absolutePath.removePrefix(rootDir.absolutePath).trimStart('/')
                if (rel == "Android/data" || rel == "Android/obb") continue
                walkDir(rootDir, child, buckets, allFiles)
            } else if (child.isFile) {
                allFiles.add(child)
                val cat = mapCategory(name)
                if (cat != null) buckets[cat]?.add(child)
            }
        }
    }

    companion object {
        fun readStatFs(dir: File): Pair<Long, Long> {
            return try {
                val fs = StatFs(dir.absolutePath)
                fs.totalBytes to fs.availableBytes
            } catch (_: Throwable) {
                0L to 0L
            }
        }

        fun mapCategory(nameOrExt: String): HomeCategory? {
            val filename = if (nameOrExt.contains('.')) nameOrExt else "file.$nameOrExt"
            return when (FileCategory.of(filename)) {
                FileCategory.IMAGES -> HomeCategory.IMAGES
                FileCategory.VIDEO -> HomeCategory.VIDEO
                FileCategory.AUDIO -> HomeCategory.AUDIO
                FileCategory.DOCUMENTS, FileCategory.CODE -> HomeCategory.DOCUMENTS
                FileCategory.ARCHIVES -> HomeCategory.ARCHIVES
                FileCategory.APPS -> HomeCategory.APPS
                FileCategory.OTHER -> null
            }
        }
    }
}
