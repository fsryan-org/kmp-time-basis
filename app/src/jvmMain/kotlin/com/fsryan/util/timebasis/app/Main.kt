package com.fsryan.util.timebasis.app

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Time Basis"
    ) {
        App()
    }
}
