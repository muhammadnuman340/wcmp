package com.numan.wcmp.core.problems

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.feature.settings.problemReport
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class ProblemsTest {

    private val kept = mutableListOf<Pair<String, String>>()

    @After
    fun stopKeeping() = Problems.keepWith { _, _ -> }

    @Test
    fun `an error is kept with what caused it, and work that was called off is not`() {
        Problems.keepWith { place, detail -> kept += place to detail }
        Problems.note("Saving a photo", IllegalStateException("No space", RuntimeException("Disk full")))
        Problems.note("Saving a photo", CancellationException("Left the screen"))
        assertEquals(
            listOf("Saving a photo" to "IllegalStateException: No space\nbecause of RuntimeException: Disk full"), kept
        )
    }

    @Test
    fun `the text to copy says which phone, when, where and what`() {
        val problem = SecurityEventEntity(
            id = "1", type = "PROBLEM", severity = "", title = "Taking a photo", description = "Camera in use",
            trigger = "", timestamp = 0, evidenceCount = 0, duration = 0
        )
        val text = problemReport(listOf(problem), "Pixel 9, Android 16", ZoneOffset.UTC)
        assertTrue(text, text.endsWith("Pixel 9, Android 16\n\n1970-01-01 00:00:00  Taking a photo\nCamera in use"))
    }
}
