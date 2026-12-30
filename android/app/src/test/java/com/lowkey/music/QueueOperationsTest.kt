package com.lowkey.music

import com.lowkey.music.model.LowkeyRepeatMode
import com.lowkey.music.model.QueueOperations
import com.lowkey.music.model.TrackItem
import com.lowkey.music.model.UnifiedPlaybackSnapshot
import com.lowkey.music.model.UnifiedSearchEntry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueOperationsTest {

    @Test
    fun moveItemTracksCurrentIndexAcrossAllDirections() {
        val base = listOf("A", "B", "C", "D")

        // Moving active item from index 1 -> 3
        val moveActive = QueueOperations.moveItem(base, currentIndex = 1, fromIndex = 1, toIndex = 3)
        assertEquals(listOf("A", "C", "D", "B"), moveActive.queue)
        assertEquals(3, moveActive.currentIndex)

        // Moving item before active (0) past active (1 -> 2) shifts currentIndex down
        val moveBeforePastActive = QueueOperations.moveItem(base, currentIndex = 1, fromIndex = 0, toIndex = 2)
        assertEquals(listOf("B", "C", "A", "D"), moveBeforePastActive.queue)
        assertEquals(0, moveBeforePastActive.currentIndex)
        assertEquals("B", moveBeforePastActive.queue[moveBeforePastActive.currentIndex])

        // Moving item after active (3) before active (1 -> 0) shifts currentIndex up
        val moveAfterBeforeActive = QueueOperations.moveItem(base, currentIndex = 1, fromIndex = 3, toIndex = 0)
        assertEquals(listOf("D", "A", "B", "C"), moveAfterBeforeActive.queue)
        assertEquals(2, moveAfterBeforeActive.currentIndex)
        assertEquals("B", moveAfterBeforeActive.queue[moveAfterBeforeActive.currentIndex])
    }

    @Test
    fun removeItemAdjustsActiveIndexAndStableKeysHandleDuplicates() {
        val base = listOf("A", "B", "C", "D")

        val rmBefore = QueueOperations.removeItem(base, currentIndex = 2, removeIndex = 0)
        assertEquals(listOf("B", "C", "D"), rmBefore.queue)
        assertEquals(1, rmBefore.currentIndex)
        assertFalse(rmBefore.removedActiveTrack)

        val rmAfter = QueueOperations.removeItem(base, currentIndex = 1, removeIndex = 3)
        assertEquals(listOf("A", "B", "C"), rmAfter.queue)
        assertEquals(1, rmAfter.currentIndex)
        assertFalse(rmAfter.removedActiveTrack)

        val rmActiveLast = QueueOperations.removeItem(base, currentIndex = 3, removeIndex = 3)
        assertEquals(listOf("A", "B", "C"), rmActiveLast.queue)
        assertEquals(2, rmActiveLast.currentIndex)
        assertTrue(rmActiveLast.removedActiveTrack)

        val keys = QueueOperations.stableQueueKeys(listOf("yt:1", "audio:2", "yt:1", "yt:3"))
        assertEquals(listOf("yt:1#1", "audio:2#1", "yt:1#2", "yt:3#1"), keys)
    }

    @Test
    fun repeatModeCyclesAndPersistsIncludingLegacySnapshots() {
        assertEquals(LowkeyRepeatMode.ALL, LowkeyRepeatMode.OFF.next())
        assertEquals(LowkeyRepeatMode.ONE, LowkeyRepeatMode.ALL.next())
        assertEquals(LowkeyRepeatMode.OFF, LowkeyRepeatMode.ONE.next())

        val track = TrackItem(id = "t1", title = "Song", artist = "Artist")
        val snapAll = UnifiedPlaybackSnapshot(
            playlistId = "pl",
            playlistName = "Playlist",
            entries = listOf(UnifiedSearchEntry.Audio(track)),
            currentIndex = 0,
            repeatMode = LowkeyRepeatMode.ALL
        )
        val restoredAll = UnifiedPlaybackSnapshot.fromJson(snapAll.toJson())
        assertEquals(LowkeyRepeatMode.ALL, restoredAll?.repeatMode)

        val snapOne = snapAll.copy(repeatMode = LowkeyRepeatMode.ONE)
        assertEquals(LowkeyRepeatMode.ONE, UnifiedPlaybackSnapshot.fromJson(snapOne.toJson())?.repeatMode)

        val legacyOne = JSONObject(snapAll.toJson().toString()).apply {
            remove("repeatMode")
            put("repeatEnabled", true)
        }
        assertEquals(LowkeyRepeatMode.ONE, UnifiedPlaybackSnapshot.fromJson(legacyOne)?.repeatMode)
    }
}
