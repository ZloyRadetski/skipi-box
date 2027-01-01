// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.content.Context
import android.os.Process
import app.AppState
import app.activeTrafficConfig
import app.effectiveLocalDnsEnabled
import app.skipi.app.home.OutboundLabels
import engine.hevtun.DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis
import engine.hevtun.HevSocks5TunnelConfig
import engine.hevtun.HevSocks5TunnelConfigFileName
import engine.hevtun.HevSocks5TunnelLogFileName
import engine.hevtun.hevSocks5TunnelLogFile
import engine.hevtun.hevSocks5TunnelSocksTargetAddress
import engine.proxy.LocalProxyOptions
import engine.proxy.ProxyEngineStartRequest
import engine.proxy.buildLocalSocksInbound
import engine.proxy.toLocalProxyOptionsFor
import engine.xray.XrayConfigFactory
import engine.xray.XrayConfigRequest
import engine.xray.XrayCoreLogPaths
import engine.xray.XrayOutboundPlan
import engine.xray.XrayTags
import engine.xray.buildXrayOutboundPlan
import engine.xray.prepareXrayCoreLogPaths
import engine.xray.validateXrayExternalRoutingResources
import features.logs.AppLog
import features.proxy.server.model.AmneziaWg
import features.proxy.server.model.Custom
import features.proxy.server.model.customXrayConfigMemberNames
import features.proxy.server.model.displayRemarks
import features.resources.resourceFileScope
import features.resources.runtime.XrayResourceFileScope
import features.resources.runtime.prepareXrayResourceFilePaths
import java.io.File
import kotlinx.serialization.json.JsonObject
import system.toAndroidUserId


internal data class ActiveAmneziaWgBridge(
    val socksPort: Int,
    val server: AmneziaWg,
    /** The runner's loopback SOCKS listener asks for these; see AmneziaWgBridgePlan. */
    val socksUser: String = "",
    val socksPass: String = "",
) {
    /** The Xray outbound tagged [tag] that reaches the running runner. */
    fun loopbackOutbound(tag: String): JsonObject =
        buildLoopbackSocksOutbound(tag = tag, port = socksPort, user = socksUser, pass = socksPass)
}

internal data class NativeBridgePlanResult(
    val outboundPlan: XrayOutboundPlan,
    val amneziaWgConfigJson: String?,
    val amneziaWgSocksPort: Int,
    val activeAmneziaWgBridge: ActiveAmneziaWgBridge?,
)

internal data class VpnServiceStartConfig(
    val sessionName: String,
    val mtu: Int = VpnDefaults.MTU,
    val ipv4Address: String = defaultIpv4TunAddress.address,
    val ipv4PrefixLength: Int = defaultIpv4TunAddress.prefixLength,
    val ipv6Address: String? = null,
    val ipv6PrefixLength: Int = defaultIpv6TunAddress.prefixLength,
    val enableIpv6: Boolean = false,
    val enableLocalDns: Boolean = true,
    val dnsServers: List<String>,
    val xrayConfigJson: String,
    val unappliedRules: List<String> = emptyList(),
    val applicationPolicy: VpnApplicationPolicy,
    val localProxyOptions: LocalProxyOptions,
    val appendHttpProxyOptions: VpnAppendHttpProxyOptions,
    val coreLogPaths: XrayCoreLogPaths,
    val enableAccessLog: Boolean = false,
    val enableWakeLock: Boolean = false,
    val enableSeamlessNetworkSwitching: Boolean = true,
    val dataDir: String = "",
    val hevSocks5TunnelConfig: HevSocks5TunnelConfig? = null,
    val amneziaWgConfigJson: String? = null,
    val amneziaWgSocksPort: Int = 0,
    val activeAmneziaWgBridge: ActiveAmneziaWgBridge? = null,
    val outboundLabels: OutboundLabels? = null,
)

internal fun VpnServiceStartConfig.xrayTunFd(vpnTunFd: Int): Int {
    return if (hevSocks5TunnelConfig == null) vpnTunFd else 0
}

