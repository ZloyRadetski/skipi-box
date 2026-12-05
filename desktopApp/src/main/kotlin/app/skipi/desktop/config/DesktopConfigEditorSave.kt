// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.ProjectInfo
import app.skipi.app.config.withTrafficConfigBasics
import features.config.ConfigProfile
import features.config.TrafficConfigResourceSettings
import features.config.TrafficConfigState
import features.config.analyzeShadowrocketConfig
import features.config.profileNameComment
import features.config.skipiSectionValues
import features.config.withSkipiSettingsReadFromRawConfig
import features.config.ShadowrocketConfigDiagnosticSeverity

/** Result of preparing one Desktop profile-editor save for the existing library adapter. */
internal sealed interface DesktopConfigEditorSaveResult {
    data class Saved(val library: DesktopConfigLibrary) : DesktopConfigEditorSaveResult
    data class Rejected(val message: String) : DesktopConfigEditorSaveResult
}

/** The three basics the raw editor shows both as form fields and as `[SKIPI]` lines of the text. */
internal data class DesktopConfigEditorBasics(val name: String, val sourceUrl: String, val updateLocked: Boolean)

/**
 * A form field left as the editor opened it gives way to the same setting edited in the text, as the raw editor on
 * Android takes it from the document. A field the user changed wins over the text.
 */
internal fun desktopConfigEditorBasics(
    openedBasics: DesktopConfigEditorBasics,
    openedContent: String,
    formBasics: DesktopConfigEditorBasics,
    content: String,
): DesktopConfigEditorBasics {
    val before = openedContent.skipiSectionValues()
    val after = content.skipiSectionValues()
    val document = TrafficConfigState(
        id = 0,
        name = formBasics.name,
        sourceUrl = formBasics.sourceUrl,
        updateLocked = formBasics.updateLocked,
        rawConfig = content,
    ).withSkipiSettingsReadFromRawConfig()
    fun <T> pick(key: String, opened: T, form: T, written: T): T =
        if (form == opened && after[key] != null && after[key]?.lastOrNull() != before[key]?.lastOrNull()) {
            written
        } else {
            form
        }
    return DesktopConfigEditorBasics(
        name = content.profileNameComment()
            ?.takeIf { formBasics.name == openedBasics.name && it != openedContent.profileNameComment() }
            ?: pick("profile-name", openedBasics.name, formBasics.name, document.name),
        sourceUrl = pick("profile-update-url", openedBasics.sourceUrl, formBasics.sourceUrl, document.sourceUrl),
        updateLocked = pick(
            "profile-update-locked",
            openedBasics.updateLocked,
            formBasics.updateLocked,
            document.updateLocked,
        ),
    )
}

/**
 * Applies the profile editor's basics through the shared typed document writer, validates the
 * canonical content, then delegates identity, selection, and collection behavior to the existing
 * config-library operations.
 */
internal fun applyDesktopConfigEditorSave(
    library: DesktopConfigLibrary,
    id: Int?,
    lastUpdatedAtMillis: Long,
    name: String,
    content: String,
    sourceUrl: String,
    updateLocked: Boolean,
    resourceUserAgentFallback: String = versionedDesktopProfileResourceUserAgent(ProjectInfo.VERSION_NAME),
): DesktopConfigEditorSaveResult {
    val profile = ConfigProfile(
        id = id ?: 0,
        name = name,
        content = content.trimEnd().plus("\n"),
        sourceUrl = sourceUrl,
        updateLocked = updateLocked,
        lastUpdatedAtMillis = lastUpdatedAtMillis,
    ).withTrafficConfigBasics(
        name = name,
        sourceUrl = sourceUrl,
        updateLocked = updateLocked,
        seed = TrafficConfigState(
            id = id ?: 0,
            name = name,
            rawConfig = content,
            resourceSettings = TrafficConfigResourceSettings(userAgent = resourceUserAgentFallback),
        ),
    )

    val validationError = profile.content.analyzeShadowrocketConfig().diagnostics
        .firstOrNull { it.severity == ShadowrocketConfigDiagnosticSeverity.Error }
    if (validationError != null) {
        return DesktopConfigEditorSaveResult.Rejected(validationError.message)
    }

    val updatedLibrary = if (id == null) {
        DesktopConfigLibraries.create(
            library = library,
            profile = profile,
            resourceUserAgentFallback = resourceUserAgentFallback,
        )
    } else {
        DesktopConfigLibraries.update(
            library = library,
            id = id,
            name = profile.name,
            content = profile.content,
            sourceUrl = profile.sourceUrl,
            updateLocked = profile.updateLocked,
            lastUpdatedAtMillis = lastUpdatedAtMillis,
        )
    }

    return DesktopConfigEditorSaveResult.Saved(updatedLibrary)
}

internal fun versionedDesktopProfileResourceUserAgent(versionName: String): String =
    "SKIPI/$versionName/Desktop"
