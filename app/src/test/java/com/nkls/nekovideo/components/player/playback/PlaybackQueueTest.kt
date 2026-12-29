package com.nkls.nekovideo.components.player.playback

import com.nkls.nekovideo.components.helpers.PlaylistManager
import org.junit.Assert.*
import org.junit.Test

class PlaybackQueueTest {
    private val queue = PlaybackQueue<String> { it }

    @Test fun repeatFollowsQueueChangesWithoutReopeningTheCurrentItem() {
        queue.repeat = PlaybackRepeat.ALL
        assertNull(queue.nextOnEnd())
        queue.set(listOf("a"), 0)
        assertTrue(queue.loopCurrentFile)
        val current = queue.current
        queue.add(1, listOf("b"))
        assertSame(current, queue.current)
        assertFalse(queue.loopCurrentFile)
        assertEquals(1, queue.nextOnEnd())
        queue.select(1)
        assertEquals(0, queue.nextOnEnd())
        queue.repeat = PlaybackRepeat.ONE
        assertEquals(1, queue.nextOnEnd())
        queue.repeat = PlaybackRepeat.OFF
        assertNull(queue.nextOnEnd())
    }

    @Test fun duplicatesKeepIdentityAcrossMovesAndInsertion() {
        queue.set(listOf("a", "a", "b"), 1)
        val playing = queue.current
        queue.move(1, 2, 0)
        queue.add(0, listOf("a"))
        assertSame(playing, queue.current)
        assertEquals(1, queue.index)
        assertFalse(queue.replace(0, 1, emptyList(), String::equals))
        assertSame(playing, queue.current)
        assertEquals(0, queue.index)
    }

    @Test fun changingMetadataPreservesIdentityButReplacingTheSourceDoesNot() {
        queue.set(listOf("video|old"), 0)
        val uid = queue.current!!.uid
        assertFalse(queue.replace(0, 1, listOf("video|new")) { a, b ->
            a.substringBefore('|') == b.substringBefore('|')
        })
        assertSame(uid, queue.current!!.uid)
        assertEquals("video|new", queue.pathAt(0))
        assertTrue(queue.replace(0, 1, listOf("other"), String::equals))
        assertNotSame(uid, queue.current!!.uid)
    }

    @Test fun removingCurrentSelectsSuccessorOrLastRemainingItem() {
        queue.set(listOf("a", "b", "c"), 1)
        assertTrue(queue.replace(1, 2, emptyList(), String::equals))
        assertEquals("c", queue.current!!.item)
        assertTrue(queue.replace(1, 2, emptyList(), String::equals))
        assertEquals("a", queue.current!!.item)
        assertTrue(queue.replace(0, 1, emptyList(), String::equals))
        assertNull(queue.current)
        assertNull(queue.nextOnEnd())
    }

    @Test fun shufflePreservesAllTenThousandEntriesAndDoesNotReshuffleOnRepeat() {
        queue.set(List(10_000) { "video-${it % 100}" }, 7813)
        val original = queue.entries.toList()
        val order = queue.setShuffleEnabled(true)
        assertEquals(0, queue.index)
        assertSame(original[7813], queue.current)
        assertEquals(original.indices.toList(), order.sorted())
        val expected = order.map { original[it] }
        queue.setShuffleEnabled(true)
        assertEquals(expected, queue.entries)
        queue.setShuffleEnabled(false)
        assertEquals(expected, queue.entries)
    }

    @Test fun navigationReadsLiveQueueAndKeepsCastHandoffIndependent() {
        try {
            queue.set(listOf("a", "b", "c"), 0)
            PlaylistManager.attach(queue)
            PlaylistManager.next()
            PlaylistManager.next()
            assertEquals(2, PlaylistManager.getRequestedIndex())
            assertEquals(0, PlaylistManager.getCurrentIndex())
            queue.select(2)
            PlaylistManager.confirmCurrentIndex(2)
            queue.move(2, 3, 0)
            assertEquals(0, PlaylistManager.getCurrentIndex())
            assertEquals(listOf("c", "a", "b"), PlaylistManager.getFullPlaylist())
            PlaylistManager.setPlaylist(listOf("remote"))
            queue.select(1)
            assertEquals(listOf("remote"), PlaylistManager.getFullPlaylist())
        } finally {
            PlaylistManager.clear()
        }
    }
}
