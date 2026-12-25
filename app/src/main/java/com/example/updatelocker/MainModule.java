package com.example.updatelocker;

import android.content.SharedPreferences;
import android.util.Log;

import java.util.Collections;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

public class MainModule extends XposedModule {

    static volatile Set<String> APP_SET = Collections.emptySet();
    // Keep both references alive even when preferences use weak listeners.
    private SharedPreferences prefs;
    private String lastRules;
    private final SharedPreferences.OnSharedPreferenceChangeListener changes = (p, key) -> {
        if (key == null || Constants.KEY_APPS.equals(key) || Constants.KEY_ENABLED.equals(key)) {
            refresh(p);
        }
    };

    private synchronized void refresh(SharedPreferences p) {
        try {
            String raw = p.getBoolean(Constants.KEY_ENABLED, true)
                    ? p.getString(Constants.KEY_APPS, "") : "";
            if (raw == null) raw = "";
            // A single edit can notify us for both keys. Cache only successful reads.
            if (raw.equals(lastRules)) return;
            Set<String> apps = PackageRules.parse(raw);
            APP_SET = apps;
            lastRules = raw;
            info("[CONFIG] loaded " + apps.size() + " rules");
        } catch (RuntimeException e) {
            error("[CONFIG] keeping previous rules", e);
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        try {
            prefs = getRemotePreferences(Constants.PKG);
            try {
                prefs.registerOnSharedPreferenceChangeListener(changes);
            } catch (RuntimeException e) {
                error("[CONFIG] live updates unavailable, restart store after edits", e);
            }
            refresh(prefs);
            new Hooks(this, param.getClassLoader()).go();
        } catch (RuntimeException | LinkageError e) {
            error("[INIT] module initialization failed", e);
        }
    }

    public void info(String msg) {
        Log.i(Constants.TAG, msg);
        log(Log.INFO, Constants.TAG, msg);
    }

    public void warn(String msg) {
        Log.w(Constants.TAG, msg);
        log(Log.WARN, Constants.TAG, msg);
    }

    public void error(String msg, Throwable t) {
        String extra = t == null ? "" : " " + t.getMessage();
        Log.e(Constants.TAG, msg + extra, t);
        log(Log.ERROR, Constants.TAG, msg + extra);
    }
}
