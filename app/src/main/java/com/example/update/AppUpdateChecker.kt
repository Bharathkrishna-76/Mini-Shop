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
    val statusDetail: String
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
    private val SEMVER_REGEX = Regex("v?([0-9]+)(?:\\.([0-9]+))?(?:\\.([0-9]+))?")

    fun installedVersionCode(): Int = BuildConfig.VERSION_CODE

    fun installedVersionName(): String = BuildConfig.VERSION_NAME

    fun defaultGitHubRepo(): String = BuildConfig.DEFAULT_GITHUB_REPO.trim()

    fun resolveEffectiveGitHubRepo(appConfig: AppConfig): String {
        val fromConfig = appConfig.githubRepo.trim()
        if (fromConfig.isNotBlank() && isValidGitHubRepoSlug(fromConfig)) return fromConfig
        val fromBuild = defaultGitHubRepo()
        if (fromBuild.isNotBlank() && isValidGitHubRepoSlug(fromBuild)) return fromBuild
        return ""
    }

    fun isValidGitHubRepoSlug(slug: String): Boolean =
        GITHUB_REPO_REGEX.matches(slug.trim())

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
        errorMessage: String? = null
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
                sourceLabel = "Update Check",
                checkedAtEpochMillis = checkedAtEpochMillis,
                statusHeadline = "Unable to check latest update",
                statusDetail = errorMessage
            )
        }

        val installedSemVer = parseSemVer(installedVersionName)
        val ghSemVer = githubRelease?.tagName?.let { parseSemVer(it) }
        val cfgSemVer = parseSemVer(appConfig.latestVersionName)

        val effectiveLatestCode = appConfig.latestVersionCode.takeIf { it > 0 }
        val effectiveLatestName = when {
            githubRelease != null && (cfgSemVer == null || (ghSemVer != null && compareSemVer(ghSemVer, cfgSemVer) >= 0)) ->
                githubRelease.tagName.trim().ifBlank { githubRelease.title.trim() }
            appConfig.latestVersionName.isNotBlank() -> appConfig.latestVersionName.trim()
            else -> null
        }

        val effectiveNotes = when {
            !githubRelease?.releaseNotes.isNullOrBlank() && appConfig.releaseNotes.isBlank() ->
                githubRelease!!.releaseNotes.trim()
            appConfig.releaseNotes.isNotBlank() -> appConfig.releaseNotes.trim()
            !githubRelease?.releaseNotes.isNullOrBlank() -> githubRelease!!.releaseNotes.trim()
            else -> ""
        }

        val effectiveUrl = listOfNotNull(
            githubRelease?.apkDownloadUrl?.trim(),
            appConfig.releaseUrl.trim().takeIf { it.isNotBlank() },
            githubRelease?.htmlUrl?.trim()
        ).firstOrNull { isValidHttpsUrl(it) }

        val sourceLabel = when {
            githubRelease != null && appConfig.latestVersionCode > 0 -> "Cloud & GitHub Releases"
            githubRelease != null -> "GitHub Releases"
            appConfig.latestVersionCode > 0 || appConfig.latestVersionName.isNotBlank() || appConfig.minimumVersionCode > 0 ->
                "Cloud Release Config"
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
                statusDetail = "Installed v$installedVersionName (Build $installedVersionCode) is below minimum required Build $minRequired."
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
                statusDetail = "Your app is on v$installedVersionName (Build $installedVersionCode)."
            )
        }

        if (effectiveLatestCode == null && effectiveLatestName.isNullOrBlank()) {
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
                statusDetail = "No newer release has been published in Cloud Release Config yet."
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
            statusDetail = "Latest verified release: $verifiedDesc."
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

    private fun queryGitHubEndpoint(endpointUrl: String): Pair<Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(endpointUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BillPulse-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchLatestGitHubRelease(repoSlug: String): Result<GitHubReleaseSnapshot?> =
        withContext(Dispatchers.IO) {
            val cleanRepo = repoSlug.trim()
            if (cleanRepo.isBlank()) return@withContext Result.success(null)
            if (!isValidGitHubRepoSlug(cleanRepo)) {
                return@withContext Result.failure(IllegalArgumentException("Invalid GitHub repo format. Use owner/repo."))
            }

            try {
                val (latestCode, latestBody) = queryGitHubEndpoint(
                    "https://api.github.com/repos/$cleanRepo/releases/latest"
                )
                if (latestCode in 200..299 && latestBody.isNotBlank()) {
                    return@withContext Result.success(parseReleaseJson(JSONObject(latestBody)))
                }

                // Fallback to /releases list (catches prereleases or repos without a non-prerelease 'latest')
                if (latestCode == HttpURLConnection.HTTP_NOT_FOUND) {
                    val (listCode, listBody) = queryGitHubEndpoint(
                        "https://api.github.com/repos/$cleanRepo/releases?per_page=5"
                    )
                    if (listCode in 200..299 && listBody.isNotBlank()) {
                        val arr = JSONArray(listBody)
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            if (!obj.optBoolean("draft", false)) {
                                return@withContext Result.success(parseReleaseJson(obj))
                            }
                        }
                    }
                    return@withContext Result.success(null)
                }

                Result.failure(IllegalStateException("GitHub API returned HTTP $latestCode"))
            } catch (e: Exception) {
                Result.failure(e)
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
