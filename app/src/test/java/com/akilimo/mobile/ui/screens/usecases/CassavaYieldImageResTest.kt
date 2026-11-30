package com.akilimo.mobile.ui.screens.usecases

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Regression for GlitchTip issue 140: the screen drew the drawable ID saved in the database by an older build,
 * which no longer exists after an update. The image must come from the sort order alone.
 */
class CassavaYieldImageResTest {

    @Test
    fun `each of the five options has its own drawable`() {
        val ids = (1..5).map { cassavaYieldImageRes(it) }
        assertEquals(5, ids.toSet().size)
        ids.forEach { assertNotEquals(0, it) }
    }

    @Test
    fun `an unknown sort order falls back to a real drawable`() {
        assertNotEquals(0, cassavaYieldImageRes(0))
        assertNotEquals(0, cassavaYieldImageRes(99))
    }
}
