package com.numan.wcmp.core.background

import org.junit.Assert.assertEquals
import org.junit.Test

class WcmpWorkSchedulerTest {

    @Test
    fun `app sync keeps its work name`() {
        assertEquals("WCMP_INSTALLED_APPS_SYNC", WcmpWorkManager.SYNC_WORK_NAME)
    }
}
