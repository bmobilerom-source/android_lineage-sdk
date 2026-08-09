/*
 * SPDX-FileCopyrightText: 2026 BMobile / LineageOS contributors
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.internal.ui;

import android.app.BmobileAlerterAction;
import android.app.BmobileAlerterRequest;
import android.app.INotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.Display;

import java.util.UUID;

/**
 * Convenience helpers for vendor-only SystemUI top alert banners.
 *
 * <p>Requires {@code com.bmobile.permission.SHOW_SYSTEM_ALERT} (signature|privileged) and
 * platform build. Callers must be on the EmergencyInfo privapp whitelist.
 */
public final class BmobileAlerter {

    private static final String TAG = "BmobileAlerter";
    private static final String PERMISSION_SHOW_SYSTEM_ALERT =
            "com.bmobile.permission.SHOW_SYSTEM_ALERT";

    private BmobileAlerter() {
    }

    public static boolean canShow(Context context) {
        return context != null
                && context.checkSelfPermission(PERMISSION_SHOW_SYSTEM_ALERT)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void showInfo(Context context, CharSequence title, CharSequence text) {
        show(context, title, text, BmobileAlerterRequest.STYLE_INFO,
                BmobileAlerterRequest.MAX_DURATION_MS / 2);
    }

    public static void showSuccess(Context context, CharSequence title, CharSequence text) {
        show(context, title, text, BmobileAlerterRequest.STYLE_SUCCESS, 4_000L);
    }

    public static void showWarning(Context context, CharSequence title, CharSequence text) {
        show(context, title, text, BmobileAlerterRequest.STYLE_WARNING, 5_000L);
    }

    public static void showError(Context context, CharSequence title, CharSequence text) {
        show(context, title, text, BmobileAlerterRequest.STYLE_ERROR, 6_000L);
    }

    public static void showWarning(Context context, int titleResId, int textResId) {
        showWarning(context, context.getText(titleResId), context.getText(textResId));
    }

    public static void show(Context context, CharSequence title, CharSequence text,
            @BmobileAlerterRequest.AlertStyle int style, long durationMs) {
        show(context, title, text, style, durationMs, false, null);
    }

    public static void showWithActions(Context context, CharSequence title, CharSequence text,
            @BmobileAlerterRequest.AlertStyle int style, long durationMs, boolean persistent,
            BmobileAlerterAction[] actions) {
        show(context, null, title, text, style, durationMs, persistent, actions);
    }

    public static void showWithActions(Context context, String token, CharSequence title,
            CharSequence text, @BmobileAlerterRequest.AlertStyle int style, long durationMs,
            boolean persistent, BmobileAlerterAction[] actions) {
        show(context, token, title, text, style, durationMs, persistent, actions);
    }

    public static void show(Context context, CharSequence title, CharSequence text,
            @BmobileAlerterRequest.AlertStyle int style, long durationMs, boolean persistent,
            BmobileAlerterAction[] actions) {
        show(context, null, title, text, style, durationMs, persistent, actions);
    }

    public static void show(Context context, String token, CharSequence title, CharSequence text,
            @BmobileAlerterRequest.AlertStyle int style, long durationMs, boolean persistent,
            BmobileAlerterAction[] actions) {
        if (context == null || (!hasText(title) && !hasText(text))) {
            return;
        }
        if (!canShow(context)) {
            Log.e(TAG, "missing " + PERMISSION_SHOW_SYSTEM_ALERT + " for "
                    + context.getPackageName());
            return;
        }
        BmobileAlerterRequest request = new BmobileAlerterRequest();
        request.packageName = context.getPackageName();
        request.token = TextUtils.isEmpty(token) ? UUID.randomUUID().toString() : token;
        request.title = title;
        request.text = text;
        request.style = style;
        request.durationMs = durationMs;
        request.persistent = persistent;
        request.actions = actions;
        request.displayId = resolveDisplayId(context);
        showRequest(request);
    }

    public static void hide(Context context, String token) {
        if (context == null || TextUtils.isEmpty(token)) {
            return;
        }
        if (!canShow(context)) {
            return;
        }
        try {
            INotificationManager service = INotificationManager.Stub.asInterface(
                    ServiceManager.getService(Context.NOTIFICATION_SERVICE));
            if (service != null) {
                service.hideBmobileAlerter(context.getPackageName(), token);
            }
        } catch (RemoteException e) {
            Log.w(TAG, "hide failed", e);
        } catch (RuntimeException e) {
            Log.e(TAG, "hide rejected", e);
        }
    }

    private static void showRequest(BmobileAlerterRequest request) {
        try {
            INotificationManager service = INotificationManager.Stub.asInterface(
                    ServiceManager.getService(Context.NOTIFICATION_SERVICE));
            if (service != null) {
                service.showBmobileAlerter(request);
                Log.i(TAG, "show pkg=" + request.packageName + " style=" + request.style);
            } else {
                Log.e(TAG, "NotificationManager unavailable");
            }
        } catch (RemoteException e) {
            Log.w(TAG, "show failed", e);
        } catch (SecurityException e) {
            Log.e(TAG, "show denied: " + e.getMessage());
        } catch (RuntimeException e) {
            Log.e(TAG, "show rejected", e);
        }
    }

    /** Application contexts are not visual; fall back to the default display. */
    private static int resolveDisplayId(Context context) {
        try {
            Display display = context.getDisplay();
            if (display != null) {
                return display.getDisplayId();
            }
        } catch (UnsupportedOperationException ignored) {
            // Non-visual Context (e.g. getApplicationContext()).
        }
        DisplayManager displayManager = context.getSystemService(DisplayManager.class);
        if (displayManager != null) {
            Display defaultDisplay = displayManager.getDisplay(Display.DEFAULT_DISPLAY);
            if (defaultDisplay != null) {
                return defaultDisplay.getDisplayId();
            }
        }
        return Display.DEFAULT_DISPLAY;
    }

    private static boolean hasText(CharSequence value) {
        return value != null && value.length() > 0;
    }
}
