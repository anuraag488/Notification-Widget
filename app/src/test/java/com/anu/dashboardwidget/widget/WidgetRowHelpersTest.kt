package com.anu.dashboardwidget.widget

import com.anu.dashboardwidget.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRowHelpersTest {

    @Test
    fun collectionBitmapBudget_enforcesCapAndRejectsInvalidBytes() {
        val budget = CollectionBitmapBudget(1_000)
        assertFalse(budget.canFitBytes(0))
        assertFalse(budget.tryTakeBytes(-10))
        assertTrue(budget.canFitBytes(600))
        assertTrue(budget.tryTakeBytes(600))
        assertEquals(400, budget.remainingBytes)
        assertFalse(budget.tryTakeBytes(401))
        assertTrue(budget.tryTakeBytes(400))
        assertEquals(0, budget.remainingBytes)
    }

    @Test
    fun stablePositiveHash64_isDeterministicAndNonNegative() {
        val h1 = stablePositiveHash64("0|com.whatsapp|1|null|10234")
        val h2 = stablePositiveHash64("0|com.whatsapp|1|null|10234")
        val h3 = stablePositiveHash64("0|com.whatsapp|2|null|10234")
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
        assertTrue(h1 >= 0L)
        assertTrue(h3 >= 0L)
    }

    @Test
    fun resolveMediaActionIcon_mapsStandardControlsAndSkipsUnknown() {
        assertEquals(R.drawable.ic_media_pause to true, NotificationRowBinder.resolveMediaActionIcon("Play/Pause", isPlaying = true))
        assertEquals(R.drawable.ic_media_play to true, NotificationRowBinder.resolveMediaActionIcon("Play/Pause", isPlaying = false))
        assertEquals(R.drawable.ic_media_prev to false, NotificationRowBinder.resolveMediaActionIcon("Previous", isPlaying = null))
        assertEquals(R.drawable.ic_media_next to false, NotificationRowBinder.resolveMediaActionIcon("Skip", isPlaying = null))
        assertEquals(R.drawable.ic_media_replay to false, NotificationRowBinder.resolveMediaActionIcon("Rewind 15s", isPlaying = null))
        assertEquals(R.drawable.ic_media_forward to false, NotificationRowBinder.resolveMediaActionIcon("Fast Forward 30s", isPlaying = null))
        assertNull(NotificationRowBinder.resolveMediaActionIcon("Add to playlist", isPlaying = null))
        assertNull(NotificationRowBinder.resolveMediaActionIcon("Dislike", isPlaying = null))
    }
}
