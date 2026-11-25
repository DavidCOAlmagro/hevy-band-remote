package io.github.davidcoalmagro.hevybandremote.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreSmokeTest {
    @Test
    fun runsKotlinOnTheJvm() {
        assertEquals(6, listOf(1, 2, 3).sum())
    }
}
