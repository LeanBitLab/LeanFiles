package org.leanbitlab.files2.ui.state

import android.content.Context
import java.io.File

/** Lookups across every trash folder. An entry is located by its files, not by the current path. */
internal object TrashFolders {
    private const val DIR_NAME = ".leanfiles_trash"

    fun known(appFilesDir: File, externalRootDir: File?): List<File> =
        listOfNotNull(externalRootDir?.let { File(it, DIR_NAME) }, File(appFilesDir, DIR_NAME))

    /** Trash folder of every mounted volume, found through the app's own folder on each. Slow: not for startup. */
    fun volumeDirs(context: Context?): List<File> =
        context?.getExternalFilesDirs(null).orEmpty().mapNotNull { dir -> dir?.path?.substringBefore("/Android/")?.let { File(it, DIR_NAME) } }

    fun hex(id: Long): String = "%016x".format(id)

    /** Names in [dir]; empty if its parent shows it does not exist; null if that cannot be told. */
    fun names(dir: File): Set<String>? {
        dir.list()?.let { return it.toSet() }
        val siblings = dir.parentFile?.list() ?: return null
        return if (dir.name in siblings) null else emptySet()
    }

    fun hasFiles(dir: File, id: Long): Boolean =
        TrashFileOps.present(TrashFileOps.payload(dir, id)) || TrashFileOps.present(TrashFileOps.sidecar(dir, id))

    /** True only if every folder could be checked and none holds a payload or sidecar for [id]. */
    fun isGone(dirs: List<File>, id: Long): Boolean {
        val payload = "${hex(id)}.payload"
        val sidecar = "${hex(id)}.lftrash"
        if (dirs.any { File(it, payload).exists() || File(it, sidecar).exists() }) return false
        return dirs.all { dir -> names(dir)?.let { payload !in it && sidecar !in it } == true }
    }

    /** The folder with the payload, else with the sidecar, else [fallback]. */
    fun holding(dirs: List<File>, id: Long, fallback: File): File =
        dirs.firstOrNull { TrashFileOps.present(TrashFileOps.payload(it, id)) }
            ?: dirs.firstOrNull { hasFiles(it, id) }
            ?: fallback

    /** Removes the entry from every folder holding it. Returns true if its record can be dropped. */
    fun purge(dirs: List<File>, id: Long): Boolean {
        val holders = dirs.filter { hasFiles(it, id) }
        if (holders.isEmpty()) return isGone(dirs, id)
        holders.forEach {
            if (TrashFileOps.deleteTree(TrashFileOps.payload(it, id))) TrashFileOps.sidecar(it, id).delete()
        }
        return holders.none { hasFiles(it, id) }
    }

    /** Empties every listable folder. Returns the test for which entry records can be dropped. */
    fun empty(dirs: List<File>): (Long) -> Boolean {
        val seen = HashSet<String>()
        var allListed = true
        for (dir in dirs) {
            val names = names(dir)
            if (names == null) {
                allListed = false
                continue
            }
            val (payloads, others) = names.map { File(dir, it) }.partition { it.name.endsWith(".payload") }
            val stuck = payloads.filterNot { TrashFileOps.deleteTree(it) }.map { it.nameWithoutExtension }.toSet()
            others.filter { it.name != ".nomedia" && it.nameWithoutExtension !in stuck }
                .forEach { TrashFileOps.deleteTree(it) }
            names.filter { it.endsWith(".payload") || it.endsWith(".lftrash") }
                .forEach { seen += it.substringBeforeLast('.') }
        }
        return { id ->
            dirs.none { TrashFileOps.present(TrashFileOps.payload(it, id)) } && (allListed || hex(id) in seen)
        }
    }
}
