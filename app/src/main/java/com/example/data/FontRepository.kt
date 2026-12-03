package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.engine.PdfAndImageLoader
import com.example.model.FontValidationReport
import com.example.model.GeneratedFontRecord
import com.example.model.NaturalWritingMetrics
import com.example.model.TemplateSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class FontRepository(private val context: Context) {

    private val fontsDir: File
        get() = File(context.filesDir, "fonts").apply { mkdirs() }

    private val manifestFile: File
        get() = File(fontsDir, "fonts_manifest.json")

    suspend fun saveGeneratedFont(
        fontName: String,
        ttfBytes: ByteArray,
        validation: FontValidationReport,
        metrics: NaturalWritingMetrics
    ): GeneratedFontRecord = withContext(Dispatchers.IO) {
        val safeName = fontName.trim()
            .replace(Regex("[^A-Za-z0-9_\\- ]"), "")
            .replace(" ", "_")
            .ifEmpty { "Texteract_Custom" }
            .take(36)
        val id = UUID.randomUUID().toString().take(8)
        val ttfFile = File(fontsDir, "${safeName}_$id.ttf")
        FileOutputStream(ttfFile).use { it.write(ttfBytes) }

        val record = GeneratedFontRecord(
            id = id,
            fontName = fontName.trim().ifEmpty { "Texteract Custom" },
            styleName = "Regular",
            filePath = ttfFile.absolutePath,
            createdAtMillis = System.currentTimeMillis(),
            generatedGlyphsCount = validation.generatedGlyphsCount,
            totalExpectedGlyphs = validation.totalExpectedGlyphs,
            fileSizeBytes = ttfFile.length(),
            isValid = validation.isValid,
            summaryNote = metrics.summaryNote
        )

        val current = loadManifestLocked().toMutableList()
        current.add(0, record)
        saveManifestLocked(current)
        record
    }

    suspend fun listFonts(): List<GeneratedFontRecord> = withContext(Dispatchers.IO) {
        loadManifestLocked().filter { File(it.filePath).exists() }
    }

    suspend fun deleteFont(id: String) = withContext(Dispatchers.IO) {
        val current = loadManifestLocked()
        val target = current.find { it.id == id }
        if (target != null) {
            File(target.filePath).delete()
        }
        saveManifestLocked(current.filterNot { it.id == id })
    }

    suspend fun deleteAllData() = withContext(Dispatchers.IO) {
        fontsDir.listFiles()?.forEach { it.delete() }
        File(context.cacheDir, "camera").deleteRecursively()
        File(context.cacheDir, "shared").deleteRecursively()
    }

    suspend fun copyFontToUri(fontFile: File, destination: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(destination)?.use { out ->
            FileInputStream(fontFile).use { input ->
                input.copyTo(out)
            }
        } ?: throw IllegalStateException("Unable to open destination file for writing.")
    }

    fun createShareFontIntent(fontFile: File, fontName: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            fontFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "font/ttf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$fontName.ttf — Texteract Handwriting Font")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createShareTemplatePdfIntent(): Intent {
        val pdfFile = PdfAndImageLoader.ensureBundledTemplateCacheFile(context)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, TemplateSpec.TEMPLATE_DOWNLOAD_FILENAME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun loadManifestLocked(): List<GeneratedFontRecord> {
        if (!manifestFile.exists()) return emptyList()
        return try {
            val raw = manifestFile.readText()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        GeneratedFontRecord(
                            id = obj.getString("id"),
                            fontName = obj.getString("fontName"),
                            styleName = obj.optString("styleName", "Regular"),
                            filePath = obj.getString("filePath"),
                            createdAtMillis = obj.getLong("createdAtMillis"),
                            generatedGlyphsCount = obj.getInt("generatedGlyphsCount"),
                            totalExpectedGlyphs = obj.getInt("totalExpectedGlyphs"),
                            fileSizeBytes = obj.getLong("fileSizeBytes"),
                            isValid = obj.optBoolean("isValid", true),
                            summaryNote = obj.optString("summaryNote", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveManifestLocked(records: List<GeneratedFontRecord>) {
        val arr = JSONArray()
        for (r in records) {
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("fontName", r.fontName)
                    put("styleName", r.styleName)
                    put("filePath", r.filePath)
                    put("createdAtMillis", r.createdAtMillis)
                    put("generatedGlyphsCount", r.generatedGlyphsCount)
                    put("totalExpectedGlyphs", r.totalExpectedGlyphs)
                    put("fileSizeBytes", r.fileSizeBytes)
                    put("isValid", r.isValid)
                    put("summaryNote", r.summaryNote)
                }
            )
        }
        manifestFile.writeText(arr.toString(2))
    }
}
