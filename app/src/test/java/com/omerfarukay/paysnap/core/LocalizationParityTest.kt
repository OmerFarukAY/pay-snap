package com.omerfarukay.paysnap.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationParityTest {

    private val locales = listOf("values", "values-tr", "values-es", "values-fr", "values-it")
    private val placeholderRegex = Regex("%(\\d+\\$)?[sdif]")

    private fun parseStringsXml(file: File): Map<String, String> {
        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val item = nodes.item(i)
            val nameAttr = item.attributes?.getNamedItem("name")?.nodeValue ?: continue
            map[nameAttr] = item.textContent ?: ""
        }
        return map
    }

    @Test
    fun allFiveLocalesHaveIdenticalKeysAndPlaceholders() {
        val projectRoot = File(System.getProperty("user.dir") ?: ".")
        val resDir = File(projectRoot, "src/main/res")
        assertTrue("res directory must exist", resDir.exists())

        val baseFile = File(resDir, "values/strings.xml")
        assertTrue("base values/strings.xml must exist", baseFile.exists())
        val baseStrings = parseStringsXml(baseFile)
        assertTrue("Expected at least 280 localized strings, got ${baseStrings.size}", baseStrings.size >= 280)

        for (localeDir in locales) {
            val file = File(resDir, "$localeDir/strings.xml")
            assertTrue("Missing $localeDir/strings.xml", file.exists())
            val localized = parseStringsXml(file)

            val missing = baseStrings.keys - localized.keys
            val extra = localized.keys - baseStrings.keys
            assertTrue("Missing keys in $localeDir: $missing", missing.isEmpty())
            assertTrue("Extra keys in $localeDir: $extra", extra.isEmpty())

            for ((key, baseValue) in baseStrings) {
                val locValue = localized[key].orEmpty()
                assertFalse("Empty translation for '$key' in $localeDir", locValue.isBlank())

                val basePlaceholders = placeholderRegex.findAll(baseValue).map { it.value }.sorted().toList()
                val locPlaceholders = placeholderRegex.findAll(locValue).map { it.value }.sorted().toList()
                assertEquals(
                    "Placeholder mismatch for '$key' in $localeDir",
                    basePlaceholders,
                    locPlaceholders,
                )
            }
        }
    }
}
