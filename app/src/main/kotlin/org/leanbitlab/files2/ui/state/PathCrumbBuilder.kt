package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.repo.HomeCategory

object PathCrumbBuilder {
    /** Folder name from the last part of a tree URI, such as "primary%3ADocuments%2FWork". */
    fun treeName(treeUri: String): String =
        treeUri.substringAfterLast('/').replace("%3A", ":").replace("%2F", "/").trimEnd(':', '/')
            .substringAfterLast(':').substringAfterLast('/').ifEmpty { "FOLDER" }

    fun buildCrumbs(pathBytes: ByteArray, rootPathBytes: ByteArray): List<PathCrumb> {
        val pathStr = pathBytes.decodeToString()
        if (pathStr == "home:") {
            return listOf(PathCrumb("Home", pathBytes))
        }
        if (pathStr.startsWith("home:cat/")) {
            val label = HomeCategory.fromRoute(pathStr)?.label ?: "Category"
            return listOf(PathCrumb("Home", "home:".encodeToByteArray()), PathCrumb(label, pathBytes))
        }
        if (pathStr == "trash:" || pathStr.startsWith("trash:/")) {
            return listOf(PathCrumb("Trash", pathBytes))
        }
        if (pathStr.startsWith("zip:") || pathStr.startsWith("archive:")) {
            val prefix = if (pathStr.startsWith("zip:")) "zip:" else "archive:"
            val raw = pathStr.removePrefix(prefix)
            val archiveFilePath = raw.substringBefore('!')
            val archiveName = archiveFilePath.substringAfterLast('/').ifEmpty { "ARCHIVE" }
            val rootCrumb = PathCrumb(archiveName, "$prefix$archiveFilePath".encodeToByteArray())
            if (!raw.contains('!')) {
                return listOf(rootCrumb)
            }
            val inner = raw.substringAfter('!').trim('/')
            if (inner.isEmpty()) {
                return listOf(rootCrumb)
            }
            val out = ArrayList<PathCrumb>()
            out.add(rootCrumb)
            val segments = inner.split('/')
            var acc = ""
            for (seg in segments) {
                if (seg.isEmpty()) continue
                acc = if (acc.isEmpty()) seg else "$acc/$seg"
                val subPath = "$prefix$archiveFilePath!$acc"
                out.add(PathCrumb(seg, subPath.encodeToByteArray()))
            }
            return out
        }

        if (pathStr.startsWith("saf:")) {
            // "saf:<treeUri>/name/name": the tree URI is one crumb, labelled with its folder.
            val marker = pathStr.indexOf("/tree/")
            val end = pathStr.indexOf('/', marker + "/tree/".length).let { if (marker < 0 || it < 0) pathStr.length else it }
            var path = pathStr.substring(0, end)
            val out = arrayListOf(PathCrumb(treeName(path), path.encodeToByteArray()))
            for (name in pathStr.substring(end).split('/').filter { it.isNotEmpty() }) {
                path = "$path/$name"
                out.add(PathCrumb(name, path.encodeToByteArray()))
            }
            return out
        }

        val rootLen = rootPathBytes.size
        if (pathBytes.size >= rootLen && pathBytes.sliceArray(0 until rootLen).contentEquals(rootPathBytes)) {
            val out = ArrayList<PathCrumb>()
            val rootName = rootPathBytes.decodeToString().substringAfterLast('/').ifEmpty { "ROOT" }
            out.add(PathCrumb(rootName, rootPathBytes))
            var idx = rootLen
            val slash = '/'.code.toByte()
            while (idx < pathBytes.size) {
                if (pathBytes[idx] == slash) {
                    idx += 1
                    continue
                }
                var end = idx
                while (end < pathBytes.size && pathBytes[end] != slash) end += 1
                val sub = pathBytes.sliceArray(0 until end)
                out.add(PathCrumb(pathBytes.sliceArray(idx until end).decodeToString(), sub))
                idx = end
            }
            return out
        }
        return listOf(PathCrumb(pathBytes.decodeToString(), pathBytes))
    }
}

