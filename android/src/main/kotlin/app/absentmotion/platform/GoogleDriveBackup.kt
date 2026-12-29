package app.absentmotion.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.absentmotion.library.BackupManifest
import app.absentmotion.library.CloudBackup
import app.absentmotion.library.CloudBackupSettings
import app.absentmotion.library.RestoreStrategy
import java.io.File

data class DriveBackupResult(
    val ok: Boolean,
    val message: String,
    val manifest: BackupManifest? = null,
    val archiveFile: File? = null,
)

object GoogleDriveBackup {
    const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val DEFAULT_FOLDER_NAME = "Elite Motion Backups"

    private const val PREFS_NAME = "elite_drive_backup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_WIFI_ONLY = "wifi_only"
    private const val KEY_AUTO_CLOSE = "auto_close"
    private const val KEY_MODE = "mode"
    private const val KEY_KEEP = "keep_versions"
    private const val KEY_FOLDER = "folder_name"

    fun loadSettings(context: Context): CloudBackupSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeName = prefs.getString(KEY_MODE, app.absentmotion.library.BackupMode.LIGHT.name)
        val mode = app.absentmotion.library.BackupMode.entries.firstOrNull { it.name == modeName }
            ?: app.absentmotion.library.BackupMode.LIGHT
        return CloudBackupSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, true),
            autoBackupOnClose = prefs.getBoolean(KEY_AUTO_CLOSE, false),
            mode = mode,
            keepVersions = prefs.getInt(KEY_KEEP, 5).coerceIn(1, 50),
            folderName = prefs.getString(KEY_FOLDER, DEFAULT_FOLDER_NAME) ?: DEFAULT_FOLDER_NAME,
        )
    }

    fun saveSettings(context: Context, settings: CloudBackupSettings) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putBoolean(KEY_WIFI_ONLY, settings.wifiOnly)
            .putBoolean(KEY_AUTO_CLOSE, settings.autoBackupOnClose)
            .putString(KEY_MODE, settings.mode.name)
            .putInt(KEY_KEEP, settings.keepVersions.coerceIn(1, 50))
            .putString(KEY_FOLDER, settings.folderName.ifBlank { DEFAULT_FOLDER_NAME })
            .apply()
    }

    fun isOnUnmeteredNetwork(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun backupDirectory(context: Context): File =
        File(context.filesDir, "drive_backups").apply { mkdirs() }

    fun createLocalArchive(
        context: Context,
        projectDir: File,
        projectName: String,
        appVersion: String,
        settings: CloudBackupSettings = loadSettings(context),
    ): DriveBackupResult {
        if (settings.wifiOnly && !isOnUnmeteredNetwork(context)) {
            return DriveBackupResult(
                ok = false,
                message = "Waiting for Wi-Fi connection (Wi-Fi only backup is enabled).",
            )
        }
        val manifest = CloudBackup.buildManifest(
            projectDir = projectDir,
            projectName = projectName,
            mode = settings.mode,
            appVersion = appVersion,
        )
        val safeName = projectName.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifEmpty { "project" }
        val archive = File(backupDirectory(context), "${safeName}_${manifest.backupId}.zip")
        CloudBackup.packBackup(projectDir, manifest, archive)
        pruneLocalArchives(context, settings.keepVersions)
        return DriveBackupResult(
            ok = true,
            message = "Backup archive ready (${manifest.entries.size} files). Configure Google OAuth SHA-1 to sync with Drive folder '${settings.folderName}'.",
            manifest = manifest,
            archiveFile = archive,
        )
    }

    fun listLocalArchives(context: Context): List<Pair<File, BackupManifest>> =
        backupDirectory(context)
            .listFiles { f -> f.isFile && f.extension.equals("zip", ignoreCase = true) }
            .orEmpty()
            .mapNotNull { file -> runCatching { CloudBackup.readManifest(file) }.getOrNull()?.let { file to it } }
            .sortedByDescending { it.second.createdAtMs }

    fun restoreLocalArchive(
        archiveFile: File,
        targetDir: File,
        strategy: RestoreStrategy,
    ): File = CloudBackup.restoreBackup(archiveFile, targetDir, strategy)

    private fun pruneLocalArchives(context: Context, keepVersions: Int) {
        val all = listLocalArchives(context)
        val toRemove = CloudBackup.pruneOldVersions(all.map { it.second }, keepVersions).map { it.backupId }.toSet()
        for ((file, manifest) in all) {
            if (manifest.backupId in toRemove) file.delete()
        }
    }
}
