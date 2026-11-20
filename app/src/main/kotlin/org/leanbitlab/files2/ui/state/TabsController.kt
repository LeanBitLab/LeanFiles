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
                displayName = fallbackPath.substringAfterLast('/').ifEmpty { "ROOT" }
            )
            _tabs.value = listOf(defaultTab)
            _activeTabIndex.value = 0
            repo?.saveTab(defaultTab)
        }
    }

    /** Always appends a tab: the active tab tracks the current path, so deduping by path made "new tab" a no-op. */
    fun openTab(path: String) {
        val current = _tabs.value
        val newIdx = current.size
        val newTab = TabItem(
            tabIndex = newIdx,
            path = path,
            displayName = path.substringAfterLast('/').ifEmpty { "ROOT" }
        )
        val updated = current + newTab
        _tabs.value = updated
        _activeTabIndex.value = newIdx
        repo?.saveTab(newTab)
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
                displayName = path.substringAfterLast('/').ifEmpty { "ROOT" }
            )
            val updatedList = current.toMutableList()
            updatedList[active] = updatedTab
            _tabs.value = updatedList
            repo?.saveTab(updatedTab)
        }
    }
}
