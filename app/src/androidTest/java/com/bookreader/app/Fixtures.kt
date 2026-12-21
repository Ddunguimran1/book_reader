package com.bookreader.app

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

fun zipOf(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
    ZipOutputStream(bytes).use { zip ->
        files.forEach { (name, text) ->
            val data = text.toByteArray()
            zip.putNextEntry(
                ZipEntry(name).apply {
                    if (name == "mimetype") { // EPUB wants this one uncompressed
                        method = ZipEntry.STORED
                        size = data.size.toLong()
                        crc = CRC32().apply { update(data) }.value
                    }
                },
            )
            zip.write(data)
            zip.closeEntry()
        }
    }
}.toByteArray()

fun epub(title: String? = "Moby-Dick", author: String? = "Herman Melville", vararg extra: Pair<String, String>, replace: Map<String, String> = emptyMap()): ByteArray {
    val chapters = listOf("Loomings", "The Carpet-Bag", "The Spouter-Inn")
    val files = listOf(
        "mimetype" to "application/epub+zip",
        "META-INF/container.xml" to """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
        "OPS/book.opf" to """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">x</dc:identifier><dc:language>en</dc:language>${title?.let { "<dc:title>$it</dc:title>" }.orEmpty()}${author?.let { "<dc:creator>$it</dc:creator>" }.orEmpty()}</metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>${chapters.indices.joinToString("") { """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>""" }}</manifest><spine>${chapters.indices.joinToString("") { """<itemref idref="c$it"/>""" }}</spine></package>""",
        "OPS/nav.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>${chapters.withIndex().joinToString("") { (i, c) -> """<li><a href="c$i.xhtml">$c</a></li>""" }}</ol></nav></body></html>""",
        *chapters.mapIndexed { i, c -> "OPS/c$i.xhtml" to """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>$c</title><script>window.bad = 1</script></head><body><h1>$c</h1><p>Call me Ishmael. The whale is in part $i.</p></body></html>""" }.toTypedArray(),
        *extra,
    )
    return zipOf(*files.map { (name, text) -> name to (replace[name] ?: text) }.toTypedArray())
}
