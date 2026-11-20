package org.leanbitlab.files2.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabsControllerTest {
    private fun threeTabs(): TabsController = TabsController(null, "/a").apply {
        openTab("/b")
        openTab("/c")
    }

    @Test
    fun closingActiveTabReturnsNextTabToLoad() {
        val tabs = threeTabs()
        tabs.switchTab(1)
        val next = tabs.closeTab(1)
        assertEquals("/c", next?.path)
        assertEquals(1, tabs.activeTabIndex.value)
        assertEquals(listOf(0, 1), tabs.tabs.value.map { it.tabIndex })
    }

    @Test
    fun closingLastActiveTabFallsBackToPrevious() {
        val tabs = threeTabs()
        val next = tabs.closeTab(2)
        assertEquals("/b", next?.path)
        assertEquals(1, tabs.activeTabIndex.value)
    }

    @Test
    fun closingTabBeforeActiveKeepsSameActiveTab() {
        val tabs = threeTabs()
        assertNull(tabs.closeTab(0))
        assertEquals("/c", tabs.tabs.value[tabs.activeTabIndex.value].path)
    }

    @Test
    fun lastRemainingTabCannotBeClosed() {
        val tabs = TabsController(null, "/a")
        assertNull(tabs.closeTab(0))
        assertEquals(1, tabs.tabs.value.size)
    }
}
