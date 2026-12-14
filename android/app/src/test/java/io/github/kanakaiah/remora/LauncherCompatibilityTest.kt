package io.github.kanakaiah.remora

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LauncherCompatibilityTest {
    @Test
    fun existingHomeScreenShortcutResolvesToRemoraActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val installedId = context.packageName
        val originalLauncher = ComponentName(installedId, "${installedId.removeSuffix(".uitest")}.MainActivity")
        val manager = context.packageManager

        assertEquals(originalLauncher, manager.getLaunchIntentForPackage(installedId)?.component)
        assertEquals(MainActivity::class.java.name, manager.getActivityInfo(originalLauncher, 0).targetActivity)
    }
}
