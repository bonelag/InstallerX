// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2025-2026 InstallerX Revived contributors
package com.rosan.installer.ui.feature.installer

import androidx.annotation.StringRes
import com.rosan.installer.domain.engine.model.source.DataEntity

sealed interface InstallerViewEvent {
    /**
     * Show a simple toast message using a String.
     */
    data class ShowToast(val message: String) : InstallerViewEvent

    /**
     * Show a simple toast message using a string resource ID.
     */
    data class ShowToastRes(@param:StringRes val messageResId: Int) : InstallerViewEvent

    /**
     * Show an error toast message using a Throwable.
     */
    data class ShowErrorToast(val error: Throwable) : InstallerViewEvent

    /**
     * Share a file using a FileProvider URI or resolved source data.
     */
    data class ShareFile(
        val uriString: String?,
        val mimeType: String,
        val fileName: String,
        val sourceData: DataEntity,
    ) : InstallerViewEvent

    /**
     * Open Android settings for allowing the active install source.
     */
    data object RequestUnknownSourcePermission : InstallerViewEvent
}
