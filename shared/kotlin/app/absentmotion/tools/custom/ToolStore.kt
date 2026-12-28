package app.absentmotion.tools.custom

import android.content.Context
import android.net.Uri
import app.absentmotion.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Review(
    val manifest: ToolManifest, val files: Map<String, ByteArray>, val hash: String, val signed: Boolean, val previous: InstalledTool?,
    val added: Set<Perm>, val addedHosts: List<String>, val source: String, val assets: Map<String, ToolBlob> = emptyMap(),
) {
    fun discard() { assets.values.forEach { it.file?.delete() } }

    val newParts: Set<String> get() {
        val old = previous?.manifest ?: return emptySet()
        return buildSet {
            if (manifest.buttons.any { b -> old.buttons.none { it.id == b.id && it.label == b.label } }) add("buttons")
            if ((manifest.badge || manifest.ticks) && !(old.badge || old.ticks)) add("running")
            if (manifest.downloadMb > old.downloadMb && Perm.Download in old.perms) add("download")
            manifest.models.filter { m -> old.models.none { it == m } }.forEach { add("model:" + it.id) }
        }
    }
}

data class InstalledTool(
    val key: String, val manifest: ToolManifest, val folder: File, val hash: String, val signed: Boolean, val approvedHash: String,
    val approvedPerms: Set<Perm>, val approvedHosts: List<String>, val enabled: Boolean, val revoked: Boolean, val source: String,
    val assets: List<String> = emptyList(), val assetHashes: Map<String, String> = emptyMap(),
) {
    val changed: Boolean get() = hash != approvedHash || !approvedPerms.containsAll(manifest.perms) || !approvedHosts.containsAll(manifest.hosts)
    val usable: Boolean get() = enabled && !revoked && !changed && (signed || ToolVerification.off)
    fun usable(policy: ToolPolicy = ToolPolicy.Strict): Boolean =
        enabled && !revoked && (policy.unrestricted || !changed) && (signed || ToolVerification.allowUnsigned(policy))
    val files: File get() = File(folder, "files")
    fun file(name: String, allowAny: Boolean = false): ByteArray? {
        if (allowAny) {
            if (!safeRelativePath(name)) return null
            val rootCanonical = runCatching { files.canonicalFile }.getOrNull() ?: return null
            val target = runCatching { File(files, name).canonicalFile }.getOrNull() ?: return null
            if (!target.path.startsWith(rootCanonical.path + File.separator)) return null
            return target.takeIf { it.isFile }?.readBytes()
        }
        return if (allowedFile(name) && name != SIGNATURE_FILE) File(files, name).takeIf { it.isFile }?.readBytes() else null
    }
    fun entryFile(): File {
        val candidate = if (safeRelativePath(manifest.entry)) File(files, manifest.entry) else null
        return candidate?.takeIf { it.isFile } ?: File(files, "main.js")
    }
    fun entryBytes(): ByteArray = entryFile().readBytes()
    val script: String get() = entryFile().readText()
    fun asset(name: String): File? = if (name in assets) File(files, name).takeIf { it.isFile } else null

    fun assetsIntact(): Boolean = assetHashes.all { (name, sha) -> File(files, name).let { it.isFile && AssetHashes.of(it) == sha } }
}

private object AssetHashes {
    private val known = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun of(file: File): String {
        val key = "${file.path}:${file.length()}:${file.lastModified()}"
        known[key]?.let { return it }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 shl 10)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        if (known.size > 512) known.clear()
        return digest.digest().joinToString("") { "%02x".format(it) }.also { known[key] = it }
    }
}

internal fun toolKey(manifest: ToolManifest) = manifest.id + "@" + sha256Hex(manifest.creator.lowercase().toByteArray()).take(8)

private val SignedCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

