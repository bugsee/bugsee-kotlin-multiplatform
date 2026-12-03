package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_t
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The report fields filters and the attachments provider share the SDK's report handler, which
 * is installed while any of them is set (#64).
 */
@OptIn(ExperimentalAtomicApi::class)
class BugseeReportHandlerSettersIosTest {

    @Test
    fun `the report handler is installed while any report hook is set`() {
        val internal = BugseeInternal()
        val installs = mutableListOf<Boolean>()
        internal.installReportHandler = { installs.add(it != null) }

        internal.setReportFieldsPreFilter { }
        internal.setReportFieldsPostFilter { it }
        internal.setReportAttachmentsProvider { emptyList() }
        internal.setReportFieldsPostFilter(null)
        internal.setReportAttachmentsProvider(null)
        internal.setReportFieldsPreFilter(null)
        internal.setReportFieldsPostFilter { it }
        internal.setReportFieldsPostFilter(null)
        internal.setReportAttachmentsProvider { emptyList() }
        internal.setReportAttachmentsProvider(null)

        assertEquals(listOf(true, true, true, true, true, false, true, false, true, false), installs)
    }

    // The remover finds no hook set and is paused inside the native removal. Without the lock the
    // provider setter installs the handler meanwhile, the remover then removes it, and the
    // provider never runs.
    @Test
    fun `a hook set while another setter removes the report handler keeps it installed`() {
        val internal = BugseeInternal()

        val installed = raceSetters(
            internal,
            first = { internal.setReportFieldsPostFilter(null) },
            second = { internal.setReportAttachmentsProvider { emptyList() } },
        )

        assertEquals(true, installed, "the last native install removed the report handler")
    }

    // The first setter clears the provider, finds the post-filter still set and is paused inside
    // the native install. Without the lock the second setter clears the post-filter and removes
    // the handler meanwhile, and the first then installs it with no hook set.
    @Test
    fun `clearing the last hook while another setter installs the report handler removes it`() {
        val internal = BugseeInternal()
        internal.installReportHandler = { }
        internal.setReportAttachmentsProvider { emptyList() }
        internal.setReportFieldsPostFilter { it }

        val installed = raceSetters(
            internal,
            first = { internal.setReportAttachmentsProvider(null) },
            second = { internal.setReportFieldsPostFilter(null) },
        )

        assertEquals(false, installed, "the last native install left the report handler installed")
    }

    /**
     * Runs [first] on one thread and pauses it inside its native install, then runs [second] on
     * another. With the lock [second] cannot finish while [first] is paused, so the pause times
     * out. Returns whether the last native install left a report handler installed.
     */
    private fun raceSetters(internal: BugseeInternal, first: () -> Unit, second: () -> Unit): Boolean? {
        val lastInstall = AtomicReference<Boolean?>(null)
        val installs = AtomicInt(0)
        val firstInside = dispatch_semaphore_create(0)
        val secondFinished = dispatch_semaphore_create(0)
        val firstDone = dispatch_semaphore_create(0)
        val secondDone = dispatch_semaphore_create(0)
        internal.installReportHandler = { handler ->
            if (installs.fetchAndAdd(1) == 0) {
                dispatch_semaphore_signal(firstInside)
                dispatch_semaphore_wait(secondFinished, inNanoseconds(1_000_000_000L))
            }
            lastInstall.store(handler != null)
        }

        background {
            first()
            dispatch_semaphore_signal(firstDone)
        }
        assertTrue(waitFor(firstInside), "the first setter did not reach the native install")
        background {
            second()
            dispatch_semaphore_signal(secondFinished)
            dispatch_semaphore_signal(secondDone)
        }
        assertTrue(waitFor(firstDone), "the first setter did not return")
        assertTrue(waitFor(secondDone), "the second setter did not return")
        return lastInstall.load()
    }

    private fun background(block: () -> Unit) {
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u), block)
    }

    private fun waitFor(semaphore: dispatch_semaphore_t): Boolean =
        dispatch_semaphore_wait(semaphore, inNanoseconds(5_000_000_000L)) == 0L

    private fun inNanoseconds(nanoseconds: Long) = dispatch_time(DISPATCH_TIME_NOW, nanoseconds)
}
