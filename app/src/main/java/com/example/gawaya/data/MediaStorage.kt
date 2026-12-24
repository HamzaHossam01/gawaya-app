package com.example.gawaya.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

class StorageFullException(message: String = "Insufficient storage space") : IOException(message)

data class StoredMedia(
    val storedName: String,
    val originalFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String
)

class MediaStorage(private val context: Context) {

    val mediaDir: File
        get() = File(context.filesDir, "media").apply {
            if (!exists()) mkdirs()
        }

    val thumbsDir: File
        get() = File(context.filesDir, "thumbs").apply {
            if (!exists()) mkdirs()
        }

    fun getFile(storedName: String?): File? {
        if (storedName.isNullOrBlank()) return null
        val safeName = File(storedName).name // Prevent path traversal
        val file = File(mediaDir, safeName)
        return if (file.exists()) file else null
    }

    fun getThumbnailFile(storedName: String?): File? {
        if (storedName.isNullOrBlank()) return null
        val safeName = File(storedName).name
        val thumb = File(thumbsDir, "$safeName.jpg")
        return if (thumb.exists()) thumb else null
    }

    /**
     * Creates a lightweight compressed thumbnail (~256px max side, JPEG q=72)
     * so scrolling lists never decode full-resolution photos.
     */
    suspend fun ensureThumbnail(storedName: String?, maxDimPx: Int = 256): File? = withContext(Dispatchers.IO) {
        if (storedName.isNullOrBlank()) return@withContext null
        val safeName = File(storedName).name
        val existing = File(thumbsDir, "$safeName.jpg")
        if (existing.exists()) return@withContext existing
        val source = File(mediaDir, safeName)
        if (!source.exists()) return@withContext null

        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sample = 1
            while ((bounds.outWidth / sample) > maxDimPx * 2 || (bounds.outHeight / sample) > maxDimPx * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeFile(source.absolutePath, decodeOpts) ?: return@withContext null
            val scale = (maxDimPx.toFloat() / maxOf(decoded.width, decoded.height).toFloat()).coerceAtMost(1f)
            val scaled = if (scale < 0.99f) {
                val w = (decoded.width * scale).toInt().coerceAtLeast(1)
                val h = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, w, h, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            try {
                FileOutputStream(existing).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
                    out.flush()
                }
            } finally {
                scaled.recycle()
            }
            existing
        } catch (_: Throwable) {
            existing.delete()
            null
        }
    }

    fun hasEnoughSpace(requiredBytes: Long, safetyMarginBytes: Long = 5L * 1024L * 1024L): Boolean {
        return try {
            val stat = StatFs(mediaDir.absolutePath)
            if (stat.totalBytes <= 0L) return true
            val available = stat.availableBytes
            available > (requiredBytes.coerceAtLeast(0L) + safetyMarginBytes)
        } catch (_: Throwable) {
            true
        }
    }

    suspend fun importFromUri(uri: Uri): StoredMedia = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val (queriedName, queriedSize) = queryDisplayNameAndSize(uri)
        val fallbackName = queriedName ?: uri.lastPathSegment
        val mime = resolver.getType(uri) ?: guessMimeFromName(fallbackName) ?: "application/octet-stream"
        val originalName = fallbackName ?: defaultFileNameForMime(mime)

        if (queriedSize > 0L && !hasEnoughSpace(queriedSize)) {
            throw StorageFullException("Not enough space for $originalName ($queriedSize bytes)")
        }

        val tempFile = File(mediaDir, "tmp_${UUID.randomUUID()}.bin")
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(64 * 1024) // Large-file friendly 64KB stream buffer
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        totalBytes += read
                    }
                }
            } ?: throw IOException("Cannot open input stream for URI")

            val shaHex = digest.digest().joinToString("") { String.format(Locale.ROOT, "%02x", it) }
            // Opaque hashed filename — no original name leak and zero gallery exposure
            val hashedFileName = "m_${shaHex.take(24)}_${UUID.randomUUID().toString().take(8)}"
            val finalFile = File(mediaDir, hashedFileName)
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            if (mime.startsWith("image/")) {
                ensureThumbnail(finalFile.name)
            }

            StoredMedia(
                storedName = finalFile.name,
                originalFileName = originalName,
                mimeType = mime,
                sizeBytes = totalBytes,
                sha256 = shaHex
            )
        } catch (e: IOException) {
            tempFile.delete()
            val msg = e.message.orEmpty()
            if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                throw StorageFullException(msg)
            }
            throw e
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    suspend fun writeBytes(bytes: ByteArray, preferredName: String? = null): String = withContext(Dispatchers.IO) {
        if (!hasEnoughSpace(bytes.size.toLong(), safetyMarginBytes = 1024L * 1024L)) {
            throw StorageFullException()
        }
        val safeName = preferredName?.let { File(it).name }
            ?.takeIf { it.isNotBlank() && !it.contains("..") && !it.contains('/') && !it.contains('\\') }
            ?: "m_${ArabicNormalizer.sha256(bytes).take(24)}_${UUID.randomUUID().toString().take(8)}"
        val file = File(mediaDir, safeName)
        try {
            FileOutputStream(file).use { it.write(bytes) }
            file.name
        } catch (e: IOException) {
            file.delete()
            val msg = e.message.orEmpty()
            if (msg.contains("ENOSPC", ignoreCase = true) || msg.contains("No space", ignoreCase = true)) {
                throw StorageFullException(msg)
            }
            throw e
        }
    }

    suspend fun readBytes(storedName: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = getFile(storedName) ?: return@withContext null
        FileInputStream(file).use { it.readBytes() }
    }

    suspend fun deleteFile(storedName: String?) = withContext(Dispatchers.IO) {
        if (storedName.isNullOrBlank()) return@withContext
        val safeName = File(storedName).name
        val file = File(mediaDir, safeName)
        if (file.exists()) file.delete()
        val thumb = File(thumbsDir, "$safeName.jpg")
        if (thumb.exists()) thumb.delete()
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        mediaDir.listFiles()?.forEach { it.delete() }
        thumbsDir.listFiles()?.forEach { it.delete() }
    }

    suspend fun calculateStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath(GawayaDatabase.DB_NAME)
        val dbWal = File(dbFile.path + "-wal")
        val dbShm = File(dbFile.path + "-shm")
        val dbBytes = listOf(dbFile, dbWal, dbShm).filter { it.exists() }.sumOf { it.length() }
        val mediaBytes = mediaDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        val thumbBytes = thumbsDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        StorageStats(databaseBytes = dbBytes, mediaBytes = mediaBytes + thumbBytes)
    }

    fun inferItemTypeFromMime(mimeType: String?): ItemType {
        if (mimeType.isNullOrBlank()) return ItemType.FILE
        return when {
            mimeType.startsWith("image/") -> ItemType.IMAGE
            mimeType.startsWith("video/") -> ItemType.VIDEO
            else -> ItemType.FILE
        }
    }

    fun createCameraTempUri(): Pair<File, Uri> {
        val cameraDir = File(context.cacheDir, "camera").apply {
            if (!exists()) mkdirs()
        }
        val tempFile = File(cameraDir, "cap_${System.currentTimeMillis()}.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile
        )
        return tempFile to uri
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String?, Long> {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                    name to size
                } else null to -1L
            } ?: (null to -1L)
        } catch (_: Throwable) {
            null to -1L
        }
    }

    private fun guessMimeFromName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return null
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }

    private fun defaultFileNameForMime(mime: String): String {
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        return "gawaya_${System.currentTimeMillis()}.$ext"
    }
}
