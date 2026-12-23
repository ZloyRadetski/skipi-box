// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import features.subscription.decodeStoredSubscriptionSectionEdits
import features.subscription.decodeStoredSubscriptionSections
import features.subscription.encodeStoredSubscriptionSectionEdits
import features.subscription.encodeStoredSubscriptionSections
import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey
import app.ProxyServerState
import features.subscription.SubscriptionExpiryReminder
import app.SubscriptionGroupState
import features.logs.AppLog
import features.proxy.server.model.decodePersistedProxyServer
import features.proxy.server.model.encodePersistedProxyServer
import features.proxy.server.model.isRemovedPersistedProxyServer
import features.routing.model.RouteRule
import features.subscription.normalizeSkipiUserAgent

@Entity(
    tableName = "subscription_groups",
    indices = [Index("position")],
)
internal data class SubscriptionGroupEntity(
    @PrimaryKey val id: Int,
    val position: Int,
    val name: String,
    val url: String,
    val userAgent: String,
    val updateInterval: String,
    @ColumnInfo(defaultValue = "''") val hwid: String,
    @ColumnInfo(defaultValue = "''") val ageSecretKey: String,
    val updateViaProxy: Boolean,
    @ColumnInfo(defaultValue = "1") val autoOverrideRules: Boolean = true,
    val enabled: Boolean,
    val builtIn: Boolean,
    val lastUpdatedAtMillis: Long,
    @ColumnInfo(defaultValue = "''") val profileTitle: String,
    @ColumnInfo(defaultValue = "''") val announce: String,
    @ColumnInfo(defaultValue = "''") val supportUrl: String = "",
    @ColumnInfo(defaultValue = "''") val supportEmail: String = "",
    @ColumnInfo(defaultValue = "''") val profileWebPageUrl: String = "",
    @ColumnInfo(defaultValue = "''") val announceUrl: String = "",
    @ColumnInfo(defaultValue = "-1") val trafficUploadBytes: Long,
    @ColumnInfo(defaultValue = "-1") val trafficDownloadBytes: Long,
    @ColumnInfo(defaultValue = "-1") val trafficTotalBytes: Long,
    @ColumnInfo(defaultValue = "-1") val trafficExpireAtSeconds: Long,
    @ColumnInfo(defaultValue = "1") val notifyOnExpiry: Boolean = true,
    @ColumnInfo(defaultValue = "''") val customExpiryReminders: String = "",
    @ColumnInfo(defaultValue = "''") val deviceHeaders: String = "",
    /** The provider's sections, see [encodeStoredSubscriptionSections]. */
    @ColumnInfo(defaultValue = "''") val sections: String = "",
    /** The user's changes to them, see [encodeStoredSubscriptionSectionEdits]. */
    @ColumnInfo(defaultValue = "''") val sectionEdits: String = "",
    /** The provider's spare address of the subscription. */
    @ColumnInfo(defaultValue = "''") val fallbackUrl: String = "",
) {
    fun toState(): SubscriptionGroupState {
        return SubscriptionGroupState(
            id = id,
            name = name,
            url = url,
            userAgent = normalizeSkipiUserAgent(userAgent),
            updateInterval = updateInterval,
            hwid = hwid,
            deviceHeaders = deviceHeaders,
            ageSecretKey = ageSecretKey,
            updateViaProxy = updateViaProxy,
            autoOverrideRules = autoOverrideRules,
            enabled = enabled,
            builtIn = builtIn,
            lastUpdatedAtMillis = lastUpdatedAtMillis,
            profileTitle = profileTitle,
            announce = announce,
            supportUrl = supportUrl,
            supportEmail = supportEmail,
            profileWebPageUrl = profileWebPageUrl,
            announceUrl = announceUrl,
            trafficUploadBytes = trafficUploadBytes,
            trafficDownloadBytes = trafficDownloadBytes,
            trafficTotalBytes = trafficTotalBytes,
            trafficExpireAtSeconds = trafficExpireAtSeconds,
            notifyOnExpiry = notifyOnExpiry,
            customExpiryReminders = customExpiryReminders.takeIf { it.isNotBlank() }
                ?.split(";")
                ?.mapNotNull { SubscriptionExpiryReminder.fromSerializedStringOrNull(it) },
            sections = decodeStoredSubscriptionSections(sections),
            sectionEdits = decodeStoredSubscriptionSectionEdits(sectionEdits),
            fallbackUrl = fallbackUrl,
        )
    }

    companion object {
        fun from(position: Int, group: SubscriptionGroupState): SubscriptionGroupEntity {
            return SubscriptionGroupEntity(
                id = group.id,
                position = position,
                name = group.name,
                url = group.url,
                userAgent = group.userAgent,
                updateInterval = group.updateInterval,
                hwid = group.hwid,
                deviceHeaders = group.deviceHeaders,
                ageSecretKey = group.ageSecretKey,
                updateViaProxy = group.updateViaProxy,
                autoOverrideRules = group.autoOverrideRules,
                enabled = group.enabled,
                builtIn = group.builtIn,
                lastUpdatedAtMillis = group.lastUpdatedAtMillis,
                profileTitle = group.profileTitle,
                announce = group.announce,
                supportUrl = group.supportUrl,
                supportEmail = group.supportEmail,
                profileWebPageUrl = group.profileWebPageUrl,
                announceUrl = group.announceUrl,
                trafficUploadBytes = group.trafficUploadBytes,
                trafficDownloadBytes = group.trafficDownloadBytes,
                trafficTotalBytes = group.trafficTotalBytes,
                trafficExpireAtSeconds = group.trafficExpireAtSeconds,
                notifyOnExpiry = group.notifyOnExpiry,
                customExpiryReminders = group.customExpiryReminders?.joinToString(";") { it.toSerializedString() }.orEmpty(),
                sections = encodeStoredSubscriptionSections(group.sections),
                sectionEdits = encodeStoredSubscriptionSectionEdits(group.sectionEdits),
                fallbackUrl = group.fallbackUrl,
            )
        }
    }
}