internal fun reviewOf(
    files: Map<String, ByteArray>, appVersion: Int, installed: List<InstalledTool>, seen: Map<String, Long> = emptyMap(), source: String = "file",
    keys: List<TrustKey> = ToolKeys, verify: Boolean = !ToolVerification.off, assets: Map<String, ToolBlob> = emptyMap(), packed: Long = 0,
    policy: ToolPolicy = ToolPolicy.Strict,
): Review {
    val anyFiles = policy.allowAnyFiles || policy.unrestricted
    val anyLogo = policy.allowAnyLogo || policy.unrestricted
    val effectiveVerify = verify && !policy.unrestricted && !policy.allowUnsigned
    val trusted = signed(files, keys, assets)
    checkFiles(files, assets, if (anyFiles) ToolLimits.Unlimited else ToolLimits.Signed, packed, policy)
    requireSigned(files, keys, effectiveVerify, assets)
    val manifest = parseManifest(files.getValue("tool.json").decodeToString(), appVersion, policy)
    if (!anyFiles) {
        runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(files.getValue("main.js"))) }.getOrNull() ?: problem(R.string.ctool_unreadable)
    } else if (manifest.runtime != "wasm") {
        val entryBytes = files[manifest.entry] ?: files["main.js"]
        if (entryBytes != null) {
            runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(entryBytes)) }.getOrNull() ?: problem(R.string.ctool_unreadable)
        }
    }
    if (anyLogo) {
        files["logo.svg"]?.let { if (!ToolLogo.validBytes(it, allowAny = true)) problem(R.string.ctool_bad_logo) }
    } else {
        ToolLogo.parse(files.getValue("logo.svg").decodeToString()) ?: problem(R.string.ctool_bad_logo)
    }
    val hash = packageHash(files, assets)
    val key = toolKey(manifest)
    val previous = installed.firstOrNull { it.key == key }
    if (!policy.unrestricted) {
        val highest = maxOf(previous?.manifest?.version ?: 0L, seen[key] ?: 0L)
        when {
            previous != null && manifest.version == previous.manifest.version && hash == previous.hash -> problem(R.string.ctool_already_added)
            manifest.version < highest -> problem(R.string.ctool_older, highest.toString())
            previous != null && manifest.version == previous.manifest.version -> problem(R.string.ctool_same_version)
        }
    }
    val added = if (previous == null) emptySet() else manifest.perms - previous.approvedPerms
    val addedHosts = if (previous == null) emptyList() else manifest.hosts - previous.approvedHosts.toSet()
    return Review(manifest, files, hash, trusted, previous, added, addedHosts, source, assets)
}

internal fun readPackage(
    bytes: ByteArray, appVersion: Int, installed: List<InstalledTool>, seen: Map<String, Long> = emptyMap(), source: String = "file",
    keys: List<TrustKey> = ToolKeys, verify: Boolean = !ToolVerification.off, policy: ToolPolicy = ToolPolicy.Strict,
): Review {
    val anyFiles = policy.allowAnyFiles || policy.unrestricted
    if (!anyFiles && bytes.size > MAX_PACKAGE_BYTES) problem(R.string.ctool_too_big)
    if (anyFiles && policy.maxFileBytes > 0L && bytes.size.toLong() > policy.maxFileBytes) problem(R.string.ctool_too_big)
    val unpacked = unpackTool(ZipBytes(bytes), null, if (anyFiles) ToolLimits.Unlimited else ToolLimits.Unsigned, policy)
    return reviewOf(unpacked.files, appVersion, installed, seen, source, keys, verify, unpacked.assets, unpacked.packedBytes, policy)
}

internal fun readPackage(
    file: File, staging: File, appVersion: Int, installed: List<InstalledTool>, seen: Map<String, Long> = emptyMap(), source: String = "file",
    keys: List<TrustKey> = ToolKeys, verify: Boolean = !ToolVerification.off, policy: ToolPolicy = ToolPolicy.Strict,
): Review {
    val anyFiles = policy.allowAnyFiles || policy.unrestricted
    if (!anyFiles && file.length() > MAX_SIGNED_PACKAGE_BYTES) problem(R.string.ctool_too_big)
    if (anyFiles && policy.maxFileBytes > 0L && file.length() > policy.maxFileBytes) problem(R.string.ctool_too_big)
    staging.deleteRecursively()
    staging.mkdirs()
    return try {
        val unpacked = ZipFile(file).use { unpackTool(it, staging, if (anyFiles) ToolLimits.Unlimited else ToolLimits.Signed, policy) }
        reviewOf(unpacked.files, appVersion, installed, seen, source, keys, verify, unpacked.assets, unpacked.packedBytes, policy)
    } catch (t: Throwable) {
        staging.deleteRecursively()
        throw t
    }
}

