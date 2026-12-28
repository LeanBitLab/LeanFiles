package org.leanbitlab.files2.host

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import org.leanbitlab.files2.generated.Errors
import java.io.FileNotFoundException

/**
 * Create, rename and delete in a folder added through the system picker. Blocking: call off the main thread.
 * The names go in as listed, because a provider's name may hold a '/' that a path would split.
 */
object SafMutations {
    fun createFolder(resolver: ContentResolver, folder: String, name: String): Int = inFolder(resolver, folder) { tree, parent, children ->
        when {
            children.any { it.second.equals(name, ignoreCase = true) } -> Errors.ERR_EXISTS
            DocumentsContract.createDocument(resolver, tree.doc(parent), DocumentsContract.Document.MIME_TYPE_DIR, name) == null -> Errors.ERR_IO
            else -> Errors.OK
        }
    }.single()

    /** One status per (old name, new name) pair. */
    fun rename(resolver: ContentResolver, folder: String, renames: List<Pair<String, String>>): List<Int> =
        inFolder(resolver, folder, renames) { (old, new), tree, _, children ->
            // Android's own provider turns a taken name into "name (1)", also when only the case differs.
            if (old == new) Errors.OK
            else if (children.any { it.second.equals(new, ignoreCase = true) }) Errors.ERR_EXISTS
            else withOnly(children, old) { child ->
                val renamed = DocumentsContract.renameDocument(resolver, tree.doc(child.first), new)
                // The id often holds the name, so the renamed row takes the id the provider returned.
                children[children.indexOf(child)] = (renamed?.let(DocumentsContract::getDocumentId) ?: child.first) to new
            }
        }

    /** Permanent, and a folder goes with everything in it. One status per name. */
    fun delete(resolver: ContentResolver, folder: String, names: List<String>): List<Int> =
        inFolder(resolver, folder, names) { name, tree, _, children ->
            withOnly(children, name) { child ->
                if (!DocumentsContract.deleteDocument(resolver, tree.doc(child.first))) throw java.io.IOException("not deleted")
            }
        }

    private fun Uri.doc(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(this, id)

    /** Some providers allow two items with one name; acting on either could hit the wrong one. */
    private fun withOnly(children: List<Pair<String, String>>, name: String, act: (Pair<String, String>) -> Unit): Int {
        val found = children.filter { it.second == name }
        if (found.isEmpty()) return Errors.ERR_NOENT
        if (found.size > 1) return Errors.ERR_UNSUPPORTED
        act(found[0])
        return Errors.OK
    }

    private fun inFolder(
        resolver: ContentResolver, folder: String, act: (Uri, String, MutableList<Pair<String, String>>) -> Int,
    ): List<Int> = inFolder(resolver, folder, listOf(Unit)) { _, tree, parent, children -> act(tree, parent, children) }

    private fun <T> inFolder(
        resolver: ContentResolver, folder: String, items: List<T>,
        act: (T, Uri, String, MutableList<Pair<String, String>>) -> Int,
    ): List<Int> {
        // A kept id may belong to a folder that was replaced since, so look the names up again, before and after.
        SafHost.forgetIds()
        try {
            var listed: Triple<Uri, String, MutableList<Pair<String, String>>>? = null
            val status = statusOf {
                val (tree, parent) = SafHost.resolve(resolver, folder) ?: return@statusOf Errors.ERR_NOENT
                val children = SafHost.childNames(resolver, tree, parent) ?: return@statusOf Errors.ERR_IO
                listed = Triple(tree, parent, children.toMutableList())
                Errors.OK
            }
            val (tree, parent, children) = listed ?: return items.map { status }
            return items.map { statusOf { act(it, tree, parent, children) } }
        } finally {
            SafHost.forgetIds()
        }
    }

    private fun statusOf(act: () -> Int): Int = try {
        act()
    } catch (_: SecurityException) {
        Errors.ERR_ACCES
    } catch (_: FileNotFoundException) {
        Errors.ERR_NOENT
    } catch (_: UnsupportedOperationException) {
        Errors.ERR_UNSUPPORTED
    } catch (_: Exception) {
        Errors.ERR_IO
    }
}
