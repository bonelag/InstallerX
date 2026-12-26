// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 InstallerX Revived contributors
package com.rosan.installer.ui.feature.settings.apps

import androidx.compose.runtime.Immutable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppsTab {
    USER,
    SYSTEM,
}

enum class AppsSortType {
    Label,
    PackageName,
    FirstInstallTime,
    LastUpdateTime,
    FileSize,
}

@Immutable
data class InstalledAppSummary(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val splitPaths: List<String>,
    val fileSizeBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isSystemApp: Boolean,
    val uid: Int,
    val targetSdk: Int,
    val minSdk: Int,
    val dataDir: String,
    val externalDataDir: String,
)

@Immutable
data class InstalledAppDetail(
    val summary: InstalledAppSummary,
    val signatureSchemes: String,
    val signatureSha256: String?,
    val canLaunch: Boolean,
)

@Immutable
data class AppsViewState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val selectedTab: AppsTab = AppsTab.USER,
    val searchQuery: String = "",
    val sortType: AppsSortType = AppsSortType.LastUpdateTime,
    val sortDescending: Boolean = true,
    val userAppsCount: Int = 0,
    val systemAppsCount: Int = 0,
    val displayedApps: List<InstalledAppSummary> = emptyList(),
    val selectedApp: InstalledAppDetail? = null,
    val isLoadingDetail: Boolean = false,
    val isExtracting: Boolean = false,
)

fun formatSdkVersion(sdk: Int): String {
    val androidVersion = when (sdk) {
        1 -> "1.0"
        2 -> "1.1"
        3 -> "1.5"
        4 -> "1.6"
        5 -> "2.0"
        6 -> "2.0.1"
        7 -> "2.1"
        8 -> "2.2"
        9 -> "2.3"
        10 -> "2.3.3"
        11 -> "3.0"
        12 -> "3.1"
        13 -> "3.2"
        14 -> "4.0"
        15 -> "4.0.3"
        16 -> "4.1"
        17 -> "4.2"
        18 -> "4.3"
        19 -> "4.4"
        20 -> "4.4W"
        21 -> "5.0"
        22 -> "5.1"
        23 -> "6.0"
        24 -> "7.0"
        25 -> "7.1"
        26 -> "8.0"
        27 -> "8.1"
        28 -> "9"
        29 -> "10"
        30 -> "11"
        31 -> "12"
        32 -> "12L"
        33 -> "13"
        34 -> "14"
        35 -> "15"
        36 -> "16"
        37 -> "17"
        else -> null
    }
    return if (androidVersion != null) {
        "Android $androidVersion (API $sdk)"
    } else {
        "API $sdk"
    }
}

fun formatAppTimestamp(millis: Long): String {
    if (millis <= 0L) return "-"
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    return formatter.format(Date(millis))
}
