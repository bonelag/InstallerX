// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 InstallerX Revived contributors
package com.rosan.installer.ui.family.miuix.settings.apps

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rosan.installer.R
import com.rosan.installer.ui.activity.InstallerActivity
import com.rosan.installer.ui.core.icons.AppIcons
import com.rosan.installer.ui.family.miuix.widgets.InstallerMiuixTopAppBar
import com.rosan.installer.ui.family.miuix.widgets.InstallerMiuixTopBarIconButton
import com.rosan.installer.ui.family.miuix.widgets.installerMiuixTopBarScroll
import com.rosan.installer.ui.feature.settings.apps.AppsFastScrollbar
import com.rosan.installer.ui.feature.settings.apps.AppsSortType
import com.rosan.installer.ui.feature.settings.apps.AppsTab
import com.rosan.installer.ui.feature.settings.apps.AppsViewModel
import com.rosan.installer.ui.feature.settings.apps.InstalledAppDetail
import com.rosan.installer.ui.feature.settings.apps.InstalledAppSummary
import com.rosan.installer.ui.feature.settings.apps.formatAppTimestamp
import com.rosan.installer.ui.feature.settings.apps.formatSdkVersion
import com.rosan.installer.ui.miuix.icons.AppMiuixIcons
import com.rosan.installer.ui.miuix.theme.rememberMiuixBlurBackdrop
import com.rosan.installer.ui.miuix.widgets.InstallerMiuixBackdropSurface
import com.rosan.installer.ui.miuix.widgets.rememberMiuixPopupBackdropActive
import com.rosan.installer.ui.theme.InstallerTheme
import com.rosan.installer.ui.util.OnLifecycleEvent
import com.rosan.installer.ui.util.formatSize
import com.rosan.installer.util.toast
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun MiuixAppsPage(
    enableBlur: Boolean,
    useOs4: Boolean = false,
    title: String,
    outerPadding: PaddingValues,
    snackbarHostState: SnackbarHostState,
    viewModel: AppsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val isContentScrolled by remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val layoutDirection = LocalLayoutDirection.current
    val topBarBackdrop = rememberMiuixBlurBackdrop(enableBlur)
    val menuBackdrop = rememberMiuixBlurBackdrop(useOs4 && enableBlur)
    val sortMenuAnchor = rememberGlassPopupAnchor()
    var showSortMenu by remember { mutableStateOf(false) }
    val sortMenuActive = rememberMiuixPopupBackdropActive(showSortMenu)
    var searchExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { message ->
            context.toast(message)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.shareEvents.collect { event ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = event.mimeType
                putExtra(Intent.EXTRA_STREAM, event.uri)
                clipData = ClipData.newRawUri(null, event.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val activity = context.findHostActivity()
            val chooser = Intent.createChooser(shareIntent, null).apply {
                clipData = ClipData.newRawUri(null, event.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    putExtra(
                        Intent.EXTRA_EXCLUDE_COMPONENTS,
                        arrayOf(
                            ComponentName(context, InstallerActivity::class.java),
                            ComponentName(context, "${context.packageName}.InstallStart"),
                        ),
                    )
                }
                if (activity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(chooser) }
                .onFailure { context.toast(R.string.app_info_share_failed) }
        }
    }

    OnLifecycleEvent(event = Lifecycle.Event.ON_RESUME) {
        if (!state.isLoading) {
            viewModel.loadApps(refresh = false)
        }
    }

    val sortByLabel = stringResource(R.string.sort_by_label)
    val sortByPkg = stringResource(R.string.sort_by_package_name)
    val sortByInstall = stringResource(R.string.sort_by_install_time)
    val sortByUpdate = stringResource(R.string.sort_by_update_time)
    val sortBySize = stringResource(R.string.sort_by_size)
    val sortReverse = stringResource(R.string.sort_by_reverse_order)

    val sortEntries = remember(
        state.sortType,
        state.sortDescending,
        sortByLabel,
        sortByPkg,
        sortByInstall,
        sortByUpdate,
        sortBySize,
        sortReverse,
    ) {
        listOf(
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = sortByUpdate,
                        selected = state.sortType == AppsSortType.LastUpdateTime,
                        onClick = { viewModel.setSortType(AppsSortType.LastUpdateTime) },
                    ),
                    DropdownItem(
                        text = sortByInstall,
                        selected = state.sortType == AppsSortType.FirstInstallTime,
                        onClick = { viewModel.setSortType(AppsSortType.FirstInstallTime) },
                    ),
                    DropdownItem(
                        text = sortByLabel,
                        selected = state.sortType == AppsSortType.Label,
                        onClick = { viewModel.setSortType(AppsSortType.Label) },
                    ),
                    DropdownItem(
                        text = sortByPkg,
                        selected = state.sortType == AppsSortType.PackageName,
                        onClick = { viewModel.setSortType(AppsSortType.PackageName) },
                    ),
                    DropdownItem(
                        text = sortBySize,
                        selected = state.sortType == AppsSortType.FileSize,
                        onClick = { viewModel.setSortType(AppsSortType.FileSize) },
                    ),
                ),
            ),
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = sortReverse,
                        selected = state.sortDescending,
                        onClick = { viewModel.setSortDescending(!state.sortDescending) },
                    ),
                ),
            ),
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(if (menuBackdrop != null && sortMenuActive) Modifier.layerBackdrop(menuBackdrop) else Modifier),
            topBar = {
                InstallerMiuixTopAppBar(
                    useOs4 = useOs4,
                    backdrop = topBarBackdrop,
                    isContentScrolled = isContentScrolled,
                    title = title,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        if (useOs4) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                InstallerMiuixTopBarIconButton(
                                    onClick = {
                                        searchExpanded = !searchExpanded
                                        if (!searchExpanded) viewModel.updateSearchQuery("")
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (searchExpanded) {
                                            MiuixIcons.Symbol.Close1.toImageVector()
                                        } else {
                                            MiuixIcons.Symbol.Search.toImageVector()
                                        },
                                        contentDescription = stringResource(R.string.search),
                                        modifier = Modifier.size(22.dp),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                                InstallerMiuixTopBarIconButton(
                                    onClick = { showSortMenu = !showSortMenu },
                                    modifier = Modifier.glassPopupAnchor(
                                        anchor = sortMenuAnchor,
                                        cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                                        floating = isContentScrolled,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Tune.toImageVector(),
                                        contentDescription = stringResource(R.string.sort),
                                        modifier = Modifier
                                            .size(22.dp)
                                            .glassPopupAnchorContent(sortMenuAnchor),
                                        tint = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    searchExpanded = !searchExpanded
                                    if (!searchExpanded) viewModel.updateSearchQuery("")
                                },
                            ) {
                                Icon(
                                    imageVector = if (searchExpanded) {
                                        AppMiuixIcons.Close
                                    } else {
                                        MiuixIcons.Symbol.Search.toImageVector()
                                    },
                                    contentDescription = stringResource(R.string.search),
                                )
                            }
                            OverlayIconDropdownMenu(
                                entries = sortEntries,
                                collapseOnSelection = false,
                            ) {
                                Icon(
                                    imageVector = AppMiuixIcons.Tune,
                                    contentDescription = stringResource(R.string.sort),
                                )
                            }
                        }
                    },
                    bottomContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AnimatedVisibility(visible = searchExpanded) {
                                InputField(
                                    modifier = Modifier.fillMaxWidth(),
                                    query = state.searchQuery,
                                    onQueryChange = viewModel::updateSearchQuery,
                                    label = stringResource(R.string.apps_search_hint),
                                    expanded = false,
                                    onExpandedChange = {},
                                    onSearch = {},
                                )
                            }
                            MiuixAppsSegmentedTabs(
                                selectedTab = state.selectedTab,
                                userCount = state.userAppsCount,
                                systemCount = state.systemAppsCount,
                                onSelectTab = viewModel::selectTab,
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            InstallerMiuixBackdropSurface(
                backdrop = topBarBackdrop,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.isLoading && state.displayedApps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = innerPadding.calculateTopPadding(),
                                bottom = outerPadding.calculateBottomPadding(),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            InfiniteProgressIndicator()
                            Text(
                                text = stringResource(R.string.loading),
                                style = MiuixTheme.textStyles.main,
                            )
                        }
                    }
                } else {
                    PullToRefresh(
                        isRefreshing = state.isRefreshing,
                        onRefresh = { viewModel.loadApps(refresh = true) },
                        modifier = Modifier.fillMaxSize(),
                        topAppBarScrollBehavior = scrollBehavior,
                        contentPadding = innerPadding,
                        refreshTexts = listOf(
                            stringResource(R.string.pull_to_refresh_hint1),
                            stringResource(R.string.pull_to_refresh_hint2),
                            stringResource(R.string.pull_to_refresh_hint3),
                            stringResource(R.string.pull_to_refresh_hint4),
                        ),
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (useOs4) Modifier.scrollEndHaptic() else Modifier)
                                    .installerMiuixTopBarScroll(scrollBehavior),
                                contentPadding = PaddingValues(
                                    start = innerPadding.calculateStartPadding(layoutDirection) +
                                        outerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                                    top = innerPadding.calculateTopPadding() + 8.dp,
                                    end = innerPadding.calculateEndPadding(layoutDirection) +
                                        outerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                                    bottom = outerPadding.calculateBottomPadding() + 16.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                overscrollEffect = null,
                            ) {
                                if (state.displayedApps.isEmpty()) {
                                    item(key = "empty") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 64.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = stringResource(R.string.apps_empty),
                                                style = MiuixTheme.textStyles.subtitle,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                    }
                                } else {
                                    items(
                                        items = state.displayedApps,
                                        key = { it.packageName },
                                        contentType = { "installed_app" },
                                    ) { app ->
                                        val icon by produceState<ImageBitmap?>(
                                            initialValue = viewModel.peekIcon(app),
                                            key1 = app.packageName,
                                            key2 = app.lastUpdateTime,
                                        ) {
                                            value = viewModel.loadIcon(app)
                                        }
                                        MiuixAppItemCard(
                                            app = app,
                                            icon = icon,
                                            onClick = { viewModel.selectApp(app) },
                                        )
                                    }
                                }
                            }

                            AppsFastScrollbar(
                                listState = listState,
                                itemCount = state.displayedApps.size,
                                contentPadding = PaddingValues(
                                    top = innerPadding.calculateTopPadding() + 8.dp,
                                    bottom = outerPadding.calculateBottomPadding() + 16.dp,
                                ),
                                thumbColor = if (InstallerTheme.isDark) Color(0xFFA8A8B0) else Color(0xFF787880),
                                activeThumbColor = MiuixTheme.colorScheme.primary,
                                trackColor = if (InstallerTheme.isDark) Color(0xFF3A3A3C) else Color(0xFFDCDCE0),
                                bubbleContainerColor = MiuixTheme.colorScheme.surfaceContainerHighest,
                                bubbleContentColor = MiuixTheme.colorScheme.onSurface,
                                indicatorTextForIndex = { index ->
                                    val app = state.displayedApps.getOrNull(index)
                                    when (state.sortType) {
                                        AppsSortType.Label -> app?.label?.firstOrNull()?.uppercaseChar()?.toString()
                                            ?: "${index + 1}/${state.displayedApps.size}"
                                        AppsSortType.PackageName -> app?.packageName?.firstOrNull()?.uppercaseChar()?.toString()
                                            ?: "${index + 1}/${state.displayedApps.size}"
                                        else -> "${index + 1} / ${state.displayedApps.size}"
                                    }
                                },
                                modifier = Modifier.align(Alignment.CenterEnd),
                            )
                        }
                    }
                }
            }
        }

        if (useOs4) {
            GlassIconDropdownMenu(
                show = showSortMenu,
                onDismissRequest = { showSortMenu = false },
                anchor = sortMenuAnchor,
                anchorContent = {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Tune.toImageVector(),
                        contentDescription = stringResource(R.string.sort),
                        modifier = Modifier.size(22.dp),
                        tint = MiuixTheme.colorScheme.onSurface,
                    )
                },
                entries = sortEntries,
                backdrop = menuBackdrop,
                visuals = GlassPopupDefaults.visuals(style = GlassDefaults.style(InstallerTheme.isDark)),
                collapseOnSelection = false,
            )
        }
    }

    state.selectedApp?.let { detail ->
        val icon by produceState<ImageBitmap?>(
            initialValue = viewModel.peekIcon(detail.summary),
            key1 = detail.summary.packageName,
            key2 = detail.summary.lastUpdateTime,
        ) {
            value = viewModel.loadIcon(detail.summary)
        }
        MiuixAppDetailDialog(
            detail = detail,
            icon = icon,
            isExtracting = state.isExtracting,
            onDismiss = { viewModel.dismissDetail() },
            onLaunch = {
                viewModel.dismissDetail()
                viewModel.launchApp(detail.summary.packageName)
            },
            onDetails = {
                viewModel.dismissDetail()
                viewModel.openAppDetails(detail.summary.packageName)
            },
            onUninstall = {
                viewModel.dismissDetail()
                viewModel.uninstallApp(detail.summary.packageName)
            },
            onExtract = {
                viewModel.extractApk(detail)
            },
            onShare = {
                viewModel.shareApk(detail)
            },
            onCopy = { label, value ->
                context.toast(R.string.copied_format, value)
            },
        )
    }
}

