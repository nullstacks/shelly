package com.shelly.benchmark

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TARGET = "com.shelly.app.benchmark"

private fun MacrobenchmarkScope.tap(text: String, then: String) {
    checkNotNull(device.wait(Until.findObject(By.text(text)), 5_000)) { "$text is not on screen" }.click()
    check(device.wait(Until.hasObject(By.text(then)), 5_000)) { "$then did not open" }
    Thread.sleep(500)
}

private fun MacrobenchmarkScope.back(to: String) {
    device.pressBack()
    check(device.wait(Until.hasObject(By.text(to)), 5_000)) { "Back did not reach $to" }
    Thread.sleep(500)
}

/** Every tab plus one detail page, without opening a connection. */
private fun MacrobenchmarkScope.navigate() {
    tap("Sessions", "Start a shell")
    tap("Library", "Known hosts")
    tap("Settings", "App background")
    tap("App background", "Aurora glow")
    back("Appearance")
    tap("Home", "Quick connect")
    tap("Hosts", "Server 1")
    back("Known hosts")
    tap("Home", "Quick connect")
}

private fun MacrobenchmarkScope.scroll() {
    val list = checkNotNull(device.wait(Until.findObject(By.scrollable(true)), 5_000))
    list.setGestureMargin(device.displayWidth / 5)
    repeat(2) { list.fling(Direction.DOWN) }
    repeat(2) { list.fling(Direction.UP) }
    device.waitForIdle()
}

@RunWith(AndroidJUnit4::class)
class StartupProfile {
    @get:Rule val profile = BaselineProfileRule()

    @Test fun launch() = profile.collect(packageName = TARGET, includeInStartupProfile = false) {
        pressHome()
        startActivityAndWait()
        navigate()
        tap("Sessions", "Start a shell")
        scroll()
    }
}

@RunWith(AndroidJUnit4::class)
class StartupTiming {
    @get:Rule val benchmark = MacrobenchmarkRule()

    @Test fun coldLaunch() = benchmark.measureRepeated(
        packageName = TARGET,
        metrics = listOf(StartupTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() },
    ) { startActivityAndWait() }
}

@RunWith(AndroidJUnit4::class)
class FrameTiming {
    @get:Rule val benchmark = MacrobenchmarkRule()

    private fun measure(prepare: MacrobenchmarkScope.() -> Unit = {}, journey: MacrobenchmarkScope.() -> Unit) =
        benchmark.measureRepeated(
            packageName = TARGET,
            metrics = listOf(FrameTimingMetric()),
            iterations = 5,
            setupBlock = {
                killProcess()
                startActivityAndWait()
                prepare()
            },
            measureBlock = journey,
        )

    @Test fun navigation() = measure { navigate() }

    @Test fun sessionsScroll() = measure({ tap("Sessions", "Start a shell") }) { scroll() }
}
