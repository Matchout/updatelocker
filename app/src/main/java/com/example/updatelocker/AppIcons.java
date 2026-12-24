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

import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Owned by the picker. Icon work never queues ahead of rule reads or writes. */
final class AppIcons {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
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
        image.setTag(pkg);
        Bitmap hit = cache.get(pkg);
        if (hit != null) {
            image.setImageBitmap(hit);
            return;
        }
        image.setImageResource(android.R.drawable.sym_def_app_icon);
        WeakReference<ImageView> target = new WeakReference<>(image);
        worker.execute(() -> {
            if (worker.isShutdown() || target.get() == null) return;
            Bitmap bitmap = cache.get(pkg);
            if (bitmap == null) {
                try {
                    Drawable icon = pm.getApplicationIcon(pkg).mutate();
                    bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
                    icon.setBounds(0, 0, side, side);
                    icon.draw(new Canvas(bitmap));
                    if (worker.isShutdown()) return;
                    cache.put(pkg, bitmap);
                } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
                    return; // Uninstalled or malformed app. Keep the placeholder.
                }
            }
            Bitmap result = bitmap;
            main.post(() -> {
                ImageView view = target.get();
                if (!worker.isShutdown() && view != null && pkg.equals(view.getTag())) {
                    view.setImageBitmap(result);
                }
            });
        });
    }

    void close() {
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        cache.evictAll();
    }
}
