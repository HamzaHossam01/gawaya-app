package com.example.gawaya.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Single-file .gawaya backup format:
 * - Unencrypted: ZIP archive containing `data.json` + `media/<hashedName>` entries
 * - Encrypted (optional password): Magic header "GAW1" + 16-byte salt + 12-byte GCM IV + AES-256-GCM ciphertext of the ZIP
 * Password is never stored anywhere.
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf('G'.code.toByte(), 'A'.code.toByte(), 'W'.code.toByte(), '1'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val PBKDF2_ITERATIONS = 120_000

    fun isEncrypted(data: ByteArray): Boolean {
        if (data.size < MAGIC.size + SALT_LEN + IV_LEN + 16) return false
        return MAGIC.indices.all { data[it] == MAGIC[it] }
    }

    fun encrypt(plainZip: ByteArray, password: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainZip)

        return ByteArrayOutputStream(MAGIC.size + SALT_LEN + IV_LEN + ciphertext.size).apply {
            write(MAGIC)
            write(salt)
            write(iv)
            write(ciphertext)
        }.toByteArray()
    }

    fun decrypt(encryptedData: ByteArray, password: String): ByteArray {
        require(isEncrypted(encryptedData)) { "Data is not encrypted with GAW1 header" }
        val saltStart = MAGIC.size
        val ivStart = saltStart + SALT_LEN
        val cipherStart = ivStart + IV_LEN

        val salt = encryptedData.copyOfRange(saltStart, ivStart)
        val iv = encryptedData.copyOfRange(ivStart, cipherStart)
        val ciphertext = encryptedData.copyOfRange(cipherStart, encryptedData.size)

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}

