package org.leanbitlab.files2.ui.state

import java.io.File

/** Extraction always writes into a new folder, because the native extractor overwrites existing files. */
object ExtractTarget {
    fun folderFor(archivePath: String, parentDir: String, isTaken: (String) -> Boolean): String {
        val base = File(archivePath).nameWithoutExtension.ifEmpty { "extracted" }
        val prefix = if (parentDir.endsWith('/')) parentDir else "$parentDir/"
        var candidate = prefix + base
        var count = 1
        while (isTaken(candidate)) candidate = "$prefix$base (${count++})"
        return candidate
    }
}
