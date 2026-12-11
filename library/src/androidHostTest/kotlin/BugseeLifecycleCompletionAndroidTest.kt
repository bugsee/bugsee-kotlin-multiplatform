package com.bugsee.kmp.internal

import android.util.Log
import com.bugsee.kmp.BugseeLaunchOptions
import com.bugsee.kmp.applicationContext
import com.bugsee.library.contracts.common.Callback1
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mockStatic
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.Serializable
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The completion overloads of launch, stop and relaunch pass a callback to the SDK's (#74). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BugseeLifecycleCompletionAndroidTest {
    private var savedContext = applicationContext

    @Before
    fun setContext() {
        savedContext = applicationContext
        applicationContext = RuntimeEnvironment.getApplication()
    }

    @After
    fun restore() {
        applicationContext = savedContext
    }

    @Suppress("UNCHECKED_CAST")
    private fun booleanCallback(): ArgumentCaptor<Callback1<Boolean>> =
        ArgumentCaptor.forClass(Callback1::class.java) as ArgumentCaptor<Callback1<Boolean>>

    @Test
    fun `launch passes the SDK's result to onComplete`() {
        val results = mutableListOf<Boolean>()
        val callback = booleanCallback()

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().launch("token", BugseeLaunchOptions()) { results += it }

            sdk.verify {
                com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("token"), any<Map<String, Serializable>>(), callback.capture())
            }
        }
        callback.value.run(true)
        callback.value.run(false)
        callback.value.run(null)

        assertEquals(listOf(true, false, false), results)
    }

    @Test
    fun `launch without onComplete passes no callback`() {
        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().launch("token", BugseeLaunchOptions())

            sdk.verify {
                com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("token"), any<Map<String, Serializable>>())
            }
        }
    }

    // Without a context the SDK finds one itself; a refusal is also a warning there.
    @Test
    fun `launch without a context warns on a refusal and still completes`() {
        applicationContext = null
        val results = mutableListOf<Boolean>()
        val callback = booleanCallback()

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().launch("token", null) { results += it }

            sdk.verify {
                com.bugsee.library.Bugsee.launch(
                    org.mockito.ArgumentMatchers.isNull(), eq("token"), eq(hashMapOf<String, Serializable>()), callback.capture(),
                )
            }
        }
        callback.value.run(false)

        assertEquals(listOf(false), results)
        val warnings = ShadowLog.getLogsForTag("BugseeInternal").filter { it.type == Log.WARN }
        assertEquals(1, warnings.size, warnings.map { it.msg }.toString())
    }

    @Test
    fun `stop calls onStopped when the SDK's stop completes`() {
        var stopped = 0
        val callback = ArgumentCaptor.forClass(Runnable::class.java)

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().stop { stopped++ }

            sdk.verify { com.bugsee.library.Bugsee.stop(callback.capture()) }
        }
        assertEquals(0, stopped)
        callback.value.run()

        assertEquals(1, stopped)
    }

    @Test
    fun `relaunch passes the SDK's result to onComplete`() {
        val results = mutableListOf<Boolean>()
        val callback = booleanCallback()

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().relaunch(null as BugseeLaunchOptions?) { results += it }

            // No options: an empty map, as relaunch(null) passes.
            sdk.verify { com.bugsee.library.Bugsee.relaunch(eq(hashMapOf<String, Serializable>()), callback.capture()) }
        }
        callback.value.run(false)

        assertEquals(listOf(false), results)
    }

    @Test
    fun `a throwing completion is logged and does not reach the SDK`() {
        val launch = booleanCallback()
        val stop = ArgumentCaptor.forClass(Runnable::class.java)
        val relaunch = booleanCallback()

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            val bugseeInternal = BugseeInternal()
            bugseeInternal.launch("token", null) { error("launch") }
            bugseeInternal.stop { error("stop") }
            bugseeInternal.relaunch(null as BugseeLaunchOptions?) { error("relaunch") }

            sdk.verify {
                com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("token"), eq(hashMapOf<String, Serializable>()), launch.capture())
            }
            sdk.verify { com.bugsee.library.Bugsee.stop(stop.capture()) }
            sdk.verify { com.bugsee.library.Bugsee.relaunch(eq(hashMapOf<String, Serializable>()), relaunch.capture()) }
        }
        launch.value.run(true)
        stop.value.run()
        relaunch.value.run(true)

        val errors = ShadowLog.getLogsForTag("Bugsee").filter { it.type == Log.ERROR }.map { it.msg }
        for (call in listOf("launch", "stop", "relaunch")) {
            assertTrue("$call: the completion callback threw" in errors, errors.toString())
        }
    }
}
