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
    fun leavingAFolderSendsItsTabsHomeAndClearsItsHistory() {
        val tabs = TabsController(null, "saf:t/A")
        for (p in listOf("saf:t/A/sub", "zip:saf:t/A/x.zip!in", "saf:t/A%2Fsub", "/b")) tabs.openTab(p)
        tabs.pushHistory(4, "/c")
        tabs.pushHistory(4, "saf:t/A/sub")
        tabs.leaveFolder("saf:t/A")
        assertEquals(listOf("home:", "home:", "home:", "saf:t/A%2Fsub", "/b"), tabs.tabs.value.map { it.path })
        assertEquals("/c", tabs.popHistory(4))
        assertNull(tabs.popHistory(4))
    }

    @Test
    fun lastRemainingTabCannotBeClosed() {
        val tabs = TabsController(null, "/a")
        assertNull(tabs.closeTab(0))
        assertEquals(1, tabs.tabs.value.size)
    }

    @Test
    fun createNewTabAlwaysAppendsEvenForDuplicatePath() {
        val tabs = TabsController(null, "/storage/emulated/0")
        assertEquals(1, tabs.tabs.value.size)
        assertEquals(0, tabs.activeTabIndex.value)

        val created = tabs.createNewTab("/storage/emulated/0")
        assertEquals(2, tabs.tabs.value.size)
        assertEquals(1, tabs.activeTabIndex.value)
        assertEquals(1, created.tabIndex)
        assertEquals("/storage/emulated/0", created.path)

        // Ensure third tab also appends and activates
        val third = tabs.createNewTab("/storage/emulated/0/Download")
        assertEquals(3, tabs.tabs.value.size)
        assertEquals(2, tabs.activeTabIndex.value)
        assertEquals(2, third.tabIndex)
    }

    @Test
    fun openTabWithDeduplicateSwitchesToExisting() {
        val tabs = TabsController(null, "/storage/emulated/0")
        assertEquals(1, tabs.tabs.value.size)

        tabs.openTab("/storage/emulated/0/Pictures", deduplicate = true)
        assertEquals(2, tabs.tabs.value.size)
        assertEquals(1, tabs.activeTabIndex.value)

        // Switching back to index 0, then opening Pictures again should switch without appending
        tabs.switchTab(0)
        assertEquals(0, tabs.activeTabIndex.value)
        tabs.openTab("/storage/emulated/0/Pictures", deduplicate = true)
        assertEquals(2, tabs.tabs.value.size)
        assertEquals(1, tabs.activeTabIndex.value)
    }

    @Test
    fun longArchiveTabNameIsAbbreviatedKeepingExtension() {
        val tabs = TabsController(null, "/storage/emulated/0")
        val tab = tabs.openTab("zip:/storage/emulated/0/Download/my_very_long_archive.zip", "my_very_long_archive.zip")
        assertEquals("my_ver...zip", tab.displayName)
        assertEquals("abcdef...zip", TabsController.formatTabDisplayName("abcdef_backup_2026.zip"))
    }

    @Test
    fun closingChildArchiveTabReturnsToOpenerTab() {
        val tabs = TabsController(null, "/storage/emulated/0")
        tabs.createNewTab("home:")
        tabs.switchTab(0)
        tabs.openTab("zip:/storage/emulated/0/Download/test.zip", "test.zip", recordOpener = true)
        assertEquals(2, tabs.activeTabIndex.value)
        val backTo = tabs.closeTab(2)
        assertEquals("/storage/emulated/0", backTo?.path)
        assertEquals(0, tabs.activeTabIndex.value)
    }

    @Test
    fun tabHistoryPushesAndPopsPreviousPages() {
        val tabs = TabsController(null, "home:")
        tabs.pushHistory(0, "home:")
        tabs.pushHistory(0, "home:cat/IMAGES")
        assertEquals("home:cat/IMAGES", tabs.popHistory(0))
        assertEquals("home:", tabs.popHistory(0))
        assertNull(tabs.popHistory(0))
    }

    @Test
    fun secondPaneOpensAHomeTabWithOneTabAndWritesBackToIt() {
        val tabs = TabsController(null, "/a")
        assertEquals("home:", tabs.bindSecondPane("/root"))
        assertEquals(listOf("/a", "home:"), tabs.tabs.value.map { it.path })
        tabs.releaseSecondPane("/x")
        assertEquals(listOf("/a", "/x"), tabs.tabs.value.map { it.path })
        assertEquals(0, tabs.activeTabIndex.value)
    }

    @Test
    fun secondPaneIsTheLastTabAndWritesBackToIt() {
        val tabs = threeTabs().apply { switchTab(0) }
        assertEquals("/c", tabs.bindSecondPane("/root"))
        tabs.releaseSecondPane("/d")
        assertEquals(listOf("/a", "/b", "/d"), tabs.tabs.value.map { it.path })
    }

    @Test
    fun secondPaneSkipsTheActiveLastTab() {
        val tabs = threeTabs()
        assertEquals("/b", tabs.bindSecondPane("/root"))
    }

    @Test
    fun secondPaneNeverRepeatsTheActiveFolder() {
        val tabs = TabsController(null, "home:").apply { createNewTab("home:", activate = false) }
        assertEquals("/root", tabs.bindSecondPane("/root"))
        assertEquals(listOf("home:", "home:", "/root"), tabs.tabs.value.map { it.path })
        assertEquals("/root", tabs.bindSecondPane("/root"))
        assertEquals(3, tabs.tabs.value.size)
    }

    @Test
    fun closingAnEarlierTabKeepsTheSecondPaneOnItsTab() {
        val tabs = threeTabs().apply { switchTab(0) }
        tabs.bindSecondPane("/root")
        tabs.closeTab(1)
        tabs.releaseSecondPane("/d")
        assertEquals(listOf("/a", "/d"), tabs.tabs.value.map { it.path })
    }

    @Test
    fun secondPaneHistoryGoesBackToItsTabAndSurvivesClosingAnother() {
        val tabs = threeTabs()
        tabs.switchTab(0)
        tabs.pushHistory(0, "/a0")
        tabs.pushHistory(2, "/c0")
        tabs.bindSecondPane("/root")
        tabs.closeTab(1)
        tabs.pushPaneHistory("/c")
        tabs.releaseSecondPane("/c/sub")
        assertEquals("/c/sub", tabs.tabs.value[1].path)
        assertEquals("/c", tabs.popHistory(1))
        assertEquals("/c0", tabs.popHistory(1))
        assertEquals("/a0", tabs.popHistory(0))
    }
}
