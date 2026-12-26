// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 InstallerX Revived contributors
package com.rosan.installer.ui.feature.settings.apps

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rosan.installer.R
import com.rosan.installer.core.bitmask.hasFlag
import com.rosan.installer.data.engine.signature.InstalledPackageSignatureReader
import com.rosan.installer.domain.engine.usecase.ClearAppIconCacheUseCase
import com.rosan.installer.domain.engine.usecase.GetAppIconUseCase
import com.rosan.installer.util.pm.compatVersionCode
import com.rosan.installer.util.pm.getCompatInstalledPackages
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class AppsViewModel(
    private val context: Context,
    private val getAppIcon: GetAppIconUseCase,
    private val clearAppIconCache: ClearAppIconCacheUseCase,
    private val signatureReader: InstalledPackageSignatureReader,
) : ViewModel() {

    private val _allApps = MutableStateFlow<List<InstalledAppSummary>>(emptyList())
    private val _isLoading = MutableStateFlow(true)
    private val _isRefreshing = MutableStateFlow(false)
    private val _selectedTab = MutableStateFlow(AppsTab.USER)
    private val _searchQuery = MutableStateFlow("")
    private val _sortType = MutableStateFlow(AppsSortType.LastUpdateTime)
    private val _sortDescending = MutableStateFlow(true)
    private val _selectedApp = MutableStateFlow<InstalledAppDetail?>(null)
    private val _isLoadingDetail = MutableStateFlow(false)
    private val _isExtracting = MutableStateFlow(false)

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    data class ShareFileEvent(
        val uri: Uri,
        val mimeType: String,
    )

    private val _shareEvents = MutableSharedFlow<ShareFileEvent>(extraBufferCapacity = 2)
    val shareEvents: SharedFlow<ShareFileEvent> = _shareEvents.asSharedFlow()

    private var isSharing = false

    private val loadedIcons = ConcurrentHashMap<String, ImageBitmap>()
    private var loadAppsJob: Job? = null
    private var detailJob: Job? = null

    private data class FilterParams(
        val tab: AppsTab,
        val query: String,
        val sortType: AppsSortType,
        val sortDescending: Boolean,
    )

    private data class FilteredResult(
        val userCount: Int,
        val systemCount: Int,
        val displayed: List<InstalledAppSummary>,
    )

    private val filterParamsFlow = combine(
        _selectedTab,
        _searchQuery.debounce { if (it.isEmpty()) 0.milliseconds else 120.milliseconds },
        _sortType,
        _sortDescending,
    ) { tab, query, sortType, sortDescending ->
        FilterParams(tab, query, sortType, sortDescending)
    }

    private val filteredAppsFlow = combine(_allApps, filterParamsFlow) { allApps, params ->
        val userCount = allApps.count { !it.isSystemApp }
        val systemCount = allApps.size - userCount
        val normalizedQuery = params.query.trim().lowercase(Locale.getDefault())

        val filtered = allApps.asSequence()
            .filter { app ->
                when (params.tab) {
                    AppsTab.USER -> !app.isSystemApp
                    AppsTab.SYSTEM -> app.isSystemApp
                }
            }
            .filter { app ->
                if (normalizedQuery.isEmpty()) {
                    true
                } else {
                    app.label.lowercase(Locale.getDefault()).contains(normalizedQuery) ||
                        app.packageName.lowercase(Locale.getDefault()).contains(normalizedQuery)
                }
            }
            .toList()

        val comparator: Comparator<InstalledAppSummary> = when (params.sortType) {
            AppsSortType.Label -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }
            AppsSortType.PackageName -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.packageName }
            AppsSortType.FirstInstallTime -> compareBy { it.firstInstallTime }
            AppsSortType.LastUpdateTime -> compareBy { it.lastUpdateTime }
            AppsSortType.FileSize -> compareBy { it.fileSizeBytes }
        }

        val sorted = if (params.sortDescending) {
            filtered.sortedWith(comparator.reversed().thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        } else {
            filtered.sortedWith(comparator.thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }

        FilteredResult(
            userCount = userCount,
            systemCount = systemCount,
            displayed = sorted,
        )
    }.flowOn(Dispatchers.Default)

    private val statusFlow = combine(
        _isLoading,
        _isRefreshing,
        _selectedApp,
        _isLoadingDetail,
        _isExtracting,
    ) { isLoading, isRefreshing, selectedApp, isLoadingDetail, isExtracting ->
        StatusTuple(isLoading, isRefreshing, selectedApp, isLoadingDetail, isExtracting)
    }

    private data class StatusTuple(
        val isLoading: Boolean,
        val isRefreshing: Boolean,
        val selectedApp: InstalledAppDetail?,
        val isLoadingDetail: Boolean,
        val isExtracting: Boolean,
    )

    private val queryAndSortFlow = combine(
        _selectedTab,
        _searchQuery,
        _sortType,
        _sortDescending,
    ) { tab, query, sortType, sortDescending ->
        FilterParams(tab, query, sortType, sortDescending)
    }

    val state: StateFlow<AppsViewState> = combine(
        statusFlow,
        queryAndSortFlow,
        filteredAppsFlow,
    ) { status, params, filtered ->
        AppsViewState(
            isLoading = status.isLoading,
            isRefreshing = status.isRefreshing,
            selectedTab = params.tab,
            searchQuery = params.query,
            sortType = params.sortType,
            sortDescending = params.sortDescending,
            userAppsCount = filtered.userCount,
            systemAppsCount = filtered.systemCount,
            displayedApps = filtered.displayed,
            selectedApp = status.selectedApp,
            isLoadingDetail = status.isLoadingDetail,
            isExtracting = status.isExtracting,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppsViewState(),
    )

    init {
        loadApps(refresh = false)
    }

    fun selectTab(tab: AppsTab) {
        _selectedTab.value = tab
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortType(sortType: AppsSortType) {
        if (_sortType.value == sortType) {
            _sortDescending.value = !_sortDescending.value
        } else {
            _sortType.value = sortType
            _sortDescending.value = when (sortType) {
                AppsSortType.Label, AppsSortType.PackageName -> false
                AppsSortType.FirstInstallTime, AppsSortType.LastUpdateTime, AppsSortType.FileSize -> true
            }
        }
    }

    fun setSortDescending(descending: Boolean) {
        _sortDescending.value = descending
    }

    fun loadApps(refresh: Boolean = false) {
        loadAppsJob?.cancel()
        loadAppsJob = viewModelScope.launch(Dispatchers.IO) {
            if (refresh) {
                _isRefreshing.value = true
                clearAppIconCache(sessionId = APPS_ICON_SESSION_ID)
                loadedIcons.clear()
            } else if (_allApps.value.isEmpty()) {
                _isLoading.value = true
            }

            try {
                val pm = context.packageManager
                val packages = pm.getCompatInstalledPackages(0)
                val items = packages.mapNotNull { pkgInfo ->
                    currentCoroutineContext().ensureActive()
                    val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                    val apkPath = appInfo.sourceDir.orEmpty()
                    val splitPaths = appInfo.splitSourceDirs?.toList().orEmpty()
                    val totalSize = calculateTotalSize(apkPath, splitPaths)
                    val label = runCatching { appInfo.loadLabel(pm).toString() }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?: pkgInfo.packageName
                    val externalDir = runCatching {
                        "/storage/emulated/0/Android/data/${pkgInfo.packageName}"
                    }.getOrDefault("")
                    val dataDir = appInfo.dataDir ?: "/data/user/0/${pkgInfo.packageName}"

                    InstalledAppSummary(
                        packageName = pkgInfo.packageName,
                        label = label,
                        versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "-",
                        versionCode = pkgInfo.compatVersionCode,
                        apkPath = apkPath,
                        splitPaths = splitPaths,
                        fileSizeBytes = totalSize,
                        firstInstallTime = pkgInfo.firstInstallTime,
                        lastUpdateTime = pkgInfo.lastUpdateTime,
                        isSystemApp = appInfo.flags.hasFlag(ApplicationInfo.FLAG_SYSTEM),
                        uid = appInfo.uid,
                        targetSdk = appInfo.targetSdkVersion,
                        minSdk = appInfo.minSdkVersion,
                        dataDir = dataDir,
                        externalDataDir = externalDir,
                    )
                }
                _allApps.value = items
            } catch (e: Exception) {
                Timber.e(e, "Failed to load installed apps")
            } finally {
                _isLoading.value = false
                _isRefreshing.value = false
            }
        }
    }

    fun selectApp(app: InstalledAppSummary) {
        detailJob?.cancel()
        val canLaunch = runCatching {
            context.packageManager.getLaunchIntentForPackage(app.packageName) != null
        }.getOrDefault(false)

        _selectedApp.value = InstalledAppDetail(
            summary = app,
            signatureSchemes = context.getString(R.string.loading),
            signatureSha256 = null,
            canLaunch = canLaunch,
        )
        _isLoadingDetail.value = true

        detailJob = viewModelScope.launch(Dispatchers.IO) {
            val schemes = runCatching { readSignatureSchemes(app.apkPath) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.app_info_signature_unknown)
            val sha256 = runCatching {
                signatureReader.read(app.packageName)?.signerSha256Set?.firstOrNull()
            }.getOrNull()

            _selectedApp.value = InstalledAppDetail(
                summary = app,
                signatureSchemes = schemes,
                signatureSha256 = sha256,
                canLaunch = canLaunch,
            )
            _isLoadingDetail.value = false
        }
    }

    fun dismissDetail() {
        detailJob?.cancel()
        _selectedApp.value = null
        _isLoadingDetail.value = false
    }

    fun launchApp(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
                .onFailure { Timber.e(it, "Failed to launch app: $packageName") }
        }
    }

    fun openAppDetails(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { Timber.e(it, "Failed to open details for: $packageName") }
    }

    fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = "package:$packageName".toUri()
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure {
                val fallback = Intent(Intent.ACTION_DELETE, "package:$packageName".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(fallback) }
                    .onFailure { err -> Timber.e(err, "Failed to uninstall app: $packageName") }
            }
    }

    fun extractApk(detail: InstalledAppDetail) {
        if (_isExtracting.value) return
        val app = detail.summary
        if (app.apkPath.isBlank()) {
            _toastEvents.tryEmit(context.getString(R.string.app_info_extract_failed))
            return
        }

        _isExtracting.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val isSplit = app.splitPaths.isNotEmpty()
            val ext = if (isSplit) ".apks" else ".apk"
            val mimeType = if (isSplit) "application/zip" else "application/vnd.android.package-archive"
            val safeBase = "${app.label}_${app.versionName}"
                .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
                .trim('_')
                .ifBlank { app.packageName }
            val fileName = "$safeBase$ext"

            val success = runCatching {
                val writeContent: (java.io.OutputStream) -> Unit = { outputStream ->
                    if (!isSplit) {
                        File(app.apkPath).inputStream().use { input ->
                            input.copyTo(outputStream)
                        }
                    } else {
                        ZipOutputStream(outputStream).use { zipOut ->
                            val allFiles = listOf(File(app.apkPath)) + app.splitPaths.map(::File)
                            allFiles.filter { it.isFile && it.canRead() }.forEachIndexed { index, file ->
                                val entryName = if (index == 0) "base.apk" else file.name
                                zipOut.putNextEntry(ZipEntry(entryName))
                                file.inputStream().use { input ->
                                    input.copyTo(zipOut)
                                }
                                zipOut.closeEntry()
                            }
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("Failed to create MediaStore entry")
                    try {
                        resolver.openOutputStream(uri)?.use(writeContent)
                            ?: error("Failed to open output stream")
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        throw e
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    downloadsDir.mkdirs()
                    File(downloadsDir, fileName).outputStream().use(writeContent)
                }
                true
            }.onFailure {
                Timber.e(it, "Failed to extract APK for ${app.packageName}")
            }.getOrDefault(false)

            _isExtracting.value = false
            if (success) {
                _toastEvents.tryEmit(context.getString(R.string.app_info_extract_success, fileName))
            } else {
                _toastEvents.tryEmit(context.getString(R.string.app_info_extract_failed))
            }
        }
    }

    fun shareApk(detail: InstalledAppDetail) {
        if (isSharing) return
        val app = detail.summary
        if (app.apkPath.isBlank()) {
            _toastEvents.tryEmit(context.getString(R.string.app_info_share_failed))
            return
        }

        isSharing = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val authority = "${context.packageName}.fileprovider"
                val isSplit = app.splitPaths.isNotEmpty()
                val mimeType = if (isSplit) "application/zip" else "application/vnd.android.package-archive"

                val shareUri: Uri? = if (!isSplit) {
                    val directFile = File(app.apkPath)
                    val directUri = if (directFile.isFile && directFile.canRead()) {
                        runCatching { FileProvider.getUriForFile(context, authority, directFile) }.getOrNull()
                    } else {
                        null
                    }
                    directUri ?: stageShareFile(app, isSplit = false, authority = authority)
                } else {
                    _toastEvents.tryEmit(context.getString(R.string.app_info_preparing_share))
                    stageShareFile(app, isSplit = true, authority = authority)
                }

                if (shareUri != null) {
                    _shareEvents.tryEmit(ShareFileEvent(uri = shareUri, mimeType = mimeType))
                } else {
                    _toastEvents.tryEmit(context.getString(R.string.app_info_share_failed))
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to share APK for ${app.packageName}")
                _toastEvents.tryEmit(context.getString(R.string.app_info_share_failed))
            } finally {
                isSharing = false
            }
        }
    }

    private fun stageShareFile(
        app: InstalledAppSummary,
        isSplit: Boolean,
        authority: String,
    ): Uri? {
        val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
        shareDir.listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.delete() }
        }
        val ext = if (isSplit) ".apks" else ".apk"
        val safeBase = "${app.label}_${app.versionName}"
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { app.packageName }
        val stagedFile = File(shareDir, "$safeBase$ext")

        val written = runCatching {
            stagedFile.outputStream().use { output ->
                if (!isSplit) {
                    File(app.apkPath).inputStream().use { input ->
                        input.copyTo(output)
                    }
                } else {
                    ZipOutputStream(output).use { zipOut ->
                        val allFiles = listOf(File(app.apkPath)) + app.splitPaths.map(::File)
                        allFiles.filter { it.isFile && it.canRead() }.forEachIndexed { index, file ->
                            val entryName = if (index == 0) "base.apk" else file.name
                            zipOut.putNextEntry(ZipEntry(entryName))
                            file.inputStream().use { input ->
                                input.copyTo(zipOut)
                            }
                            zipOut.closeEntry()
                        }
                    }
                }
            }
            stagedFile.isFile && stagedFile.length() > 0L
        }.onFailure {
            runCatching { stagedFile.delete() }
            Timber.e(it, "Failed to stage APK for sharing: ${app.packageName}")
        }.getOrDefault(false)

        if (!written) return null
        return runCatching { FileProvider.getUriForFile(context, authority, stagedFile) }.getOrNull()
    }

    fun peekIcon(app: InstalledAppSummary): ImageBitmap? = loadedIcons["${app.packageName}:${app.lastUpdateTime}"]

    suspend fun loadIcon(app: InstalledAppSummary): ImageBitmap? {
        val key = "${app.packageName}:${app.lastUpdateTime}"
        loadedIcons[key]?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            getAppIcon(
                sessionId = APPS_ICON_SESSION_ID,
                packageName = app.packageName,
                iconSizePx = ICON_SIZE_PX,
                preferSystemIcon = true,
            )
        } ?: return null
        return loadedIcons.getOrPut(key) { bitmap.asImageBitmap() }
    }

    private fun calculateTotalSize(apkPath: String, splitPaths: List<String>): Long {
        var total = 0L
        if (apkPath.isNotBlank()) {
            total += runCatching { File(apkPath).length() }.getOrDefault(0L)
        }
        splitPaths.forEach { splitPath ->
            if (splitPath.isNotBlank()) {
                total += runCatching { File(splitPath).length() }.getOrDefault(0L)
            }
        }
        return total
    }

    private fun readSignatureSchemes(apkPath: String): String {
        val file = File(apkPath)
        if (!file.isFile || !file.canRead()) return ""

        val schemes = linkedSetOf<String>()

        // V1: check META-INF/*.RSA, *.DSA, *.EC
        runCatching {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name.uppercase(Locale.ROOT)
                    if (name.startsWith("META-INF/") && !name.substring(9).contains('/') &&
                        (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC"))
                    ) {
                        schemes += "V1"
                        break
                    }
                }
            }
        }

        // V2 / V3 / V3.1: scan APK Signing Block IDs before Central Directory
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                if (fileSize < 22) return@use
                val searchSize = minOf(fileSize, 65557L).toInt()
                val tail = ByteArray(searchSize)
                raf.seek(fileSize - searchSize)
                raf.readFully(tail)

                var eocdOffset = -1
                for (i in tail.size - 22 downTo 0) {
                    if (tail[i] == 0x50.toByte() && tail[i + 1] == 0x4B.toByte() &&
                        tail[i + 2] == 0x05.toByte() && tail[i + 3] == 0x06.toByte()
                    ) {
                        val commentLen = ByteBuffer.wrap(tail, i + 20, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                        if (i + 22 + commentLen == tail.size) {
                            eocdOffset = i
                            break
                        }
                    }
                }
                if (eocdOffset < 0) return@use

                val cdOffset = ByteBuffer.wrap(tail, eocdOffset + 16, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                if (cdOffset < 32L || cdOffset > fileSize) return@use

                val footer = ByteArray(24)
                raf.seek(cdOffset - 24)
                raf.readFully(footer)
                val magic = String(footer, 8, 16, Charsets.US_ASCII)
                if (magic != "APK Sig Block 42") return@use

                val blockSize = ByteBuffer.wrap(footer, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
                if (blockSize < 24L || blockSize > cdOffset - 8L || blockSize > MAX_SIG_BLOCK_BYTES) return@use

                val blockStart = cdOffset - 8L - blockSize
                val headerSizeBytes = ByteArray(8)
                raf.seek(blockStart)
                raf.readFully(headerSizeBytes)
                val headerSize = ByteBuffer.wrap(headerSizeBytes).order(ByteOrder.LITTLE_ENDIAN).long
                if (headerSize != blockSize) return@use

                val pairsLen = (blockSize - 24L).toInt()
                val pairsBytes = ByteArray(pairsLen)
                raf.seek(blockStart + 8L)
                raf.readFully(pairsBytes)
                val buf = ByteBuffer.wrap(pairsBytes).order(ByteOrder.LITTLE_ENDIAN)

                val foundV2 = mutableListOf<String>()
                var hasV2 = false
                var hasV3 = false
                var hasV31 = false
                while (buf.remaining() >= 12) {
                    val pairLen = buf.long
                    if (pairLen < 4L || pairLen > buf.remaining()) break
                    val id = buf.int
                    when (id) {
                        APK_SIG_SCHEME_V2_BLOCK_ID -> hasV2 = true
                        APK_SIG_SCHEME_V3_BLOCK_ID -> hasV3 = true
                        APK_SIG_SCHEME_V31_BLOCK_ID -> hasV31 = true
                    }
                    buf.position(buf.position() + (pairLen - 4L).toInt())
                }
                if (hasV2) foundV2 += "V2"
                if (hasV3) foundV2 += "V3"
                if (hasV31) foundV2 += "V3.1"
                schemes += foundV2
            }
        }

        return schemes.joinToString(" + ")
    }

    override fun onCleared() {
        detailJob?.cancel()
        loadAppsJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val APPS_ICON_SESSION_ID = "settings_apps_list"
        const val ICON_SIZE_PX = 144
        const val MAX_SIG_BLOCK_BYTES = 16L * 1024L * 1024L
        const val APK_SIG_SCHEME_V2_BLOCK_ID = 0x7109871a
        const val APK_SIG_SCHEME_V3_BLOCK_ID = 0xf05368c0.toInt()
        const val APK_SIG_SCHEME_V31_BLOCK_ID = 0x1b93ad61
    }
}
