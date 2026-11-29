package com.kosh.budget.ui.importer

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream

/** Pulls the text out of a statement PDF, with or without a password. Runs entirely on the phone. */
object PdfText {
    sealed class Result {
        class Ok(val text: String) : Result()
        object Locked : Result()
        class Failed(val message: String) : Result()
    }

    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size > 5 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()

    fun extract(context: Context, bytes: ByteArray, password: String): Result {
        return try {
            PDFBoxResourceLoader.init(context.applicationContext)
            val doc = PDDocument.load(ByteArrayInputStream(bytes), password)
            try {
                val stripper = PDFTextStripper()
                stripper.sortByPosition = true
                Result.Ok(stripper.getText(doc))
            } finally {
                doc.close()
            }
        } catch (e: InvalidPasswordException) {
            Result.Locked
        } catch (e: Exception) {
            Result.Failed(e.message ?: "Could not read this PDF.")
        }
    }
}
