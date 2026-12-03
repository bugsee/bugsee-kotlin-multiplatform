package com.bugsee.kmp

import kotlinx.cinterop.BetaInteropApi
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A relative attachment path is not resolved on either platform (#72). Until 0.2.0 iOS read it
 * from the app bundle, where Android has nothing like it.
 */
@OptIn(BetaInteropApi::class)
class BugseeAttachmentPathsIosTest {

    private val bundleFile = NSBundle.mainBundle.resourcePath + "/kmp72-relative.txt"

    @AfterTest
    fun removeFile() {
        NSFileManager.defaultManager.removeItemAtPath(bundleFile, null)
    }

    @Test
    fun `a relative path is not converted although the bundle has the file`() {
        val data = assertNotNull(NSString.create(string = "relative").dataUsingEncoding(NSUTF8StringEncoding))
        assertTrue(NSFileManager.defaultManager.createFileAtPath(bundleFile, data, null), "cannot write $bundleFile")

        assertNull(BugseeIOSUtils.convertAttachment(BugseeAttachment.create("config", "kmp72-relative.txt")))
    }

    @Test
    fun `the same file by its absolute path is converted`() {
        val data = assertNotNull(NSString.create(string = "absolute").dataUsingEncoding(NSUTF8StringEncoding))
        assertTrue(NSFileManager.defaultManager.createFileAtPath(bundleFile, data, null), "cannot write $bundleFile")

        assertNotNull(BugseeIOSUtils.convertAttachment(BugseeAttachment.create("config", bundleFile)))
    }

    // The paths Android rejects, plus its own URIs, which iOS cannot read.
    @Test
    fun `any other path is not converted`() {
        listOf(
            "",
            "https://example.com/config.json",
            "FILE:///tmp/config.json",
            "file:/tmp/config.json",
            "content://media/external/1",
            "file:///android_asset/config.json",
        ).forEach { path ->
            assertNull(BugseeIOSUtils.convertAttachment(BugseeAttachment.create("config", path)), path)
        }
    }
}
