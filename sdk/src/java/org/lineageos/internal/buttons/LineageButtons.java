/*
 * SPDX-FileCopyrightText: 2018-2024 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.internal.buttons;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionLegacyHelper;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.UserHandle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Slog;
import android.view.KeyEvent;
import android.view.ViewConfiguration;

import lineageos.providers.LineageSettings;

import java.util.List;

public final class LineageButtons {
    private static final String TAG = "LineageButtons";
    private static final boolean DEBUG = false;

    private static final int MSG_DISPATCH_MEDIA_KEY = 1;
    private static final int MSG_DISPATCH_PLAY_PAUSE = 2;
    private static final int BOTH_KEYS_WINDOW_MS = 65;

    private static final int WORKING_MODE_SCREEN_OFF = 0;
    private static final int WORKING_MODE_SCREEN_ON = 1;
    private static final int WORKING_MODE_ALWAYS = 2;

    private final Context mContext;
    private final ButtonHandler mHandler;
    private final MediaSessionManager mMediaSessionManager;
    private final Vibrator mVibrator;

    private boolean mIsLongPress = false;
    private boolean mMusicTapEnabled = false;
    private int mWorkingMode = WORKING_MODE_SCREEN_OFF;
    private int mLongPressMs = 0;
    private int mHapticLevel = 0;

    private boolean mVolumeUpPressed = false;
    private boolean mVolumeDownPressed = false;
    private long mVolumeUpDownTime = 0;
    private long mVolumeDownDownTime = 0;

    private class ButtonHandler extends Handler {
        @Override
        public void handleMessage(Message msg) {
            switch (msg.what) {
                case MSG_DISPATCH_MEDIA_KEY:
                    mIsLongPress = true;
                    onSkipTrackEvent((KeyEvent) msg.obj);
                    triggerHaptic();
                    break;
                case MSG_DISPATCH_PLAY_PAUSE:
                    mIsLongPress = true;
                    onPlayPauseEvent();
                    triggerHaptic();
                    break;
            }
        }
    }

    public LineageButtons(Context context) {
        mContext = context;
        mHandler = new ButtonHandler();
        mMediaSessionManager = mContext.getSystemService(MediaSessionManager.class);
        mVibrator = mContext.getSystemService(Vibrator.class);

        SettingsObserver observer = new SettingsObserver(new Handler(Looper.getMainLooper()));
        observer.observe();
    }

    public boolean handleVolumeKey(KeyEvent event, boolean isInteractive) {
        final boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        final int keyCode = event.getKeyCode();

        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
            return false;
        }

        if (!mMusicTapEnabled || !shouldHandleForMode(isInteractive)) {
            return false;
        }

        if (down) {
            mIsLongPress = false;
            final long now = event.getEventTime();

            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                mVolumeUpPressed = true;
                mVolumeUpDownTime = now;
            } else {
                mVolumeDownPressed = true;
                mVolumeDownDownTime = now;
            }

            mHandler.removeMessages(MSG_DISPATCH_MEDIA_KEY);
            mHandler.removeMessages(MSG_DISPATCH_PLAY_PAUSE);

            if (bothVolumeKeysActive(now)) {
                Message msg = mHandler.obtainMessage(MSG_DISPATCH_PLAY_PAUSE);
                msg.setAsynchronous(true);
                mHandler.sendMessageDelayed(msg, getLongPressTimeout());
            } else {
                int mediaKeyCode = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                        ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        : KeyEvent.KEYCODE_MEDIA_NEXT;
                KeyEvent newEvent = new KeyEvent(event.getDownTime(), event.getEventTime(),
                        event.getAction(), mediaKeyCode, 0);
                Message msg = mHandler.obtainMessage(MSG_DISPATCH_MEDIA_KEY, newEvent);
                msg.setAsynchronous(true);
                mHandler.sendMessageDelayed(msg, getLongPressTimeout());
            }
        } else {
            mHandler.removeMessages(MSG_DISPATCH_MEDIA_KEY);
            mHandler.removeMessages(MSG_DISPATCH_PLAY_PAUSE);

            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                mVolumeUpPressed = false;
                mVolumeUpDownTime = 0;
            } else {
                mVolumeDownPressed = false;
                mVolumeDownDownTime = 0;
            }

            if (mIsLongPress) {
                return true;
            }

            KeyEvent newEvent = new KeyEvent(KeyEvent.ACTION_DOWN, keyCode);
            MediaSessionLegacyHelper.getHelper(mContext).sendVolumeKeyEvent(newEvent,
                    AudioManager.USE_DEFAULT_STREAM_TYPE, true);
        }
        return true;
    }

    private boolean shouldHandleForMode(boolean isInteractive) {
        switch (mWorkingMode) {
            case WORKING_MODE_SCREEN_ON:
                return isInteractive;
            case WORKING_MODE_ALWAYS:
                return true;
            case WORKING_MODE_SCREEN_OFF:
            default:
                return !isInteractive;
        }
    }

    private boolean bothVolumeKeysActive(long now) {
        if (!mVolumeUpPressed || !mVolumeDownPressed) {
            return false;
        }
        return Math.abs(mVolumeUpDownTime - mVolumeDownDownTime) <= BOTH_KEYS_WINDOW_MS;
    }

    private long getLongPressTimeout() {
        if (mLongPressMs > 0) {
            return mLongPressMs;
        }
        return ViewConfiguration.getLongPressTimeout();
    }

    private void triggerHaptic() {
        if (mVibrator == null || mHapticLevel == 0) {
            return;
        }
        final long duration = mHapticLevel == 1 ? 20 : 40;
        mVibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    private void triggerKeyEvents(KeyEvent evDown, MediaController controller) {
        final KeyEvent evUp = KeyEvent.changeAction(evDown, KeyEvent.ACTION_UP);
        mHandler.post(() -> controller.dispatchMediaButtonEvent(evDown));
        mHandler.postDelayed(() -> controller.dispatchMediaButtonEvent(evUp), 20);
    }

    public void onSkipTrackEvent(KeyEvent ev) {
        MediaController controller = getActiveMediaController();
        if (controller != null) {
            triggerKeyEvents(ev, controller);
        }
    }

    private void onPlayPauseEvent() {
        MediaController controller = getActiveMediaController();
        if (controller != null) {
            final long now = System.currentTimeMillis();
            KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0);
            triggerKeyEvents(down, controller);
        }
    }

    private MediaController getActiveMediaController() {
        if (mMediaSessionManager == null) {
            return null;
        }
        final List<MediaController> sessions = mMediaSessionManager.getActiveSessionsForUser(
                null, UserHandle.ALL);
        MediaController fallback = null;
        for (MediaController mediaController : sessions) {
            if (fallback == null) {
                fallback = mediaController;
            }
            if (PlaybackState.STATE_PLAYING == getMediaControllerPlaybackState(mediaController)) {
                return mediaController;
            }
        }
        return fallback;
    }

    private int getMediaControllerPlaybackState(MediaController controller) {
        if (controller != null) {
            final PlaybackState playbackState = controller.getPlaybackState();
            if (playbackState != null) {
                return playbackState.getState();
            }
        }
        return PlaybackState.STATE_NONE;
    }

    class SettingsObserver extends ContentObserver {
        SettingsObserver(Handler handler) {
            super(handler);
        }

        void observe() {
            ContentResolver resolver = mContext.getContentResolver();

            resolver.registerContentObserver(LineageSettings.System.getUriFor(
                    LineageSettings.System.VOLBTN_MUSIC_CONTROLS),
                    false, this, UserHandle.USER_ALL);
            resolver.registerContentObserver(LineageSettings.System.getUriFor(
                    LineageSettings.System.MUSICTAP_ENABLED),
                    false, this, UserHandle.USER_ALL);
            resolver.registerContentObserver(LineageSettings.System.getUriFor(
                    LineageSettings.System.MUSICTAP_WORKING_MODE),
                    false, this, UserHandle.USER_ALL);
            resolver.registerContentObserver(LineageSettings.System.getUriFor(
                    LineageSettings.System.MUSICTAP_LONG_PRESS_MS),
                    false, this, UserHandle.USER_ALL);
            resolver.registerContentObserver(LineageSettings.System.getUriFor(
                    LineageSettings.System.MUSICTAP_HAPTIC_LEVEL),
                    false, this, UserHandle.USER_ALL);

            update();
        }

        @Override
        public void onChange(boolean selfChange) {
            update();
        }

        private void update() {
            ContentResolver resolver = mContext.getContentResolver();

            final int musicTapEnabledSetting = LineageSettings.System.getIntForUser(resolver,
                    LineageSettings.System.MUSICTAP_ENABLED, -1, UserHandle.USER_CURRENT);
            final int volbtnMusicControls = LineageSettings.System.getIntForUser(resolver,
                    LineageSettings.System.VOLBTN_MUSIC_CONTROLS, 0,
                    UserHandle.USER_CURRENT);
            mMusicTapEnabled = (musicTapEnabledSetting == 1) || volbtnMusicControls == 1;

            mWorkingMode = LineageSettings.System.getIntForUser(resolver,
                    LineageSettings.System.MUSICTAP_WORKING_MODE, WORKING_MODE_SCREEN_OFF,
                    UserHandle.USER_CURRENT);
            mLongPressMs = LineageSettings.System.getIntForUser(resolver,
                    LineageSettings.System.MUSICTAP_LONG_PRESS_MS, 0,
                    UserHandle.USER_CURRENT);
            mHapticLevel = LineageSettings.System.getIntForUser(resolver,
                    LineageSettings.System.MUSICTAP_HAPTIC_LEVEL, 0,
                    UserHandle.USER_CURRENT);

            if (DEBUG) {
                Slog.d(TAG, "musicTap enabled=" + mMusicTapEnabled + " mode=" + mWorkingMode);
            }
        }
    }
}
