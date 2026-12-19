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
    private final Runnable connectionChanged = this::refreshStatus;
    // 只采纳最新一次刷新的结果，旧任务回写不会盖掉新状态
    private int refreshToken;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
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
        manage.setEnabled(service != null);
        if (service == null) {
            status.setText(getString(R.string.waiting));
            return;
        }
        status.setText(getString(R.string.reading));
        App.bgExecutor.execute(() -> {
            String message;
            try {
                SharedPreferences prefs = service.getRemotePreferences(Constants.PKG);
                String apps = prefs.getString(Constants.KEY_APPS, "");
                int count = PackageRules.parse(apps).size();
                message = getString(R.string.status, count);
            } catch (RuntimeException error) {
                Log.w(Constants.TAG, "Could not read saved rules", error);
                message = getString(R.string.read_error);
            }
            final String text = message;
            runOnUiThread(() -> {
                if (token == refreshToken && !isFinishing() && !isDestroyed()) {
                    status.setText(text);
                }
            });
        });
    }
}
