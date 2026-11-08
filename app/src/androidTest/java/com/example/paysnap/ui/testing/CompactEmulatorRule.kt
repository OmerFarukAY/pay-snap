package com.example.paysnap.ui.testing

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.content.res.Configuration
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
            val original = configuration()
            try {
                shell("wm size 640x1280")
                shell("wm density 320")
                // wm changes configuration asynchronously. Finish that transition before
                // changing font_scale, in both directions.
                awaitProfile("compact display") {
                    shell("wm size").contains("Override size: 640x1280") &&
                        shell("wm density").contains("Override density: 320") &&
                        configuration().let { it.densityDpi == 320 && it.screenWidthDp == 320 }
                }
                shell("settings put system font_scale 1.6")
                awaitProfile("compact font") {
                    shell("settings get system font_scale") == "1.6" && configuration().fontScale == 1.6f
                }
                assertTrue(shell("wm size").contains("Override size: 640x1280"))
                assertTrue(shell("wm density").contains("Override density: 320"))
                assertEquals("1.6", shell("settings get system font_scale"))
                base.evaluate()
            } finally {
                val oldSize = Regex("Override size: (\\d+x\\d+)").find(size)?.groupValues?.get(1)
                val oldDensity = Regex("Override density: (\\d+)").find(density)?.groupValues?.get(1)
                shell(if (oldSize == null) "wm size reset" else "wm size $oldSize")
                shell(if (oldDensity == null) "wm density reset" else "wm density $oldDensity")
                awaitProfile("original display") {
                    shell("wm size") == size && shell("wm density") == density &&
                        configuration().let { it.densityDpi == original.densityDpi && it.screenWidthDp == original.screenWidthDp }
                }
                check(font == "null" || font.matches(Regex("[0-9]+(?:\\.[0-9]+)?")))
                shell(if (font == "null") "settings delete system font_scale" else "settings put system font_scale $font")
                awaitProfile("original font") {
                    shell("settings get system font_scale") == font && configuration().fontScale == original.fontScale
                }
                assertEquals("Emulator size must be restored", size, shell("wm size"))
                assertEquals("Emulator density must be restored", density, shell("wm density"))
                assertEquals("Emulator font must be restored", font, shell("settings get system font_scale"))
            }
        }
    }

    private fun configuration(): Configuration {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var result: Configuration
        instrumentation.runOnMainSync { result = Configuration(instrumentation.targetContext.resources.configuration) }
        return result
    }

    private fun awaitProfile(label: String, matches: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10000
        var stableSince: Long? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            val now = SystemClock.elapsedRealtime()
            if (matches()) {
                val since = stableSince ?: now.also { stableSince = it }
                if (now - since >= 300) return
            } else stableSince = null
            SystemClock.sleep(50)
        }
        throw AssertionError("Emulator $label did not stabilize: ${configuration()}; " +
            "${shell("wm size")}; ${shell("wm density")}; font=${shell("settings get system font_scale")}")
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }
}
