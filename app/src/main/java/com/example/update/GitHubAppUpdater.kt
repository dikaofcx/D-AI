package com.example.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.BuildConfig
import com.example.overlay.FloatingOverlayService
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class GitHubReleaseAsset(
    val id: Long,
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val updatedAt: String
)

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val body: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkAsset: GitHubReleaseAsset?,
    val parsedVersionCode: Int?
)

enum class ApkSignatureStatus {
    UNKNOWN,
    MATCHES_INSTALLED,
    CONFLICTS_WITH_INSTALLED
}

data class UpdateDeepLinkRequest(
    val tag: String? = null,
    val autoDownload: Boolean = false
)

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val isInstalling: Boolean = false,
    val downloadProgress: Int = 0,
    val latestRelease: GitHubReleaseInfo? = null,
    val isUpdateAvailable: Boolean = false,
    val downloadedApkPath: String? = null,
    val signatureStatus: ApkSignatureStatus = ApkSignatureStatus.UNKNOWN,
    val signatureWarning: String? = null,
    val statusMessage: String = "Tap Check Now to fetch the latest release APK from GitHub.",
    val error: String? = null,
    val needsUnknownSourcesPermission: Boolean = false
)

class GitHubAppUpdater(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    suspend fun checkForUpdates(
        repoSlug: String,
        installedVersionCode: Int = BuildConfig.VERSION_CODE,
        installedVersionName: String = BuildConfig.VERSION_NAME,
        lastInstalledAssetId: Long = 0L,
        silent: Boolean = false
    ): Result<GitHubReleaseInfo?> = withContext(Dispatchers.IO) {
        val cleanSlug = repoSlug.trim()
        if (!isValidRepoSlug(cleanSlug)) {
            val msg = "Invalid GitHub repo format. Use owner/repo (e.g. dikacodefx/D-AI)."
            if (!silent) {
                _state.update { it.copy(isChecking = false, error = msg, statusMessage = msg) }
            }
            return@withContext Result.failure(IllegalArgumentException(msg))
        }

        _state.update { it.copy(isChecking = true, error = null, statusMessage = "Checking $cleanSlug releases...") }

        return@withContext runCatching {
            val release = fetchLatestReleaseJson(cleanSlug)
            if (release == null) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        latestRelease = null,
                        isUpdateAvailable = false,
                        statusMessage = "No published GitHub releases with an APK found yet in $cleanSlug."
                    )
                }
                return@runCatching null
            }

            val available = isRemoteReleaseNewer(
                release = release,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                lastInstalledAssetId = lastInstalledAssetId
            )
            val status = when {
                release.apkAsset == null -> "Release ${release.tagName} has no .apk asset attached yet."
                available -> "Update available: ${release.tagName} (${formatBytes(release.apkAsset.sizeBytes)})"
                else -> "Up to date (Installed v$installedVersionName • Build $installedVersionCode)."
            }
            _state.update {
                it.copy(
                    isChecking = false,
                    latestRelease = release,
                    isUpdateAvailable = available && release.apkAsset != null,
                    statusMessage = status,
                    error = null
                )
            }
            release
        }.onFailure { err ->
            val msg = if (silent) {
                "Auto-check skipped (offline or unreachable)."
            } else {
                "Failed to check GitHub Releases: ${err.message ?: "Network error"}"
            }
            _state.update {
                it.copy(
                    isChecking = false,
                    statusMessage = if (silent) it.statusMessage else msg,
                    error = if (silent) null else msg
                )
            }
        }
    }

    suspend fun downloadAndVerifyLatestApk(release: GitHubReleaseInfo): Result<File> = withContext(Dispatchers.IO) {
        val asset = release.apkAsset
            ?: return@withContext Result.failure(IllegalStateException("Release ${release.tagName} does not contain an APK asset."))

        if (!isAllowedDownloadUrl(asset.downloadUrl)) {
            return@withContext Result.failure(SecurityException("Blocked non-GitHub APK download URL."))
        }

        _state.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0,
                error = null,
                signatureWarning = null,
                signatureStatus = ApkSignatureStatus.UNKNOWN,
                statusMessage = "Downloading ${asset.name}..."
            )
        }

        return@withContext runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile && old.name.endsWith(".apk")) old.delete()
            }
            val safeName = sanitizeApkFileName(asset.name)
            val outFile = File(updatesDir, safeName)

            val request = Request.Builder()
                .url(asset.downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "DAI-Android-Updater/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed with HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IllegalStateException("Empty APK response body")
                val totalBytes = body.contentLength().takeIf { it > 0 } ?: asset.sizeBytes.coerceAtLeast(1L)
                var downloaded = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastPct && (pct % 3 == 0 || pct == 100)) {
                                lastPct = pct
                                _state.update {
                                    it.copy(
                                        downloadProgress = pct,
                                        statusMessage = "Downloading ${asset.name} ($pct%)..."
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!hasZipApkMagicHeader(outFile)) {
                outFile.delete()
                throw IllegalStateException("Downloaded file is not a valid APK archive.")
            }

            val verification = verifyDownloadedApk(outFile)
            if (!verification.validPackage) {
                outFile.delete()
                throw IllegalStateException(verification.errorMessage ?: "Invalid APK package.")
            }

            val warning = if (verification.signatureStatus == ApkSignatureStatus.CONFLICTS_WITH_INSTALLED) {
                "Signing certificate differs from the currently installed app (for example Debug vs Release). " +
                    "If Android shows 'App not installed', uninstall the existing D.A.I build once and then install this release APK."
            } else null

            _state.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApkPath = outFile.absolutePath,
                    signatureStatus = verification.signatureStatus,
                    signatureWarning = warning,
                    needsUnknownSourcesPermission = !canInstallPackages(),
                    statusMessage = if (warning != null) {
                        "Downloaded ${asset.name}. Tap Install (uninstall prior debug build if signature conflicts)."
                    } else {
                        "Downloaded & verified ${asset.name}. Ready to install."
                    },
                    error = null
                )
            }
            outFile
        }.onFailure { err ->
            val msg = "Update download failed: ${err.message ?: "Unknown error"}"
            _state.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = 0,
                    error = msg,
                    statusMessage = msg
                )
            }
        }
    }

    fun canInstallPackages(): Boolean {
        return runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    suspend fun installApkViaPackageInstaller(
        apkPath: String? = _state.value.downloadedApkPath
    ): Result<String> = withContext(Dispatchers.IO) {
        val path = apkPath
            ?: return@withContext Result.failure(IllegalStateException("No downloaded APK ready to install."))
        val file = File(path)
        if (!file.exists()) {
            _state.update {
                it.copy(
                    isInstalling = false,
                    downloadedApkPath = null,
                    error = "Update APK file missing. Download again."
                )
            }
            return@withContext Result.failure(IllegalStateException("Update APK file missing."))
        }

        val verification = verifyDownloadedApk(file)
        if (!verification.validPackage) {
            file.delete()
            val errMsg = verification.errorMessage ?: "Downloaded APK failed package verification."
            _state.update { it.copy(isInstalling = false, downloadedApkPath = null, error = errMsg, statusMessage = errMsg) }
            return@withContext Result.failure(IllegalStateException(errMsg))
        }

        if (!canInstallPackages()) {
            _state.update {
                it.copy(
                    isInstalling = false,
                    needsUnknownSourcesPermission = true,
                    statusMessage = "Allow 'Install unknown apps' for D.A.I, then return and tap Install APK."
                )
            }
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            withContext(Dispatchers.Main) {
                context.startActivity(permIntent)
            }
            return@withContext Result.success("Requested unknown app install permission")
        }

        // Tear down any active SYSTEM_ALERT_WINDOW floating overlay before starting the PackageInstaller session
        // so Android's overlay/screen-share security protection does not block installation confirmation.
        if (FloatingOverlayService.isRunning.value) {
            withContext(Dispatchers.Main) {
                FloatingOverlayService.stop(context.applicationContext)
            }
            delay(160)
        }

        _state.update {
            it.copy(
                isInstalling = true,
                needsUnknownSourcesPermission = false,
                error = null,
                statusMessage = "Preparing in-app PackageInstaller session..."
            )
        }

        return@withContext runCatching {
            val packageInstaller = context.packageManager.packageInstaller
            // Abandon stale uncommitted sessions created by this app
            runCatching {
                packageInstaller.mySessions.forEach { info ->
                    runCatching { packageInstaller.abandonSession(info.sessionId) }
                }
            }

            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }

            val sessionId = packageInstaller.createSession(params)
            packageInstaller.openSession(sessionId).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("dai_update.apk", 0L, file.length()).use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                        session.fsync(out)
                    }
                }
                val callbackIntent = Intent(context, UpdateInstallStatusReceiver::class.java).apply {
                    action = UpdateInstallStatusReceiver.ACTION_INSTALL_STATUS
                }
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusPendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    pendingFlags
                )
                session.commit(statusPendingIntent.intentSender)
            }
            _state.update {
                it.copy(
                    isInstalling = true,
                    statusMessage = "Installing ${file.name} via PackageInstaller..."
                )
            }
            "PackageInstaller session committed"
        }.onFailure { err ->
            val msg = "PackageInstaller error: ${err.message ?: "Unknown error"}"
            _state.update {
                it.copy(
                    isInstalling = false,
                    error = msg,
                    statusMessage = msg
                )
            }
        }
    }

    fun onInstallerPendingUserAction() {
        _state.update {
            it.copy(
                isInstalling = true,
                error = null,
                statusMessage = "Confirm update installation in the Android system dialog."
            )
        }
    }

    fun onInstallSucceeded() {
        cleanupCachedApks()
        _state.update {
            it.copy(
                isInstalling = false,
                isDownloading = false,
                isUpdateAvailable = false,
                downloadedApkPath = null,
                error = null,
                statusMessage = "D.A.I updated successfully!"
            )
        }
    }

    fun onInstallFailed(message: String) {
        _state.update {
            it.copy(
                isInstalling = false,
                error = message,
                statusMessage = message
            )
        }
    }

    private fun cleanupCachedApks() {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates")
            updatesDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".apk")) file.delete()
            }
        }
    }

    fun refreshInstallPermissionFlag() {
        _state.update { it.copy(needsUnknownSourcesPermission = !canInstallPackages()) }
    }

    private fun fetchLatestReleaseJson(repoSlug: String): GitHubReleaseInfo? {
        val latestReq = Request.Builder()
            .url("https://api.github.com/repos/$repoSlug/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DAI-Android-Updater/${BuildConfig.VERSION_NAME}")
            .build()

        client.newCall(latestReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val body = resp.body?.string().orEmpty()
                if (body.isNotBlank()) return parseReleaseJson(body)
            } else if (resp.code != 404) {
                throw IllegalStateException("GitHub API returned HTTP ${resp.code}")
            }
        }

        // Fallback if repository only has pre-releases or non-latest tagged releases
        val listReq = Request.Builder()
            .url("https://api.github.com/repos/$repoSlug/releases?per_page=3")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DAI-Android-Updater/${BuildConfig.VERSION_NAME}")
            .build()

        client.newCall(listReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                if (resp.code == 404) return null
                throw IllegalStateException("GitHub API returned HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()
            return parseFirstNonDraftReleaseFromListJson(body)
        }
    }

    private data class ApkVerificationResult(
        val validPackage: Boolean,
        val signatureStatus: ApkSignatureStatus,
        val errorMessage: String? = null
    )

    @Suppress("DEPRECATION")
    private fun verifyDownloadedApk(apkFile: File): ApkVerificationResult {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archiveInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        } ?: return ApkVerificationResult(false, ApkSignatureStatus.UNKNOWN, "Could not parse downloaded APK package.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult(
                validPackage = false,
                signatureStatus = ApkSignatureStatus.UNKNOWN,
                errorMessage = "APK package ID mismatch (${archiveInfo.packageName} != ${context.packageName})."
            )
        }

        val archiveHashes = extractSignerSha256Set(archiveInfo)
        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(context.packageName, flags)
            }
        }.getOrNull()
        val installedHashes = installedInfo?.let { extractSignerSha256Set(it) }.orEmpty()

        val sigStatus = when {
            archiveHashes.isEmpty() || installedHashes.isEmpty() -> ApkSignatureStatus.UNKNOWN
            archiveHashes.any { it in installedHashes } -> ApkSignatureStatus.MATCHES_INSTALLED
            else -> ApkSignatureStatus.CONFLICTS_WITH_INSTALLED
        }
        return ApkVerificationResult(validPackage = true, signatureStatus = sigStatus)
    }

    private fun extractSignerSha256Set(info: PackageInfo): Set<String> {
        val signingInfo = info.signingInfo ?: return emptySet()
        val signers = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()

        val digest = MessageDigest.getInstance("SHA-256")
        return signers.map { sig ->
            digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun hasZipApkMagicHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        val header = ByteArray(4)
        file.inputStream().use { it.read(header) }
        return header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
    }

    companion object {
        private val REPO_SLUG_REGEX = Regex("""^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$""")
        const val DEEP_LINK_SCHEME = "dai"
        const val DEEP_LINK_HOST = "update"

        fun buildUpdateDeepLinkUri(tagName: String? = null, autoDownload: Boolean = false): String {
            val base = "$DEEP_LINK_SCHEME://$DEEP_LINK_HOST/install"
            val params = buildList {
                if (!tagName.isNullOrBlank()) {
                    add("tag=${java.net.URLEncoder.encode(tagName, "UTF-8")}")
                }
                if (autoDownload) {
                    add("autoDownload=true")
                }
            }
            return if (params.isEmpty()) base else "$base?${params.joinToString("&")}"
        }

        fun parseUpdateDeepLink(rawUri: String?): UpdateDeepLinkRequest? {
            if (rawUri.isNullOrBlank()) return null
            val parsed = runCatching { java.net.URI(rawUri.trim()) }.getOrNull() ?: return null
            if (!parsed.scheme.equals(DEEP_LINK_SCHEME, ignoreCase = true)) return null
            if (!parsed.host.equals(DEEP_LINK_HOST, ignoreCase = true)) return null
            val queryParams = parsed.rawQuery
                ?.split('&')
                ?.mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) null
                    else {
                        val k = java.net.URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                        val v = java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                        k to v
                    }
                }?.toMap().orEmpty()
            return UpdateDeepLinkRequest(
                tag = queryParams["tag"]?.takeIf { it.isNotBlank() },
                autoDownload = queryParams["autoDownload"].equals("true", ignoreCase = true)
            )
        }

        fun isValidRepoSlug(slug: String): Boolean = REPO_SLUG_REGEX.matches(slug.trim())

        fun isAllowedDownloadUrl(url: String): Boolean {
            val lower = url.trim().lowercase()
            if (!lower.startsWith("https://")) return false
            val host = runCatching { java.net.URI(lower).host.orEmpty() }.getOrDefault("")
            return host == "github.com" ||
                host.endsWith(".github.com") ||
                host.endsWith(".githubusercontent.com")
        }

        fun sanitizeApkFileName(raw: String): String {
            val cleaned = raw.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(80)
            return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
        }

        private val moshi: Moshi by lazy { Moshi.Builder().build() }
        private val releaseMapAdapter by lazy {
            val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
            moshi.adapter<Map<String, Any?>>(mapType)
        }
        private val releaseListAdapter by lazy {
            val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
            val listType = Types.newParameterizedType(List::class.java, mapType)
            moshi.adapter<List<Map<String, Any?>>>(listType)
        }

        fun parseFirstNonDraftReleaseFromListJson(rawJson: String): GitHubReleaseInfo? {
            if (rawJson.isBlank()) return null
            val list = releaseListAdapter.fromJson(rawJson).orEmpty()
            val firstPublished = list.firstOrNull { (it["draft"] as? Boolean) != true } ?: return null
            return parseReleaseMap(firstPublished)
        }

        fun parseReleaseJson(rawJson: String): GitHubReleaseInfo {
            val map = releaseMapAdapter.fromJson(rawJson).orEmpty()
            return parseReleaseMap(map)
        }

        fun parseReleaseMap(map: Map<*, *>): GitHubReleaseInfo {
            val rawTag = (map["tag_name"] as? String).orEmpty()
            val rawName = (map["name"] as? String).orEmpty()
            val tagName = rawTag.ifBlank { rawName.ifBlank { "release" } }
            val releaseName = rawName.ifBlank { tagName }
            val body = (map["body"] as? String).orEmpty()
            val htmlUrl = (map["html_url"] as? String).orEmpty()
            val publishedAt = (map["published_at"] as? String).orEmpty()
            val rawAssets = (map["assets"] as? List<*>).orEmpty()
            val assets = rawAssets.mapNotNull { item ->
                val a = item as? Map<*, *> ?: return@mapNotNull null
                val name = (a["name"] as? String).orEmpty()
                val url = (a["browser_download_url"] as? String).orEmpty()
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    GitHubReleaseAsset(
                        id = (a["id"] as? Number)?.toLong() ?: 0L,
                        name = name,
                        downloadUrl = url,
                        sizeBytes = (a["size"] as? Number)?.toLong() ?: 0L,
                        updatedAt = (a["updated_at"] as? String).orEmpty()
                    )
                } else {
                    null
                }
            }
            val selectedAsset = selectBestApkAsset(assets)
            val parsedCode = parseVersionCodeFromNames(tagName, selectedAsset?.name.orEmpty())
            return GitHubReleaseInfo(
                tagName = tagName,
                releaseName = releaseName,
                body = body,
                htmlUrl = htmlUrl,
                publishedAt = publishedAt,
                apkAsset = selectedAsset,
                parsedVersionCode = parsedCode
            )
        }

        fun selectBestApkAsset(assets: List<GitHubReleaseAsset>): GitHubReleaseAsset? {
            if (assets.isEmpty()) return null
            return assets.firstOrNull {
                it.name.contains("release", ignoreCase = true) && !it.name.contains("unsigned", ignoreCase = true)
            } ?: assets.firstOrNull {
                !it.name.contains("unsigned", ignoreCase = true)
            } ?: assets.first()
        }

        fun parseVersionCodeFromNames(tagName: String, assetName: String): Int? {
            val combined = "$tagName $assetName"
            // Matches explicit build code markers like v1.1.0-b125 or DAI-v1.1.0.5-b125-release.apk
            val explicitBuild = Regex("""(?:-b|\bbuild[ _-]?)(\d+)\b""", RegexOption.IGNORE_CASE).find(combined)
            val explicitCode = explicitBuild?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (explicitCode != null && explicitCode > 0) return explicitCode

            // Backward compatibility with v1.0.15 / DAI-v1.0.15-release.apk -> 100 + 15 = 115
            val legacyMatch = Regex("""v?1\.0\.(\d+)""", RegexOption.IGNORE_CASE).find(combined)
            val runNum = legacyMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (runNum != null && runNum > 0) return 100 + runNum
            return null
        }

        fun compareVersionStrings(remote: String, installed: String): Int {
            val remoteParts = extractNumericParts(remote)
            val installedParts = extractNumericParts(installed)
            if (remoteParts.isEmpty() || installedParts.isEmpty()) return 0
            val maxLen = maxOf(remoteParts.size, installedParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = installedParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }
            return 0
        }

        fun isRemoteReleaseNewer(
            release: GitHubReleaseInfo,
            installedVersionCode: Int,
            installedVersionName: String,
            lastInstalledAssetId: Long
        ): Boolean {
            val asset = release.apkAsset ?: return false
            val remoteCode = release.parsedVersionCode
            if (remoteCode != null && remoteCode > installedVersionCode) return true
            if (compareVersionStrings(release.tagName, installedVersionName) > 0) return true
            if (compareVersionStrings(asset.name, installedVersionName) > 0) return true
            if (lastInstalledAssetId > 0L && asset.id > 0L && asset.id != lastInstalledAssetId &&
                release.tagName.equals("latest-release", ignoreCase = true)
            ) {
                return true
            }
            return false
        }

        private fun extractNumericParts(raw: String): List<Int> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            val match = Regex("""\d+(?:\.\d+)*""").find(cleaned)?.value ?: return emptyList()
            return match.split('.').mapNotNull { it.toIntOrNull() }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "Unknown size"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) "%.1f MB".format(mb) else "${bytes / 1024L} KB"
        }
    }
}
