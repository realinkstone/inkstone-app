package moe.boundless.feature.settings.updates

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.ReleaseVersions
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest

/** Asks where the newest release is and whether it is newer than the version that runs. */
public interface ReleaseChecker {
    /** Compares the newest published release with [currentVersion]. A failure of any kind is [UpdateCheckResult.Failed]. */
    public suspend fun check(currentVersion: String): UpdateCheckResult
}

/** The public GitHub releases of the app (the Flutter `GithubUpdateChecker`): one GET of the latest release. */
internal class GithubReleaseChecker(
    private val transport: HttpTransport,
    private val userAgent: String,
    private val url: String = LATEST_URL,
) : ReleaseChecker {
    override suspend fun check(currentVersion: String): UpdateCheckResult {
        if (currentVersion.isBlank()) return UpdateCheckResult.Failed
        val request =
            TransportRequest(
                method = "GET",
                url = url,
                headers = mapOf("Accept" to "application/vnd.github+json", "User-Agent" to userAgent),
                timeoutMillis = TIMEOUT_MILLIS,
            )
        val response =
            when (val answer = transport.execute(request)) {
                is Outcome.Failure -> return UpdateCheckResult.Failed
                is Outcome.Success -> answer.value
            }
        if (response.status != OK) return UpdateCheckResult.Failed
        val release =
            try {
                Json.parseToJsonElement(response.body.decodeToString()).jsonObject
            } catch (e: IllegalArgumentException) {
                return UpdateCheckResult.Failed
            }
        val version = ReleaseVersions.fromTag(release.text("tag_name").orEmpty())
        if (version.isEmpty()) return UpdateCheckResult.Failed
        if (!ReleaseVersions.isNewer(version, currentVersion)) return UpdateCheckResult.UpToDate
        return UpdateCheckResult(
            AppUpdateStatus.Available,
            UpdateInfo(version, release.text("html_url") ?: RELEASES_URL, assetsOf(release)),
        )
    }

    // The files attached to the release. An entry without a name or a download address is skipped.
    private fun assetsOf(release: JsonObject): List<UpdateAsset> {
        val list = (release["assets"] as? JsonArray) ?: return emptyList()
        return list.mapNotNull { element ->
            val asset = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = asset.text("name") ?: return@mapNotNull null
            val url = asset.text("browser_download_url") ?: return@mapNotNull null
            UpdateAsset(name, url, (asset["size"] as? JsonPrimitive)?.longOrNull ?: 0L)
        }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    internal companion object {
        const val LATEST_URL = "https://api.github.com/repos/realinkstone/inkstone-app/releases/latest"
        const val RELEASES_URL = "https://github.com/realinkstone/inkstone-app/releases/latest"
        const val TIMEOUT_MILLIS = 10_000L
        private const val OK = 200
    }
}
