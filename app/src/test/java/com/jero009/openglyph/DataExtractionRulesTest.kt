package com.jero009.openglyph

// wp:b14-backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * WP-B14: Android Auto Backup (device transfer).
 *
 * Parses the ACTUAL res/xml/data_extraction_rules.xml from the source tree and
 * asserts the local-only backup posture: the sharedpref open_glyph.xml is the
 * only included file, cloud-backup stays disabled, device transfer is enabled.
 */
class DataExtractionRulesTest {

    private fun rulesFile(): File {
        // walk up from the test classes dir until we find the module's res/xml
        var dir: File? = File(javaClass.protectionDomain.codeSource.location.toURI()).parentFile
        while (dir != null) {
            val f = File(dir, "src/main/res/xml/data_extraction_rules.xml")
            if (f.exists()) return f
            dir = dir.parentFile
        }
        return File("src/main/res/xml/data_extraction_rules.xml")
    }

    private fun root(): Element {
        val f = rulesFile()
        assertTrue("data_extraction_rules.xml missing at $f", f.exists())
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement
    }

    /** cloud-backup / device-transfer child elements of <data-extraction-rules>. */
    private fun domainRoots(root: Element): Map<String, Element> =
        (0 until root.childNodes.length)
            .map { root.childNodes.item(it) }
            .filterIsInstance<Element>()
            .associateBy { it.tagName }

    /** <include domain="sharedpref" path="..."/> entries anywhere in the tree. */
    private fun sharedPrefIncludes(el: Element): List<String> {
        val out = mutableListOf<String>()
        if (el.tagName == "include" && el.getAttribute("domain") == "sharedpref") {
            out += el.getAttribute("path")
        }
        (0 until el.childNodes.length)
            .map { el.childNodes.item(it) }
            .filterIsInstance<Element>()
            .forEach { out += sharedPrefIncludes(it) }
        return out
    }

    @Test
    fun includesExactlyTheOpenGlyphPrefFile() {
        val root = root()
        assertEquals(listOf("open_glyph.xml"), sharedPrefIncludes(root))
    }

    @Test
    fun cloudBackupIsDisabled() {
        val domains = domainRoots(root())
        val cloud = domains["cloud-backup"]
        assertTrue("missing <cloud-backup> element", cloud != null)
        assertEquals("true", cloud!!.getAttribute("disable"))
        // no includes hide under the disabled cloud domain
        assertTrue(sharedPrefIncludes(cloud).isEmpty())
    }

    @Test
    fun deviceTransferIsEnabled() {
        val domains = domainRoots(root())
        val d2d = domains["device-transfer"]
        assertTrue("missing <device-transfer> element", d2d != null)
        // enabled = not marked disabled and carries the pref include
        assertFalse(d2d!!.hasAttribute("disable"))
        assertTrue(sharedPrefIncludes(d2d).contains("open_glyph.xml"))
    }
}