internal object VpnXrayConfigFactory {
    fun create(context: Context, request: ProxyEngineStartRequest): VpnServiceStartConfig {
        // Android's Always-on entry point reaches this factory directly, so
        // enforce the strict policy here as well as in AndroidProxyEngine.
        val appState = request.appState.withStrictFullTunnelApplied()
        val tunOptions = appState.toTunOptions()
        val localProxyOptions = appState.toLocalProxyOptionsFor(request.selectedServer.server)
        val appendHttpProxyOptions = appState.toVpnAppendHttpProxyOptions(
            localProxyOptions = localProxyOptions,
            excludedPorts = emptySet(),
        )
        val coreLogPaths = context.prepareXrayCoreLogPaths()
        val resourceScope = appState.activeTrafficConfig()?.let { config ->
            config.resourceFileScope()
        }
        val resourceFilePaths = context.prepareXrayResourceFilePaths(scope = resourceScope)
        appState.validateXrayExternalRoutingResources(resourceFilePaths.dataDir)
        val rawOutboundPlan = appState.buildXrayOutboundPlan(request.selectedServer)
        if (rawOutboundPlan.skippedMemberIds.isNotEmpty()) {
            AppLog.warn("VpnXrayConfig", "Balancer members left out, they cannot run: ${rawOutboundPlan.skippedMemberIds.joinToString()}")
        }

        val bridgePlan = buildNativeBridgePlan(
            rawOutboundPlan = rawOutboundPlan,
            tunOptions = tunOptions,
            reservedPorts = setOfNotNull(
                localProxyOptions.port,
                appendHttpProxyOptions.port.takeIf { appendHttpProxyOptions.enabled },
            ),
        )
        val outboundPlan = bridgePlan.outboundPlan

        val dnsHosts = appState.xrayDnsHosts(outboundPlan.dnsHostServers)
        val xrayConfigResult = XrayConfigFactory.buildXrayConfigResult(
            XrayConfigRequest(
                appState = appState,
                selectedServer = request.selectedServer,
                inbounds = buildVpnXrayInbounds(
                    appState = appState,
                    tunOptions = tunOptions,
                    localProxyOptions = localProxyOptions,
                    appendHttpProxyOptions = appendHttpProxyOptions,
                ),
                coreLogPaths = coreLogPaths,
                dataDir = resourceFilePaths.dataDir,
                dnsHosts = dnsHosts,
                dnsHijackInboundTags = vpnDnsHijackInboundTags(appState.enableVpnHevTun),
                collectTrafficStats = true,
                outboundPlan = outboundPlan,
            ),
        )

        return VpnServiceStartConfig(
            sessionName = "SKIPI",
            mtu = tunOptions.mtu,
            ipv4Address = tunOptions.ipv4Address.address,
            ipv4PrefixLength = tunOptions.ipv4Address.prefixLength,
            enableIpv6 = appState.enableIpv6,
            ipv6Address = if (appState.enableIpv6) tunOptions.ipv6Address.address else null,
            ipv6PrefixLength = tunOptions.ipv6Address.prefixLength,
            enableLocalDns = appState.effectiveLocalDnsEnabled,
            dnsServers = tunOptions.dnsServers,
            xrayConfigJson = xrayConfigResult.json,
            unappliedRules = xrayConfigResult.unappliedRules,
            applicationPolicy = appState.toVpnApplicationPolicy(Process.myUid().toAndroidUserId()),
            localProxyOptions = localProxyOptions,
            appendHttpProxyOptions = appendHttpProxyOptions,
            coreLogPaths = coreLogPaths,
            enableAccessLog = appState.enableAccessLog,
            enableWakeLock = appState.enableWakeLock,
            enableSeamlessNetworkSwitching = appState.enableSeamlessNetworkSwitching,
            dataDir = resourceFilePaths.dataDir,
            hevSocks5TunnelConfig = buildVpnHevSocks5TunnelConfig(
                dataDir = resourceFilePaths.dataDir,
                coreLogPaths = coreLogPaths,
                localProxyOptions = localProxyOptions,
                tunOptions = tunOptions,
                enableIpv6 = appState.enableIpv6,
                useHevTun = appState.enableVpnHevTun,
                tcpReadWriteTimeoutMillis = appState.hevTcpReadWriteTimeoutMillis,
            ),
            amneziaWgConfigJson = bridgePlan.amneziaWgConfigJson,
            amneziaWgSocksPort = bridgePlan.amneziaWgSocksPort,
            activeAmneziaWgBridge = bridgePlan.activeAmneziaWgBridge,
            outboundLabels = OutboundLabels(
                serverNames = appState.proxyServers.associate { server ->
                    server.id to server.server.displayRemarks().trim().ifBlank { "#${server.id}" }
                },
                selectedName = request.selectedServer.server.displayRemarks().trim().ifBlank { null },
                memberNames = (request.selectedServer.server as? Custom)
                    ?.let { server -> customXrayConfigMemberNames(server.configJson) }.orEmpty(),
            ),
        )
    }
}

