package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.repo.HomeCategory
import org.leanbitlab.files2.data.repo.MetadataRepository

class TabsController(
    private val repo: MetadataRepository? = null,
    initialPath: String = "/storage/emulated/0",
) {
    private val _tabs = MutableStateFlow<List<TabItem>>(emptyList())
    val tabs: StateFlow<List<TabItem>> = _tabs.asStateFlow()

    private val _activeTabIndex = MutableStateFlow(0)
    val activeTabIndex: StateFlow<Int> = _activeTabIndex.asStateFlow()

    private val tabHistory = HashMap<Int, ArrayDeque<String>>()
    private val openerTabs = HashMap<Int, Int>()

    init {
        loadInitialTabs(initialPath)
    }

    private fun loadInitialTabs(fallbackPath: String) {
        val persisted = repo?.getTabs() ?: emptyList()
        if (persisted.isNotEmpty()) {
            val homeIdx = persisted.indexOfFirst { it.path == "home:" }
            _tabs.value = persisted
            _activeTabIndex.value = if (homeIdx >= 0) homeIdx else 0
        } else {
            val defaultTab = TabItem(
                tabIndex = 0,
                path = fallbackPath,
                displayName = computeDisplayName(fallbackPath)
            )
            _tabs.value = listOf(defaultTab)
            _activeTabIndex.value = 0
            repo?.saveTab(defaultTab)
        }
    }

    /** Appends or switches to an existing tab for the given path. */
    fun openTab(
        path: String,
        title: String? = null,
        deduplicate: Boolean = true,
        recordOpener: Boolean = false,
        activate: Boolean = true,
    ): TabItem {
        val callerIdx = _activeTabIndex.value
        val current = _tabs.value
        if (deduplicate) {
            val existingIdx = current.indexOfFirst { it.path == path }
            if (existingIdx >= 0) {
                if (recordOpener && existingIdx != callerIdx) openerTabs[existingIdx] = callerIdx
                if (activate) _activeTabIndex.value = existingIdx
                return current[existingIdx]
            }
        }
        val newIdx = current.size
        val newTab = TabItem(
            tabIndex = newIdx,
            path = path,
            displayName = formatTabDisplayName(title ?: computeDisplayName(path))
        )
        val updated = current + newTab
        _tabs.value = updated
        if (recordOpener) openerTabs[newIdx] = callerIdx
        if (activate) _activeTabIndex.value = newIdx
        repo?.saveTab(newTab)
        return newTab
    }

    /** Appends a new tab unconditionally. */
    fun createNewTab(path: String, title: String? = null, activate: Boolean = true): TabItem {
        return openTab(path, title, deduplicate = false, activate = activate)
    }

    fun pushHistory(tabIndex: Int, previousPath: String) {
        if (previousPath.isEmpty()) return
        val stack = tabHistory.getOrPut(tabIndex) { ArrayDeque() }
        if (stack.lastOrNull() != previousPath) {
            if (stack.size >= 32) stack.removeFirst()
            stack.addLast(previousPath)
        }
    }

    fun popHistory(tabIndex: Int): String? = tabHistory[tabIndex]?.removeLastOrNull()

    fun pushPaneHistory(previousPath: String) = pushHistory(PANE_HISTORY, previousPath)

    /** Focus moved to the other pane: its history becomes the active tab's, and the other way round. */
    fun swapPaneHistory() {
        val active = _activeTabIndex.value
        val pane = tabHistory.remove(PANE_HISTORY)
        setHistory(PANE_HISTORY, tabHistory[active])
        setHistory(active, pane)
    }

    private fun setHistory(key: Int, stack: ArrayDeque<String>?) {
        if (stack == null) tabHistory.remove(key) else tabHistory[key] = stack
    }

    fun hasHistory(tabIndex: Int): Boolean = tabHistory[tabIndex]?.isNotEmpty() == true

    fun isChildTab(tabIndex: Int): Boolean {
        val p = _tabs.value.getOrNull(tabIndex)?.path ?: return false
        return openerTabs.containsKey(tabIndex) || p.startsWith("zip:") || p.startsWith("archive:") || p.startsWith("trash:")
    }

    /** Resolves the path bytes to navigate to on Back, or null if at a root tab. */
    fun resolveBackTarget(state: DirUiState, rootPathBytes: ByteArray): ByteArray? {
        val active = _activeTabIndex.value
        popHistory(active)?.let { return it.encodeToByteArray() }
        if (_tabs.value.size > 1 && isChildTab(active)) {
            closeTab(active)?.let { return it.path.encodeToByteArray() }
        }
        val crumbs = state.breadcrumbs
        if (crumbs.size > 1) return crumbs[crumbs.size - 2].pathBytes
        val display = state.currentPathDisplay
        if (display.startsWith("zip:") || display.startsWith("archive:")) {
            val prefix = if (display.startsWith("zip:")) "zip:" else "archive:"
            val archiveFilePath = display.removePrefix(prefix).substringBefore('!')
            java.io.File(archiveFilePath).parent?.let { return it.encodeToByteArray() }
        }
        if (display.startsWith("trash:")) return rootPathBytes
        return null
    }

    /** Returns the tab whose path must be loaded when the active tab was closed, else null. */
    fun closeTab(tabIndex: Int): TabItem? {
        val current = _tabs.value
        if (current.size <= 1 || tabIndex !in current.indices) return null
        val preferredOpener = openerTabs[tabIndex]
        val reindexed = current.filter { it.tabIndex != tabIndex }.mapIndexed { idx, tab -> tab.copy(tabIndex = idx) }
        shiftTabMetadataOnClose(tabIndex)
        _tabs.value = reindexed
        val active = _activeTabIndex.value
        val newActive = when {
            tabIndex == active && preferredOpener != null -> {
                val shifted = if (preferredOpener > tabIndex) preferredOpener - 1 else preferredOpener
                if (shifted in reindexed.indices) shifted else active.coerceAtMost(reindexed.lastIndex)
            }
            tabIndex < active -> active - 1
            tabIndex == active -> active.coerceAtMost(reindexed.lastIndex)
            else -> active
        }
        _activeTabIndex.value = newActive
        repo?.removeTab(current.lastIndex)
        reindexed.forEach { repo?.saveTab(it) }
        return if (tabIndex == active) reindexed[newActive] else null
    }

    private fun shiftTabMetadataOnClose(closedIdx: Int) {
        val nextHistory = HashMap<Int, ArrayDeque<String>>()
        tabHistory.forEach { (k, v) ->
            when {
                k < closedIdx -> nextHistory[k] = v
                k > closedIdx -> nextHistory[k - 1] = v
            }
        }
        tabHistory.clear()
        tabHistory.putAll(nextHistory)

        val nextOpeners = HashMap<Int, Int>()
        openerTabs.forEach { (k, v) ->
            if (k != closedIdx && v != closedIdx) {
                val nk = if (k > closedIdx) k - 1 else k
                val nv = if (v > closedIdx) v - 1 else v
                nextOpeners[nk] = nv
            }
        }
        openerTabs.clear()
        openerTabs.putAll(nextOpeners)
        secondPaneTab = when {
            secondPaneTab == closedIdx -> -1
            secondPaneTab > closedIdx -> secondPaneTab - 1
            else -> secondPaneTab
        }
    }

    fun switchTab(tabIndex: Int): TabItem? {
        val current = _tabs.value
        if (tabIndex in current.indices) {
            _activeTabIndex.value = tabIndex
            return current[tabIndex]
        }
        return null
    }

    fun activePath(): String = _tabs.value[_activeTabIndex.value].path

    fun updateCurrentTabPath(path: String) = updateTabPath(_activeTabIndex.value, path)

    private fun updateTabPath(index: Int, path: String) {
        val current = _tabs.value
        if (index in current.indices) {
            val updatedTab = current[index].copy(
                path = path,
                displayName = computeDisplayName(path),
            )
            val updatedList = current.toMutableList()
            updatedList[index] = updatedTab
            _tabs.value = updatedList
            repo?.saveTab(updatedTab)
        }
    }

    /** Tabs in [folder] go Home, and Back no longer leads into it. */
    fun leaveFolder(folder: String) {
        _tabs.value.forEachIndexed { i, tab -> if (isInside(tab.path, folder)) updateTabPath(i, "home:") }
        tabHistory.values.forEach { stack -> stack.removeAll { isInside(it, folder) } }
    }

    private var secondPaneTab = -1

    /**
     * Dual pane starts: the last tab other than the active one whose folder differs from the active folder is the
     * second pane. With none, a background tab opens on Home, or on [storageRoot] when the active folder is Home.
     */
    fun bindSecondPane(storageRoot: String): String {
        val activePath = _tabs.value.getOrNull(_activeTabIndex.value)?.path
        val idx = _tabs.value.indices.lastOrNull { it != _activeTabIndex.value && _tabs.value[it].path != activePath }
            ?: createNewTab(if (activePath == "home:") storageRoot else "home:", activate = false).tabIndex
        secondPaneTab = idx
        setHistory(PANE_HISTORY, tabHistory[idx]?.let { ArrayDeque(it) })
        return _tabs.value[idx].path
    }

    /** Dual pane ends: the second pane's folder goes back into its tab, or into a new tab when it has none. */
    fun releaseSecondPane(path: String) {
        val idx = secondPaneTab
        secondPaneTab = -1
        val history = tabHistory.remove(PANE_HISTORY)
        val count = _tabs.value.size
        if (idx in _tabs.value.indices && idx != _activeTabIndex.value) {
            updateTabPath(idx, path)
            setHistory(idx, history)
        } else if (openTab(path, activate = false).tabIndex == count) {
            setHistory(count, history)
        }
    }

    private fun computeDisplayName(path: String): String {
        val rawName = when {
            path == "home:" -> "Home"
            path.startsWith("home:cat/") -> HomeCategory.fromRoute(path)?.label ?: "Category"
            path == "trash:" || path.startsWith("trash:/") -> "Trash"
            path.startsWith("zip:") || path.startsWith("archive:") -> {
                val raw = path.removePrefix("zip:").removePrefix("archive:")
                val base = raw.substringBefore('!')
                if (raw.contains('!')) {
                    val inner = raw.substringAfter('!').trimEnd('/').substringAfterLast('/')
                    inner.ifEmpty { base.substringAfterLast('/') }.ifEmpty { "ARCHIVE" }
                } else {
                    base.substringAfterLast('/').ifEmpty { "ARCHIVE" }
                }
            }
            path.startsWith("saf:") && path.substringAfterLast('/').contains('%') -> PathCrumbBuilder.treeName(path)
            else -> path.substringAfterLast('/').ifEmpty { "ROOT" }
        }
        return formatTabDisplayName(rawName)
    }

    companion object {
        /** Also true for an archive that lies in the folder. */
        fun isInside(path: String, folder: String): Boolean =
            path.removePrefix("zip:").let { it == folder || it.startsWith("$folder/") }

        private const val MAX_TAB_LABEL_CHARS = 12

        /** Key of the second pane's history in [tabHistory]; below every tab index, so closing tabs leaves it alone. */
        private const val PANE_HISTORY = -1

        /** Truncates long archive/file tab labels while preserving extension (e.g. abcd...zip). */
        fun formatTabDisplayName(name: String, maxChars: Int = MAX_TAB_LABEL_CHARS): String {
            if (name.length <= maxChars) return name
            val dot = name.lastIndexOf('.')
            if (dot > 0 && dot < name.lastIndex) {
                val ext = name.substring(dot + 1)
                if (ext.length in 1..6) {
                    val prefixLen = (maxChars - 3 - ext.length).coerceAtLeast(3)
                    return "${name.take(prefixLen)}...$ext"
                }
            }
            return "${name.take((maxChars - 3).coerceAtLeast(3))}..."
        }
    }
}
