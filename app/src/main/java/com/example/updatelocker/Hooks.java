package com.example.updatelocker;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Parcel;

import java.lang.reflect.Field;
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
    private static final long LOCKED_LONG_VERSION =
            ((long) Integer.MAX_VALUE << 32) | Integer.MAX_VALUE;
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
            if (Build.VERSION.SDK_INT >= 28) {
                complete = installGroup(PackageInfo.class, "getLongVersionCode", chain -> {
                    Object obj = chain.getThisObject();
                    if (obj instanceof PackageInfo) {
                        String name = ((PackageInfo) obj).packageName;
                        if (name != null && MainModule.APP_SET.contains(name)) return LOCKED_LONG_VERSION;
                    }
                    return chain.proceed();
                });
            }
            Class<?> pm;
            try {
                pm = Class.forName("android.app.ApplicationPackageManager", false, cl);
            } catch (ClassNotFoundException | LinkageError e) {
                module.error("[HOOK] package manager unavailable", e);
                return;
            }
            complete &= installGroup(pm, "getPackageInfo", this::intercept);
            complete &= installGroup(pm, "getInstalledPackages", this::intercept);
            boolean optional = Fields.VERSION != null || Fields.LONG_VERSION != null;
            if (optional) {
                optional = installGroup(pm, "getApplicationInfo", this::intercept);
                optional &= installGroup(pm, "getInstalledApplications", this::intercept);
            }
            if (!complete) module.warn("[HOOK] incomplete package coverage");
            else module.info("[HOOK] required package methods installed");
            if (!optional) module.warn("[HOOK] ApplicationInfo coverage unavailable or incomplete");
        }
    }

    private boolean installGroup(Class<?> type, String name, XposedInterface.Hooker callback) {
        int found = 0, active = 0;
        for (Method method : type.getDeclaredMethods()) {
            if (!name.equals(method.getName())) continue;
            if (type == PackageInfo.class && method.getParameterCount() != 0) continue;
            found++;
            if (!INSTALLED.contains(method)) {
                try {
                    module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(callback);
                    INSTALLED.add(method);
                } catch (RuntimeException | LinkageError e) {
                    module.error("[HOOK] failed " + method, e);
                    continue;
                }
            }
            active++;
        }
        module.info("[HOOK] " + name + " installed=" + active + "/" + found);
        return found > 0 && active == found;
    }

    private Object intercept(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        Set<String> rules = MainModule.APP_SET;
        if (rules.isEmpty()) return result;
        if (!(result instanceof List)) return replace(result, rules);
        List<?> original = (List<?>) result;
        List<Object> copy = null;
        for (int i = 0; i < original.size(); i++) {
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
        if (!rules.contains(pi.packageName)) return pi;
        // Overloads can delegate to each other. Avoid copying an already masked result.
        if (pi.versionCode == Integer.MAX_VALUE) return pi;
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
    private static final class Fields {
        static final Field VERSION = find("versionCode");
        static final Field LONG_VERSION = find("longVersionCode");
        static final Field[] BOTH = { VERSION, LONG_VERSION };

        private static Field find(String name) {
            try {
                return ApplicationInfo.class.getField(name);
            } catch (NoSuchFieldException | SecurityException ignored) {
                return null;
            }
        }
    }

    private ApplicationInfo copyApp(ApplicationInfo original) {
        ApplicationInfo copy = new ApplicationInfo(original);
        return updateFields(copy) ? copy : original;
    }

    private boolean updateFields(ApplicationInfo copy) {
        boolean changed = false;
        for (Field field : Fields.BOTH) {
            if (field == null) continue;
            try {
                if (field == Fields.VERSION) field.setInt(copy, Integer.MAX_VALUE);
                else field.setLong(copy, LOCKED_LONG_VERSION);
                changed = true;
            } catch (IllegalAccessException | RuntimeException e) {
                if (FIELD_WARNING.compareAndSet(false, true)) module.error("[HOOK] version field unavailable", e);
            }
        }
        return changed;
    }
}
