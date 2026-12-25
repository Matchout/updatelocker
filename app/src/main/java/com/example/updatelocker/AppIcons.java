package com.example.updatelocker;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Owned by the picker. Icon work never queues ahead of rule reads or writes. */
final class AppIcons {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    // Main thread only. Only one load is submitted to the worker at a time.
    private final Map<String, List<ImageView>> pending = new LinkedHashMap<>();
    private String running;
    private final PackageManager pm;
    private final int side;
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value.getAllocationByteCount();
        }
    };

    AppIcons(Context context) {
        pm = context.getApplicationContext().getPackageManager();
        side = Math.min(192, Math.round(40 * context.getResources().getDisplayMetrics().density));
    }

    void bind(ImageView image, String pkg) {
        if (worker.isShutdown() || pkg.equals(image.getTag())) return;
        recycle(image);
        image.setTag(pkg);
        Bitmap hit = cache.get(pkg);
        if (hit != null) {
            image.setImageBitmap(hit);
            return;
        }
        image.setImageResource(android.R.drawable.sym_def_app_icon);
        pending.computeIfAbsent(pkg, key -> new ArrayList<>(1)).add(image);
        startNext();
    }

    void recycle(ImageView image) {
        Object key = image.getTag();
        if (key == null) return;
        image.setTag(null);
        List<ImageView> targets = pending.get(key);
        if (targets != null) {
            targets.remove(image);
            if (targets.isEmpty()) pending.remove(key);
        }
    }

    private void startNext() {
        if (running != null || pending.isEmpty() || worker.isShutdown()) return;
        String pkg = pending.keySet().iterator().next();
        running = pkg;
        worker.execute(() -> {
            Bitmap result = load(pkg);
            if (!worker.isShutdown()) main.post(() -> finish(pkg, result));
        });
    }

    private Bitmap load(String pkg) {
        try {
            Drawable icon = pm.getApplicationIcon(pkg).mutate();
            Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, side, side);
            icon.draw(new Canvas(bitmap));
            return bitmap;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return null; // Uninstalled or malformed app. Keep the placeholder.
        }
    }

    private void finish(String pkg, Bitmap result) {
        if (worker.isShutdown()) return;
        running = null;
        List<ImageView> targets = pending.remove(pkg);
        if (result != null && targets != null) {
            cache.put(pkg, result);
            for (ImageView image : targets) {
                if (pkg.equals(image.getTag())) image.setImageBitmap(result);
            }
        }
        startNext();
    }

    void close() {
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        pending.clear();
        cache.evictAll();
    }
}
