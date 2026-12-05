package com.example.update

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.example.BuildConfig
import com.example.firebase.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

enum class AppUpdateSeverity(val badgeLabel: String) {
    UP_TO_DATE("Up to Date"),
    UPDATE_AVAILABLE("Update Available"),
    REQUIRED_UPDATE("Update Required"),
    NOT_CONFIGURED("Current Build"),
    ERROR("Check Failed")
}

data class GitHubReleaseSnapshot(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String? = null
)

data class AppUpdateReport(
    val severity: AppUpdateSeverity,
    val installedVersionCode: Int,
    val installedVersionName: String,
    val latestVersionCode: Int?,
    val latestVersionName: String?,
    val minimumVersionCode: Int,
    val releaseNotes: String,
    val downloadUrl: String?,
    val sourceLabel: String,
    val checkedAtEpochMillis: Long,
    val statusHeadline: String,
    val statusDetail: String,
    val checkedRepoSlug: String = ""
) {
    fun latestVersionLabel(): String {
        val rawName = latestVersionName?.trim().orEmpty()
        val formattedName = when {
            rawName.isBlank() -> ""
            rawName.startsWith("v", ignoreCase = true) -> rawName
            else -> "v$rawName"
        }
        val code = latestVersionCode?.takeIf { it > 0 }
        return buildString {
            if (formattedName.isNotBlank()) append(formattedName)
            if (code != null) {
                if (isNotEmpty()) append(" ")
                append("(Build $code)")
            }
        }.ifBlank { "New Release" }
    }
}

object AppUpdateChecker {

    private val GITHUB_REPO_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")
    private val GITHUB_URL_REPO_REGEX = Regex(
        "^(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9._-]+)/([A-Za-z0-9._-]+?)(?:\\.git)?(?:/.*|\\?.*|#.*)?$",
        RegexOption.IGNORE_CASE
    )
    private val SEMVER_REGEX = Regex("v?([0-9]+)(?:\\.([0-9]+))?(?:\\.([0-9]+))?")
    private val ATOM_ENTRY_REGEX = Regex("<entry\\b[^>]*>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ATOM_LINK_REGEX = Regex("<link[^>]+href=\"([^\"]+/releases/tag/[^\"]+)\"", RegexOption.IGNORE_CASE)
    private val ATOM_TITLE_REGEX = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ATOM_CONTENT_REGEX = Regex("<content[^>]*>(.*?)</content>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val EXPANDED_APK_HREF_REGEX = Regex("href=\"([^\"]+/releases/download/[^\"]+\\.apk)\"", RegexOption.IGNORE_CASE)

    fun installedVersionCode(): Int = BuildConfig.VERSION_CODE

    fun installedVersionName(): String = BuildConfig.VERSION_NAME

    fun defaultGitHubRepo(): String = normalizeGitHubRepoSlug(BuildConfig.DEFAULT_GITHUB_REPO)

    /**
     * Normalizes either "owner/repo" or full GitHub URLs (e.g.
     * "https://github.com/owner/repo", "https://github.com/owner/repo/releases/latest",
     * "github.com/owner/repo.git") into canonical "owner/repo" format.
     */
    fun normalizeGitHubRepoSlug(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        val urlMatch = GITHUB_URL_REPO_REGEX.find(trimmed)
        if (urlMatch != null) {
            val owner = urlMatch.groupValues[1]
            val repo = urlMatch.groupValues[2].removeSuffix(".git")
            val candidate = "$owner/$repo"
            return if (GITHUB_REPO_REGEX.matches(candidate)) candidate else ""
        }
        val stripped = trimmed.removeSuffix(".git")
        return if (GITHUB_REPO_REGEX.matches(stripped)) stripped else ""
    }

    fun resolveEffectiveGitHubRepo(appConfig: AppConfig): String {
        val fromConfig = normalizeGitHubRepoSlug(appConfig.githubRepo)
        if (fromConfig.isNotBlank()) return fromConfig
        val fromReleaseUrl = normalizeGitHubRepoSlug(appConfig.releaseUrl)
        if (fromReleaseUrl.isNotBlank()) return fromReleaseUrl
        val fromBuild = defaultGitHubRepo()
        if (fromBuild.isNotBlank()) return fromBuild
        return ""
    }