class BackupManager(
    private val context: Context,
    private val itemDao: SavedItemDao,
    private val collectionDao: CollectionDao,
    private val mediaStorage: MediaStorage
) {

    suspend fun buildArchiveBytes(password: String?): ByteArray = withContext(Dispatchers.IO) {
        val collections = collectionDao.getAllOnce()
        val items = itemDao.getAllActiveOnce()

        val jsonRoot = JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())

            val colArr = JSONArray()
            collections.forEach { c ->
                colArr.put(
                    JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("createdAt", c.createdAt)
                    }
                )
            }
            put("collections", colArr)

            val itemArr = JSONArray()
            items.forEach { i ->
                itemArr.put(
                    JSONObject().apply {
                        put("type", i.type)
                        put("title", i.title)
                        put("content", i.content)
                        put("url", i.url ?: JSONObject.NULL)
                        put("domain", i.domain)
                        put("fileName", i.fileName)
                        put("mediaPath", i.mediaPath ?: JSONObject.NULL)
                        put("mimeType", i.mimeType ?: JSONObject.NULL)
                        put("mediaSizeBytes", i.mediaSizeBytes)
                        put("tags", i.tags)
                        put("ocrText", i.ocrText)
                        put("collectionId", i.collectionId ?: JSONObject.NULL)
                        put("isVault", i.isVault)
                        put("isArchived", i.isArchived)
                        put("reminderAt", i.reminderAt ?: JSONObject.NULL)
                        put("reminderRepeat", i.reminderRepeat)
                        put("contentHash", i.contentHash)
                        put("createdAt", i.createdAt)
                        put("updatedAt", i.updatedAt)
                    }
                )
            }
            put("items", itemArr)
        }

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("data.json"))
                zos.write(jsonRoot.toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                val addedMedia = mutableSetOf<String>()
                items.forEach { item ->
                    val name = item.mediaPath ?: return@forEach
                    if (!addedMedia.add(name)) return@forEach
                    val bytes = mediaStorage.readBytes(name) ?: return@forEach
                    val safeName = File(name).name
                    zos.putNextEntry(ZipEntry("media/$safeName"))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
            baos.toByteArray()
        }

        if (!password.isNullOrEmpty()) {
            BackupCrypto.encrypt(zipBytes, password)
        } else {
            zipBytes
        }
    }

    suspend fun exportToUri(uri: Uri, password: String?) = withContext(Dispatchers.IO) {
        val bytes = buildArchiveBytes(password)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: error("Unable to open output stream for backup")
    }

    suspend fun peekIsEncrypted(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read backup file")
        BackupCrypto.isEncrypted(data)
    }

    suspend fun previewImportFromUri(uri: Uri, password: String?): ImportPreview = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read backup file")
        previewImportFromBytes(raw, password)
    }

    suspend fun previewImportFromBytes(raw: ByteArray, password: String?): ImportPreview = withContext(Dispatchers.IO) {
        val (root, mediaCount) = parseArchive(raw, password)
        val cols = root.optJSONArray("collections") ?: JSONArray()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        val parsed = mutableListOf<JSONObject>()
        for (idx in 0 until itemsArr.length()) {
            parsed.add(itemsArr.getJSONObject(idx))
        }
        val existingHashes = itemDao.getAllActiveHashes().toSet()
        val (toAdd, skipped) = mergeByHash(
            existingHashes = existingHashes,
            incoming = parsed,
            hashOf = { obj ->
                val rawHash = obj.optString("contentHash", "")
                if (rawHash.isNotBlank()) rawHash
                else ArabicNormalizer.computeItemHash(
                    type = obj.optString("type", ItemType.NOTE.name),
                    content = obj.optString("content", ""),
                    mediaSha256 = null
                )
            }
        )
        ImportPreview(
            newCount = toAdd.size,
            duplicateCount = skipped,
            collectionCount = cols.length(),
            mediaCount = mediaCount
        )
    }

    private fun parseArchive(raw: ByteArray, password: String?): Pair<JSONObject, Int> {
        val zipBytes = if (BackupCrypto.isEncrypted(raw)) {
            require(!password.isNullOrEmpty()) { "Password required" }
            BackupCrypto.decrypt(raw, password)
        } else {
            raw
        }
        var dataJson: String? = null
        var mediaCount = 0
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                if (!isSafeZipEntryName(name)) {
                    zis.closeEntry()
                    continue
                }
                if (name == "data.json") {
                    dataJson = zis.readBytes().toString(Charsets.UTF_8)
                } else if (name.startsWith("media/") && !entry.isDirectory) {
                    val safeName = File(name).name
                    if (safeName.isNotBlank() && isSafeMediaFileName(safeName)) {
                        mediaCount++
                    }
                }
                zis.closeEntry()
            }
        }
        val jsonText = dataJson ?: error("Missing data.json in archive")
        val root = JSONObject(jsonText)
        return root to mediaCount
    }

    suspend fun importFromUri(uri: Uri, password: String?): ImportResult = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read backup file")
        importFromBytes(raw, password)
    }

    suspend fun importFromBytes(raw: ByteArray, password: String?): ImportResult = withContext(Dispatchers.IO) {
        val zipBytes = if (BackupCrypto.isEncrypted(raw)) {
            require(!password.isNullOrEmpty()) { "Password required" }
            BackupCrypto.decrypt(raw, password)
        } else {
            raw
        }

        var dataJson: String? = null
        val mediaMap = mutableMapOf<String, ByteArray>()

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                // Strict Zip Slip protection
                if (!isSafeZipEntryName(name)) {
                    zis.closeEntry()
                    continue
                }
                if (name == "data.json") {
                    dataJson = zis.readBytes().toString(Charsets.UTF_8)
                } else if (name.startsWith("media/") && !entry.isDirectory) {
                    val safeName = File(name).name
                    if (safeName.isNotBlank() && isSafeMediaFileName(safeName)) {
                        mediaMap[safeName] = zis.readBytes()
                    }
                }
                zis.closeEntry()
            }
        }

        val jsonText = dataJson ?: error("Missing data.json in archive")
        val root = JSONObject(jsonText)

        // Restore/merge collections by normalized name
        val oldIdToNewId = mutableMapOf<Long, Long>()
        val cols = root.optJSONArray("collections") ?: JSONArray()
        for (idx in 0 until cols.length()) {
            val obj = cols.getJSONObject(idx)
            val oldId = obj.optLong("id", -1L)
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val norm = ArabicNormalizer.normalize(name)
            val existing = collectionDao.findByNameNorm(norm)
            val newId = existing?.id ?: collectionDao.insert(
                CollectionEntity(
                    name = name,
                    nameNorm = norm,
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                )
            )
            if (oldId > 0L && newId > 0L) oldIdToNewId[oldId] = newId
        }

        // Merge items strictly deduplicating by contentHash
        val existingHashes = itemDao.getAllActiveHashes().toMutableSet()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        val parsed = mutableListOf<JSONObject>()
        for (idx in 0 until itemsArr.length()) {
            parsed.add(itemsArr.getJSONObject(idx))
        }

        val (toAdd, skipped) = mergeByHash(
            existingHashes = existingHashes,
            incoming = parsed,
            hashOf = { obj ->
                val rawHash = obj.optString("contentHash", "")
                if (rawHash.isNotBlank()) rawHash
                else ArabicNormalizer.computeItemHash(
                    type = obj.optString("type", ItemType.NOTE.name),
                    content = obj.optString("content", ""),
                    mediaSha256 = null
                )
            }
        )

        var addedCount = 0
        for (obj in toAdd) {
            val type = obj.optString("type", ItemType.NOTE.name)
            val title = obj.optString("title", "")
            val content = obj.optString("content", "")
            val url = if (obj.isNull("url")) null else obj.optString("url")
            val domain = obj.optString("domain", ArabicNormalizer.extractDomain(url))
            val fileName = obj.optString("fileName", "")
            val oldMediaName = if (obj.isNull("mediaPath")) null else obj.optString("mediaPath")
            val savedMediaName = if (!oldMediaName.isNullOrBlank()) {
                val safe = File(oldMediaName).name
                val mediaBytes = mediaMap[safe]
                if (mediaBytes != null) {
                    val savedName = mediaStorage.writeBytes(mediaBytes, safe)
                    if (type == ItemType.IMAGE.name) {
                        mediaStorage.ensureThumbnail(savedName)
                    }
                    savedName
                } else null
            } else null

            val tags = obj.optString("tags", "")
            val ocrText = obj.optString("ocrText", "")
            val oldColId = if (obj.isNull("collectionId")) null else obj.optLong("collectionId")
            val mappedColId = oldColId?.let { oldIdToNewId[it] }
            val hash = obj.optString("contentHash").ifBlank {
                ArabicNormalizer.computeItemHash(type, content, null)
            }

            itemDao.insert(
                SavedItemEntity(
                    type = type,
                    title = title,
                    content = content,
                    url = url,
                    domain = domain,
                    fileName = fileName,
                    mediaPath = savedMediaName,
                    mimeType = if (obj.isNull("mimeType")) null else obj.optString("mimeType"),
                    mediaSizeBytes = obj.optLong("mediaSizeBytes", 0L),
                    tags = tags,
                    ocrText = ocrText,
                    collectionId = mappedColId,
                    isVault = obj.optBoolean("isVault", false),
                    isArchived = obj.optBoolean("isArchived", false),
                    reminderAt = if (obj.isNull("reminderAt")) null else obj.optLong("reminderAt"),
                    reminderRepeat = obj.optString("reminderRepeat", RepeatInterval.NONE.name),
                    contentHash = hash,
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                    titleNorm = ArabicNormalizer.normalize(title),
                    contentNorm = ArabicNormalizer.normalize(content),
                    fileNameNorm = ArabicNormalizer.normalize(fileName),
                    domainNorm = ArabicNormalizer.normalize(domain),
                    tagsNorm = ArabicNormalizer.normalize(tags),
                    ocrTextNorm = ArabicNormalizer.normalize(ocrText)
                )
            )
            addedCount++
        }

        ImportResult(added = addedCount, skippedDuplicates = skipped)
    }

    /**
     * Runs once per day on app start when the user configured a SAF backup folder.
     * Replaces a single dated file (`gawaya_backup_YYYY-MM-DD.gawaya`).
     */
    suspend fun runDailyAutoBackupIfNeeded(prefs: GawayaPreferences): Boolean = withContext(Dispatchers.IO) {
        val state = prefs.getOnce()
        val folderUriStr = state.autoBackupFolderUri ?: return@withContext false
        val today = LocalDate.now().toString()
        if (state.lastAutoBackupDate == today) return@withContext false

        try {
            val treeUri = Uri.parse(folderUriStr)
            val dir = DocumentFile.fromTreeUri(context, treeUri)
            if (dir == null || !dir.canWrite()) {
                // The folder is gone or the granted access was revoked: tell the UI instead of
                // silently keeping an old "last backup" date on screen.
                prefs.setAutoBackupBroken(true)
                return@withContext false
            }

            val bytes = buildArchiveBytes(password = null)
            val fileName = "gawaya_backup_$today.gawaya"

            // Write today's backup FIRST. The older file is only removed once the new one is
            // safely on disk, so a failed write (storage full, revoked permission, cancelled
            // SAF stream) can never leave the user with no backup at all.
            val target = dir.createFile("application/octet-stream", fileName) ?: return@withContext false
            val written = runCatching {
                context.contentResolver.openOutputStream(target.uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                    true
                } ?: false
            }.getOrDefault(false)

            if (!written || target.length() <= 0L) {
                runCatching { target.delete() }
                return@withContext false
            }

            // Now that today's file exists, drop the previous days' auto-backups.
            dir.listFiles().forEach { f ->
                val name = f.name ?: return@forEach
                if (name.startsWith("gawaya_backup_") && name.endsWith(".gawaya") && name != fileName) {
                    runCatching { f.delete() }
                }
            }

            prefs.setAutoBackupBroken(false)
            prefs.setLastAutoBackupDate(today)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Outcome of a user-triggered backup from Settings. */
    enum class ManualBackupResult { OK, NO_FOLDER, FOLDER_BROKEN, FAILED }

    /**
     * Runs a backup right now, ignoring the once-a-day guard. Used by the "Back up now" row in
     * Settings. Writes today's file first and only then drops older auto-backups, and compares
     * against the name the provider actually created so a "(1)" duplicate never deletes itself.
     */
    suspend fun runManualBackup(prefs: GawayaPreferences): ManualBackupResult = withContext(Dispatchers.IO) {
        val state = prefs.getOnce()
        val folderUriStr = state.autoBackupFolderUri ?: return@withContext ManualBackupResult.NO_FOLDER
        try {
            val dir = DocumentFile.fromTreeUri(context, Uri.parse(folderUriStr))
            if (dir == null || !dir.canWrite()) {
                prefs.setAutoBackupBroken(true)
                return@withContext ManualBackupResult.FOLDER_BROKEN
            }

            val today = LocalDate.now().toString()
            val bytes = buildArchiveBytes(password = null)
            val fileName = "gawaya_backup_$today.gawaya"

            val target = dir.createFile("application/octet-stream", fileName)
                ?: return@withContext ManualBackupResult.FAILED
            val createdName = target.name
            val written = runCatching {
                context.contentResolver.openOutputStream(target.uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                    true
                } ?: false
            }.getOrDefault(false)

            if (!written || target.length() <= 0L) {
                runCatching { target.delete() }
                return@withContext ManualBackupResult.FAILED
            }

            dir.listFiles().forEach { f ->
                val name = f.name ?: return@forEach
                if (name.startsWith("gawaya_backup_") && name.endsWith(".gawaya") &&
                    name != fileName && name != createdName
                ) {
                    runCatching { f.delete() }
                }
            }

            prefs.setAutoBackupBroken(false)
            prefs.setLastAutoBackupDate(today)
            ManualBackupResult.OK
        } catch (_: Throwable) {
            ManualBackupResult.FAILED
        }
    }

    companion object {
        /**
         * Pure Zip Slip protection validator (unit-tested).
         * Rejects absolute paths, backslashes, null bytes, empty names, and parent traversal (`..`).
         */
        fun isSafeZipEntryName(entryName: String): Boolean {
            if (entryName.isBlank()) return false
            if (entryName.contains('\u0000')) return false
            if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
            if (entryName.contains("\\")) return false
            if (entryName.contains(":")) return false
            val segments = entryName.split('/')
            if (segments.any { it == ".." || it == "." }) return false
            return true
        }

        fun isSafeMediaFileName(fileName: String): Boolean {
            if (fileName.isBlank()) return false
            if (fileName.contains('\u0000')) return false
            if (fileName.contains('/') || fileName.contains('\\')) return false
            if (fileName == "." || fileName == ".." || fileName.contains("..")) return false
            return true
        }

        /**
         * Pure deduplication helper (unit-tested).
         * Keeps the first occurrence of any hash not already present in [existingHashes].
         */
        fun <T> mergeByHash(
            existingHashes: Set<String>,
            incoming: List<T>,
            hashOf: (T) -> String
        ): Pair<List<T>, Int> {
            val seen = existingHashes.toMutableSet()
            val added = mutableListOf<T>()
            var skipped = 0
            for (item in incoming) {
                val h = hashOf(item)
                if (seen.add(h)) {
                    added.add(item)
                } else {
                    skipped++
                }
            }
            return added to skipped
        }
    }
}
