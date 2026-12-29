package app.absentmotion.library

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

enum class BackupMode {
    LIGHT,
    FULL,
}

enum class RestoreStrategy {
    RESTORE_AS_COPY,
    REPLACE_EXISTING,
}

data class BackupEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val sha256: String,
    val media: Boolean,
)

data class BackupManifest(
    val backupId: String,
    val projectName: String,
    val mode: BackupMode,
    val createdAtMs: Long,
    val appVersion: String,
    val entries: List<BackupEntry>,
) {
    val totalBytes: Long get() = entries.sumOf { it.sizeBytes }

    fun toJson(): String {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("path", entry.relativePath)
                    .put("size", entry.sizeBytes)
                    .put("sha256", entry.sha256)
                    .put("media", entry.media),
            )
        }
        return JSONObject()
            .put("backupId", backupId)
            .put("projectName", projectName)
            .put("mode", mode.name)
            .put("createdAtMs", createdAtMs)
            .put("appVersion", appVersion)
            .put("entries", array)
            .toString()
    }

    companion object {
        fun fromJson(json: String): BackupManifest {
            val root = JSONObject(json)
            val arr = root.optJSONArray("entries") ?: JSONArray()
            val list = ArrayList<BackupEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    BackupEntry(
                        relativePath = obj.getString("path"),
                        sizeBytes = obj.optLong("size", 0L),
                        sha256 = obj.optString("sha256", ""),
                        media = obj.optBoolean("media", false),
                    ),
                )
            }
            return BackupManifest(
                backupId = root.getString("backupId"),
                projectName = root.optString("projectName", "Untitled"),
                mode = BackupMode.entries.firstOrNull { it.name == root.optString("mode") } ?: BackupMode.LIGHT,
                createdAtMs = root.optLong("createdAtMs", 0L),
                appVersion = root.optString("appVersion", "6.2.0"),
                entries = list,
            )
        }
    }
}

data class BackupDiff(
    val added: List<BackupEntry>,
    val modified: List<BackupEntry>,
    val removed: List<BackupEntry>,
) {
    val hasChanges: Boolean get() = added.isNotEmpty() || modified.isNotEmpty() || removed.isNotEmpty()
}

data class CloudBackupSettings(
    val enabled: Boolean = false,
    val wifiOnly: Boolean = true,
    val autoBackupOnClose: Boolean = false,
    val mode: BackupMode = BackupMode.LIGHT,
    val keepVersions: Int = 5,
    val folderName: String = "Elite Motion Backups",
)

object CloudBackup {
    const val MANIFEST_NAME = "manifest.json"
    private val MEDIA_EXTENSIONS = setOf(
        "mp4", "mov", "mkv", "webm", "avi", "m4v",
        "mp3", "wav", "m4a", "flac", "ogg", "aac",
        "png", "jpg", "jpeg", "webp", "heic", "heif", "gif",
    )

    fun isMediaPath(relativePath: String): Boolean {
        val ext = relativePath.substringAfterLast('.', "").lowercase()
        return ext in MEDIA_EXTENSIONS
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file)).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun buildManifest(
        projectDir: File,
        projectName: String,
        mode: BackupMode,
        appVersion: String,
        backupId: String = "bk-${System.currentTimeMillis()}",
        nowMs: Long = System.currentTimeMillis(),
    ): BackupManifest {
        val entries = mutableListOf<BackupEntry>()
        if (projectDir.isDirectory) {
            projectDir.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.relativeTo(projectDir).invariantSeparatorsPath }
                .forEach { file ->
                    val rel = file.relativeTo(projectDir).invariantSeparatorsPath
                    val media = isMediaPath(rel)
                    if (mode == BackupMode.LIGHT && media) return@forEach
                    entries.add(
                        BackupEntry(
                            relativePath = rel,
                            sizeBytes = file.length(),
                            sha256 = sha256(file),
                            media = media,
                        ),
                    )
                }
        }
        return BackupManifest(
            backupId = backupId,
            projectName = projectName,
            mode = mode,
            createdAtMs = nowMs,
            appVersion = appVersion,
            entries = entries,
        )
    }

    fun diff(previous: BackupManifest?, current: BackupManifest): BackupDiff {
        if (previous == null) {
            return BackupDiff(added = current.entries, modified = emptyList(), removed = emptyList())
        }
        val prevMap = previous.entries.associateBy { it.relativePath }
        val currMap = current.entries.associateBy { it.relativePath }
        val added = current.entries.filter { it.relativePath !in prevMap }
        val modified = current.entries.filter { entry ->
            val old = prevMap[entry.relativePath]
            old != null && old.sha256 != entry.sha256
        }
        val removed = previous.entries.filter { it.relativePath !in currMap }
        return BackupDiff(added = added, modified = modified, removed = removed)
    }

    fun packBackup(projectDir: File, manifest: BackupManifest, outZip: File): File {
        outZip.parentFile?.mkdirs()
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZip))).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_NAME))
            zip.write(manifest.toJson().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (entry in manifest.entries) {
                val file = File(projectDir, entry.relativePath)
                if (!file.isFile) continue
                zip.putNextEntry(ZipEntry(entry.relativePath))
                BufferedInputStream(FileInputStream(file)).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return outZip
    }

    fun readManifest(zipFile: File): BackupManifest? {
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == MANIFEST_NAME) {
                    val bytes = zip.readBytes()
                    return BackupManifest.fromJson(String(bytes, Charsets.UTF_8))
                }
            }
        }
        return null
    }

    fun restoreBackup(
        zipFile: File,
        targetDir: File,
        strategy: RestoreStrategy,
    ): File {
        val dest = if (strategy == RestoreStrategy.RESTORE_AS_COPY && targetDir.exists()) {
            var idx = 1
            var candidate = File(targetDir.parentFile, "${targetDir.name}_copy$idx")
            while (candidate.exists()) {
                idx += 1
                candidate = File(targetDir.parentFile, "${targetDir.name}_copy$idx")
            }
            candidate
        } else {
            targetDir
        }
        dest.mkdirs()
        val destRoot = dest.canonicalFile
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name == MANIFEST_NAME) continue
                val outFile = File(destRoot, entry.name).canonicalFile
                if (!outFile.path.startsWith(destRoot.path + File.separator)) continue
                outFile.parentFile?.mkdirs()
                BufferedOutputStream(FileOutputStream(outFile)).use { zip.copyTo(it) }
            }
        }
        return dest
    }

    fun pruneOldVersions(backups: List<BackupManifest>, keepLast: Int): List<BackupManifest> {
        val limit = keepLast.coerceAtLeast(1)
        val sorted = backups.sortedByDescending { it.createdAtMs }
        return if (sorted.size <= limit) emptyList() else sorted.drop(limit)
    }
}
