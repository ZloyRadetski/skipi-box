// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools

import engine.network.isIpAddress
import features.tools.ipinfo.IpInfoAnalysis
import features.tools.ipinfo.IpInfoData
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** The lookup could not obtain any address; [isTunnelIssue] selects the tunnel-specific hint. */
class IpInfoFailure(message: String, val isTunnelIssue: Boolean) : Exception(message)

/** Resolves the public IPv4/IPv6 addresses and geo details of the active connection. */
class IpInfoRunner(
    private val http: DiagnosticsHttpClient,
    private val isVpnTunnel: Boolean,
) {
    suspend fun fetch(): IpInfoData = coroutineScope {
        // Query concurrently: strict IPv4, the dual-stack endpoint (IPv6 if egress is active) and
        // the geo details of the current connection.
        // Only a well-formed address is kept: these answers are shown and become part of the geo URL.
        val ipv4 = async { text(Ipv4OnlyUrl)?.trim()?.takeIf { isIpAddress(it) && !it.contains(":") } }
        val ipv6 = async { text(DualStackIpUrl)?.trim()?.takeIf { isIpAddress(it) && it.contains(":") } }
        val directGeo = async { text(PrimaryGeoUrl) }

        val directJson = directGeo.await()
        val explicitIpv4 = ipv4.await()
        val explicitIpv6 = ipv6.await()

        val connectionGeo = directJson?.let(IpInfoAnalysis::parseIpWhoIs)
        if (connectionGeo != null && describesShownAddress(connectionGeo.ip, explicitIpv4, explicitIpv6)) {
            return@coroutineScope IpInfoAnalysis.mapToIpInfoData(connectionGeo, explicitIpv4, explicitIpv6, isVpnTunnel)
        }

        // Root lookup failed or came from another exit: try by explicit address, then fall back to the
        // other exit with its own address, then to a minimal model.
        val fallbackTargetIp = explicitIpv4 ?: explicitIpv6
            ?: throw IpInfoFailure(if (isVpnTunnel) TunnelDownMessage else OfflineMessage, isTunnelIssue = isVpnTunnel)
        text("$PrimaryGeoUrl/$fallbackTargetIp")?.let(IpInfoAnalysis::parseIpWhoIs)?.let { parsed ->
            return@coroutineScope IpInfoAnalysis.mapToIpInfoData(parsed, explicitIpv4, explicitIpv6, isVpnTunnel)
        }
        if (connectionGeo != null) {
            return@coroutineScope IpInfoAnalysis.mapToIpInfoData(connectionGeo, isVpnTunnel = isVpnTunnel)
        }
        IpInfoData(
            ipv4 = explicitIpv4, ipv6 = explicitIpv6, country = "", countryCode = "", flagEmoji = "",
            continent = "", region = "", city = "", postal = "", capital = "", latitude = null,
            longitude = null, isp = "", org = "", asn = null, domain = "", timezoneId = "",
            timezoneAbbr = "", timezoneUtc = "", currentTime = "", isVpnTunnel = isVpnTunnel,
        )
    }

    /**
     * A balancer or a routing rule can send the services through different exits; the geo answer then names the
     * country of an address that is not the shown one. An address family the services did not report is no conflict.
     */
    private fun describesShownAddress(geoIp: String, ipv4: String?, ipv6: String?): Boolean {
        if (geoIp.isBlank()) return true
        val sameFamily = if (geoIp.contains(":")) ipv6 else ipv4
        return sameFamily == null || sameFamily.equals(geoIp, ignoreCase = true)
    }

    private suspend fun text(url: String) = http.getText(url, accept = "application/json, text/plain, */*")

    private companion object {
        const val PrimaryGeoUrl = "https://ipwho.is"
        const val Ipv4OnlyUrl = "https://api.ipify.org"
        const val DualStackIpUrl = "https://api64.ipify.org"
        const val TunnelDownMessage = "VPN tunnel is up but passes no traffic"
        const val OfflineMessage = "No internet connection"
    }
}
