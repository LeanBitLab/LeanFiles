package org.leanbitlab.files2.host

import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveOpsTest {
    @Test
    fun reportsBusyOnlyWhenTheFirstStartsAndTheLastEnds() {
        val events = mutableListOf<Boolean>()
        val ops = ActiveOps { events += it }
        ops.begin()
        ops.begin()
        ops.end()
        assertEquals("one op is still running", listOf(true), events)
        ops.end()
        assertEquals(listOf(true, false), events)
    }

    @Test
    fun aSecondRunAfterTheFirstEndedReportsBusyAgain() {
        val events = mutableListOf<Boolean>()
        val ops = ActiveOps { events += it }
        ops.begin(); ops.end(); ops.begin(); ops.end()
        assertEquals(listOf(true, false, true, false), events)
    }
}
