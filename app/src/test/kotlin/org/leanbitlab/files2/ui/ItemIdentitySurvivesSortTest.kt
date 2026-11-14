package org.leanbitlab.files2.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.leanbitlab.files2.ui.goldens.DeterministicSnapshotFixture
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ItemIdentitySurvivesSortTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun itemIdentityAndRememberedStateSurviveSortingWithoutKeyChurn() {
        val initialSnap = DeterministicSnapshotFixture.buildSnapshot()
        val initialId0 = initialSnap.id(0) // Documents (101L)
        val initialId4 = initialSnap.id(4) // system_image.iso (105L)
        assertEquals(101L, initialId0)
        assertEquals(105L, initialId4)
        assertEquals(1L, initialSnap.permRev)

        // Reversed permutation (descending)
        val reversedPerm = intArrayOf(4, 3, 2, 1, 0)
        val sortedSnap = initialSnap.withSortedPerm(
            newGen = initialSnap.generation + 1,
            visCount = initialSnap.count,
            newPermRev = initialSnap.permRev + 1,
            perm = reversedPerm,
            newFlags = initialSnap.flags,
        )
        assertEquals(2L, sortedSnap.permRev)
        assertEquals(105L, sortedSnap.id(0)) // system_image.iso now at 0
        assertEquals(101L, sortedSnap.id(4)) // Documents now at 4

        // Maps to track remembered instance identity per item id across recompositions
        val rememberedTokens = mutableMapOf<Long, String>()
        var currentSnap by mutableStateOf(initialSnap)

        composeTestRule.setContent {
            val snap = currentSnap
            val permRev = snap.permRev // observable read in scope
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(
                    count = snap.count,
                    key = { row -> snap.id(row) }, // id-only key
                ) { row ->
                    val itemId = snap.id(row)
                    // State that is remembered per composable instance:
                    val token = remember {
                        "token_${itemId}_${System.identityHashCode(Any())}"
                    }
                    rememberedTokens[itemId] = token
                    BasicText(text = "item=${snap.displayName(row)} id=$itemId token=$token rev=$permRev")
                }
            }
        }

        composeTestRule.waitForIdle()

        // Capture initial remembered tokens for each item ID
        val tokenDocumentsInitial = rememberedTokens[101L]
        val tokenIsoInitial = rememberedTokens[105L]
        assertNotNull(tokenDocumentsInitial)
        assertNotNull(tokenIsoInitial)
        assertNotEquals(tokenDocumentsInitial, tokenIsoInitial)

        // Verify initial displayed text
        composeTestRule.onNodeWithText("item=Documents id=101 token=$tokenDocumentsInitial rev=1").assertIsDisplayed()
        composeTestRule.onNodeWithText("item=system_image.iso id=105 token=$tokenIsoInitial rev=1").assertIsDisplayed()

        // Trigger sort update with new permRev
        currentSnap = sortedSnap
        composeTestRule.waitForIdle()

        // After sort: item 101L moved from row 0 to row 4, rev changed from 1 to 2
        val tokenDocumentsAfterSort = rememberedTokens[101L]
        val tokenIsoAfterSort = rememberedTokens[105L]

        // CRITICAL ASSERTION: The remembered tokens MUST be identical.
        // If keys had churned (e.g. if key included permRev), the composable would have been disposed
        // and a new token generated. Identity survival proves id-only keys without churn!
        assertEquals("Item 101L identity must survive sorting", tokenDocumentsInitial, tokenDocumentsAfterSort)
        assertEquals("Item 105L identity must survive sorting", tokenIsoInitial, tokenIsoAfterSort)

        // Verify new composable rendered with updated permRev while preserving item token
        composeTestRule.onNodeWithText("item=Documents id=101 token=$tokenDocumentsInitial rev=2").assertIsDisplayed()
        composeTestRule.onNodeWithText("item=system_image.iso id=105 token=$tokenIsoInitial rev=2").assertIsDisplayed()
    }
}