private fun isZipBytes(bytes: ByteArray): Boolean = bytes.size >= 4 &&
    bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
    ((bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) ||
        (bytes[2] == 0x05.toByte() && bytes[3] == 0x06.toByte()) ||
        (bytes[2] == 0x07.toByte() && bytes[3] == 0x08.toByte()))

internal val BuiltInToolKeys = setOf("frame-grab@" + sha256Hex("absentmotion".toByteArray()).take(8))

class ToolStore internal constructor(
    private val root: File,
    private val appVersion: Int,
    private val keys: List<TrustKey> = ToolKeys,
    val policy: ToolPolicy = ToolPolicy.Strict,
) {
    constructor(context: Context, policy: ToolPolicy = ToolPolicy.Strict) : this(File(context.filesDir, "tools"), app.absentmotion.BuildConfig.VERSION_CODE, ToolKeys, policy)

    private val seenFile = File(root, ".seen.json")

    fun list(): List<InstalledTool> = (root.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") } ?: emptyList()).mapNotNull(::load)
        .filterNot { it.signed && it.key in BuiltInToolKeys && File(root, it.key).deleteRecursively() }.sortedBy { it.manifest.name.lowercase() }

    private fun load(folder: File): InstalledTool? = runCatching {
        val record = JSONObject(File(folder, "record.json").readText())
        val dir = File(folder, "files")
        val anyFiles = policy.allowAnyFiles || policy.unrestricted
        val listed = if (anyFiles) dir.walkTopDown().filter { it.isFile }.toList() else (dir.listFiles() ?: emptyArray()).filter { it.isFile }
        fun relName(f: File): String = if (anyFiles) f.relativeTo(dir).path.replace('\\', '/') else f.name
        val known = record.optJSONObject("assets") ?: JSONObject()
        val files = LinkedHashMap<String, ByteArray>()
        val assets = LinkedHashMap<String, ToolBlob>()
        for (f in listed) {
            val rel = relName(f)
            if (audioAsset(rel)) {
                val entry = known.optJSONObject(rel)
                if (entry != null) {
                    if (!policy.unrestricted) check(entry.optLong("size", -1) == f.length())
                    assets[rel] = ToolBlob(f.length(), entry.getString("sha256"), f)
                } else if (anyFiles) {
                    assets[rel] = ToolBlob(f.length(), AssetHashes.of(f), f)
                } else {
                    error("unknown asset")
                }
            } else {
                files[rel] = f.readBytes()
            }
        }
        if (!anyFiles && known.length() != assets.size) error("missing asset")
        val manifest = parseManifest(files.getValue("tool.json").decodeToString(), Int.MAX_VALUE, policy)
        val hash = packageHash(files, assets)
        if (SignedCache.size > 256) SignedCache.clear()
        val signed = SignedCache.getOrPut(hash + keys.joinToString { it.id }) { signed(files, keys, assets) }
        checkFiles(files, assets, if (anyFiles) ToolLimits.Unlimited else ToolLimits.Signed, policy = policy)
        val perms = record.getJSONArray("perms").let { a -> List(a.length()) { a.getString(it) } }.mapNotNull { id -> Perm.entries.firstOrNull { it.id == id } }.toSet()
        val hosts = record.getJSONArray("hosts").let { a -> List(a.length()) { a.getString(it) } }
        InstalledTool(folder.name, manifest, folder, hash, signed, record.getString("hash"), perms, hosts, record.optBoolean("enabled", true),
            record.optBoolean("revoked", false), record.optString("source", "file"), assets.keys.sorted(), assets.mapValues { it.value.sha256 })
            .takeIf { toolKey(manifest) == folder.name || policy.unrestricted }
    }.getOrNull()

    fun find(key: String): InstalledTool? = File(root, key).takeIf { !key.startsWith(".") && it.parentFile == root && it.isDirectory }?.let(::load)
        ?.takeUnless { it.signed && it.key in BuiltInToolKeys }

    fun listFiles(tool: InstalledTool): List<String> {
        val dir = tool.files
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).path.replace('\\', '/') }.sorted().toList()
    }

    fun saveFile(tool: InstalledTool, relativePath: String, bytes: ByteArray) {
        if (!safeRelativePath(relativePath)) throw ToolStop("bad file name")
        val dir = tool.files.canonicalFile
        val target = File(dir, relativePath).canonicalFile
        if (!target.path.startsWith(dir.path + File.separator)) throw ToolStop("bad file name")
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        val refreshed = load(tool.folder) ?: return
        val newAssets = refreshed.assets.associateWith { name ->
            val f = File(refreshed.files, name)
            ToolBlob(f.length(), AssetHashes.of(f), f)
        }
        val perms = if (relativePath == "tool.json") refreshed.manifest.perms else tool.approvedPerms
        val hosts = if (relativePath == "tool.json") refreshed.manifest.hosts else tool.approvedHosts
        writeRecord(tool.folder, refreshed.hash, perms, hosts, refreshed.enabled, refreshed.revoked, refreshed.source, newAssets)
    }

    fun seen(): Map<String, Long> = runCatching {
        val json = JSONObject(seenFile.readText())
        json.keys().asSequence().associateWith { json.getLong(it) }
    }.getOrDefault(emptyMap())

    private fun remember(key: String, version: Long) {
        val all = seen().toMutableMap()
        if ((all[key] ?: 0L) >= version) return
        all[key] = version
        root.mkdirs()
        app.absentmotion.library.writeAtomically(seenFile, JSONObject(all as Map<*, *>).toString(), sync = false)
    }

    fun review(bytes: ByteArray, source: String): Review = readPackage(bytes, appVersion, list(), seen(), source, keys, !ToolVerification.allowUnsigned(policy), policy)

    fun review(file: File, source: String): Review {
        root.mkdirs()
        root.listFiles()?.filter { it.name.startsWith(".incoming-") && System.currentTimeMillis() - it.lastModified() > 3_600_000L }?.forEach { it.deleteRecursively() }
        return readPackage(file, File(root, ".incoming-${System.nanoTime()}"), appVersion, list(), seen(), source, keys, !ToolVerification.allowUnsigned(policy), policy)
    }

    suspend fun review(context: Context, uri: Uri): Review = withContext(Dispatchers.IO) {
        val anyFiles = policy.allowAnyFiles || policy.unrestricted
        val displayName = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        val copy = File(context.cacheDir, "tool-${System.nanoTime()}.zip")
        try {
            val head = ByteArray(4)
            var headLen = 0
            context.contentResolver.openInputStream(uri)?.use { input ->
                copy.outputStream().use { out ->
                    val buffer = ByteArray(64 shl 10)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (headLen < 4) {
                            val take = minOf(n, 4 - headLen)
                            System.arraycopy(buffer, 0, head, headLen, take)
                            headLen += take
                        }
                        total += n
                        if (!anyFiles && total > MAX_SIGNED_PACKAGE_BYTES) problem(R.string.ctool_too_big)
                        if (anyFiles && policy.maxFileBytes > 0L && total > policy.maxFileBytes) problem(R.string.ctool_too_big)
                        out.write(buffer, 0, n)
                    }
                }
            } ?: problem(R.string.ctool_bad_zip)
            if (anyFiles && ToolPackage.isRawScriptName(displayName) && !isZipBytes(head.copyOf(headLen))) {
                review(ToolPackage.wrapRawFile(displayName, copy.readBytes()), "file")
            } else {
                review(copy, "file")
            }
        } finally {
            copy.delete()
        }
    }

    fun install(review: Review): InstalledTool {
        val anyFiles = policy.allowAnyFiles || policy.unrestricted
        requireSigned(review.files, keys, !ToolVerification.allowUnsigned(policy), assets = review.assets)
        root.mkdirs()
        val key = toolKey(review.manifest)
        val staging = File(root, ".new-$key").apply { deleteRecursively(); mkdirs() }
        try {
            val dir = File(staging, "files").apply { mkdirs() }
            review.files.forEach { (name, bytes) ->
                if (anyFiles) {
                    require(safeRelativePath(name))
                    val target = File(dir, name)
                    target.parentFile?.mkdirs()
                    target.writeBytes(bytes)
                } else {
                    require(allowedFile(name) && !audioAsset(name))
                    File(dir, name).writeBytes(bytes)
                }
            }
            review.assets.forEach { (name, blob) ->
                if (anyFiles) require(safeRelativePath(name)) else require(audioAsset(name))
                val target = File(dir, name)
                target.parentFile?.mkdirs()
                val from = blob.file
                if (from == null || !from.renameTo(target)) blob.open().use { input -> target.outputStream().use { input.copyTo(it) } }
                if (target.length() != blob.size) problem(R.string.ctool_write_failed)
            }
            review.assets.values.mapNotNull { it.file?.parentFile }.distinct().forEach { if (it.name.startsWith(".incoming-")) it.deleteRecursively() }
            writeRecord(staging, review.hash, review.manifest.perms, review.manifest.hosts, enabled = true, revoked = false, source = review.source, assets = review.assets)
        } catch (e: Exception) {
            staging.deleteRecursively()
            throw e
        }
        val target = File(root, key)
        val old = File(root, ".old-$key")
        old.deleteRecursively()
        if (target.exists() && !target.renameTo(old)) { staging.deleteRecursively(); problem(R.string.ctool_write_failed) }
        if (!staging.renameTo(target)) { old.renameTo(target); staging.deleteRecursively(); problem(R.string.ctool_write_failed) }
        old.deleteRecursively()
        remember(key, review.manifest.version)
        return load(target) ?: problem(R.string.ctool_write_failed)
    }

    private fun writeRecord(folder: File, hash: String, perms: Set<Perm>, hosts: List<String>, enabled: Boolean, revoked: Boolean, source: String, assets: Map<String, ToolBlob>? = null) {
        val kept = assets?.let { list -> JSONObject().apply { list.forEach { (name, blob) -> put(name, JSONObject().put("size", blob.size).put("sha256", blob.sha256)) } } }
            ?: runCatching { JSONObject(File(folder, "record.json").readText()).optJSONObject("assets") }.getOrNull()
        app.absentmotion.library.writeAtomically(File(folder, "record.json"), JSONObject().apply {
            if (kept != null && kept.length() > 0) put("assets", kept)
            put("hash", hash)
            put("perms", JSONArray(perms.map { it.id }))
            put("hosts", JSONArray(hosts))
            put("enabled", enabled)
            put("revoked", revoked)
            put("source", source)
        }.toString(), sync = false)
    }

    fun setEnabled(tool: InstalledTool, enabled: Boolean) {
        writeRecord(tool.folder, tool.approvedHash, tool.approvedPerms, tool.approvedHosts, enabled, tool.revoked, tool.source)
    }

    fun revoke(hashes: Set<String>): List<InstalledTool> = list().filter { it.hash in hashes && !it.revoked }.onEach {
        writeRecord(it.folder, it.approvedHash, it.approvedPerms, it.approvedHosts, false, true, it.source)
    }

    fun remove(tool: InstalledTool, dataRoot: File) {
        remember(tool.key, tool.manifest.version)
        File(root, tool.key).deleteRecursively()
        File(dataRoot, tool.key).deleteRecursively()
        ToolModels.root(dataRoot, tool).deleteRecursively()
    }
}
