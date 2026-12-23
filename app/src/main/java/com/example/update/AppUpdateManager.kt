package com.example.update

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

data class ChangelogCommit(
    val title: String,
    val shortSha: String,
    val dateIso: String,
    val relativeDate: String,
    val author: String = ""
)

data class ChangelogBundle(
    val commits: List<ChangelogCommit>,
    val compareUrl: String?,
    val sourceLabel: String
)

data class AppReleaseInfo(
    val tagName: String,
    val normalizedVersion: String,
    val releaseName: String,
    val body: String,
    val htmlUrl: String,
    val publishedAt: String,
    val isPreRelease: Boolean,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val expectedSha256: String? = null
)

sealed class AppUpdateStatus {
    data object Idle : AppUpdateStatus()
    data object Checking : AppUpdateStatus()
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val checkedAtMs: Long,
        val releaseNotes: String = "",
        val htmlUrl: String = ""
    ) : AppUpdateStatus()

    data class UpdateAvailable(
        val currentVersion: String,
        val release: AppReleaseInfo,
        val checkedAtMs: Long
    ) : AppUpdateStatus()

    data class Downloading(
        val release: AppReleaseInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val speedMBps: Double
    ) : AppUpdateStatus() {
        val fraction: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f) else 0f
    }

    data class Downloaded(
        val release: AppReleaseInfo,
        val apkFile: File,
        val verifiedSha256: String
    ) : AppUpdateStatus()

    data class Error(
        val message: String,
        val previousRelease: AppReleaseInfo? = null
    ) : AppUpdateStatus()
}

object AppUpdateManager {

    const val DEFAULT_UPDATE_REPO = "ainzkowfi/ZRust"
    private val REPO_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    sealed class CheckResult {
        data object NotModified : CheckResult()
        data class Checked(
            val release: AppReleaseInfo,
            val updateAvailable: Boolean,
            val etag: String?
        ) : CheckResult()
    }

    fun normalizeRepoSlug(raw: String): String? {
        val trimmed = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix(".git")
            .trim('/')
        return trimmed.takeIf { REPO_REGEX.matches(it) }
    }

