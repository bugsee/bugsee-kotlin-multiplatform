package com.bugsee.kmp.internal

import android.util.Log
import android.view.View
import androidx.fragment.app.Fragment
import com.bugsee.kmp.Bugsee
import com.bugsee.kmp.BugseeExceptionLoggingOptions
import com.bugsee.kmp.BugseeExceptionOptions
import com.bugsee.library.contracts.options.ReportOptions
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Verifies which native SDK 7 overloads the Android actual calls. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BugseeInternalAndroidSdkCallsTest {

    @Test
    fun `logException with options passes domain and skipFrames`() {
        val exception = IllegalStateException("test")
        val options = BugseeExceptionOptions().apply {
            domain = "com.example.domain"
            skipFrames = 2
        }

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().logException(exception, options)

            sdk.verify {
                com.bugsee.library.Bugsee.logException(
                    exception,
                    hashMapOf<String, Any>(ReportOptions.Domain to "com.example.domain", ReportOptions.SkipFrames to 2)
                )
            }
        }
    }

    @Test
    fun `logException with default options passes no domain and no skipped frames`() {
        val exception = IllegalStateException("test")

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().logException(exception, BugseeExceptionOptions())

            sdk.verify {
                com.bugsee.library.Bugsee.logException(exception, hashMapOf<String, Any>(ReportOptions.SkipFrames to 0))
            }
        }
    }

    @Test
    fun `logException with includeVideo false passes videoIncluded false`() {
        val exception = IllegalStateException("test")
        val options = BugseeExceptionOptions().apply {
            domain = "com.example.domain"
            includeVideo = false
        }

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().logException(exception, options)

            sdk.verify {
                com.bugsee.library.Bugsee.logException(
                    exception,
                    hashMapOf<String, Any>(
                        ReportOptions.Domain to "com.example.domain",
                        ReportOptions.SkipFrames to 0,
                        ReportOptions.VideoIncluded to false
                    )
                )
            }
        }
    }

    @Test
    fun `logException sends a negative skipFrames as 0`() {
        val exception = IllegalStateException("test")
        val options = BugseeExceptionOptions().apply { skipFrames = -3 }

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().logException(exception, options)

            sdk.verify {
                com.bugsee.library.Bugsee.logException(exception, hashMapOf<String, Any>(ReportOptions.SkipFrames to 0))
            }
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `deprecated logException with null options uses the plain overload`() {
        val exception = IllegalStateException("test")

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            Bugsee.logException(exception, null as BugseeExceptionLoggingOptions?)

            sdk.verify { com.bugsee.library.Bugsee.logException(exception) }
            sdk.verify({ com.bugsee.library.Bugsee.logException(any(), any<Map<String, Any>>()) }, never())
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `deprecated logException passes the options the SDK reads from 0_1_x options`() {
        val exception = IllegalStateException("test")
        val options = BugseeExceptionLoggingOptions().apply {
            exceptionDomain = "com.example.domain"
            includeVideo = false
            labels = arrayListOf("ignored")
            rules.skipFrames = 2
            rules.setCustomOption("ignored", 1)
        }

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            Bugsee.logException(exception, options)

            sdk.verify {
                com.bugsee.library.Bugsee.logException(
                    exception,
                    hashMapOf<String, Any>(
                        ReportOptions.Domain to "com.example.domain",
                        ReportOptions.SkipFrames to 2,
                        ReportOptions.VideoIncluded to false
                    )
                )
            }
        }
    }

    @Test
    fun `deleteCollectedDataOnDevice deletes intermediate data and report bundles`() {
        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            BugseeInternal().deleteCollectedDataOnDevice(null)

            sdk.verify { com.bugsee.library.Bugsee.deleteCollectedDataOnDevice(eq(true), eq(true), any()) }
        }
    }

    private class PaymentFragment : Fragment()

    // #66: a fragment used to be logged as unsupported and not passed on.
    @Test
    fun `a secure fragment goes to the SDK's fragment overloads`() {
        val bugseeInternal = BugseeInternal()
        val fragment = PaymentFragment()

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            bugseeInternal.addSecureView(fragment)
            bugseeInternal.removeSecureView(fragment)

            sdk.verify { com.bugsee.library.Bugsee.addSecureView(fragment) }
            sdk.verify { com.bugsee.library.Bugsee.removeSecureView(fragment) }
        }
        assertEquals(emptyList(), secureViewErrors())
    }

    @Test
    fun `a secure view goes to the SDK's view overloads`() {
        val bugseeInternal = BugseeInternal()
        val view = View(RuntimeEnvironment.getApplication())

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            bugseeInternal.addSecureView(view)
            bugseeInternal.removeSecureView(view)

            sdk.verify { com.bugsee.library.Bugsee.addSecureView(view) }
            sdk.verify { com.bugsee.library.Bugsee.removeSecureView(view) }
            sdk.verify({ com.bugsee.library.Bugsee.addSecureView(any(Any::class.java)) }, never())
            sdk.verify({ com.bugsee.library.Bugsee.removeSecureView(any(Any::class.java)) }, never())
        }
        assertEquals(emptyList(), secureViewErrors())
    }

    @Suppress("DEPRECATION")
    @Test
    fun `any other secure view is not passed to the SDK and is logged`() {
        // Created before the SDK is mocked: the constructor registers the wrapper with the SDK.
        val bugseeInternal = BugseeInternal()
        val anonymous = object {}

        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk ->
            bugseeInternal.addSecureView("not a view")
            bugseeInternal.addSecureView(android.app.Fragment())
            bugseeInternal.addSecureView(anonymous)
            bugseeInternal.removeSecureView(null)

            sdk.verifyNoInteractions()
        }
        val expected = listOf(
            "addSecureView: ${unsupported("String")}",
            "addSecureView: ${unsupported("Fragment")}",
            "addSecureView: ${unsupported(anonymous.javaClass.name)}",
            "removeSecureView: ${unsupported("null")}",
        )
        assertEquals(expected, secureViewErrors())
    }

    private fun unsupported(type: String) =
        "expected android.view.View or androidx.fragment.app.Fragment on Android, got $type — ignoring"

    private fun secureViewErrors(): List<String> =
        ShadowLog.getLogsForTag("BugseeInternal")
            .filter { it.type == Log.ERROR && "SecureView" in it.msg }
            .map { it.msg }
}
