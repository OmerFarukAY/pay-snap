package com.example.paysnap.ui.testing

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Runs consecutive profile transitions in both orders without opening any app database. */
class CompactEmulatorRuleTest {
    @Test fun consecutiveCompactProfilesRestoreTheirBaseline() = verifyOrder(listOf("first", "second"))

    @Test fun reversedCompactProfilesRestoreTheirBaseline() = verifyOrder(listOf("second", "first"))

    private fun verifyOrder(methods: List<String>) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun configuration(): Configuration {
            lateinit var result: Configuration
            instrumentation.runOnMainSync { result = Configuration(instrumentation.targetContext.resources.configuration) }
            return result
        }
        val original = configuration()
        val rule = CompactEmulatorRule(methods.toSet())
        for (method in methods) {
            rule.apply(object : Statement() {
                override fun evaluate() {
                    val compact = configuration()
                    assertEquals(320, compact.screenWidthDp)
                    assertEquals(320, compact.densityDpi)
                    assertEquals(1.6f, compact.fontScale, 0.01f)
                }
            }, Description.createTestDescription(javaClass, method)).evaluate()
            val restored = configuration()
            assertEquals(original.screenWidthDp, restored.screenWidthDp)
            assertEquals(original.densityDpi, restored.densityDpi)
            assertEquals(original.fontScale, restored.fontScale, 0.01f)
        }
    }
}
