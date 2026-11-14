package org.leanbitlab.files2.ui.state

object PathCrumbBuilder {
    fun buildCrumbs(pathBytes: ByteArray, rootPathBytes: ByteArray): List<PathCrumb> {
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