    fun isValidGitHubRepoSlug(slug: String): Boolean =
        GITHUB_REPO_REGEX.matches(slug.trim())

    fun isValidGitHubRepoInput(input: String): Boolean =
        normalizeGitHubRepoSlug(input).isNotBlank()

    fun isValidHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) && trimmed.length <= 500
    }

    fun parseSemVer(raw: String): List<Int>? {
        val match = SEMVER_REGEX.find(raw.trim()) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: 0
        val patch = match.groupValues[3].toIntOrNull() ?: 0
        return listOf(major, minor, patch)
    }

    fun deriveVersionCodeFromTag(rawVersion: String): Int? {
        val semVer = parseSemVer(rawVersion) ?: return null
        return (semVer[0] * 10000 + semVer[1] * 100 + semVer[2]).coerceAtLeast(1)
    }

    fun compareSemVer(left: List<Int>, right: List<Int>): Int {
        for (i in 0 until 3) {
            val l = left.getOrElse(i) { 0 }
            val r = right.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    fun evaluateAppUpdateStatus(
        installedVersionCode: Int = installedVersionCode(),
        installedVersionName: String = installedVersionName(),
        appConfig: AppConfig,
        githubRelease: GitHubReleaseSnapshot? = null,
        checkedAtEpochMillis: Long = System.currentTimeMillis(),
        errorMessage: String? = null,
        checkedRepoSlug: String = resolveEffectiveGitHubRepo(appConfig)
    ): AppUpdateReport {
        if (!errorMessage.isNullOrBlank()) {
            return AppUpdateReport(
                severity = AppUpdateSeverity.ERROR,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                latestVersionCode = appConfig.latestVersionCode.takeIf { it > 0 },
                latestVersionName = appConfig.latestVersionName.ifBlank { null },
                minimumVersionCode = appConfig.minimumVersionCode.coerceAtLeast(0),
                releaseNotes = appConfig.releaseNotes.trim(),
                downloadUrl = appConfig.releaseUrl.trim().takeIf { isValidHttpsUrl(it) },
                sourceLabel = "App Updates",
                checkedAtEpochMillis = checkedAtEpochMillis,
                statusHeadline = "Unable to check latest update",
                statusDetail = errorMessage,
                checkedRepoSlug = checkedRepoSlug
            )
        }

        val installedSemVer = parseSemVer(installedVersionName)
        val hasValidManualUrl = isValidHttpsUrl(appConfig.releaseUrl)
        // Ignore stale manual Firestore release entries that have no valid HTTPS download URL
        // and no newer build code (e.g. an old manual "1.2 (Build 1)" entry left in Firestore).
        val ignoreStaleManualEntry = githubRelease == null &&
            !hasValidManualUrl &&
            appConfig.latestVersionCode <= installedVersionCode &&
            appConfig.minimumVersionCode <= installedVersionCode

        val effectiveLatestCode = when {
            githubRelease != null -> null
            ignoreStaleManualEntry -> null
            else -> appConfig.latestVersionCode.takeIf { it > 0 }
        }
        val effectiveLatestName = when {
            githubRelease != null ->
                githubRelease.tagName.trim().ifBlank { githubRelease.title.trim() }.ifBlank { null }
            ignoreStaleManualEntry -> null
            appConfig.latestVersionName.isNotBlank() -> appConfig.latestVersionName.trim()
            else -> null
        }

        val effectiveNotes = when {
            githubRelease != null -> githubRelease.releaseNotes.trim()
            ignoreStaleManualEntry -> ""
            appConfig.releaseNotes.isNotBlank() -> appConfig.releaseNotes.trim()
            else -> ""
        }

        val effectiveUrl = when {
            githubRelease != null -> listOfNotNull(
                githubRelease.apkDownloadUrl?.trim(),
                githubRelease.htmlUrl.trim(),
                checkedRepoSlug.takeIf { it.isNotBlank() }?.let { "https://github.com/$it/releases/latest" }
            ).firstOrNull { isValidHttpsUrl(it) }
            ignoreStaleManualEntry -> checkedRepoSlug.takeIf { it.isNotBlank() }?.let { "https://github.com/$it/releases/latest" }
            else -> listOfNotNull(
                appConfig.releaseUrl.trim().takeIf { it.isNotBlank() },
                checkedRepoSlug.takeIf { it.isNotBlank() }?.let { "https://github.com/$it/releases/latest" }
            ).firstOrNull { isValidHttpsUrl(it) }
        }

        val sourceLabel = when {
            githubRelease != null -> "App Updates"
            !ignoreStaleManualEntry && (appConfig.latestVersionCode > 0 || appConfig.latestVersionName.isNotBlank() || appConfig.minimumVersionCode > 0) ->
                "App Updates"
            checkedRepoSlug.isNotBlank() -> "App Updates"
            else -> "Installed Build"
        }

        val minRequired = appConfig.minimumVersionCode.coerceAtLeast(0)
        if (minRequired > installedVersionCode) {
            val targetLabel = effectiveLatestName ?: "Build $minRequired"
            return AppUpdateReport(
                severity = AppUpdateSeverity.REQUIRED_UPDATE,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                latestVersionCode = effectiveLatestCode ?: minRequired,
                latestVersionName = targetLabel,
                minimumVersionCode = minRequired,
                releaseNotes = effectiveNotes,
                downloadUrl = effectiveUrl,
                sourceLabel = sourceLabel,
                checkedAtEpochMillis = checkedAtEpochMillis,
                statusHeadline = "Required update pending ($targetLabel)",
                statusDetail = "Installed v$installedVersionName (Build $installedVersionCode) is below minimum required Build $minRequired.",
                checkedRepoSlug = checkedRepoSlug
            )
        }

        val hasNewerCode = effectiveLatestCode != null && effectiveLatestCode > installedVersionCode
        val latestSemVerForComparison = effectiveLatestName?.let { parseSemVer(it) }
        val hasNewerSemVer = installedSemVer != null &&
            latestSemVerForComparison != null &&
            compareSemVer(latestSemVerForComparison, installedSemVer) > 0

        if (hasNewerCode || hasNewerSemVer) {
            val latestDesc = buildString {
                if (!effectiveLatestName.isNullOrBlank()) {
                    append(effectiveLatestName)
                }
                if (effectiveLatestCode != null) {
                    if (isNotEmpty()) append(" ")
                    append("(Build $effectiveLatestCode)")
                }
            }.ifBlank { "New Release" }

            return AppUpdateReport(
                severity = AppUpdateSeverity.UPDATE_AVAILABLE,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                latestVersionCode = effectiveLatestCode,
                latestVersionName = effectiveLatestName,
                minimumVersionCode = minRequired,
                releaseNotes = effectiveNotes,
                downloadUrl = effectiveUrl,
                sourceLabel = sourceLabel,
                checkedAtEpochMillis = checkedAtEpochMillis,
                statusHeadline = "New update available: $latestDesc",
                statusDetail = "Your app is on v$installedVersionName (Build $installedVersionCode).",
                checkedRepoSlug = checkedRepoSlug
            )
        }

        if (effectiveLatestCode == null && effectiveLatestName.isNullOrBlank()) {
            val detail = "You are running the latest installed build."
            return AppUpdateReport(
                severity = AppUpdateSeverity.NOT_CONFIGURED,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                latestVersionCode = null,
                latestVersionName = null,
                minimumVersionCode = minRequired,
                releaseNotes = effectiveNotes,
                downloadUrl = effectiveUrl,
                sourceLabel = sourceLabel,
                checkedAtEpochMillis = checkedAtEpochMillis,
                statusHeadline = "Running v$installedVersionName (Build $installedVersionCode)",
                statusDetail = detail,
                checkedRepoSlug = checkedRepoSlug
            )
        }

        val verifiedDesc = buildString {
            if (!effectiveLatestName.isNullOrBlank()) append(effectiveLatestName)
            if (effectiveLatestCode != null) {
                if (isNotEmpty()) append(" • ")
                append("Build $effectiveLatestCode")
            }
        }

        return AppUpdateReport(
            severity = AppUpdateSeverity.UP_TO_DATE,
            installedVersionCode = installedVersionCode,
            installedVersionName = installedVersionName,
            latestVersionCode = effectiveLatestCode,
            latestVersionName = effectiveLatestName,
            minimumVersionCode = minRequired,
            releaseNotes = effectiveNotes,
            downloadUrl = effectiveUrl,
            sourceLabel = sourceLabel,
            checkedAtEpochMillis = checkedAtEpochMillis,
            statusHeadline = "App is up to date (v$installedVersionName)",
            statusDetail = "Latest verified release: $verifiedDesc.",
            checkedRepoSlug = checkedRepoSlug
        )
    }

    private fun parseReleaseJson(json: JSONObject): GitHubReleaseSnapshot {
        val tagName = json.optString("tag_name", "")
        val title = json.optString("name", tagName)
        val body = json.optString("body", "")
        val htmlUrl = json.optString("html_url", "")
        var apkUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val candidate = asset.optString("browser_download_url", "")
                if (candidate.endsWith(".apk", ignoreCase = true) && isValidHttpsUrl(candidate)) {
                    apkUrl = candidate
                    break
                }
            }
        }
        return GitHubReleaseSnapshot(
            tagName = tagName,
            title = title,
            releaseNotes = body.take(800),
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl
        )
    }

    /**
     * Picks the highest-version published (non-draft) release from a GitHub `/releases` JSON array.
     * Supports both regular releases and prereleases, preferring `.apk` asset releases on ties.
     */
    internal fun selectNewestReleaseFromJsonArray(arr: JSONArray): GitHubReleaseSnapshot? {
        var best: GitHubReleaseSnapshot? = null
        var bestSemVer: List<Int>? = null
        var bestPrerelease = true

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val snap = parseReleaseJson(obj)
            if (snap.tagName.isBlank() && snap.title.isBlank()) continue
            val semVer = parseSemVer(snap.tagName) ?: parseSemVer(snap.title)
            val isPre = obj.optBoolean("prerelease", false)

            if (best == null) {
                best = snap
                bestSemVer = semVer
                bestPrerelease = isPre
                continue
            }

            if (semVer != null && bestSemVer != null) {
                val cmp = compareSemVer(semVer, bestSemVer)
                val preferOnTie = cmp == 0 && (
                    (bestPrerelease && !isPre) ||
                        (best.apkDownloadUrl.isNullOrBlank() && !snap.apkDownloadUrl.isNullOrBlank())
                    )
                if (cmp > 0 || preferOnTie) {
                    best = snap
                    bestSemVer = semVer
                    bestPrerelease = isPre
                }
            } else if (semVer != null && bestSemVer == null) {
                best = snap
                bestSemVer = semVer
                bestPrerelease = isPre
            }
        }
        return best
    }

    /**
     * Parses GitHub's public `https://github.com/{owner}/{repo}/releases.atom` Atom feed.
     * Works with ZERO GitHub REST API rate limits (immune to mobile carrier CGNAT HTTP 403).
     */
    internal fun parseAtomFeedLatestRelease(xml: String, repoSlug: String): GitHubReleaseSnapshot? {
        if (xml.isBlank()) return null
        var best: GitHubReleaseSnapshot? = null
        var bestSemVer: List<Int>? = null

        for (match in ATOM_ENTRY_REGEX.findAll(xml)) {
            val entryXml = match.groupValues[1]
            val linkHref = ATOM_LINK_REGEX.find(entryXml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (linkHref.isBlank()) continue
            val rawTag = linkHref.substringAfter("/releases/tag/", "").substringBefore("?").substringBefore("#")
            if (rawTag.isBlank()) continue
            val decodedTag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
            val rawTitle = ATOM_TITLE_REGEX.find(entryXml)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), "")
                ?.trim()
                ?.ifBlank { decodedTag }
                ?: decodedTag

            val rawContent = ATOM_CONTENT_REGEX.find(entryXml)?.groupValues?.getOrNull(1).orEmpty()
            val parsedAtomNotes = if (rawContent.isNotBlank()) {
                rawContent
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&amp;", "&")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "\n- ")
                    .replace(Regex("<br\\s*/?>|</p>|</div>|</li>", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("<[^>]+>"), "")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                    .take(800)
            } else {
                ""
            }

            val htmlUrl = if (isValidHttpsUrl(linkHref)) {
                linkHref
            } else {
                "https://github.com/$repoSlug/releases/tag/$decodedTag"
            }

            val candidate = GitHubReleaseSnapshot(
                tagName = decodedTag,
                title = rawTitle,
                releaseNotes = parsedAtomNotes,
                htmlUrl = htmlUrl,
                apkDownloadUrl = null
            )
            val semVer = parseSemVer(decodedTag) ?: parseSemVer(rawTitle)

            if (best == null) {
                best = candidate
                bestSemVer = semVer
            } else if (semVer != null && (bestSemVer == null || compareSemVer(semVer, bestSemVer) > 0)) {
                best = candidate
                bestSemVer = semVer
            }
        }
        return best
    }

    private fun queryEndpoint(
        endpointUrl: String,
        acceptHeader: String = "application/vnd.github+json",
        followRedirects: Boolean = true
    ): Triple<Int, String, String?> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(endpointUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 9000
                readTimeout = 9000
                instanceFollowRedirects = followRedirects
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", "BillPulse-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location")
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            Triple(code, body, location)
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseApkDownloadUrlFromExpandedAssets(html: String): String? {
        if (html.isBlank()) return null
        val match = EXPANDED_APK_HREF_REGEX.find(html) ?: return null
        val rawHref = match.groupValues.getOrNull(1)?.trim().orEmpty()
        if (rawHref.isBlank()) return null
        val candidate = when {
            rawHref.startsWith("https://", ignoreCase = true) -> rawHref
            rawHref.startsWith("/") -> "https://github.com$rawHref"
            else -> return null
        }
        return candidate.takeIf { isValidHttpsUrl(it) && it.endsWith(".apk", ignoreCase = true) }
    }

    private fun fetchApkUrlFromExpandedAssets(cleanRepo: String, tagName: String): String? {
        if (cleanRepo.isBlank() || tagName.isBlank()) return null
        return runCatching {
            val encodedTag = java.net.URLEncoder.encode(tagName.trim(), "UTF-8").replace("+", "%20")
            val (code, body, _) = queryEndpoint(
                endpointUrl = "https://github.com/$cleanRepo/releases/expanded_assets/$encodedTag",
                acceptHeader = "text/html"
            )
            if (code in 200..299 && body.isNotBlank()) {
                parseApkDownloadUrlFromExpandedAssets(body)
            } else null
        }.getOrNull()
    }

    private fun fetchLatestViaPublicWeb(cleanRepo: String): GitHubReleaseSnapshot? {
        // Tier 2: Public Atom feed (no API rate limit, includes both regular releases & prereleases)
        val atomResult = runCatching {
            val (code, body, _) = queryEndpoint(
                endpointUrl = "https://github.com/$cleanRepo/releases.atom",
                acceptHeader = "application/atom+xml, application/xml, text/xml"
            )
            if (code in 200..299 && body.isNotBlank()) {
                parseAtomFeedLatestRelease(body, cleanRepo)
            } else null
        }.getOrNull()
        if (atomResult != null) {
            val resolvedApk = atomResult.apkDownloadUrl ?: fetchApkUrlFromExpandedAssets(cleanRepo, atomResult.tagName)
            return atomResult.copy(apkDownloadUrl = resolvedApk)
        }

        // Tier 3: Public /releases/latest HTTP 302 redirect (no API rate limit)
        return runCatching {
            val (code, _, location) = queryEndpoint(
                endpointUrl = "https://github.com/$cleanRepo/releases/latest",
                acceptHeader = "text/html",
                followRedirects = false
            )
            val loc = location?.trim().orEmpty()
            if (code in 300..399 && loc.contains("/releases/tag/")) {
                val rawTag = loc.substringAfter("/releases/tag/").substringBefore("?").substringBefore("#")
                val tag = runCatching { URLDecoder.decode(rawTag, "UTF-8") }.getOrDefault(rawTag)
                if (tag.isNotBlank()) {
                    val fullUrl = if (isValidHttpsUrl(loc)) loc else "https://github.com/$cleanRepo/releases/tag/$tag"
                    val resolvedApk = fetchApkUrlFromExpandedAssets(cleanRepo, tag)
                    GitHubReleaseSnapshot(
                        tagName = tag,
                        title = "BillPulse $tag",
                        releaseNotes = "",
                        htmlUrl = fullUrl,
                        apkDownloadUrl = resolvedApk
                    )
                } else null
            } else null
        }.getOrNull()
    }

    /**
     * Resolves a direct downloadable `.apk` HTTPS URL for [report], even if [report.downloadUrl]
     * currently points to a GitHub release HTML tag page.
     */
    suspend fun resolveDirectApkUrl(report: AppUpdateReport): String? = withContext(Dispatchers.IO) {
        val candidate = report.downloadUrl?.trim().orEmpty()
        if (isValidHttpsUrl(candidate) && candidate.substringBefore("?").endsWith(".apk", ignoreCase = true)) {
            return@withContext candidate
        }
        val cleanRepo = report.checkedRepoSlug.takeIf { it.isNotBlank() }
            ?: normalizeGitHubRepoSlug(candidate).takeIf { it.isNotBlank() }
            ?: defaultGitHubRepo()
        if (cleanRepo.isBlank()) return@withContext null

        val tagFromUrl = candidate.substringAfter("/releases/tag/", "")
            .substringBefore("?")
            .substringBefore("#")
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val tagCandidate = tagFromUrl ?: report.latestVersionName?.trim()?.takeIf { it.isNotBlank() }

        if (!tagCandidate.isNullOrBlank()) {
            val fromAssets = fetchApkUrlFromExpandedAssets(cleanRepo, tagCandidate)
            if (!fromAssets.isNullOrBlank()) return@withContext fromAssets
        }

        // Fallback: query latest release fresh to pick up the attached APK asset
        fetchLatestGitHubRelease(cleanRepo).getOrNull()?.apkDownloadUrl?.takeIf { isValidHttpsUrl(it) }
    }

    suspend fun fetchLatestGitHubRelease(repoSlug: String): Result<GitHubReleaseSnapshot?> =
        withContext(Dispatchers.IO) {
            val trimmedInput = repoSlug.trim()
            if (trimmedInput.isBlank()) return@withContext Result.success(null)
            val cleanRepo = normalizeGitHubRepoSlug(trimmedInput)
            if (cleanRepo.isBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Invalid GitHub repo format. Use owner/repo or https://github.com/owner/repo.")
                )
            }

            try {
                // Tier 1a: GitHub REST API /releases?per_page=10 (finds highest SemVer across regular & prereleases + direct .apk asset URL)
                val (listCode, listBody, _) = queryEndpoint(
                    "https://api.github.com/repos/$cleanRepo/releases?per_page=10"
                )
                if (listCode in 200..299 && listBody.isNotBlank()) {
                    val best = selectNewestReleaseFromJsonArray(JSONArray(listBody))
                    if (best != null) {
                        return@withContext Result.success(best)
                    }
                    // Empty array means repo exists publicly with no releases yet
                    return@withContext Result.success(null)
                }

                // Tier 1b: Try /releases/latest if /releases list returned non-200
                if (listCode != 403 && listCode != 429) {
                    val (latestCode, latestBody, _) = queryEndpoint(
                        "https://api.github.com/repos/$cleanRepo/releases/latest"
                    )
                    if (latestCode in 200..299 && latestBody.isNotBlank()) {
                        return@withContext Result.success(parseReleaseJson(JSONObject(latestBody)))
                    }
                }

                // Tier 2 & 3: Zero-rate-limit public GitHub web fallback (handles 403/429 mobile CGNAT rate limits!)
                val webFallback = fetchLatestViaPublicWeb(cleanRepo)
                if (webFallback != null) {
                    return@withContext Result.success(webFallback)
                }

                if (listCode == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext Result.success(null)
                }

                Result.failure(IllegalStateException("Unable to reach update server (HTTP $listCode)."))
            } catch (e: Exception) {
                // Even if api.github.com threw a transient network error, try public web fallback once
                val webFallback = fetchLatestViaPublicWeb(cleanRepo)
                if (webFallback != null) {
                    Result.success(webFallback)
                } else {
                    Result.failure(e)
                }
            }
        }

    fun openSafeHttpsUrl(context: Context, rawUrl: String): Boolean {
        val cleanUrl = rawUrl.trim()
        if (!isValidHttpsUrl(cleanUrl)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, cleanUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
