package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Application-level preferences: deliberately separate from ProjectModel.
 * These apply to every SoundCraft project on this installation.
 */
public final class AppSettings {
    private static final String STORE="soundcraft_app_preferences";
    public static final int DEFAULT_MOVE_HOLD_MS=2000;
    public static final String KEY_MOVE_HOLD="clip_move_hold_ms";
    public static final String KEY_HAPTICS="clip_drag_haptics";
    public static final String KEY_HINTS="editor_hints";
    public static final String KEY_AUTO_INSPECTOR="auto_open_inspector";
    public static final String KEY_BEAT_GRID="visible_beat_grid";

    private final SharedPreferences preferences;
    public AppSettings(Context context) {
        preferences=context.getApplicationContext().getSharedPreferences(STORE,Context.MODE_PRIVATE);
    }
    public int moveHoldMs() {
        return Math.max(0,Math.min(4000,preferences.getInt(KEY_MOVE_HOLD,DEFAULT_MOVE_HOLD_MS)));
    }
    public void setMoveHoldMs(int ms) {
        int rounded=Math.round(Math.max(0,Math.min(4000,ms))/250f)*250;
        preferences.edit().putInt(KEY_MOVE_HOLD,rounded).apply();
    }
    public boolean haptics(){return preferences.getBoolean(KEY_HAPTICS,true);}
    public void setHaptics(boolean yes){preferences.edit().putBoolean(KEY_HAPTICS,yes).apply();}
    public boolean showHints(){return preferences.getBoolean(KEY_HINTS,true);}
    public void setShowHints(boolean yes){preferences.edit().putBoolean(KEY_HINTS,yes).apply();}
    public boolean autoInspector(){return preferences.getBoolean(KEY_AUTO_INSPECTOR,true);}
    public void setAutoInspector(boolean yes){preferences.edit().putBoolean(KEY_AUTO_INSPECTOR,yes).apply();}
    public boolean showBeatGrid(){return preferences.getBoolean(KEY_BEAT_GRID,true);}
    public void setShowBeatGrid(boolean yes){preferences.edit().putBoolean(KEY_BEAT_GRID,yes).apply();}
    public void restoreDefaults(){
        preferences.edit()
            .putInt(KEY_MOVE_HOLD,DEFAULT_MOVE_HOLD_MS)
            .putBoolean(KEY_HAPTICS,true)
            .putBoolean(KEY_HINTS,true)
            .putBoolean(KEY_AUTO_INSPECTOR,true)
            .putBoolean(KEY_BEAT_GRID,true).apply();
    }
}