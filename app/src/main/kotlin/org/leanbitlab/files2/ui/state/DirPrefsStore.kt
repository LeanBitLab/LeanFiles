package org.leanbitlab.files2.ui.state

import org.leanbitlab.files2.data.model.DirPrefs
import org.leanbitlab.files2.data.repo.MetadataRepository

class DirPrefsStore(
    private val repo: MetadataRepository? = null,
) {
    private val memCache = HashMap<String, DirPrefs>()

    fun getPrefs(path: String): DirPrefs? {
        memCache[path]?.let { return it }
        val loaded = repo?.getDirPrefs(path)
        if (loaded != null) {
            memCache[path] = loaded
        }
        return loaded
    }

    fun savePrefs(
        path: String,
        sortField: Int,
        sortDesc: Boolean,
        dirsFirst: Boolean,
        showHidden: Boolean
    ) {
        val prefs = DirPrefs(
            path = path,
            sortField = sortField,
            sortDesc = sortDesc,
            dirsFirst = dirsFirst,
            showHidden = showHidden,
        )
        memCache[path] = prefs
        repo?.setDirPrefs(prefs)
    }
}
