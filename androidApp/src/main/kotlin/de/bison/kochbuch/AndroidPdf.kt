package de.bison.kochbuch

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

/** Text einer PDF zeilenweise, Spalten von links nach rechts (wie desktopPdfText am PC). */
fun androidPdfText(context: Context, pdf: ByteArray): String {
    PDFBoxResourceLoader.init(context)
    return PDDocument.load(pdf).use { PDFTextStripper().apply { sortByPosition = true }.getText(it) }
}
