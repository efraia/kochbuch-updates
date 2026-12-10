package de.bison.kochbuch

import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper

/** Text einer PDF zeilenweise, Spalten von links nach rechts. */
fun desktopPdfText(pdf: ByteArray): String = Loader.loadPDF(pdf).use { PDFTextStripper().apply { sortByPosition = true }.getText(it) }
