package com.parlor.benchmark

import androidx.benchmark.macro.*
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The isolated .benchmark package is reset; personal/debug/production saves are never touched. */
@RunWith(AndroidJUnit4::class)
class ParlorBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val target = "com.parlor.puzzles.benchmark"
    private val smoke = InstrumentationRegistry.getArguments().getString("parlor.smoke") == "true"
    private val compilation: CompilationMode get() = if (smoke) CompilationMode.None() else
        CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Disable, warmupIterations = 3)

    @Before fun prepareReturningPlayer() {
        device.executeShellCommand("pm clear $target")
        device.executeShellCommand("am start -n $target/com.parlor.puzzles.MainActivity")
        onboard()
    }

    @Test fun coldStartToUsableHome() = benchmark.measureRepeated(
        packageName = target,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilation,
        startupMode = StartupMode.COLD,
        iterations = if (smoke) 1 else 10,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.text("All puzzles")), 10_000))
    }

    @Test fun trafficMovesAndUndoFrames() = benchmark.measureRepeated(
        packageName = target,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilation,
        iterations = if (smoke) 1 else 5,
        setupBlock = {
            device.executeShellCommand("pm clear $target")
            startActivityAndWait()
            onboard()
            // The big button opens the first level; its lesson can be skipped.
            clickText("Play")
            clickText("Skip")
            check(device.wait(Until.hasObject(By.descStartsWith("Piece C,")), 10_000))
        },
    ) {
        repeat(6) {
            // Pieces are dragged: slide C one square to the left, then take it back.
            val piece = requireNotNull(device.wait(Until.findObject(By.descStartsWith("Piece C,")), 10_000)) { "Missing piece C" }
            val bounds = piece.visibleBounds
            device.swipe(bounds.centerX(), bounds.centerY(), bounds.centerX() - bounds.width() / 2, bounds.centerY(), 12)
            device.waitForIdle()
            click(By.desc("Undo"))
        }
        check(device.wait(Until.hasObject(By.desc("12 moves")), 10_000)) { "Move/undo loop did not commit all actions" }
    }

    /** There are no onboarding pages any more: a first launch opens on Home. */
    private fun onboard() {
        check(device.wait(Until.hasObject(By.text("All puzzles")), 10_000))
    }
    private fun clickText(text: String) {
        if (!device.wait(Until.hasObject(By.text(text)), 3_000)) {
            check(device.wait(Until.hasObject(By.scrollable(true)), 10_000)) { "No screen available for $text" }
            UiScrollable(UiSelector().scrollable(true)).scrollTextIntoView(text)
        }
        click(By.text(text))
    }
    private fun click(selector: BySelector) {
        val node = requireNotNull(device.wait(Until.findObject(selector), 10_000)) { "Missing control: $selector" }
        node.click()
        device.waitForIdle()
    }
}