/**
 * AmneziaWG is a process-wide native runtime. Build its local SOCKS bridge
 * before Xray is started and fail clearly if a routing plan asks the runtime
 * to represent two different tunnels.
 */
internal fun buildNativeBridgePlan(
    rawOutboundPlan: XrayOutboundPlan,
    tunOptions: TunOptions,
    reservedPorts: Set<Int>,
    resolveAmneziaWgEndpoint: (AmneziaWg) -> AmneziaWg = AmneziaWg::withNativeRunnerEndpointResolved,
): NativeBridgePlanResult {
    val bridge = planAmneziaWgBridge(
        servers = rawOutboundPlan.proxyOutbounds.mapNotNull { it.server as? AmneziaWg },
        dnsServers = tunOptions.dnsServers,
        reservedPorts = reservedPorts,
        resolveEndpoint = resolveAmneziaWgEndpoint,
    ) ?: return NativeBridgePlanResult(
        outboundPlan = rawOutboundPlan,
        amneziaWgConfigJson = null,
        amneziaWgSocksPort = 0,
        activeAmneziaWgBridge = null,
    )
    return NativeBridgePlanResult(
        outboundPlan = rawOutboundPlan.withAmneziaWgBridge(bridge),
        amneziaWgConfigJson = bridge.configJson,
        amneziaWgSocksPort = bridge.socksPort,
        activeAmneziaWgBridge = ActiveAmneziaWgBridge(
            socksPort = bridge.socksPort,
            server = bridge.server,
            socksUser = bridge.socksUser,
            socksPass = bridge.socksPass,
        ),
    )
}

internal fun buildVpnXrayInbounds(
    appState: AppState,
    tunOptions: TunOptions,
    localProxyOptions: LocalProxyOptions,
    appendHttpProxyOptions: VpnAppendHttpProxyOptions,
): List<JsonObject> {
    return buildList {
        add(buildLocalSocksInbound(appState, XrayTags.LOCAL_SOCKS_INBOUND, localProxyOptions))
        if (appendHttpProxyOptions.enabled) {
            add(buildVpnAppendHttpInbound(appendHttpProxyOptions))
        }
        if (!appState.enableVpnHevTun) {
            add(buildVpnTunInbound(appState, tunOptions))
        }
    }
}

internal fun vpnDnsHijackInboundTags(useHevTun: Boolean): List<String> {
    return if (useHevTun) {
        listOf(XrayTags.LOCAL_SOCKS_INBOUND)
    } else {
        listOf(XrayTags.VPN_TUN_INBOUND)
    }
}

internal fun buildVpnHevSocks5TunnelConfig(
    dataDir: String,
    coreLogPaths: XrayCoreLogPaths,
    localProxyOptions: LocalProxyOptions,
    tunOptions: TunOptions,
    enableIpv6: Boolean,
    useHevTun: Boolean = true,
    tcpReadWriteTimeoutMillis: Int = DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis,
): HevSocks5TunnelConfig? {
    if (!useHevTun) return null
    return HevSocks5TunnelConfig(
        configPath = File(dataDir, HevSocks5TunnelConfigFileName).absolutePath,
        logPath = coreLogPaths.hevSocks5TunnelLogFile(HevSocks5TunnelLogFileName).absolutePath,
        socksAddress = hevSocks5TunnelSocksTargetAddress(localProxyOptions),
        socksPort = localProxyOptions.port,
        socksUsername = localProxyOptions.username,
        socksPassword = localProxyOptions.password,
        mtu = tunOptions.mtu,
        ipv4Address = tunOptions.ipv4Address.address,
        ipv6Address = tunOptions.ipv6Address.address.takeIf { enableIpv6 },
        tunnelName = "skipi0",
        // Android supplies one ParcelFileDescriptor. Native multi-queue only
        // applies when HEV creates its own TUN, so do not advertise an inert
        // setting in the Android runtime config.
        enableMultiQueue = false,
        enableTcpFastOpen = true,
        tcpReadWriteTimeoutMillis = tcpReadWriteTimeoutMillis.takeIf { it > 0 }
            ?: DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis,
    )
}
