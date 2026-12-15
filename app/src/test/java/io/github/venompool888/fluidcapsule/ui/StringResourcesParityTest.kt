package io.github.venompool888.fluidcapsule.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringResourcesParityTest {
    private data class ParsedResources(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun resFile(relative: String): File {
        val direct = File("src/main/res/$relative")
        if (direct.exists()) return direct
        return File("app/src/main/res/$relative")
    }

    private fun parse(file: File): ParsedResources {
        assertTrue("Missing resource file: ${file.absolutePath}", file.exists())
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = LinkedHashMap<String, String>()
        val plurals = LinkedHashMap<String, Map<String, String>>()
        val children = doc.documentElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeName) {
                "string" -> {
                    val name = node.attributes.getNamedItem("name").nodeValue
                    strings[name] = node.textContent.orEmpty()
                }
                "plurals" -> {
                    val name = node.attributes.getNamedItem("name").nodeValue
                    val items = LinkedHashMap<String, String>()
                    val itemNodes = node.childNodes
                    for (j in 0 until itemNodes.length) {
                        val item = itemNodes.item(j)
                        if (item.nodeName == "item") {
                            val quantity = item.attributes.getNamedItem("quantity").nodeValue
                            items[quantity] = item.textContent.orEmpty()
                        }
                    }
                    plurals[name] = items
                }
            }
        }
        return ParsedResources(strings = strings, plurals = plurals)
    }

    @Test
    fun allLocalesHaveExactStringAndPluralKeyAndPlaceholderParity() {
        val en = parse(resFile("values/strings.xml"))
        val zh = parse(resFile("values-zh/strings.xml"))
        val ru = parse(resFile("values-ru/strings.xml"))

        assertEquals("ZH string keys must match EN", en.strings.keys, zh.strings.keys)
        assertEquals("RU string keys must match EN", en.strings.keys, ru.strings.keys)
        assertEquals("ZH plural keys must match EN", en.plurals.keys, zh.plurals.keys)
        assertEquals("RU plural keys must match EN", en.plurals.keys, ru.plurals.keys)

        val placeholderRegex = Regex("""%\d+\$[sd]""")
        en.strings.forEach { (key, enValue) ->
            val expected = placeholderRegex.findAll(enValue).map { it.value }.sorted().toList()
            val zhPlaceholders = placeholderRegex.findAll(zh.strings.getValue(key)).map { it.value }.sorted().toList()
            val ruPlaceholders = placeholderRegex.findAll(ru.strings.getValue(key)).map { it.value }.sorted().toList()
            assertEquals("Format placeholders mismatch in ZH for $key", expected, zhPlaceholders)
            assertEquals("Format placeholders mismatch in RU for $key", expected, ruPlaceholders)
        }
    }

    @Test
    fun zhAndRuTerminologyRegressionsStayFixed() {
        val zh = parse(resFile("values-zh/strings.xml"))
        val ru = parse(resFile("values-ru/strings.xml"))

        // Local Dynamic Island strings must use "上岛", never misleading "上云"
        zh.strings.forEach { (key, value) ->
            assertFalse("Found misleading '上云' in values-zh/strings.xml key=$key: $value", value.contains("上云"))
        }
        // Russian promoted notification label must be translated
        assertFalse(
            "Russian settings_perm_promoted_title should be localized",
            ru.strings.getValue("settings_perm_promoted_title").contains("Live Notifications", ignoreCase = true),
        )
        // Sideloaded Restricted Settings guidance must exist in all three locales
        assertTrue(zh.strings.getValue("setup_restricted_step_body").contains("受限设置"))
        assertTrue(ru.strings.getValue("setup_restricted_step_body").contains("ограниченные настройки", ignoreCase = true))
    }
}
