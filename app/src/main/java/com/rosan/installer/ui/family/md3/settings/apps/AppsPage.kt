// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 InstallerX Revived contributors
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.rosan.installer.ui.family.md3.settings.apps

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rosan.installer.R
import com.rosan.installer.ui.activity.InstallerActivity
import com.rosan.installer.ui.core.icons.AppIcons
import com.rosan.installer.ui.core.theme.bottomShape
import com.rosan.installer.ui.core.theme.middleShape
import com.rosan.installer.ui.core.theme.singleShape
import com.rosan.installer.ui.core.theme.topShape
import com.rosan.installer.ui.feature.settings.apps.AppsFastScrollbar
import com.rosan.installer.ui.feature.settings.apps.AppsSortType
import com.rosan.installer.ui.feature.settings.apps.AppsTab
import com.rosan.installer.ui.feature.settings.apps.AppsViewModel
import com.rosan.installer.ui.feature.settings.apps.InstalledAppDetail
import com.rosan.installer.ui.feature.settings.apps.InstalledAppSummary
import com.rosan.installer.ui.feature.settings.apps.formatAppTimestamp
import com.rosan.installer.ui.feature.settings.apps.formatSdkVersion
import com.rosan.installer.ui.md3.theme.getMaterial3AppBarColor
import com.rosan.installer.ui.md3.theme.installerMaterial3BlurEffect
import com.rosan.installer.ui.md3.theme.rememberMaterial3BlurBackdrop
import com.rosan.installer.ui.md3.widgets.menu.GroupedDropdownMenuPopup
import com.rosan.installer.ui.md3.widgets.snackbar.SwipeableSnackbarHost
import com.rosan.installer.ui.util.OnLifecycleEvent
import com.rosan.installer.ui.util.formatSize
import com.rosan.installer.util.toast
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.blur.layerBackdrop

