package com.bugsee.kmp

import platform.UIKit.UIColor
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.resolvedColorWithTraitCollection
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private typealias BugseeSDK = swiftPMImport.com.bugsee.library.Bugsee

class BugseeAppearanceIosTest {

    private val appearance = BugseeAppearance()

    @AfterTest
    fun reset() {
        appearance.reportTextColor = null
        appearance.feedbackEmailSkipTextColor = null
        appearance.feedbackBackgroundColor = null
        appearance.reportSummaryPlaceholder = null
    }

    @Test
    fun `colors round-trip as ARGB through BugseeTheme`() {
        appearance.reportTextColor = 0x80FF0000.toInt()

        assertEquals(0x80FF0000.toInt(), appearance.reportTextColor)
        assertEquals(UIColor(red = 1.0, green = 0.0, blue = 0.0, alpha = 128 / 255.0), BugseeSDK.getAppearance().reportTextColor)
    }

    @Test
    fun `feedbackEmailSkipTextColor maps to feedbackEmailSkipColor`() {
        appearance.feedbackEmailSkipTextColor = 0xFF00FF00.toInt()

        assertEquals(0xFF00FF00.toInt(), appearance.feedbackEmailSkipTextColor)
        assertEquals(UIColor(red = 0.0, green = 1.0, blue = 0.0, alpha = 1.0), BugseeSDK.getAppearance().feedbackEmailSkipColor)
    }

    @Test
    fun `an unset color reads as null although the SDK has a default`() {
        assertNotNull(BugseeSDK.getAppearance().feedbackBackgroundColor)

        assertNull(appearance.feedbackBackgroundColor)
    }

    @Test
    fun `a color set to null reads as null again`() {
        appearance.reportTextColor = 0xFF112233.toInt()
        appearance.reportTextColor = null

        assertNull(appearance.reportTextColor)
    }

    // The theme is the SDK's singleton, so a color set through one BugseeAppearance reads through another.
    @Test
    fun `a color set through another BugseeAppearance reads as set`() {
        BugseeAppearance().reportTextColor = 0xFF112233.toInt()

        assertEquals(0xFF112233.toInt(), appearance.reportTextColor)
    }

    // #70: the SDK's default feedback background is the system background, which follows light and
    // dark mode. Saving it and writing it back must keep it so; a fixed color makes the Feedback
    // add-on force one style on the chat.
    @Test
    fun `writing back an unset color keeps the adaptive SDK default`() {
        val saved = appearance.feedbackBackgroundColor
        appearance.feedbackBackgroundColor = 0xFFFF0000.toInt()
        appearance.feedbackBackgroundColor = saved

        val background = assertNotNull(BugseeSDK.getAppearance().feedbackBackgroundColor)
        val light = background.resolvedIn(UIUserInterfaceStyle.UIUserInterfaceStyleLight)
        assertFalse(light.isEqual(background.resolvedIn(UIUserInterfaceStyle.UIUserInterfaceStyleDark)))
    }

    private fun UIColor.resolvedIn(style: UIUserInterfaceStyle): UIColor =
        resolvedColorWithTraitCollection(UITraitCollection.traitCollectionWithUserInterfaceStyle(style))

    @Test
    fun `an unset placeholder reads as null`() {
        appearance.reportSummaryPlaceholder = "What happened?"
        assertEquals("What happened?", appearance.reportSummaryPlaceholder)

        appearance.reportSummaryPlaceholder = null
        assertNull(appearance.reportSummaryPlaceholder)
    }

    @Test
    fun `Android-only properties read as null on iOS`() {
        appearance.reportActionBarColor = 0xFF000000.toInt()
        appearance.notificationTitle = "Report a bug"

        assertNull(appearance.reportActionBarColor)
        assertNull(appearance.notificationTitle)
    }

    @Test
    fun `read-only theme colors have SDK defaults`() {
        assertNotNull(appearance.mainBugseeColor)
    }
}
