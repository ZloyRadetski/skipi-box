// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

/** Portable subset of the [SKIPI] profile metadata used by profile editors. */
data class SkipiProfileMetadata(
    val name: String? = null,
    val sourceUrl: String? = null,
    val updateLocked: Boolean? = null,
)

private val ProfileNameComment =
    Regex("""^\s*#!?\s*profile-name(?:\s*[:=]\s*|\s+)(\S.*?)\s*$""", RegexOption.IGNORE_CASE)

/** The name a `#profile-name` comment gives the profile, in any of the spellings providers use. */
fun String.profileNameComment(): String? = lineSequence()
    .firstNotNullOfOrNull { line -> ProfileNameComment.find(line)?.groupValues?.get(1) }

/** Gives existing name comments the current [name], so other importers do not read an old one. None is added. */
internal fun String.withProfileNameComment(name: String): String {
    val written = name.asSingleProfileLine().trim()
    val current = profileNameComment()
    if (written.isEmpty() || current == null || current == written) return this
    return lines().joinToString("\n") { line ->
        val value = ProfileNameComment.find(line)?.groups?.get(1) ?: return@joinToString line
        line.substring(0, value.range.first) + written
    }
}

fun String.readSkipiProfileMetadata(): SkipiProfileMetadata {
    fun value(key: String): String? = shadowrocketSectionValue(SkipiSection, key)
        ?.trim()
        ?.takeIf(String::isNotBlank)
    return SkipiProfileMetadata(
        name = value(SkipiProfileName),
        sourceUrl = value(SkipiProfileUpdateUrl),
        updateLocked = shadowrocketSectionValue(SkipiSection, SkipiProfileUpdateLocked)
            ?.toSkipiConfigBoolean(false),
    )
}

fun String.withSkipiProfileMetadata(
    name: String,
    sourceUrl: String,
    updateLocked: Boolean,
): String = withShadowrocketSectionValue(SkipiSection, SkipiProfileName, name.trim())
    .withShadowrocketSectionValue(SkipiSection, SkipiProfileUpdateUrl, sourceUrl.trim())
    .withShadowrocketSectionValue(SkipiSection, SkipiProfileUpdateLocked, updateLocked.toString())
