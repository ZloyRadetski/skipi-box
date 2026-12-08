// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.resourcefiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.geo.formatGeoBytes
import app.skipi.ui.resources.settings_resource_storage_app_data
import app.skipi.ui.resources.settings_resource_storage_note
import app.skipi.ui.resources.settings_resource_storage_other
import app.skipi.ui.resources.settings_resource_storage_other_profiles
import app.skipi.ui.resources.settings_resource_storage_profile
import app.skipi.ui.resources.settings_resource_storage_shared
import app.skipi.ui.resources.settings_resource_storage_total
import app.skipi.ui.text.themedFontWeight
import app.skipi.ui.theme.SkipiTheme
import features.resources.ResourceStorageUsage
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** What the routing files take on the device: this profile, the other profiles, shared downloads, the rest. */
@Composable
internal fun ResourceStorageCard(usage: ResourceStorageUsage, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 6.dp),
        colors = CardDefaults.defaultColors(
            color = SkipiTheme.colors.surface,
            contentColor = SkipiTheme.colors.onSurface,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            StorageRow(stringResource(Res.string.settings_resource_storage_profile), usage.profileBytes)
            StorageRow(stringResource(Res.string.settings_resource_storage_other_profiles), usage.otherProfilesBytes)
            StorageRow(stringResource(Res.string.settings_resource_storage_shared), usage.sharedGeoBytes)
            StorageRow(stringResource(Res.string.settings_resource_storage_other), usage.otherBytes)
            Spacer(modifier = Modifier.height(6.dp))
            StorageRow(stringResource(Res.string.settings_resource_storage_total), usage.totalBytes, bold = true)
            if (usage.appDataBytes > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                StorageRow(stringResource(Res.string.settings_resource_storage_app_data), usage.appDataBytes, bold = true)
                usage.appFolders.forEach { folder -> StorageRow(folder.path, folder.bytes) }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(Res.string.settings_resource_storage_note),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun StorageRow(label: String, bytes: Long, bold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val weight = themedFontWeight(if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(text = label, fontSize = 14.sp, fontWeight = weight, modifier = Modifier.weight(1f))
        Text(text = formatGeoBytes(bytes), fontSize = 14.sp, fontWeight = weight)
    }
}