@Composable
private fun MiuixAppsSegmentedTabs(
    selectedTab: AppsTab,
    userCount: Int,
    systemCount: Int,
    onSelectTab: (AppsTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MiuixAppsTabPill(
            text = "${stringResource(R.string.apps_tab_user)} ($userCount)",
            selected = selectedTab == AppsTab.USER,
            onClick = { onSelectTab(AppsTab.USER) },
            modifier = Modifier.weight(1f),
        )
        MiuixAppsTabPill(
            text = "${stringResource(R.string.apps_tab_system)} ($systemCount)",
            selected = selectedTab == AppsTab.SYSTEM,
            onClick = { onSelectTab(AppsTab.SYSTEM) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MiuixAppsTabPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MiuixTheme.colorScheme.surface else Color.Transparent,
        label = "miuix_tab_bg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        label = "miuix_tab_text",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MiuixAppItemCard(
    app: InstalledAppSummary,
    icon: ImageBitmap?,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = app.label,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = AppIcons.Android,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = app.label,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${app.versionName}   ${app.fileSizeBytes.formatSize()}",
                    fontSize = 12.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MiuixAppDetailDialog(
    detail: InstalledAppDetail,
    icon: ImageBitmap?,
    isExtracting: Boolean,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onDetails: () -> Unit,
    onUninstall: () -> Unit,
    onExtract: () -> Unit,
    onShare: () -> Unit,
    onCopy: (String, String) -> Unit,
) {
    val app = detail.summary
    var showMoreMenu by remember { mutableStateOf(false) }

    val sizeText = if (app.splitPaths.isNotEmpty()) {
        stringResource(R.string.app_info_splits_suffix, app.fileSizeBytes.formatSize(), app.splitPaths.size)
    } else {
        app.fileSizeBytes.formatSize()
    }

    WindowDialog(
        show = true,
        onDismissRequest = onDismiss,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header matching MT Manager style
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f))
                            .clickable(onClick = onShare),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (icon != null) {
                            Image(
                                bitmap = icon,
                                contentDescription = app.label,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.Android,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = app.label,
                            style = MiuixTheme.textStyles.title3,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = app.versionName,
                            style = MiuixTheme.textStyles.subtitle,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Scrollable info rows
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item { MiuixInfoRow(stringResource(R.string.app_info_package_name), app.packageName, onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_version_code), app.versionCode.toString(), onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_file_size), sizeText, onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_signature), detail.signatureSchemes, onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_target_sdk), formatSdkVersion(app.targetSdk), onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_min_sdk), formatSdkVersion(app.minSdk), onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_data_dir_1), app.dataDir, onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_data_dir_2), app.externalDataDir, onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_apk_path), app.apkPath, onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_first_install), formatAppTimestamp(app.firstInstallTime), onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_last_update), formatAppTimestamp(app.lastUpdateTime), onCopy) }
                    item { MiuixInfoRow(stringResource(R.string.app_info_uid), app.uid.toString(), onCopy) }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Bottom action row matching MT Manager ("MORE" menu + "EXTRACT APK")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            text = stringResource(R.string.app_info_more),
                            onClick = { showMoreMenu = true },
                        )
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            shape = RoundedCornerShape(14.dp),
                            containerColor = MiuixTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            if (detail.canLaunch) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.app_info_launch),
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        onLaunch()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.app_info_details),
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onDetails()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.app_info_uninstall),
                                        color = MiuixTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onUninstall()
                                },
                            )
                        }
                    }
                    TextButton(
                        modifier = Modifier.weight(1.3f),
                        enabled = !isExtracting,
                        text = stringResource(
                            if (isExtracting) R.string.app_info_extracting else R.string.app_info_extract_apk,
                        ),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onExtract,
                    )
                }
            }
        },
    )
}

@Composable
private fun MiuixInfoRow(
    label: String,
    value: String,
    onCopy: (String, String) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                scope.launch {
                    clipboard.setClipEntry(ClipData.newPlainText(label, value).toClipEntry())
                }
                onCopy(label, value)
            }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.width(122.dp),
            maxLines = 2,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
