package com.omerfarukay.paysnap.core

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ZeroDecorativeEmojisTest {
    private val emojiRegex = Regex("[\\x{1F300}-\\x{1F9FF}\\x{1FA00}-\\x{1FAFF}\\x{2600}-\\x{26FF}\\x{2700}-\\x{27BF}]")

    @Test
    fun noDecorativeEmojisInStringsOrKotlinSources() {
        val projectRoot = File(System.getProperty("user.dir") ?: ".")
        val srcMain = File(projectRoot, "src/main")
        val violations = mutableListOf<String>()

        if (srcMain.exists()) {
            srcMain.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.name == "strings.xml") }
                .forEach { file ->
                    val content = file.readText()
                    if (emojiRegex.containsMatchIn(content)) {
                        violations.add(file.relativeTo(projectRoot).path)
                    }
                }
        }

        assertTrue("Decorative emojis found in: $violations", violations.isEmpty())
    }
}
