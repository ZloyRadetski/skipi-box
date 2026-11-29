// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.SharedPreferences
import features.settings.servicecontrol.ServiceControlSchedule
import features.settings.servicecontrol.ServiceControlSettings
import features.settings.servicecontrol.ServiceControlWifi
import features.settings.servicecontrol.ServiceControlWifiRule
import features.settings.servicecontrol.normalizeServiceControlSettings

internal fun SharedPreferences.getServiceControl(
    defaults: ServiceControlSettings,
): ServiceControlSettings = normalizeServiceControlSettings(
    ServiceControlSettings(
        enabled = getBoolean(KeyServiceControlEnabled, defaults.enabled),
        schedule = ServiceControlSchedule(
            enabled = getBoolean(KeyServiceControlScheduleEnabled, defaults.schedule.enabled),
            startCron = getString(KeyServiceControlScheduleStartCron, defaults.schedule.startCron)
                ?: defaults.schedule.startCron,
            stopCron = getString(KeyServiceControlScheduleStopCron, defaults.schedule.stopCron)
                ?: defaults.schedule.stopCron,
        ),
        wifi = ServiceControlWifi(
            enabled = getBoolean(KeyServiceControlWifiEnabled, defaults.wifi.enabled),
            connectStart = getServiceControlWifiRule(
                defaults.wifi.connectStart,
                KeyServiceControlWifiConnectStartEnabled,
                KeyServiceControlWifiConnectStartSsids,
                KeyServiceControlWifiConnectStartBssids,
            ),
            connectStop = getServiceControlWifiRule(
                defaults.wifi.connectStop,
                KeyServiceControlWifiConnectStopEnabled,
                KeyServiceControlWifiConnectStopSsids,
                KeyServiceControlWifiConnectStopBssids,
            ),
            disconnectStart = getServiceControlWifiRule(
                defaults.wifi.disconnectStart,
                KeyServiceControlWifiDisconnectStartEnabled,
                KeyServiceControlWifiDisconnectStartSsids,
                KeyServiceControlWifiDisconnectStartBssids,
            ),
            disconnectStop = getServiceControlWifiRule(
                defaults.wifi.disconnectStop,
                KeyServiceControlWifiDisconnectStopEnabled,
                KeyServiceControlWifiDisconnectStopSsids,
                KeyServiceControlWifiDisconnectStopBssids,
            ),
        ),
    ),
)

private fun SharedPreferences.getServiceControlWifiRule(
    defaults: ServiceControlWifiRule,
    enabledKey: String,
    ssidsKey: String,
    bssidsKey: String,
): ServiceControlWifiRule = ServiceControlWifiRule(
    enabled = getBoolean(enabledKey, defaults.enabled),
    ssids = getStringList(ssidsKey, defaults.ssids),
    bssids = getStringList(bssidsKey, defaults.bssids),
)

internal fun SharedPreferences.Editor.putServiceControl(
    value: ServiceControlSettings,
): SharedPreferences.Editor =
    putBoolean(KeyServiceControlEnabled, value.enabled)
        .putBoolean(KeyServiceControlScheduleEnabled, value.schedule.enabled)
        .putString(KeyServiceControlScheduleStartCron, value.schedule.startCron)
        .putString(KeyServiceControlScheduleStopCron, value.schedule.stopCron)
        .putBoolean(KeyServiceControlWifiEnabled, value.wifi.enabled)
        .putServiceControlWifiRule(
            value.wifi.connectStart,
            KeyServiceControlWifiConnectStartEnabled,
            KeyServiceControlWifiConnectStartSsids,
            KeyServiceControlWifiConnectStartBssids,
        )
        .putServiceControlWifiRule(
            value.wifi.connectStop,
            KeyServiceControlWifiConnectStopEnabled,
            KeyServiceControlWifiConnectStopSsids,
            KeyServiceControlWifiConnectStopBssids,
        )
        .putServiceControlWifiRule(
            value.wifi.disconnectStart,
            KeyServiceControlWifiDisconnectStartEnabled,
            KeyServiceControlWifiDisconnectStartSsids,
            KeyServiceControlWifiDisconnectStartBssids,
        )
        .putServiceControlWifiRule(
            value.wifi.disconnectStop,
            KeyServiceControlWifiDisconnectStopEnabled,
            KeyServiceControlWifiDisconnectStopSsids,
            KeyServiceControlWifiDisconnectStopBssids,
        )

private fun SharedPreferences.Editor.putServiceControlWifiRule(
    value: ServiceControlWifiRule,
    enabledKey: String,
    ssidsKey: String,
    bssidsKey: String,
): SharedPreferences.Editor =
    putBoolean(enabledKey, value.enabled)
        .putStringList(ssidsKey, value.ssids)
        .putStringList(bssidsKey, value.bssids)
