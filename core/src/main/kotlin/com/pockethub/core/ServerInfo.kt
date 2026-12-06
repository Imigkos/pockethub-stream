package com.pockethub.core

import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

object ServerInfo {
    fun check(xml: String, expectedUuid: String? = null): Probe {
        if (xml.toByteArray().size > 65_536) return Probe(false, "Oversized service response")
        // Reject all DTD/entity declarations before parsing, including on Android's XML implementation.
        if (xml.contains("<!", ignoreCase = true)) return Probe(false, "Unexpected XML declaration")
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val builder = factory.newDocumentBuilder().apply {
                setErrorHandler(DefaultHandler())
                setEntityResolver { _, _ -> throw org.xml.sax.SAXException("External entities disabled") }
            }
            val root = builder.parse(InputSource(StringReader(xml))).documentElement
            fun value(tag: String) = root.getElementsByTagName(tag).item(0)?.textContent?.trim().orEmpty()
            when {
                root.tagName != "root" || root.getAttribute("status_code") != "200" -> Probe(false, "Not a successful GameStream serverinfo response")
                value("appversion").isBlank() || value("uniqueid").isBlank() -> Probe(false, "Response lacks streaming-service identity")
                expectedUuid != null && !value("uniqueid").equals(expectedUuid, ignoreCase = true) -> Probe(false, "Apollo host UUID does not match the imported game")
                else -> Probe(true, "Streaming service responded · ${value("hostname").ifBlank { "Apollo" }}")
            }
        } catch (_: Exception) { Probe(false, "Invalid GameStream XML response") }
    }
}
