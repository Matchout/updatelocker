package com.example.updatelocker;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

// registerListener 只应调用一次：它内部会直接替掉监听器并清空已缓存的 service，
// 旧实现放在 Activity.onCreate 里，每次重建都会丢一次已绑定的服务。
public class App extends Application {

    // 读应用列表、写配置都不在主线程做；单线程也顺带把写入串行化了
    static final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();

    private static final AtomicReference<XposedService> CONNECTION = new AtomicReference<>();

    // 可见页面的刷新回调；在 onStart/onStop 配对注册，避免泄漏 Activity
    private static final Set<Runnable> OBSERVERS = new CopyOnWriteArraySet<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService s) {
                CONNECTION.set(s);
                notifyChanged();
            }

            @Override
            public void onServiceDied(XposedService s) {
                if (CONNECTION.compareAndSet(s, null)) notifyChanged();
            }
        });
    }

    static XposedService service() {
        return CONNECTION.get();
    }

    static void observe(Runnable observer) {
        OBSERVERS.add(observer);
    }

    static void stopObserving(Runnable observer) {
        OBSERVERS.remove(observer);
    }

    private static void notifyChanged() {
        MAIN.post(() -> {
            for (Runnable observer : OBSERVERS) observer.run();
        });
    }
}
