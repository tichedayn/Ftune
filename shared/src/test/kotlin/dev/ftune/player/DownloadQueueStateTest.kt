package dev.ftune.player

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadQueueStateTest {
    @Test
    fun enqueueSkipsDownloadedAndActiveItemsAndReplacesPreviousFailures() {
        val failed = DlEntry(1, BatchItem("same", "Old", "", null, null), "Old", "", DlStatus.FAILED)
        val active = DlEntry(2, BatchItem("active", "Active", "", null, null), "Active", "", DlStatus.ACTIVE)
        val replacement = BatchItem("same", "Retry", "", null, null)
        val fresh = BatchItem("new", "New", "", null, null)

        val update = enqueueDownloads(
            listOf(failed, active),
            3,
            listOf(replacement, fresh, fresh),
            setOf("already-downloaded")
        )

        assertEquals(listOf(active, DlEntry(3, replacement, "Retry", "", DlStatus.QUEUED), DlEntry(4, fresh, "New", "", DlStatus.QUEUED)), update.entries)
        assertEquals(5L, update.nextId)
    }

    @Test
    fun retryFailedRequeuesOnlyFailedEntriesAndClearsTheirErrors() {
        val failed = DlEntry(1, BatchItem("a", "A", "", null, null), "A", "", DlStatus.FAILED, "offline")
        val queued = DlEntry(2, BatchItem("b", "B", "", null, null), "B", "", DlStatus.QUEUED)
        val done = DlEntry(3, BatchItem("c", "C", "", null, null), "C", "", DlStatus.DONE)

        assertEquals(
            listOf(failed.copy(status = DlStatus.QUEUED, error = null), queued, done),
            retryFailedDownloads(listOf(failed, queued, done))
        )
    }
}
