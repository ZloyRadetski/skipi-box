// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.desktop.desktopVpnSettingsCapabilities
import app.skipi.ui.settings.search.SettingsSearchHost
import app.skipi.ui.settings.search.SettingsSearchPage
import app.skipi.ui.navigation.SkipiTool
import app.skipi.ui.settings.AboutSettingsCapabilities
import app.skipi.ui.settings.GeneralSettingsCapabilities
import app.skipi.ui.settings.LocalProxySettingsCapabilities
import app.skipi.ui.settings.LogsSettingsCapabilities
import app.skipi.ui.settings.SubscriptionSettingsCapabilities
import java.awt.Desktop

internal enum class DesktopSettingsDestination {
    Overview, General, Appearance, Vpn, LocalProxy, Subscriptions, SubscriptionPing, SubscriptionUserAgents,
    NetworkAutomation, BackupReset, SpeedTest, DnsLeakTest, IpInfo, UrlSchemes, Diagnostics, CoreLogs, AccessLogs, About,
    Multilink, Checker, CheckerSearch, CheckerLists,
}

/** Where Desktop takes a tool of the navigation: a page of the settings, or the rules of the selected profile. */
internal sealed interface DesktopToolTarget {
    data class SettingsPage(val destination: DesktopSettingsDestination) : DesktopToolTarget

    /** The rule editor of the profile that is selected on the Configs screen. */
    data object SelectedProfileRules : DesktopToolTarget
}

internal fun SkipiTool.desktopTarget(): DesktopToolTarget = when (this) {
    SkipiTool.SpeedTest -> DesktopToolTarget.SettingsPage(DesktopSettingsDestination.SpeedTest)
    SkipiTool.DnsLeakTest -> DesktopToolTarget.SettingsPage(DesktopSettingsDestination.DnsLeakTest)
    SkipiTool.IpInfo -> DesktopToolTarget.SettingsPage(DesktopSettingsDestination.IpInfo)
    SkipiTool.Checker -> DesktopToolTarget.SettingsPage(DesktopSettingsDestination.Checker)
    SkipiTool.CoreLogs -> DesktopToolTarget.SettingsPage(DesktopSettingsDestination.CoreLogs)
    SkipiTool.RoutingRules -> DesktopToolTarget.SelectedProfileRules
}

/** The page a settings page returns to; null for the overview, which has nowhere to go back to. */
internal fun desktopSettingsParent(destination: DesktopSettingsDestination): DesktopSettingsDestination? = when (destination) {
    DesktopSettingsDestination.Overview -> null
    DesktopSettingsDestination.SubscriptionPing,
    DesktopSettingsDestination.SubscriptionUserAgents,
    -> DesktopSettingsDestination.Subscriptions
    DesktopSettingsDestination.UrlSchemes -> DesktopSettingsDestination.General
    DesktopSettingsDestination.CheckerSearch,
    DesktopSettingsDestination.CheckerLists,
    -> DesktopSettingsDestination.Checker
    DesktopSettingsDestination.CoreLogs,
    DesktopSettingsDestination.AccessLogs,
    -> DesktopSettingsDestination.Diagnostics
    else -> DesktopSettingsDestination.Overview
}

/** The desktop page that shows what the search found. */
internal fun SettingsSearchPage.desktopDestination(): DesktopSettingsDestination = when (this) {
    SettingsSearchPage.Appearance -> DesktopSettingsDestination.Appearance
    SettingsSearchPage.Vpn -> DesktopSettingsDestination.Vpn
    SettingsSearchPage.NetworkAutomation -> DesktopSettingsDestination.NetworkAutomation
    SettingsSearchPage.LocalProxy -> DesktopSettingsDestination.LocalProxy
    SettingsSearchPage.Multilink -> DesktopSettingsDestination.Multilink
    SettingsSearchPage.Subscriptions -> DesktopSettingsDestination.Subscriptions
    SettingsSearchPage.SubscriptionPing -> DesktopSettingsDestination.SubscriptionPing
    SettingsSearchPage.General -> DesktopSettingsDestination.General
    SettingsSearchPage.BackupReset -> DesktopSettingsDestination.BackupReset
    SettingsSearchPage.SpeedTest -> DesktopSettingsDestination.SpeedTest
    SettingsSearchPage.DnsLeakTest -> DesktopSettingsDestination.DnsLeakTest
    SettingsSearchPage.IpInfo -> DesktopSettingsDestination.IpInfo
    SettingsSearchPage.Checker -> DesktopSettingsDestination.Checker
    SettingsSearchPage.Logs -> DesktopSettingsDestination.Diagnostics
    SettingsSearchPage.About -> DesktopSettingsDestination.About
}

/** What the settings search may offer on this machine: the pages that open and the rows they show. */
internal fun desktopSettingsSearchHost(vpnPage: Boolean, systemProxy: Boolean): SettingsSearchHost {
    // Network automation is reached from the VPN page, so it comes and goes with it.
    val unavailable = if (vpnPage) emptySet() else setOf(SettingsSearchPage.Vpn, SettingsSearchPage.NetworkAutomation)
    return SettingsSearchHost(
        pages = SettingsSearchPage.entries.toSet() - unavailable,
        appearance = desktopAppearanceSettingsCapabilities(),
        vpn = desktopVpnSettingsCapabilities(),
        localProxy = desktopLocalProxySettingsCapabilities(),
        subscriptions = desktopSubscriptionSettingsCapabilities(),
        general = GeneralSettingsCapabilities.Desktop,
        logs = desktopLogsSettingsCapabilities(),
        about = AboutSettingsCapabilities(),
        resetVpn = true,
        nightUpdateInstall = false,
        updateRouteChoice = false,
        desktopVpnRows = true,
        systemProxy = systemProxy,
        desktopDiagnostics = true,
    )
}

internal fun desktopLocalProxySettingsCapabilities() = LocalProxySettingsCapabilities(
    dynamicPort = true,
    httpInbound = true,
    listenAllInterfaces = true,
    authentication = true,
    credentials = true,
    lanEndpoints = true,
)

internal fun desktopSubscriptionSettingsCapabilities() = SubscriptionSettingsCapabilities(
    fetchTimeout = true,
    userAgents = true,
    deviceHeaders = true,
    expiryNotifications = false,
    pingSettings = true,
)

/** Logcat is an Android-only log source. */
internal fun desktopLogsSettingsCapabilities() = LogsSettingsCapabilities(logcat = false)
