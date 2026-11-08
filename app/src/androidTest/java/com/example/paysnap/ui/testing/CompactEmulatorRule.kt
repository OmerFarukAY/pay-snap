package com.example.paysnap.ui.testing

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Only designated compact cases change the test emulator. Wrap Compose/Activity cleanup as an outer rule. */
internal class CompactEmulatorRule(private val methods: Set<String>) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            if (description.methodName !in methods) {
                base.evaluate()
                return
            }
            check(shell("getprop ro.kernel.qemu") == "1") { "Compact profile requires an isolated emulator, never a phone." }
            val size = shell("wm size")
            val density = shell("wm density")
            val font = shell("settings get system font_scale")
            try {
                shell("wm size 640x1280")
                shell("wm density 320")
                shell("settings put system font_scale 1.6")
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                // Configuration updates are dispatched on Main before any test Activity launches.
                instrumentation.waitForIdleSync()
                assertTrue(shell("wm size").contains("Override size: 640x1280"))
                assertTrue(shell("wm density").contains("Override density: 320"))
                assertEquals("1.6", shell("settings get system font_scale"))
                base.evaluate()
            } finally {
                val oldSize = Regex("Override size: (\\d+x\\d+)").find(size)?.groupValues?.get(1)
                val oldDensity = Regex("Override density: (\\d+)").find(density)?.groupValues?.get(1)
                shell(if (oldSize == null) "wm size reset" else "wm size $oldSize")
                shell(if (oldDensity == null) "wm density reset" else "wm density $oldDensity")
                check(font == "null" || font.matches(Regex("[0-9]+(?:\\.[0-9]+)?")))
                shell(if (font == "null") "settings delete system font_scale" else "settings put system font_scale $font")
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                assertEquals("Emulator size must be restored", size, shell("wm size"))
                assertEquals("Emulator density must be restored", density, shell("wm density"))
                assertEquals("Emulator font must be restored", font, shell("settings get system font_scale"))
            }
        }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }
}
