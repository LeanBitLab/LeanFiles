package org.leanbitlab.files2.data.repo

import java.util.PriorityQueue
import android.content.SharedPreferences
import android.os.StatFs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.leanbitlab.files2.data.model.FileCategory
import org.leanbitlab.files2.data.model.StorageVolume
import org.leanbitlab.files2.host.DirSnapshot
import org.leanbitlab.files2.ui.screen.TransferFormatters
import org.leanbitlab.files2.vfs.VirtualEntry
import org.leanbitlab.files2.vfs.VirtualSnapshotBuilder
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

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

class HomeRepository(
    private val prefs: SharedPreferences? = null,
    private val linkProbe: (File) -> Boolean? = StorageScanner::lstatIsLink,
) {
    private val _overview = MutableStateFlow(loadCachedOverview(prefs))
    val overview: StateFlow<HomeOverview> = _overview.asStateFlow()

    private val cachedFiles = ConcurrentHashMap<HomeCategory, List<File>>()
    private val idToPath = ConcurrentHashMap<Long, String>()
    /** One id per path for good: a selection made before a rescan must not point at another file after it. */
    private val pathToId = ConcurrentHashMap<String, Long>()
    private val nextId = AtomicLong(900_000_000L)
    @Volatile
    private var lastScanAtMs: Long = 0L
    private var refreshJob: Job? = null

    fun invalidateCache() {
        lastScanAtMs = 0L
        cachedFiles.clear()
    }

    fun refresh(rootDir: File, scope: CoroutineScope, force: Boolean = false) =
        refresh(listOf(rootDir), scope, force)

    fun refresh(rootDirs: List<File>, scope: CoroutineScope, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && lastScanAtMs > 0L && now - lastScanAtMs < CACHE_TTL_MS) return
        if (refreshJob?.isActive == true && !force) return
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val result = withContext(Dispatchers.IO) { scanSync(rootDirs) }
            lastScanAtMs = System.currentTimeMillis()
            saveCachedOverview(prefs, result)
            _overview.value = result
        }
    }

    suspend fun loadCategoryEntries(displayPath: String, rootDir: File): List<VirtualEntry> =
        loadCategoryEntries(displayPath, listOf(rootDir))

    suspend fun loadCategoryEntries(displayPath: String, rootDirs: List<File>): List<VirtualEntry> {
        val cat = HomeCategory.fromRoute(displayPath) ?: return emptyList()
        if (cachedFiles.isEmpty()) {
            val result = withContext(Dispatchers.IO) { scanSync(rootDirs) }
            lastScanAtMs = System.currentTimeMillis()
            saveCachedOverview(prefs, result)
            _overview.value = result
        }
        val files = cachedFiles[cat].orEmpty()
        return files.map { f ->
            val id = pathToId.getOrPut(f.absolutePath) { nextId.getAndIncrement() }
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
    }

    suspend fun loadCategorySnapshot(displayPath: String, rootDir: File): DirSnapshot =
        VirtualSnapshotBuilder.buildSnapshot(loadCategoryEntries(displayPath, rootDir))

    suspend fun loadCategorySnapshot(displayPath: String, rootDirs: List<File>): DirSnapshot =
        VirtualSnapshotBuilder.buildSnapshot(loadCategoryEntries(displayPath, rootDirs))

    fun resolvePath(id: Long): String? = idToPath[id]

    private suspend fun scanSync(rootDirs: List<File>): HomeOverview {
        val roots = normalizeRoots(rootDirs)
        val primary = roots.firstOrNull() ?: rootDirs.firstOrNull()
        val (total, free) = if (primary != null) readStatFs(primary) else (0L to 0L)
        val buckets = HomeCategory.entries.associateWith { ArrayList<File>() }
        // Oldest first, capped: only the newest files are kept while walking.
        val newest = PriorityQueue<Pair<Long, File>>(compareBy { it.first })

        for (root in roots) {
            walkDir(root, root, buckets, newest)
        }

        val recent = newest.sortedByDescending { it.first }.map { it.second }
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

    private suspend fun walkDir(
        rootDir: File,
        dir: File,
        buckets: Map<HomeCategory, ArrayList<File>>,
        newest: PriorityQueue<Pair<Long, File>>,
    ) {
        currentCoroutineContext().ensureActive()
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                // Only folders can form a loop; skipping the lstat on files keeps the scan cheap.
                if (linkProbe(child) == true) continue
                val rel = child.absolutePath.removePrefix(rootDir.absolutePath).trimStart('/')
                if (rel == "Android/data" || rel == "Android/obb") continue
                walkDir(rootDir, child, buckets, newest)
            } else if (child.isFile) {
                newest.add(child.lastModified() to child)
                if (newest.size > RECENT_LIMIT) newest.poll()
                val cat = mapCategory(name)
                if (cat != null) buckets[cat]?.add(child)
            }
        }
    }

    companion object {
        private const val KEY_HOME_CACHE = "home_overview_v1"
        private const val CACHE_TTL_MS = 60_000L
        private const val RECENT_LIMIT = 100

        fun saveCachedOverview(prefs: SharedPreferences?, overview: HomeOverview) {
            if (prefs == null) return
            val cats = overview.categories.joinToString(";") { "${it.category.routeKey}:${it.count}:${it.bytes}" }
            prefs.edit().putString(KEY_HOME_CACHE, "${overview.totalBytes}|${overview.freeBytes}|$cats").apply()
        }

        fun loadCachedOverview(prefs: SharedPreferences?): HomeOverview {
            val raw = prefs?.getString(KEY_HOME_CACHE, null) ?: return HomeOverview(scanning = false)
            val parts = raw.split('|', limit = 3)
            if (parts.size < 3) return HomeOverview(scanning = false)
            val total = parts[0].toLongOrNull() ?: 0L
            val free = parts[1].toLongOrNull() ?: 0L
            val byKey = HashMap<String, Pair<Int, Long>>()
            parts[2].split(';').forEach { seg ->
                val f = seg.split(':')
                if (f.size == 3) {
                    val count = f[1].toIntOrNull()
                    val bytes = f[2].toLongOrNull()
                    if (count != null && bytes != null) byKey[f[0]] = count to bytes
                }
            }
            val categories = HomeCategory.entries.map { cat ->
                val (c, b) = byKey[cat.routeKey] ?: (0 to 0L)
                HomeCategorySummary(cat, c, b)
            }
            return HomeOverview(totalBytes = total, freeBytes = free, categories = categories, scanning = false)
        }

        fun posixRoots(volumes: List<StorageVolume>, fallback: File): List<File> =
            volumes.filter {
                it.isAvailable && it.id != "app_private" &&
                    !it.path.startsWith("saf:") && !it.path.startsWith("content://")
            }.map { File(it.path) }.ifEmpty { listOf(fallback) }

        fun normalizeRoots(rootDirs: List<File>): List<File> {
            val seen = HashSet<String>()
            val out = ArrayList<File>(rootDirs.size)
            for (dir in rootDirs) {
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
                val key = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
                if (seen.add(key)) out.add(dir)
            }
            return out
        }

        fun readStatFs(dir: File): Pair<Long, Long> {
            return try {
                val fs = StatFs(dir.absolutePath)
                fs.totalBytes to fs.availableBytes
            } catch (e: RuntimeException) {
                android.util.Log.w("LF_HOME", "StatFs failed: ${dir.absolutePath}", e)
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
