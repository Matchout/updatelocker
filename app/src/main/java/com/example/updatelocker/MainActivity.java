package com.example.updatelocker;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;

import io.github.libxposed.service.XposedService;

public class MainActivity extends Activity {

    private TextView status;
    private Button manage;
    private TextView countView;
    private final Runnable connectionChanged = this::refreshStatus;
    // 只采纳最新一次刷新的结果，旧任务回写不会盖掉新状态
    private int refreshToken;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        countView = findViewById(R.id.count);
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            ((TextView) findViewById(R.id.version)).setText("v" + version);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // Version is optional.
        }
        status = findViewById(R.id.status);
        manage = (Button) findViewById(R.id.manage_btn);
        manage.setOnClickListener(v -> startActivity(new Intent(this, AppsActivity.class)));
    }

    @Override
    protected void onStart() {
        super.onStart();
        App.observe(connectionChanged);
        refreshStatus();
    }

    @Override
    protected void onStop() {
        App.stopObserving(connectionChanged);
        refreshToken++;
        super.onStop();
    }

    private void refreshStatus() {
        final int token = ++refreshToken;
        final XposedService service = App.service();
        countView.setText("—");
        findViewById(R.id.dot).setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                getColor(service == null ? R.color.muted : R.color.success)));
        manage.setEnabled(service != null);
        if (service == null) {
            status.setText(getString(R.string.waiting));
            return;
        }
        status.setText(getString(R.string.reading));
        App.bgExecutor.execute(() -> {
            int total;
            try {
                SharedPreferences prefs = service.getRemotePreferences(Constants.PKG);
                String apps = prefs.getString(Constants.KEY_APPS, "");
                total = PackageRules.parse(apps).size();
            } catch (RuntimeException error) {
                Log.w(Constants.TAG, "Could not read saved rules", error);
                total = -1;
            }
            final int count = total;
            runOnUiThread(() -> {
                if (token == refreshToken && !isFinishing() && !isDestroyed()) {
                    status.setText(count < 0 ? R.string.read_error : R.string.status);
                    if (count >= 0) countView.setText(Integer.toString(count));
                }
            });
        });
    }
}
