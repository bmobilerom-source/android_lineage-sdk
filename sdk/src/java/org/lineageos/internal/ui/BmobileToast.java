/*
 * SPDX-FileCopyrightText: 2026 BMobile / LineageOS contributors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.internal.ui;

import android.content.Context;
import android.widget.Toast;

/**
 * Convenience helpers for BMobile typed SystemUI toasts.
 *
 * <p>Requires {@code Toast.makeTypedText} (@hide) on the platform build.
 */
public final class BmobileToast {

    private BmobileToast() {
    }

    public static void showSuccess(Context context, CharSequence text) {
        Toast.makeTypedText(context, text, Toast.LENGTH_LONG, Toast.STYLE_SUCCESS).show();
    }

    public static void showSuccess(Context context, int resId) {
        Toast.makeTypedText(context, resId, Toast.LENGTH_LONG, Toast.STYLE_SUCCESS).show();
    }

    public static void showWarning(Context context, CharSequence text) {
        Toast.makeTypedText(context, text, Toast.LENGTH_LONG, Toast.STYLE_WARNING).show();
    }

    public static void showWarning(Context context, int resId) {
        Toast.makeTypedText(context, resId, Toast.LENGTH_LONG, Toast.STYLE_WARNING).show();
    }

    public static void showError(Context context, CharSequence text) {
        Toast.makeTypedText(context, text, Toast.LENGTH_LONG, Toast.STYLE_ERROR).show();
    }

    public static void showError(Context context, int resId) {
        Toast.makeTypedText(context, resId, Toast.LENGTH_LONG, Toast.STYLE_ERROR).show();
    }
}
