package me.kumaravel.cloudvideoplayer

import me.kumaravel.cloudvideoplayer.util.LocalLibraryMerger
import me.kumaravel.cloudvideoplayer.util.LocalMovie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibraryMergerTest {

    @Test
    fun mergesUniqueMoviesFromBothPeers() {
        val local = listOf(
            LocalMovie("1", "Alpha", "https://example.com/a.mp4", updatedAtMs = 100L)
        )
        val remote = listOf(
            LocalMovie("2", "Beta", "https://example.com/b.mp4", updatedAtMs = 200L)
        )

        val result = LocalLibraryMerger.merge(local, remote, nowMs = 300L)
        assertTrue(result.changed)
        assertEquals(listOf("Beta", "Alpha"), LocalLibraryMerger.activeMovies(result.merged).map { it.title })
    }

    @Test
    fun lastWriteWinsResolvesEdits() {
        val local = listOf(
            LocalMovie("1", "Old Title", "https://example.com/a.mp4", updatedAtMs = 100L)
        )
        val remote = listOf(
            LocalMovie("1", "New Title", "https://example.com/a.mp4", updatedAtMs = 250L)
        )

        val result = LocalLibraryMerger.merge(local, remote, nowMs = 300L)
        assertTrue(result.changed)
        assertEquals("New Title", result.merged.single().title)
    }

    @Test
    fun newerTombstonePropagatesDeletion() {
        val local = listOf(
            LocalMovie("1", "Alpha", "https://example.com/a.mp4", updatedAtMs = 100L, deleted = false)
        )
        val remote = listOf(
            LocalMovie("1", "Alpha", "https://example.com/a.mp4", updatedAtMs = 200L, deleted = true)
        )

        val result = LocalLibraryMerger.merge(local, remote, nowMs = 300L)
        assertTrue(result.changed)
        assertTrue(result.merged.single().deleted)
        assertTrue(LocalLibraryMerger.activeMovies(result.merged).isEmpty())
    }

    @Test
    fun identicalListsReportNoChange() {
        val items = listOf(
            LocalMovie("1", "Alpha", "https://example.com/a.mp4", updatedAtMs = 100L)
        )
        val result = LocalLibraryMerger.merge(items, items, nowMs = 300L)
        assertFalse(result.changed)
    }

    @Test
    fun tieBreakerPrefersDeletionDeterministically() {
        val active = LocalMovie("1", "Alpha", "https://example.com/a.mp4", updatedAtMs = 500L, deleted = false)
        val tombstone = LocalMovie("1", "Alpha", "https://example.com/a.mp4", updatedAtMs = 500L, deleted = true)

        val r1 = LocalLibraryMerger.merge(listOf(active), listOf(tombstone), nowMs = 600L)
        val r2 = LocalLibraryMerger.merge(listOf(tombstone), listOf(active), nowMs = 600L)
        assertTrue(r1.merged.single().deleted)
        assertTrue(r2.merged.single().deleted)
    }

    @Test
    fun prunesExpiredTombstonesOnly() {
        val now = 40L * 24L * 60L * 60L * 1000L
        val oldTombstone = LocalMovie("old", "Old", "https://example.com/old.mp4", updatedAtMs = 1_000L, deleted = true)
        val recentTombstone = LocalMovie("recent", "Recent", "https://example.com/r.mp4", updatedAtMs = now - 1_000L, deleted = true)
        val oldActive = LocalMovie("active", "Active", "https://example.com/a.mp4", updatedAtMs = 1_000L, deleted = false)

        val result = LocalLibraryMerger.merge(listOf(oldTombstone, recentTombstone, oldActive), emptyList(), nowMs = now)
        assertEquals(setOf("recent", "active"), result.merged.map { it.id }.toSet())
    }
}
