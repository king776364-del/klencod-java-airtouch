package com.example.airtouch;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.media.AudioManager;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public class AirService extends AccessibilityService {

    public static final int UP = 0, DOWN = 1, LEFT = 2, RIGHT = 3;

    public static AirService instance;

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    public void swipe(int dir) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        float w = m.widthPixels, h = m.heightPixels;
        Path p = new Path();
        switch (dir) {
            case UP:
                p.moveTo(w / 2, h * 0.75f);
                p.lineTo(w / 2, h * 0.25f);
                break;
            case DOWN:
                p.moveTo(w / 2, h * 0.25f);
                p.lineTo(w / 2, h * 0.75f);
                break;
            case LEFT:
                p.moveTo(w * 0.8f, h / 2);
                p.lineTo(w * 0.2f, h / 2);
                break;
            default:
                p.moveTo(w * 0.2f, h / 2);
                p.lineTo(w * 0.8f, h / 2);
                break;
        }
        gesture(p, 250);
    }

    public void tap() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        Path p = new Path();
        p.moveTo(m.widthPixels / 2f, m.heightPixels / 2f);
        gesture(p, 50);
    }

    private void gesture(Path p, long duration) {
        GestureDescription.StrokeDescription s =
                new GestureDescription.StrokeDescription(p, 0, duration);
        dispatchGesture(new GestureDescription.Builder().addStroke(s).build(), null, null);
    }

    public void volume(boolean up) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI);
    }

    public void playPause() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
    }

    public void back() { performGlobalAction(GLOBAL_ACTION_BACK); }

    public void home() { performGlobalAction(GLOBAL_ACTION_HOME); }

    public void recents() { performGlobalAction(GLOBAL_ACTION_RECENTS); }

    public void notifications() { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); }
}