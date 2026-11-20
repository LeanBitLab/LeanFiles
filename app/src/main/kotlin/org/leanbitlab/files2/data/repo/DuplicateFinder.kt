package org.leanbitlab.files2.data.repo

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.leanbitlab.files2.data.model.DupeFunnel
import org.leanbitlab.files2.data.model.DupeGroup
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Four-stage duplicate funnel over same-size groups: each stage re-buckets by a stronger key and
 * drops singletons, so the expensive full hash only reads files that already match on size,
 * first 4 KiB and last 4 KiB. Unreadable files drop out of their group.
 */
object DuplicateFinder {
    private const val PROBE = 4096
    private const val CHUNK = 64 * 1024

    private enum class Stage { HEAD, TAIL, FULL }

    suspend fun find(sizeGroups: Map<Long, List<String>>, onStage: (Int) -> Unit = {}): DupeFunnel {
        val sized = sizeGroups.filterValues { it.size > 1 }.map { (size, paths) -> size to paths }
        val sameSize = sized.sumOf { it.second.size }
        onStage(1)
        val head = refine(sized, Stage.HEAD)
        onStage(2)
        val tail = refine(head, Stage.TAIL)
        onStage(3)
        val full = refine(tail, Stage.FULL)
        return DupeFunnel(
            sameSize = sameSize,
            sameHead = head.sumOf { it.second.size },
            sameTail = tail.sumOf { it.second.size },
            sameHash = full.sumOf { it.second.size },
            groups = full.map { DupeGroup(it.first, it.second.sorted()) }
                .sortedByDescending { it.bytes * (it.paths.size - 1) },
        )
    }

    private suspend fun refine(groups: List<Pair<Long, List<String>>>, stage: Stage): List<Pair<Long, List<String>>> {
        val out = ArrayList<Pair<Long, List<String>>>()
        for ((size, paths) in groups) {
            // Files no larger than the probe were fully compared by HEAD; up to 2 probes, by HEAD + TAIL.
            val covered = when (stage) {
                Stage.HEAD -> false
                Stage.TAIL -> size <= PROBE
                Stage.FULL -> size <= 2L * PROBE
            }
            if (covered) { out.add(size to paths); continue }
            val buckets = HashMap<String, MutableList<String>>()
            for (p in paths) {
                currentCoroutineContext().ensureActive()
                val key = digest(p, size, stage) ?: continue
                buckets.getOrPut(key) { ArrayList(2) }.add(p)
            }
            buckets.values.filter { it.size > 1 }.forEach { out.add(size to it) }
        }
        return out
    }

    private suspend fun digest(path: String, size: Long, stage: Stage): String? = try {
        RandomAccessFile(path, "r").use { raf ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(if (stage == Stage.FULL) CHUNK else PROBE)
            when (stage) {
                Stage.HEAD -> md.update(buf, 0, raf.read(buf, 0, minOf(PROBE.toLong(), size).toInt()).coerceAtLeast(0))
                Stage.TAIL -> {
                    raf.seek(size - PROBE)
                    md.update(buf, 0, raf.read(buf, 0, PROBE).coerceAtLeast(0))
                }
                Stage.FULL -> {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = raf.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                    }
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: IOException) {
        null
    }
}