@Composable
fun AppsPage(
    useBlur: Boolean,
    title: String,
    outerPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: AppsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val snackBarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val backdrop = rememberMaterial3BlurBackdrop(useBlur)
    var searchExpanded by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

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

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            Column(modifier = Modifier.installerMaterial3BlurEffect(backdrop)) {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = backdrop.getMaterial3AppBarColor(),
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        scrolledContainerColor = backdrop.getMaterial3AppBarColor(),
                    ),
                    title = {
                        AnimatedContent(targetState = searchExpanded, label = "apps_search_toggle") { expanded ->
                            if (!expanded) {
                                Text(
                                    text = title,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            } else {
                                val focusRequester = remember { FocusRequester() }
                                OutlinedTextField(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester),
                                    value = state.searchQuery,
                                    onValueChange = viewModel::updateSearchQuery,
                                    singleLine = true,
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.apps_search_hint),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = AppIcons.Search,
                                            contentDescription = stringResource(R.string.search),
                                        )
                                    },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                searchExpanded = false
                                                viewModel.updateSearchQuery("")
                                            },
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Close,
                                                contentDescription = stringResource(R.string.close),
                                            )
                                        }
                                    },
                                    textStyle = MaterialTheme.typography.titleMedium,
                                )
                                SideEffect {
                                    focusRequester.requestFocus()
                                }
                            }
                        }
                    },
                    actions = {
                        AnimatedVisibility(visible = !searchExpanded) {
                            IconButton(onClick = { searchExpanded = true }) {
                                Icon(
                                    imageVector = AppIcons.Search,
                                    contentDescription = stringResource(R.string.search),
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    imageVector = AppIcons.MoreVert,
                                    contentDescription = stringResource(R.string.sort),
                                )
                            }
                            GroupedDropdownMenuPopup(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                                groupSizes = listOf(5, 1),
                            ) { groupIndex, itemIndex, shape, dismissItem ->
                                if (groupIndex == 0) {
                                    val (sortType, labelRes) = when (itemIndex) {
                                        0 -> AppsSortType.LastUpdateTime to R.string.sort_by_update_time
                                        1 -> AppsSortType.FirstInstallTime to R.string.sort_by_install_time
                                        2 -> AppsSortType.Label to R.string.sort_by_label
                                        3 -> AppsSortType.PackageName to R.string.sort_by_package_name
                                        else -> AppsSortType.FileSize to R.string.sort_by_size
                                    }
                                    val selected = state.sortType == sortType
                                    CheckableDropdownMenuItem(
                                        checked = selected,
                                        onCheckedChange = {
                                            dismissItem()
                                            viewModel.setSortType(sortType)
                                        },
                                        text = { Text(stringResource(labelRes)) },
                                        trailingContent = if (selected) {
                                            { Icon(imageVector = AppIcons.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        shapes = shape,
                                    )
                                } else {
                                    CheckableDropdownMenuItem(
                                        checked = state.sortDescending,
                                        onCheckedChange = {
                                            dismissItem()
                                            viewModel.setSortDescending(it)
                                        },
                                        text = { Text(stringResource(R.string.sort_by_reverse_order)) },
                                        trailingContent = if (state.sortDescending) {
                                            { Icon(imageVector = AppIcons.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        shapes = shape,
                                    )
                                }
                            }
                        }
                    },
                )
                PrimaryTabRow(
                    selectedTabIndex = if (state.selectedTab == AppsTab.USER) 0 else 1,
                    containerColor = backdrop.getMaterial3AppBarColor(),
                ) {
                    Tab(
                        selected = state.selectedTab == AppsTab.USER,
                        onClick = { viewModel.selectTab(AppsTab.USER) },
                        text = {
                            Text(
                                text = "${stringResource(R.string.apps_tab_user)} (${state.userAppsCount})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                    Tab(
                        selected = state.selectedTab == AppsTab.SYSTEM,
                        onClick = { viewModel.selectTab(AppsTab.SYSTEM) },
                        text = {
                            Text(
                                text = "${stringResource(R.string.apps_tab_system)} (${state.systemAppsCount})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        },
        snackbarHost = {
            SwipeableSnackbarHost(
                hostState = snackBarHostState,
                snackbar = { SnackbarHost(hostState = snackBarHostState) },
                modifier = Modifier.padding(bottom = outerPadding.calculateBottomPadding()),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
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
                        ContainedLoadingIndicator(
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        )
                        Text(
                            text = stringResource(R.string.loading),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }
            } else {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = { viewModel.loadApps(refresh = true) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding()),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier),
                            contentPadding = PaddingValues(
                                start = innerPadding.calculateStartPadding(layoutDirection) +
                                    outerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                                top = 12.dp,
                                end = innerPadding.calculateEndPadding(layoutDirection) +
                                    outerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                                bottom = outerPadding.calculateBottomPadding() + 16.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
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
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = state.displayedApps,
                                    key = { _, app -> app.packageName },
                                    contentType = { _, _ -> "installed_app" },
                                ) { index, app ->
                                    val shape = when {
                                        state.displayedApps.size == 1 -> singleShape
                                        index == 0 -> topShape
                                        index == state.displayedApps.lastIndex -> bottomShape
                                        else -> middleShape
                                    }
                                    val icon by produceState<ImageBitmap?>(
                                        initialValue = viewModel.peekIcon(app),
                                        key1 = app.packageName,
                                        key2 = app.lastUpdateTime,
                                    ) {
                                        value = viewModel.loadIcon(app)
                                    }
                                    Material3AppItemCard(
                                        app = app,
                                        icon = icon,
                                        shape = shape,
                                        onClick = { viewModel.selectApp(app) },
                                    )
                                }
                            }
                        }

                        AppsFastScrollbar(
                            listState = listState,
                            itemCount = state.displayedApps.size,
                            contentPadding = PaddingValues(
                                top = 8.dp,
                                bottom = outerPadding.calculateBottomPadding() + 16.dp,
                            ),
                            thumbColor = MaterialTheme.colorScheme.outline,
                            activeThumbColor = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            bubbleContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            bubbleContentColor = MaterialTheme.colorScheme.onSurface,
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

    state.selectedApp?.let { detail ->
        val icon by produceState<ImageBitmap?>(
            initialValue = viewModel.peekIcon(detail.summary),
            key1 = detail.summary.packageName,
            key2 = detail.summary.lastUpdateTime,
        ) {
            value = viewModel.loadIcon(detail.summary)
        }
        Material3AppDetailDialog(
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
            onCopy = { _, value ->
                context.toast(R.string.copied_format, value)
            },
        )
    }
}

@Composable
private fun Material3AppItemCard(
    app: InstalledAppSummary,
    icon: ImageBitmap?,
    shape: Shape,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
        shape = shape,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${app.versionName}   ${app.fileSizeBytes.formatSize()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Material3AppDetailDialog(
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

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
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
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = app.versionName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    item { Material3InfoRow(stringResource(R.string.app_info_package_name), app.packageName, onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_version_code), app.versionCode.toString(), onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_file_size), sizeText, onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_signature), detail.signatureSchemes, onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_target_sdk), formatSdkVersion(app.targetSdk), onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_min_sdk), formatSdkVersion(app.minSdk), onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_data_dir_1), app.dataDir, onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_data_dir_2), app.externalDataDir, onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_apk_path), app.apkPath, onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_first_install), formatAppTimestamp(app.firstInstallTime), onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_last_update), formatAppTimestamp(app.lastUpdateTime), onCopy) }
                    item { Material3InfoRow(stringResource(R.string.app_info_uid), app.uid.toString(), onCopy) }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        TextButton(onClick = { showMoreMenu = true }) {
                            Text(stringResource(R.string.app_info_more))
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
                            if (detail.canLaunch) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.app_info_launch)) },
                                    onClick = {
                                        showMoreMenu = false
                                        onLaunch()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.app_info_details)) },
                                onClick = {
                                    showMoreMenu = false
                                    onDetails()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.app_info_uninstall),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onUninstall()
                                },
                            )
                        }
                    }
                    FilledTonalButton(
                        enabled = !isExtracting,
                        onClick = onExtract,
                    ) {
                        Text(
                            stringResource(
                                if (isExtracting) R.string.app_info_extracting else R.string.app_info_extract_apk,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Material3InfoRow(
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
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(120.dp),
            maxLines = 2,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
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
