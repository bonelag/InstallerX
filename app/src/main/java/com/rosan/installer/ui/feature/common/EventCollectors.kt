// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 InstallerX Revived contributors
package com.rosan.installer.ui.feature.common

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.rosan.installer.BuildConfig
import com.rosan.installer.R
import com.rosan.installer.domain.engine.model.source.DataEntity
import com.rosan.installer.ui.activity.InstallerActivity
import com.rosan.installer.ui.feature.installer.InstallerViewEvent
import com.rosan.installer.ui.feature.installer.InstallerViewModel
import com.rosan.installer.ui.feature.settings.config.all.AllViewAction
import com.rosan.installer.ui.feature.settings.config.all.AllViewEvent
import com.rosan.installer.ui.feature.settings.config.all.AllViewModel
import com.rosan.installer.ui.feature.settings.preferred.about.AboutEvent
import com.rosan.installer.ui.feature.settings.preferred.about.AboutViewModel
import com.rosan.installer.ui.navigation.Navigator
import com.rosan.installer.ui.navigation.Route
import com.rosan.installer.util.getErrorMessage
import com.rosan.installer.util.toast
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

@Composable
fun LogEventCollector(viewModel: AboutViewModel) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is AboutEvent.OpenLogShare -> {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(intent, "Share Log")
                    context.startActivity(chooser)
                }

                is AboutEvent.ShareLogFailed -> context.toast(event.error)

                else -> Unit
            }
        }
    }
}

@Composable
fun AllViewEventCollector(
    viewModel: AllViewModel,
    navigator: Navigator,
    onShowSnackbar: suspend (message: String, actionLabel: String) -> Boolean,
) {
    val deleteSuccessString = stringResource(id = R.string.delete_success)
    val restoreString = stringResource(id = R.string.restore)

    LaunchedEffect(viewModel, navigator) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is AllViewEvent.DeletedConfig -> {
                    // Trigger the UI-specific snackbar and check if action was clicked
                    val actionPerformed = onShowSnackbar(deleteSuccessString, restoreString)
                    if (actionPerformed) {
                        viewModel.dispatch(
                            AllViewAction.RestoreDataConfig(snapshot = event.snapshot),
                        )
                    }
                }

                is AllViewEvent.NavigateToEditConfig -> {
                    navigator.push(Route.EditConfig(event.id))
                }

                is AllViewEvent.NavigateToApplyConfig -> {
                    navigator.push(Route.ApplyConfig(event.id))
                }
            }
        }
    }
}

@Composable
fun InstallerEventCollector(viewModel: InstallerViewModel) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.uiEvents.collect { event ->
            when (event) {
                is InstallerViewEvent.ShowToast -> context.toast(event.message)

                is InstallerViewEvent.ShowToastRes -> context.toast(event.messageResId)

                is InstallerViewEvent.ShowErrorToast -> context.toast(event.error.getErrorMessage(context))

                is InstallerViewEvent.ShareFile -> {
                    try {
                        val shareUri = resolveShareableUri(context, event)
                        if (shareUri == null) {
                            context.toast("Failed to share file")
                            return@collect
                        }

                        val activity = context.findActivity()
                        (activity as? InstallerActivity)?.suppressNextStopBackgroundForShare()

                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = event.mimeType
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            clipData = ClipData.newRawUri(null, shareUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }

                        val chooser = Intent.createChooser(shareIntent, null).apply {
                            clipData = ClipData.newRawUri(null, shareUri)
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

                        context.startActivity(chooser)
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to share file via URI")
                        context.toast("Failed to share file")
                    }
                }

                is InstallerViewEvent.RequestUnknownSourcePermission -> {
                    (context.findActivity() as? InstallerActivity ?: context as? InstallerActivity)
                        ?.launchUnknownSourceSettingsForCurrentSession()
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun unwrapShareContainer(data: DataEntity): DataEntity = when (data) {
    is DataEntity.ZipFileEntity -> unwrapShareContainer(data.parent)
    is DataEntity.SeekableZipEntryEntity -> unwrapShareContainer(data.parent)
    is DataEntity.ZipInputStreamEntity -> unwrapShareContainer(data.parent)
    is DataEntity.DeferredFileMaterializationEntity -> data.file
    else -> data
}

private suspend fun resolveShareableUri(context: Context, event: InstallerViewEvent.ShareFile): Uri? = withContext(Dispatchers.IO) {
    val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
    val container = unwrapShareContainer(event.sourceData)

    if (container is DataEntity.FileEntity && container !is DataEntity.FileDescriptorEntity) {
        val directFile = File(container.path)
        if (directFile.exists() && directFile.isFile && directFile.canRead() && !directFile.path.startsWith("/proc/")) {
            val providerUri = runCatching { FileProvider.getUriForFile(context, authority, directFile) }.getOrNull()
            if (providerUri != null) return@withContext providerUri
        }
    }

    val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
    shareDir.listFiles()?.forEach { file ->
        if (file.isFile) runCatching { file.delete() }
    }

    val defaultName = if (event.mimeType == "application/zip") "package.zip" else "package.apk"
    val safeName = event.fileName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        .ifBlank { defaultName }

    val stagedFile = File(shareDir, safeName)
    val copied = runCatching {
        val inputStream = runCatching { container.getInputStream() }.getOrNull()
            ?: event.uriString?.toUri()?.let { context.contentResolver.openInputStream(it) }
            ?: return@runCatching false

        inputStream.use { input ->
            stagedFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        stagedFile.exists() && stagedFile.length() > 0L
    }.getOrDefault(false)

    if (copied) {
        return@withContext runCatching { FileProvider.getUriForFile(context, authority, stagedFile) }.getOrNull()
    }
    runCatching { stagedFile.delete() }

    val fallbackUri = event.uriString?.toUri()
    if (fallbackUri != null && (fallbackUri.scheme == "file" || fallbackUri.authority == authority)) {
        return@withContext fallbackUri
    }
    null
}
