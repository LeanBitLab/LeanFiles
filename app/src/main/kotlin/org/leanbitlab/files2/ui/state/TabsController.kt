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

    fun openTab(path: String) {
        val current = _tabs.value
        val existingIdx = current.indexOfFirst { it.path == path }
        if (existingIdx >= 0) {
            _activeTabIndex.value = existingIdx
            return
        }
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

    fun closeTab(tabIndex: Int) {
        val current = _tabs.value
        if (current.size <= 1) return
        val filtered = current.filter { it.tabIndex != tabIndex }
        val reindexed = filtered.mapIndexed { idx, tab -> tab.copy(tabIndex = idx) }
        _tabs.value = reindexed
        val active = _activeTabIndex.value
        if (active >= reindexed.size) {
            _activeTabIndex.value = reindexed.size - 1
        }
        repo?.removeTab(tabIndex)
        reindexed.forEach { repo?.saveTab(it) }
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
