package org.leanbitlab.files2.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.leanbitlab.files2.data.model.TabItem
import org.leanbitlab.files2.data.repo.MetadataRepository

class TabsController(
    private val repo: MetadataRepository? = null,
    initialPath: String = "/storage/emulated/0",
) {
    private val _tabs = MutableStateFlow<List<TabItem>>(emptyList())
    val tabs: StateFlow<List<TabItem>> = _tabs.asStateFlow()

    private val _activeTabIndex = MutableStateFlow(0)
    val activeTabIndex: StateFlow<Int> = _activeTabIndex.asStateFlow()

    init {
        loadInitialTabs(initialPath)
    }

    private fun loadInitialTabs(fallbackPath: String) {
        val persisted = repo?.getTabs() ?: emptyList()
        if (persisted.isNotEmpty()) {
            _tabs.value = persisted
            _activeTabIndex.value = 0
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
    fun openTab(path: String, title: String? = null, deduplicate: Boolean = true): TabItem {
        val current = _tabs.value
        if (deduplicate) {
            val existingIdx = current.indexOfFirst { it.path == path }
            if (existingIdx >= 0) {
                _activeTabIndex.value = existingIdx
                return current[existingIdx]
            }
        }
        val newIdx = current.size
        val newTab = TabItem(
            tabIndex = newIdx,
            path = path,
            displayName = title ?: computeDisplayName(path)
        )
        val updated = current + newTab
        _tabs.value = updated
        _activeTabIndex.value = newIdx
        repo?.saveTab(newTab)
        return newTab
    }

    /** Appends a new tab unconditionally. */
    fun createNewTab(path: String, title: String? = null): TabItem {
        return openTab(path, title, deduplicate = false)
    }

    /** Returns the tab whose path must be loaded when the active tab was closed, else null. */
    fun closeTab(tabIndex: Int): TabItem? {
        val current = _tabs.value
        if (current.size <= 1 || tabIndex !in current.indices) return null
        val reindexed = current.filter { it.tabIndex != tabIndex }.mapIndexed { idx, tab -> tab.copy(tabIndex = idx) }
        _tabs.value = reindexed
        val active = _activeTabIndex.value
        val newActive = when {
            tabIndex < active -> active - 1
            tabIndex == active -> active.coerceAtMost(reindexed.lastIndex)
            else -> active
        }
        _activeTabIndex.value = newActive
        // Rows are keyed by index: re-save the shifted tabs, then drop the now-unused last index.
        repo?.removeTab(current.lastIndex)
        reindexed.forEach { repo?.saveTab(it) }
        return if (tabIndex == active) reindexed[newActive] else null
    }

    fun switchTab(tabIndex: Int): TabItem? {
        val current = _tabs.value
        if (tabIndex in current.indices) {
            _activeTabIndex.value = tabIndex
            return current[tabIndex]
        }
        return null
    }

    fun updateCurrentTabPath(path: String) {
        val current = _tabs.value
        val active = _activeTabIndex.value
        if (active in current.indices) {
            val updatedTab = current[active].copy(
                path = path,
                displayName = computeDisplayName(path),
            )
            val updatedList = current.toMutableList()
            updatedList[active] = updatedTab
            _tabs.value = updatedList
            repo?.saveTab(updatedTab)
        }
    }

    private fun computeDisplayName(path: String): String {
        return when {
            path == "trash:" || path.startsWith("trash:/") -> "Trash"
            path.startsWith("zip:") || path.startsWith("archive:") -> {
                val raw = path.removePrefix("zip:").removePrefix("archive:")
                if (raw.contains('!')) {
                    raw.substringAfterLast('/').ifEmpty { "ARCHIVE" }
                } else {
                    raw.substringAfterLast('/').ifEmpty { "ARCHIVE" }
                }
            }
            else -> path.substringAfterLast('/').ifEmpty { "ROOT" }
        }
    }
}
