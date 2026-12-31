package app.fittrack.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.fittrack.ui.FitColors
import app.fittrack.ui.SystemBarIcons

/**
 * A full-screen page in its own window, above the screen it was opened from and any dialog on it.
 * What is underneath stays open, so closing the page finds typed text and unsaved changes in place.
 */
@Composable
fun PageOver(onClose: () -> Unit, bottomBar: @Composable () -> Unit, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        SystemBarIcons()
        Scaffold(Modifier.fillMaxSize(), containerColor = FitColors.Background, bottomBar = bottomBar) { inner ->
            Box(Modifier.padding(inner).consumeWindowInsets(inner).imePadding()) { content() }
        }
    }
}
