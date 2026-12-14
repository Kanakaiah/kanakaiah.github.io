package io.github.kanakaiah.remora

import android.os.PowerManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import java.io.FileInputStream

/** A real inactivity check, with the device setting restored even if the assertion fails. */
internal fun assertImmerseAwakePastTimeout() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    check(context.packageName.endsWith(".uitest"))
    fun shell(command: String): String = instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
        FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
    }
    val original = shell("settings get system screen_off_timeout").trim().toLong()
    try {
        shell("settings put system screen_off_timeout 15000")
        // No touch, key events, or polling that could reset the inactivity timer.
        SystemClock.sleep(18_000)
        assertTrue("Immerse must remain interactive after the 15-second inactivity timeout",
            context.getSystemService(PowerManager::class.java).isInteractive)
        assertTrue("The visible Immerse window must own the screen-on request",
            shell("dumpsys window").lineSequence().any { "mHoldScreenWindow" in it && context.packageName in it })
    } finally {
        shell("settings put system screen_off_timeout $original")
    }
}