    /**
     * Compares two version strings semantically (ignoring leading 'v'/'V' and +build suffixes).
     * Returns < 0 if [local] is older than [remote], 0 if equivalent, > 0 if [local] is newer.
     */
    fun compareVersions(local: String, remote: String): Int {
        val (lNums, lPre) = parseVersion(local)
        val (rNums, rPre) = parseVersion(remote)
        val len = max(lNums.size, rNums.size)
        for (i in 0 until len) {
            val l = lNums.getOrElse(i) { 0 }
            val r = rNums.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        if (lPre == null && rPre == null) return 0
        if (lPre == null) return 1 // stable > pre-release
        if (rPre == null) return -1

        val lTokens = lPre.split('.', '-')
        val rTokens = rPre.split('.', '-')
        val preLen = max(lTokens.size, rTokens.size)
        for (i in 0 until preLen) {
            val lt = lTokens.getOrNull(i)
            val rt = rTokens.getOrNull(i)
            if (lt == null) return -1
            if (rt == null) return 1
            val li = lt.toIntOrNull()
            val ri = rt.toIntOrNull()
            val cmp = when {
                li != null && ri != null -> li.compareTo(ri)
                li != null -> -1
                ri != null -> 1
                else -> lt.lowercase().compareTo(rt.lowercase())
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
        return compareVersions(currentVersion, remoteTag) < 0
    }

    fun stripVersionPrefix(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    private fun parseVersion(raw: String): Pair<List<Int>, String?> {
        val clean = stripVersionPrefix(raw).substringBefore('+')
        val dashIdx = clean.indexOf('-')
        val core = if (dashIdx >= 0) clean.substring(0, dashIdx) else clean
        val pre = if (dashIdx >= 0) clean.substring(dashIdx + 1).ifBlank { null } else null
        val nums = core.split('.')
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
            .ifEmpty { listOf(0) }
        return nums to pre
    }

    fun checkLatestRelease(
        repoSlug: String,
        currentVersionName: String,
        includePreReleases: Boolean
    ): Result<Pair<AppReleaseInfo, Boolean>> {
        return checkLatestReleaseWithEtag(
            repoSlug = repoSlug,
            currentVersionName = currentVersionName,
            currentVersionCode = 0,
            includePreReleases = includePreReleases,
            ifNoneMatchEtag = null
        ).mapCatching { res ->
            when (res) {
                is CheckResult.Checked -> res.release to res.updateAvailable
                CheckResult.NotModified -> throw IllegalStateException("Release metadata unchanged")
            }
        }
    }

    fun checkLatestReleaseWithEtag(
        repoSlug: String,
        currentVersionName: String,
        currentVersionCode: Int = 0,
        includePreReleases: Boolean,
        ifNoneMatchEtag: String? = null
    ): Result<CheckResult> {
        return runCatching {
            val cleanRepo = normalizeRepoSlug(repoSlug)
                ?: throw IllegalArgumentException("Invalid GitHub repository format. Use owner/repo.")

            val fetched = fetchBestReleaseJson(cleanRepo, includePreReleases, ifNoneMatchEtag)
                ?: return@runCatching CheckResult.NotModified
            val (releaseJson, etag) = fetched
            val parsed = parseReleaseJson(releaseJson, includePreReleases)
                ?: throw IllegalStateException("No downloadable APK asset found in the latest GitHub release.")

            val cmp = compareVersions(currentVersionName, parsed.tagName)
            val updateAvailable = when {
                cmp < 0 -> true
                cmp > 0 -> false
                currentVersionCode > 0 -> {
                    val remoteBuild = extractBuildCodeFallback(parsed.tagName)
                    remoteBuild != null && remoteBuild > currentVersionCode
                }
                else -> false
            }
            CheckResult.Checked(parsed, updateAvailable, etag)
        }
    }

    private fun extractBuildCodeFallback(tag: String): Int? {
        val (nums, _) = parseVersion(tag)
        if (nums.size < 2) return null
        val maj = nums.getOrElse(0) { 0 }
        val min = nums.getOrElse(1) { 0 }
        val pat = nums.getOrElse(2) { 0 }
        val code = maj * 10000 + min * 100 + pat
        return code.takeIf { it > 0 }
    }

    /**
     * Fetches commit changelog entries for an update using GitHub's compare endpoint
     * (`/compare/<current_tag>...<latest_tag>`) when tags exist, falling back to
     * `/commits?per_page=10` if either tag is missing.
     */
    fun fetchChangelog(
        repoSlug: String,
        currentVersionName: String,
        latestTag: String,
        nowMs: Long = System.currentTimeMillis()
    ): Result<ChangelogBundle> {
        return runCatching {
            val cleanRepo = normalizeRepoSlug(repoSlug)
                ?: throw IllegalArgumentException("Invalid GitHub repository format. Use owner/repo.")

            val baseCandidates = buildList {
                val trimmed = currentVersionName.trim()
                if (trimmed.isNotEmpty()) {
                    if (trimmed.startsWith("v", ignoreCase = true)) {
                        add(trimmed)
                        add(stripVersionPrefix(trimmed))
                    } else {
                        add("v$trimmed")
                        add(trimmed)
                    }
                }
            }.distinct().filter { it.isNotEmpty() && !it.equals(latestTag.trim(), ignoreCase = true) }

            val encodedLatest = URLEncoder.encode(latestTag.trim(), "UTF-8")
            for (baseTag in baseCandidates) {
                val encodedBase = URLEncoder.encode(baseTag, "UTF-8")
                val compareApiUrl = "https://api.github.com/repos/$cleanRepo/compare/$encodedBase...$encodedLatest"
                val compareRes = httpGetJson(compareApiUrl)
                if (compareRes.isSuccess) {
                    val resp = compareRes.getOrThrow()
                    if (resp.code in 200..299) {
                        val obj = JSONObject(resp.body)
                        val arr = obj.optJSONArray("commits") ?: JSONArray()
                        val commits = parseCommitsJson(arr, nowMs)
                        if (commits.isNotEmpty()) {
                            val htmlUrl = obj.optString("html_url")
                                .takeIf { it.startsWith("https://") }
                                ?: "https://github.com/$cleanRepo/compare/$encodedBase...$encodedLatest"
                            return@runCatching ChangelogBundle(
                                commits = commits,
                                compareUrl = htmlUrl,
                                sourceLabel = "Changes since $baseTag"
                            )
                        }
                    }
                }
            }

            // Fallback: recent commits on default branch
            val commitsApiUrl = "https://api.github.com/repos/$cleanRepo/commits?per_page=10"
            val commitsResp = httpGetJson(commitsApiUrl).getOrThrow()
            val arr = JSONArray(commitsResp.body)
            val commits = parseCommitsJson(arr, nowMs)
            ChangelogBundle(
                commits = commits,
                compareUrl = "https://github.com/$cleanRepo/commits",
                sourceLabel = "Recent commits"
            )
        }
    }

    fun parseCommitsJson(
        commitsArray: JSONArray,
        nowMs: Long = System.currentTimeMillis()
    ): List<ChangelogCommit> {
        val list = ArrayList<ChangelogCommit>(commitsArray.length())
        for (i in 0 until commitsArray.length()) {
            val item = commitsArray.optJSONObject(i) ?: continue
            val commitObj = item.optJSONObject("commit")
            val authorObj = commitObj?.optJSONObject("author")
            val committerObj = commitObj?.optJSONObject("committer")
            val entry = parseCommitEntry(
                sha = item.optString("sha"),
                messageRaw = commitObj?.optString("message").orEmpty(),
                dateIso = authorObj?.optString("date").orEmpty()
                    .ifBlank { committerObj?.optString("date").orEmpty() },
                authorName = authorObj?.optString("name").orEmpty(),
                nowMs = nowMs
            )
            if (entry != null) list.add(entry)
        }
        return sortCommitsNewestFirst(list)
    }

    fun parseCommitEntry(
        sha: String,
        messageRaw: String,
        dateIso: String,
        authorName: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): ChangelogCommit? {
        val title = messageRaw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.take(140)
            ?: return null
        val trimmedDate = dateIso.trim()
        return ChangelogCommit(
            title = title,
            shortSha = sha.trim().take(7),
            dateIso = trimmedDate,
            relativeDate = formatRelativeDate(trimmedDate, nowMs),
            author = authorName.trim()
        )
    }

    fun sortCommitsNewestFirst(commits: List<ChangelogCommit>): List<ChangelogCommit> {
        // GitHub compare returns oldest->newest; reverse so newest commit appears first when ordered ascending
        return if (commits.size > 1 && commits.first().dateIso.isNotEmpty() && commits.last().dateIso.isNotEmpty() &&
            commits.first().dateIso < commits.last().dateIso
        ) {
            commits.reversed().take(15)
        } else {
            commits.take(15)
        }
    }

    fun formatRelativeDate(
        isoTimestamp: String,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val trimmed = isoTimestamp.trim()
        if (trimmed.isEmpty()) return ""
        val parsedMs = parseIsoUtcMillis(trimmed) ?: return trimmed.substringBefore('T')
        val diffSec = ((nowMs - parsedMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "just now"
            diffSec < 3600L -> "${diffSec / 60L}m ago"
            diffSec < 86_400L -> "${diffSec / 3600L}h ago"
            diffSec < 604_800L -> "${diffSec / 86_400L}d ago"
            diffSec < 2_592_000L -> "${diffSec / 604_800L}w ago"
            diffSec < 31_536_000L -> "${diffSec / 2_592_000L}mo ago"
            else -> "${diffSec / 31_536_000L}y ago"
        }
    }

    private fun parseIsoUtcMillis(iso: String): Long? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (pattern in patterns) {
            val res = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    private data class HttpResponse(val code: Int, val body: String, val etag: String?)

    private fun fetchBestReleaseJson(
        repo: String,
        includePreReleases: Boolean,
        ifNoneMatchEtag: String?
    ): Pair<JSONObject, String?>? {
        if (!includePreReleases) {
            val latestRes = httpGetJson(
                "https://api.github.com/repos/$repo/releases/latest",
                ifNoneMatchEtag
            )
            if (latestRes.isSuccess) {
                val resp = latestRes.getOrThrow()
                if (resp.code == 304) return null
                val obj = JSONObject(resp.body)
                if (!obj.optBoolean("draft", false)) {
                    return obj to resp.etag
                }
            }
        }
        val listResp = httpGetJson(
            "https://api.github.com/repos/$repo/releases?per_page=15",
            ifNoneMatchEtag
        ).getOrThrow()
        if (listResp.code == 304) return null
        val array = JSONArray(listResp.body)
        for (i in 0 until array.length()) {
            val candidate = array.optJSONObject(i) ?: continue
            if (candidate.optBoolean("draft", false)) continue
            if (!includePreReleases && candidate.optBoolean("prerelease", false)) continue
            return candidate to listResp.etag
        }
        throw IllegalStateException("No published GitHub releases found for $repo.")
    }

    private fun httpGetJson(urlString: String, ifNoneMatchEtag: String? = null): Result<HttpResponse> {
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "ZRust-Updater")
                if (!ifNoneMatchEtag.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", ifNoneMatchEtag)
                }
            }
            try {
                val code = conn.responseCode
                val etag = conn.getHeaderField("ETag")
                if (code == 304) {
                    return@runCatching HttpResponse(304, "", etag)
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val msg = runCatching { JSONObject(body).optString("message") }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                    val detail = when (code) {
                        404 -> "Release not found ($msg)"
                        403 -> "GitHub API rate limit reached. Try again shortly."
                        else -> msg ?: "HTTP $code"
                    }
                    throw IllegalStateException(detail)
                }
                HttpResponse(code, body, etag)
            } finally {
                conn.disconnect()
            }
        }
    }

    data class RawApkAsset(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long,
        val sha256: String?
    )

    fun extractSha256FromDigest(digestRaw: String?): String? {
        if (digestRaw.isNullOrBlank()) return null
        return digestRaw
            .takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.takeIf { it.length == 64 }
    }

    fun selectBestApkAsset(
        assets: List<RawApkAsset>,
        includePreReleases: Boolean,
        supportedAbis: List<String> = emptyList()
    ): RawApkAsset? {
        val candidates = assets.mapNotNull { asset ->
            if (!asset.name.endsWith(".apk", ignoreCase = true) || !asset.downloadUrl.startsWith("https://")) {
                return@mapNotNull null
            }
            val lower = asset.name.lowercase()
            var score = 10
            if (!includePreReleases && lower.contains("debug")) score -= 20
            if (lower == "app-release.apk" || lower.contains("-release")) score += 50
            if (supportedAbis.any { abi -> lower.contains(abi.lowercase()) }) score += 25
            if (lower.contains("universal")) score += 15
            asset to score
        }
        return candidates.maxByOrNull { it.second }?.first
    }

    fun parseReleaseJson(obj: JSONObject, includePreReleases: Boolean): AppReleaseInfo? {
        val tagName = obj.optString("tag_name").ifBlank { return null }
        val assets = obj.optJSONArray("assets") ?: return null
        val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()

        val rawAssets = buildList {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                add(
                    RawApkAsset(
                        name = asset.optString("name"),
                        downloadUrl = asset.optString("browser_download_url"),
                        sizeBytes = asset.optLong("size", -1L),
                        sha256 = extractSha256FromDigest(asset.optString("digest"))
                    )
                )
            }
        }

        val best = selectBestApkAsset(rawAssets, includePreReleases, supportedAbis) ?: return null
        return AppReleaseInfo(
            tagName = tagName,
            normalizedVersion = stripVersionPrefix(tagName),
            releaseName = obj.optString("name").ifBlank { tagName },
            body = obj.optString("body").trim(),
            htmlUrl = obj.optString("html_url"),
            publishedAt = obj.optString("published_at"),
            isPreRelease = obj.optBoolean("prerelease", false),
            apkName = best.name,
            apkDownloadUrl = best.downloadUrl,
            apkSizeBytes = best.sizeBytes,
            expectedSha256 = best.sha256
        )
    }

    fun getUpdatesDir(context: Context): File {
        return File(context.cacheDir, "updates").apply { mkdirs() }
    }

    fun findAlreadyDownloadedApk(context: Context, release: AppReleaseInfo): Pair<File, String>? {
        val file = File(getUpdatesDir(context), release.apkName)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        if (release.apkSizeBytes > 0L && file.length() != release.apkSizeBytes) return null
        val actualSha = computeSha256(file)
        if (release.expectedSha256 != null && !actualSha.equals(release.expectedSha256, ignoreCase = true)) {
            return null
        }
        return file to actualSha
    }

    fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        isCancelled: () -> Boolean,
        onProgress: (bytesDownloaded: Long, totalBytes: Long, speedMBps: Double) -> Unit
    ): Result<Pair<File, String>> {
        return runCatching {
            val updatesDir = getUpdatesDir(context)
            // Keep cache tidy by removing stale APK downloads for older versions
            updatesDir.listFiles()?.forEach { old ->
                if (old.name != release.apkName) {
                    old.delete()
                }
            }

            findAlreadyDownloadedApk(context, release)?.let { existing ->
                val len = existing.first.length()
                onProgress(len, len, 0.0)
                return@runCatching existing
            }

            val destFile = File(updatesDir, release.apkName)
            val partFile = File(updatesDir, "${release.apkName}.part")
            if (partFile.exists()) partFile.delete()

            val conn = openFollowingHttpsRedirects(release.apkDownloadUrl)
            try {
                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(64 * 1024)
                var downloaded = 0L
                val startNs = System.nanoTime()
                var lastEmitNs = startNs

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            if (isCancelled()) {
                                throw InterruptedException("Download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read

                            val nowNs = System.nanoTime()
                            if (nowNs - lastEmitNs >= 120_000_000L) {
                                val elapsedSec = max(0.05, (nowNs - startNs) / 1_000_000_000.0)
                                val speedMBps = (downloaded / (1024.0 * 1024.0)) / elapsedSec
                                onProgress(downloaded, totalBytes, speedMBps)
                                lastEmitNs = nowNs
                            }
                        }
                        output.flush()
                    }
                }

                if (isCancelled()) {
                    throw InterruptedException("Download cancelled")
                }

                val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = release.expectedSha256
                if (expected != null && !shaHex.equals(expected, ignoreCase = true)) {
                    partFile.delete()
                    throw IllegalStateException("APK integrity verification failed (SHA-256 mismatch)")
                }

                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }
                val finalElapsedSec = max(0.05, (System.nanoTime() - startNs) / 1_000_000_000.0)
                val finalSpeed = (downloaded / (1024.0 * 1024.0)) / finalElapsedSec
                onProgress(downloaded, max(downloaded, totalBytes), finalSpeed)
                destFile to shaHex
            } catch (t: Throwable) {
                partFile.delete()
                throw t
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun openFollowingHttpsRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(6) {
            val parsedUrl = URL(currentUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Insecure redirect blocked (HTTPS required)")
            }
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "ZRust-Updater")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect location missing")
                }
                currentUrl = URL(parsedUrl, location).toString()
            } else if (code in 200..299) {
                return conn
            } else {
                conn.disconnect()
                throw IllegalStateException("Download failed with HTTP $code")
            }
        }
        throw IllegalStateException("Too many HTTP redirects")
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { inp ->
            while (true) {
                val read = inp.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
