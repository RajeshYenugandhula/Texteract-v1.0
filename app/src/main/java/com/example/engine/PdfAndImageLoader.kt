package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.model.TemplateSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class LoadedDocumentPage(
    val pageNumberInFile: Int,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String,
    val bitmap: Bitmap
)

sealed class DocumentLoadResult {
    data class Success(val pages: List<LoadedDocumentPage>) : DocumentLoadResult()
    data class Failure(val message: String) : DocumentLoadResult()
}

object PdfAndImageLoader {
    private const val MAX_FILE_SIZE_BYTES = 35L * 1024L * 1024L
    private const val TARGET_RENDER_WIDTH = 1654 // ~200 DPI A4 width
    private const val MAX_IMAGE_DIM = 2400

    suspend fun renderBundledTemplatePages(context: Context): List<Bitmap> = withContext(Dispatchers.IO) {
        val tempPdf = ensureBundledTemplateCacheFile(context)
        val pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val result = mutableListOf<Bitmap>()
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val w = 1190
                        val h = (w.toFloat() * page.height / page.width).roundToInt()
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        result.add(bmp)
                    }
                }
                result
            }
        }
    }

    suspend fun copyBundledTemplateToStream(context: Context, out: OutputStream): Unit =
        withContext(Dispatchers.IO) {
            context.assets.open(TemplateSpec.PDF_ASSET_NAME).use { input ->
                input.copyTo(out)
            }
        }

    fun ensureBundledTemplateCacheFile(context: Context): File {
        val cacheDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val outFile = File(cacheDir, TemplateSpec.TEMPLATE_DOWNLOAD_FILENAME)
        if (!outFile.exists() || outFile.length() == 0L) {
            context.assets.open(TemplateSpec.PDF_ASSET_NAME).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return outFile
    }

    suspend fun loadUri(context: Context, uri: Uri): DocumentLoadResult = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val meta = queryFileMeta(context, uri)
            val fileName = meta.first
            val sizeBytes = meta.second
            val detectedMime = resolver.getType(uri)?.lowercase().orEmpty()
            val lowerName = fileName.lowercase()

            if (sizeBytes > MAX_FILE_SIZE_BYTES) {
                return@withContext DocumentLoadResult.Failure(
                    "\"$fileName\" exceeds the 35 MB size limit. Please upload a smaller scan or photo."
                )
            }

            val isPdf = detectedMime == "application/pdf" || lowerName.endsWith(".pdf")
            val isImage = detectedMime in listOf("image/jpeg", "image/jpg", "image/png") ||
                lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".png")

            if (!isPdf && !isImage) {
                return@withContext DocumentLoadResult.Failure(
                    "Unsupported file format for \"$fileName\". Please upload JPG, JPEG, PNG, or PDF files."
                )
            }

            if (isPdf) {
                loadPdfPages(context, uri, fileName, sizeBytes)
            } else {
                loadImagePage(context, uri, fileName, sizeBytes, detectedMime.ifEmpty { "image/jpeg" })
            }
        } catch (e: SecurityException) {
            DocumentLoadResult.Failure("Permission to read the selected file was denied. Please pick the file again.")
        } catch (e: Exception) {
            DocumentLoadResult.Failure("Could not open the selected file: ${e.message ?: "Unknown error"}")
        }
    }

    private fun loadPdfPages(
        context: Context,
        uri: Uri,
        fileName: String,
        sizeBytes: Long
    ): DocumentLoadResult {
        val tempPdf = File.createTempFile("texteract_upload_", ".pdf", context.cacheDir)
        return try {
            val copiedBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { output -> input.copyTo(output) }
            } ?: return DocumentLoadResult.Failure("Unable to read \"$fileName\".")

            if (copiedBytes <= 0L) {
                return DocumentLoadResult.Failure("The PDF file \"$fileName\" is empty or corrupted.")
            }

            val pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    if (renderer.pageCount <= 0) {
                        return DocumentLoadResult.Failure("The PDF \"$fileName\" contains no readable pages.")
                    }
                    val maxPages = minOf(renderer.pageCount, 4)
                    val pages = mutableListOf<LoadedDocumentPage>()
                    for (idx in 0 until maxPages) {
                        renderer.openPage(idx).use { page ->
                            val w = TARGET_RENDER_WIDTH
                            val h = max(1, (w.toFloat() * page.height / page.width).roundToInt())
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            pages.add(
                                LoadedDocumentPage(
                                    pageNumberInFile = idx + 1,
                                    fileName = if (renderer.pageCount > 1) "$fileName (Page ${idx + 1})" else fileName,
                                    fileSizeBytes = if (sizeBytes > 0) sizeBytes else copiedBytes,
                                    mimeType = "application/pdf",
                                    bitmap = bmp
                                )
                            )
                        }
                    }
                    DocumentLoadResult.Success(pages)
                }
            }
        } catch (e: SecurityException) {
            DocumentLoadResult.Failure("The PDF \"$fileName\" is password-protected. Please upload an unlocked PDF.")
        } catch (e: Exception) {
            DocumentLoadResult.Failure("The PDF \"$fileName\" appears corrupted or unreadable.")
        } finally {
            tempPdf.delete()
        }
    }

    private fun loadImagePage(
        context: Context,
        uri: Uri,
        fileName: String,
        sizeBytes: Long,
        mimeType: String
    ): DocumentLoadResult {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: return DocumentLoadResult.Failure("Unable to read image \"$fileName\".")

        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return DocumentLoadResult.Failure("The image \"$fileName\" appears corrupted or is not a valid JPG/PNG.")
        }
        if (boundsOpts.outWidth < 400 || boundsOpts.outHeight < 400) {
            return DocumentLoadResult.Failure(
                "\"$fileName\" resolution (${boundsOpts.outWidth}×${boundsOpts.outHeight}) is too low. Please upload a clearer scan or photo."
            )
        }

        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, MAX_IMAGE_DIM)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return DocumentLoadResult.Failure("Could not decode image \"$fileName\".")

        val orientation = resolver.openInputStream(uri)?.use { stream ->
            readExifOrientation(stream)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val oriented = applyExifOrientation(decoded, orientation)
        if (oriented !== decoded) {
            decoded.recycle()
        }

        return DocumentLoadResult.Success(
            listOf(
                LoadedDocumentPage(
                    pageNumberInFile = 1,
                    fileName = fileName,
                    fileSizeBytes = sizeBytes,
                    mimeType = mimeType,
                    bitmap = oriented
                )
            )
        )
    }

    private fun readExifOrientation(stream: InputStream): Int {
        return try {
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun calculateInSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var sample = 1
        val largest = max(w, h)
        while (largest / sample > maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "uploaded_sample"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }
}
