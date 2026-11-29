// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package system

data class InstalledPackageInfo(
    val packageName: String,
    val appLabel: String,
    val isSystem: Boolean,
    val uid: Int,
)

data class AndroidUser(
    val id: Int,
    val name: String,
)
