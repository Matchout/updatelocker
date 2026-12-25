package com.example.updatelocker;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Parcel;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface;

public class Hooks {

    private static final Set<Method> INSTALLED = new HashSet<>();
    private static final AtomicBoolean COPY_WARNING = new AtomicBoolean();
    private static final AtomicBoolean FIELD_WARNING = new AtomicBoolean();
    // 版本哨兵：高 32 位与低 32 位都取非负最大值，
    // 让旧的 int 查询与长版本号查询看到同一个「不可升级」结果
    private static final long LOCKED_LONG_VERSION = VersionFields.LOCKED;
    private static final Long BOXED_VERSION = LOCKED_LONG_VERSION;
    private static final VersionFields FIELDS = new VersionFields(ApplicationInfo.class);
    private final java.util.function.Consumer<Exception> fieldWarning = this::warnField;
    private final MainModule module;
    private final ClassLoader cl;

    public Hooks(MainModule module, ClassLoader cl) {
        this.module = module;
        this.cl = cl;
    }
    // Required package methods and optional ApplicationInfo paths are reported separately.
    public void go() {
        synchronized (INSTALLED) {
            boolean complete = true;
            StringBuilder summary = new StringBuilder("[HOOK] installed");
            if (Build.VERSION.SDK_INT >= 28) {
                int found = 0, active = 0;
                XposedInterface.Hooker version = chain -> {
                    Object obj = chain.getThisObject();
                    if (obj instanceof PackageInfo) {
                        String name = ((PackageInfo) obj).packageName;
                        if (name != null && MainModule.APP_SET.contains(name)) return BOXED_VERSION;
                    }
                    return chain.proceed();
                };
                for (Method method : PackageInfo.class.getDeclaredMethods()) {
                    if (!method.getName().equals("getLongVersionCode") || method.getParameterCount() != 0) continue;
                    found++;
                    if (install(method, version)) active++;
                }
                summary.append(" longVersion=").append(active).append('/').append(found);
                complete = found > 0 && found == active;
            }
            Class<?> pm;
            try {
                pm = Class.forName("android.app.ApplicationPackageManager", false, cl);
            } catch (ClassNotFoundException | LinkageError e) {
                module.error("[HOOK] package manager unavailable", e);
                return;
            }
            boolean apps = FIELDS.available();
            int[] found = new int[4], active = new int[4];
            XposedInterface.Hooker callback = this::intercept;
            // Keep every overload, including vendor-specific signatures.
            for (Method method : pm.getDeclaredMethods()) {
                int group;
                switch (method.getName()) {
                    case "getPackageInfo": group = 0; break;
                    case "getInstalledPackages": group = 1; break;
                    case "getApplicationInfo": group = 2; break;
                    case "getInstalledApplications": group = 3; break;
                    default: continue;
                }
                if (group >= 2 && !apps) continue;
                found[group]++;
                if (install(method, callback)) active[group]++;
            }
            summary.append(" (package, packages, app, apps):");
            for (int i = 0; i < found.length; i++) {
                summary.append(' ').append(active[i]).append('/').append(found[i]);
                if (found[i] == 0 || active[i] != found[i]) {
                    if (i < 2) complete = false;
                    else apps = false;
                }
            }
            module.info(summary.toString());
            if (!complete) module.warn("[HOOK] incomplete package coverage");
            if (!apps) module.warn("[HOOK] ApplicationInfo coverage unavailable or incomplete");
        }
    }

    private boolean install(Method method, XposedInterface.Hooker callback) {
        if (INSTALLED.contains(method)) return true;
        try {
            module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(callback);
            INSTALLED.add(method);
            return true;
        } catch (RuntimeException | LinkageError e) {
            module.error("[HOOK] failed " + method, e);
            return false;
        }
    }

    private Object intercept(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        Set<String> rules = MainModule.APP_SET;
        if (rules.isEmpty()) return result;
        if (!(result instanceof List)) return replace(result, rules);
        List<?> original = (List<?>) result;
        List<Object> copy = null;
        for (int i = 0, size = original.size(); i < size; i++) {
            Object item = original.get(i);
            Object replacement = replace(item, rules);
            if (replacement == item) continue;
            if (copy == null) copy = new ArrayList<>(original);
            copy.set(i, replacement);
        }
        return copy == null ? result : copy;
    }

    private Object replace(Object item, Set<String> rules) {
        if (item instanceof ApplicationInfo) {
            ApplicationInfo ai = (ApplicationInfo) item;
            return rules.contains(ai.packageName) ? copyApp(ai) : ai;
        }
        if (!(item instanceof PackageInfo)) return item;
        PackageInfo pi = (PackageInfo) item;
        // Overloads can delegate to each other. Avoid copying an already masked result.
        if (pi.versionCode == Integer.MAX_VALUE || !rules.contains(pi.packageName)) return pi;
        Parcel parcel = Parcel.obtain();
        try {
            pi.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            PackageInfo copy = PackageInfo.CREATOR.createFromParcel(parcel);
            applyLockedVersion(copy);
            if (copy.applicationInfo != null) updateFields(copy.applicationInfo);
            return copy;
        } catch (RuntimeException | LinkageError e) {
            if (COPY_WARNING.compareAndSet(false, true)) module.error("[HOOK] package copy failed", e);
            return pi;
        } finally {
            parcel.recycle();
        }
    }
    // API 28 起用公开的 setLongVersionCode 一次写全 versionCode 与 versionCodeMajor，
    // 不再反射私有字段；低版本只能写整数字段。
    private static void applyLockedVersion(PackageInfo pi) {
        if (Build.VERSION.SDK_INT >= 28) {
            pi.setLongVersionCode(LOCKED_LONG_VERSION);
        } else {
            pi.versionCode = Integer.MAX_VALUE;
        }
    }

    private ApplicationInfo copyApp(ApplicationInfo original) {
        if (!FIELDS.available() || FIELDS.masked(original)) return original;
        ApplicationInfo copy = new ApplicationInfo(original);
        return updateFields(copy) ? copy : original;
    }

    private boolean updateFields(ApplicationInfo copy) {
        return FIELDS.write(copy, fieldWarning);
    }

    private void warnField(Exception error) {
        if (FIELD_WARNING.compareAndSet(false, true)) module.error("[HOOK] version field unavailable", error);
    }
}
