package com.sofapilot.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the main screen with some example state, so the design can be checked without a phone.
 *  Runs on GitHub (Screenshots workflow); the PNG is in the run's "screenshots" download. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h1400dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun remoteScreen() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = RemoteViewModel(app)
        // Example values only (documentation range), so the Settings dialog doesn't open and no real device is contacted.
        vm.prefs.tvIp = "192.0.2.10"
        vm.prefs.denonIp = "192.0.2.11"
        vm.prefs.scenesJson = Scene.listToJson(
            listOf(
                Scene("Xbox", "input", "HDMI_2", "HDMI 2", "GAME", 40),
                Scene("Sky", "input", "HDMI_1", "HDMI 1", "SAT/CBL"),
                Scene("Netflix", "app", "netflix", "App: Netflix", "TV"),
            ),
        )
        vm.scenes.value = Scene.listFromJson(vm.prefs.scenesJson)
        vm.denon.volume.value = 42.0
        vm.denon.power.value = true
        vm.denon.connected.value = true
        vm.denon.source.value = "GAME"

        compose.setContent { SofaTheme { RemoteScreen(vm) } }
        compose.runOnIdle {
            // Starting the screen tries to connect; undo that so the picture shows a "connected" state.
            vm.denon.connected.value = true
            vm.denon.message.value = ""
            vm.tv.message.value = ""
        }
        compose.onRoot().captureRoboImage("build/screenshots/remote.png")
    }
}
