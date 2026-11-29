// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.SharedPreferences
import features.config.TrafficConfigState
import features.networkautomation.model.NetworkAutomationRule
import features.config.TrafficConfigCustomResourceFile

internal fun SharedPreferences.getStringList(key: String, defaultValue: List<String>): List<String> {
    return getString(key, null)?.let(StringListJson::decode) ?: defaultValue
}

internal fun SharedPreferences.Editor.putStringList(
    key: String,
    values: List<String>,
): SharedPreferences.Editor {
    return putString(key, StringListJson.encode(values))
}

internal fun SharedPreferences.getCustomResourceFileList(
    key: String,
    defaultValue: List<TrafficConfigCustomResourceFile>,
): List<TrafficConfigCustomResourceFile> {
    return getString(key, null)?.let(CustomResourceFileListJson::decode) ?: defaultValue
}

internal fun SharedPreferences.Editor.putCustomResourceFileList(
    key: String,
    values: List<TrafficConfigCustomResourceFile>,
): SharedPreferences.Editor {
    return putString(key, CustomResourceFileListJson.encode(values))
}

internal fun SharedPreferences.getTrafficConfigList(
    key: String,
    defaultValue: List<TrafficConfigState>,
): List<TrafficConfigState> {
    return getString(key, null)?.let(TrafficConfigListJson::decode) ?: defaultValue
}

internal fun SharedPreferences.Editor.putTrafficConfigList(
    key: String,
    values: List<TrafficConfigState>,
): SharedPreferences.Editor {
    return putString(key, TrafficConfigListJson.encode(values))
}

internal fun SharedPreferences.getNetworkAutomationRuleList(
    key: String,
    defaultValue: List<NetworkAutomationRule>,
): List<NetworkAutomationRule> {
    return getString(key, null)?.let(NetworkAutomationRuleListJson::decode) ?: defaultValue
}

internal fun SharedPreferences.Editor.putNetworkAutomationRuleList(
    key: String,
    values: List<NetworkAutomationRule>,
): SharedPreferences.Editor {
    return putString(key, NetworkAutomationRuleListJson.encode(values))
}