@Entity(
    tableName = "proxy_servers",
    indices = [
        Index("groupId"),
        Index("position"),
    ],
)
internal data class ProxyServerEntity(
    @PrimaryKey val id: Int,
    val position: Int,
    val groupId: Int,
    val serverJson: String,
) {
    fun toState(): ProxyServerState? {
        return runCatching {
            ProxyServerState(
                id = id,
                server = serverJson.decodePersistedProxyServer(),
                groupId = groupId,
            )
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to parse persisted proxy server id=$id", error)
        }.getOrNull()
    }

    /**
     * A row this version cannot read but must keep, unlike one of a deliberately removed protocol,
     * which the next save drops.
     */
    fun isUndecodable(): Boolean {
        return !serverJson.isRemovedPersistedProxyServer() &&
            runCatching { serverJson.decodePersistedProxyServer() }.isFailure
    }

    companion object {
        fun from(position: Int, server: ProxyServerState): ProxyServerEntity {
            return ProxyServerEntity(
                id = server.id,
                position = position,
                groupId = server.groupId,
                serverJson = server.server.encodePersistedProxyServer(),
            )
        }
    }
}

/** Where a stored server sits, without its large JSON. */
internal data class ProxyServerPlacement(
    val id: Int,
    val position: Int,
    val groupId: Int,
)

@Entity(
    tableName = "routing_rules",
    indices = [Index("position")],
)
internal data class RouteRuleEntity(
    @PrimaryKey val id: Int,
    val position: Int,
    val remarks: String,
    val outboundTag: String,
    val domainJson: String,
    val ipJson: String,
    val processJson: String,
    val port: String,
    val protocol: String,
    val network: String,
    val enabled: Boolean,
) {
    fun toState(): RouteRule {
        return RouteRule(
            id = id,
            remarks = remarks,
            outboundTag = outboundTag,
            domain = StringListJson.decode(domainJson),
            ip = StringListJson.decode(ipJson),
            process = StringListJson.decode(processJson),
            port = port,
            protocol = protocol,
            network = network,
            enabled = enabled,
        )
    }

    companion object {
        fun from(position: Int, rule: RouteRule): RouteRuleEntity {
            return RouteRuleEntity(
                id = rule.id,
                position = position,
                remarks = rule.remarks,
                outboundTag = rule.outboundTag,
                domainJson = StringListJson.encode(rule.domain),
                ipJson = StringListJson.encode(rule.ip),
                processJson = StringListJson.encode(rule.process),
                port = rule.port,
                protocol = rule.protocol,
                network = rule.network,
                enabled = rule.enabled,
            )
        }
    }
}

@Entity(
    tableName = "proxy_app_list_selected_apps",
    indices = [Index("position")],
)
internal data class ProxyAppListSelectedAppEntity(
    @PrimaryKey val packageKey: String,
    val position: Int,
)

internal fun List<ProxyServerState>.hasSamePersistedContent(other: List<ProxyServerState>): Boolean {
    return size == other.size && zip(other).all { (previous, next) ->
        previous.id == next.id &&
            previous.groupId == next.groupId &&
            previous.server == next.server
    }
}

private const val LogTag = "ListEntities"
