package com.bugsee.kmp.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import com.bugsee.kmp.protect.BugseeProtect
import platform.UIKit.UIModalPresentationPageSheet
import platform.UIKit.UIViewController

// A UIKit page sheet, as an app shows Compose content from UIKit: UIKit moves the Compose view
// while the sheet opens and closes, without Compose laying it out again.
@Composable
actual fun rememberProtectedSheetPresenter(): (() -> Unit)? {
    val host = LocalUIViewController.current
    return remember(host) { { presentProtectedSheet(host) } }
}

private fun presentProtectedSheet(host: UIViewController) {
    var top = host
    while (top.presentedViewController != null) top = top.presentedViewController!!
    // A second tap while the sheet is still opening or closing.
    if (top.isBeingPresented() || top.isBeingDismissed()) return

    val sheet = ComposeUIViewController { ProtectedSheetContent() }
    sheet.modalPresentationStyle = UIModalPresentationPageSheet
    top.presentViewController(sheet, animated = true, completion = null)
}

@Composable
private fun ProtectedSheetContent() {
    val sheet = LocalUIViewController.current
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Protected sheet", style = MaterialTheme.typography.titleLarge)
                Text(
                    "The line below is wrapped in BugseeProtect. Close the sheet and send a report: in " +
                        "the video the line is hidden while the sheet is shown, and while the sheet moves " +
                        "the frames are blurred or skipped (the video pauses).",
                    style = MaterialTheme.typography.bodyMedium
                )
                BugseeProtect {
                    Text("SECRET: card 4111 1111 1111 1111", style = MaterialTheme.typography.titleMedium)
                }
                Button(onClick = { sheet.dismissViewControllerAnimated(true, completion = null) }) {
                    Text("Close")
                }
            }
        }
    }
}
