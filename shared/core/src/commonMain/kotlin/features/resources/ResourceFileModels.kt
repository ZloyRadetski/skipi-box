// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import features.config.TrafficConfigCustomResourceFile
import features.config.TrafficConfigResourceSettings
import features.config.TrafficConfigState

data class ResourceFileScope(
    val trafficConfigId: Int,
    val resourceFileSource: Int,
    /** The custom source's links, by geo file name (`geoip.dat` ...); empty for a preset, whose links are known. */
    val geoUrls: Map<String, String> = emptyMap(),
) {
    init {
        require(trafficConfigId > 0) { "Traffic config id must be positive" }
    }
}

/** The scope of this profile's resource files, with its own geo links when its source is the custom one. */
fun TrafficConfigState.resourceFileScope(): ResourceFileScope =
    ResourceFileScope(id, resourceSettings.source, resourceSettings.customGeoUrls())

/** The geo links of the custom source, a blank one standing for the default; empty for a preset. */
fun TrafficConfigResourceSettings.customGeoUrls(): Map<String, String> {
    if (source != ResourceFileSourceCustom) return emptyMap()
    val resolved = resolveResourceFileUpdateSource(
        source = source,
        customGeoIpUrl = customGeoIpUrl,
        customGeoSiteUrl = customGeoSiteUrl,
        customGeoIpOnlyCnPrivateUrl = customGeoIpOnlyCnPrivateUrl,
    )
    return mapOf(
        ResourceFileGeoIpName to resolved.geoIpUrl,
        ResourceFileGeoSiteName to resolved.geoSiteUrl,
        ResourceFileGeoIpOnlyCnPrivateName to resolved.geoIpOnlyCnPrivateUrl,
    )
}

data class ResourceFileStatus(
    val exists: Boolean = false,
    val sizeBytes: Long = 0,
    val updatedAtMillis: Long = 0,
)

data class CustomResourceFileStatus(
    val file: TrafficConfigCustomResourceFile,
    val status: ResourceFileStatus = ResourceFileStatus(),
)

data class ResourceFilesStatus(
    val geoIp: ResourceFileStatus = ResourceFileStatus(),
    val geoSite: ResourceFileStatus = ResourceFileStatus(),
    val geoIpOnlyCnPrivate: ResourceFileStatus = ResourceFileStatus(),
    val directCidrIpv4: ResourceFileStatus = ResourceFileStatus(),
    val directCidrIpv6: ResourceFileStatus = ResourceFileStatus(),
    val xrayCore: ResourceFileStatus = ResourceFileStatus(),
    val customResourceFiles: List<CustomResourceFileStatus> = emptyList(),
)
