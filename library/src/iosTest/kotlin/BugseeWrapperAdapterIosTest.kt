package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import com.bugsee.kmp.internal.BugseeInternalApi
import com.bugsee.kmp.internal.BugseeManagedHierarchy
import kotlinx.cinterop.BetaInteropApi
import platform.Foundation.NSClassFromString
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import platform.Foundation.NSSelectorFromString
import platform.Foundation.valueForKey
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import swiftPMImport.com.bugsee.library.BGSDataRequestResultCallbackProtocol
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(BugseeInternalApi::class)
class BugseeWrapperAdapterIosTest {

    @AfterTest
    fun clearManagedHierarchy() {
        BugseeManagedHierarchy.capture = null
    }

    @Test
    fun `the adapter describes this library as the Android adapter does`() {
        val adapter = BugseeWrapperAdapter()

        assertEquals("kmp", adapter.wrapperType())
        assertEquals(BuildKonfig.libraryVersion, adapter.wrapperVersion())
        assertEquals(BuildKonfig.buildChecksum, adapter.wrapperBuild())
        assertEquals(mapOf<Any?, Any?>("runtime" to KotlinVersion.CURRENT.toString()), adapter.context())
    }

    @Test
    fun `a data request is answered at once without data`() {
        val results = mutableListOf<String?>()
        val callback = object : NSObject(), BGSDataRequestResultCallbackProtocol {
            override fun onResult(data: String?) {
                results += data
            }
        }

        BugseeWrapperAdapter().requestDataWithType("vh", callback)

        assertEquals(listOf<String?>(null), results)
    }

    // The SDK has no public getter for the registered wrapper or for what it reports. Both are read
    // here from SDK internals through key-value coding: the BGSBugseeEnvironment singleton keeps the
    // adapter, and +[BGSEnvironment wrapperDictionary] builds the session's sdk.wrapper from it.
    // Each key is checked with respondsToSelector first: valueForKey on an unknown key raises an
    // Objective-C exception, which would end the whole test process instead of failing this test.

    @Test
    fun `a vh request is answered with the managed hierarchy and any other type without data`() {
        BugseeManagedHierarchy.capture = { "{\"class_name\":\"Tree\"}" }

        assertEquals(listOf<String?>("{\"class_name\":\"Tree\"}"), request("vh"))
        assertEquals(listOf<String?>(null), request("something-else"))
    }

    @Test
    fun `a capture that throws is answered once with nothing`() {
        // An Error, as IrLinkageError is: the catch-all is not for exceptions only.
        BugseeManagedHierarchy.capture = { throw Error("simulated: the capture failed") }

        assertEquals(listOf<String?>(null), request("vh"))
    }

    @Test
    fun `a vh request off the main thread is answered once on the main thread`() {
        assertTrue(NSThread.isMainThread, "the test runs on the main thread")
        BugseeManagedHierarchy.capture = { "{\"answeredOnMain\":${NSThread.isMainThread}}" }
        val answers = mutableListOf<String?>()
        val callback = object : NSObject(), BGSDataRequestResultCallbackProtocol {
            override fun onResult(data: String?) {
                answers += data
            }
        }

        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
            BugseeWrapperAdapter().requestDataWithType("vh", callback)
        }
        // The answer is dispatched to the main queue: run the main run loop until it lands (5 s at most).
        repeat(100) {
            if (answers.isNotEmpty()) return@repeat
            NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.05))
        }
        NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.2))

        assertEquals(listOf<String?>("{\"answeredOnMain\":true}"), answers)
    }

    private fun request(dataType: String): List<String?> {
        val answers = mutableListOf<String?>()
        val callback = object : NSObject(), BGSDataRequestResultCallbackProtocol {
            override fun onResult(data: String?) {
                answers += data
            }
        }
        BugseeWrapperAdapter().requestDataWithType(dataType, callback)
        return answers
    }

    @Test
    fun `BugseeInternal registers its adapter with the SDK`() {
        val bugseeInternal = BugseeInternal()

        val environment = sdkValue(sdkClass("BGSBugseeEnvironment"), "sharedEnvironment") as NSObject
        val registered = sdkValue(environment, "wrapper") as NSObject

        assertTrue(registered.isEqual(bugseeInternal.wrapperAdapter))
    }

    @Test
    fun `the SDK reports the library as sdk wrapper with the runtime under context`() {
        BugseeInternal()

        val wrapper = sdkValue(sdkClass("BGSEnvironment"), "wrapperDictionary") as Map<*, *>

        assertEquals(
            mapOf(
                "type" to "kmp",
                "version" to BuildKonfig.libraryVersion,
                "build" to BuildKonfig.buildChecksum,
                "context" to mapOf("runtime" to KotlinVersion.CURRENT.toString()),
            ),
            wrapper,
        )
    }

    @OptIn(BetaInteropApi::class)
    private fun sdkClass(name: String): NSObject =
        assertNotNull(NSClassFromString(name), "the SDK has no class $name") as NSObject

    private fun sdkValue(receiver: NSObject, key: String): Any {
        assertTrue(receiver.respondsToSelector(NSSelectorFromString(key)), "the SDK has no $key on $receiver")
        return assertNotNull(receiver.valueForKey(key), "$key is nil")
    }
}
