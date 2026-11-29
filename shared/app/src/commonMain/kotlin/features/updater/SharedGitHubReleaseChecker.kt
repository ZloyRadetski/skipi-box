// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.updater

/**
 * [runUpdateCheck] over the manifest and the release list of a GitHub channel, with the parsers both clients use.
 * A client supplies how to fetch them, the version it runs and which file of a release it takes.
 */
class SharedGitHubReleaseChecker(
    private val current: CurrentAppVersion,
    private val manifestOffer: (UpdateManifest, CurrentAppVersion) -> AppUpdateInfo?,
    private val releaseOffer: (body: String, CurrentAppVersion, AppUpdateChannel) -> AppUpdateInfo?,
    private val fetchManifest: suspend (AppUpdateChannel) -> String?,
    private val fetchReleases: suspend (AppUpdateChannel, ifNoneMatch: String?) -> ReleaseListResponse,
    private val onManifestUnavailable: (Throwable?) -> Unit = {},
    private val onReleaseListFailed: (Throwable?) -> Unit = {},
) {
    suspend fun check(channel: AppUpdateChannel, ifNoneMatch: String? = null): UpdateCheckResult = runUpdateCheck(
        fetchManifest = { fetchManifest.invoke(channel) },
        parseManifest = UpdateManifestParser::parse,
        manifestOffer = { manifest -> manifestOffer.invoke(manifest, current) },
        fetchReleases = { fetchReleases.invoke(channel, ifNoneMatch) },
        isReleaseBody = { body -> GitHubReleaseParser.isReleaseBody(body, channel) },
        releaseOffer = { body -> releaseOffer.invoke(body, current, channel) },
        onManifestUnavailable = onManifestUnavailable,
        onReleaseListFailed = onReleaseListFailed,
    )
}
