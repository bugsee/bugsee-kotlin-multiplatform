package com.bugsee.kmp

import android.util.Log
import com.bugsee.kmp.internal.unsupportedAttachmentPath
import com.bugsee.library.contracts.reporting.Report
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import kotlin.test.assertTrue

/**
 * A relative attachment path is not resolved on either platform (#72): on Android it would be read
 * from the process's working directory, on iOS (until 0.2.0) from the app bundle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BugseeAttachmentPathsAndroidTest {

    @Test
    fun `a relative path is not added and an error is logged`() {
        assertNotAdded("files/config.json")
    }

    @Test
    fun `a URI of another scheme is not added`() {
        assertNotAdded("https://example.com/config.json")
    }

    @Test
    fun `an empty path is not added`() {
        assertNotAdded("")
    }

    // The schemes are matched as written, as Android's ContentResolver does.
    @Test
    fun `a file URI in upper case or with one slash is not added`() {
        assertNotAdded("FILE:///data/config.json")
        assertNotAdded("file:/data/config.json")
    }

    private fun assertNotAdded(path: String) {
        val report = mock(Report::class.java)

        BugseeAndroidUtils.addAttachmentToReport(BugseeAttachment.create("config", path), report)

        verifyNoInteractions(report)
        val errors = ShadowLog.getLogsForTag("BugseeAndroidUtils").filter { it.type == Log.ERROR }.map { it.msg }
        val expected = unsupportedAttachmentPath("config", path)
        assertTrue(expected in errors, "no '$expected' in $errors")
    }
}
