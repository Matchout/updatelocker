package com.example.updatelocker;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.RadioGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import io.github.libxposed.service.XposedService;

public class AppsActivity extends Activity {

    private static final String DRAFT_APPS = "draft_apps";
    private static final String DRAFT_LOADED = "draft_loaded";

    private ListView listView;
    private RadioGroup filters;
    private AppIcons icons;
    private Button done;
    private EditText search;
    private TextView editStatus;
    private final List<AppItem> all = new ArrayList<>();
    // 同一个适配器 + 同一个可见列表，不再每改一个字都重建适配器
    private final List<AppItem> filtered = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private final Runnable connectionChanged = this::loadConfigIfNeeded;
    private ArrayAdapter<AppItem> adapter;
    private boolean configLoaded;
    private boolean appsLoaded;
    private boolean appsFailed;
    private boolean configFailed;
    private boolean loadingConfig;
    private boolean saving;

    static class AppItem {
        final String label;
        final String pkg;
        final String searchText;
        AppItem(String l, String p) {
            label = l;
            pkg = p;
            searchText = (l + "\n" + p).toLowerCase(Locale.ROOT);
        }
        @Override
        public String toString() { return label + "\n" + pkg; }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_apps);
        setTitle(getString(R.string.select_apps));
        listView = findViewById(R.id.list);
        search = findViewById(R.id.search);
        editStatus = findViewById(R.id.edit_status);
        done = findViewById(R.id.done);

        // 旋转/重建时优先恢复草稿，并记为已加载，避免被磁盘上的旧值覆盖
        boolean restored = restoreDraft(state);

        icons = new AppIcons(this);
        filters = findViewById(R.id.filters);
        findViewById(R.id.back).setOnClickListener(v -> finish());
        findViewById(R.id.clear).setOnClickListener(v -> search.setText(""));
        adapter = new ArrayAdapter<AppItem>(this, R.layout.app_row, filtered) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView == null
                        ? getLayoutInflater().inflate(R.layout.app_row, parent, false) : convertView;
                AppItem item = getItem(position);
                ((TextView) row.findViewById(R.id.label)).setText(item.label);
                ((TextView) row.findViewById(R.id.pkg)).setText(item.pkg);
                ((CheckBox) row.findViewById(R.id.check)).setChecked(selected.contains(item.pkg));
                icons.bind(row.findViewById(R.id.icon), item.pkg);
                return row;
            }
        };
        listView.setAdapter(adapter);
        listView.setRecyclerListener(row -> icons.recycle(row.findViewById(R.id.icon)));
        filters.setOnCheckedChangeListener((group, id) -> filter());
        // 勾选状态完全由 adapter 根据 selected 决定；开启 MULTIPLE 会让 ListView
        // 自己也维护一份状态，两者叠加会出现点了反而抵消的现象
        listView.setChoiceMode(ListView.CHOICE_MODE_NONE);
        // 只在这里装一次监听器：旧实现在每次 refresh 里重装，适配器也被反复重建
        listView.setOnItemClickListener((parent, view, pos, id) -> {
            if (!canEdit()) return;
            String pkg = filtered.get(pos).pkg;
            if (!selected.remove(pkg)) selected.add(pkg);
            if (filters.getCheckedRadioButtonId() == R.id.all) {
                // Keep the tapped row under the finger until the next search.
                adapter.notifyDataSetChanged();
                render();
            } else {
                filter();
            }
        });

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            public void onTextChanged(CharSequence s, int st, int b2, int c) { filter(); }
            public void afterTextChanged(Editable s) {}
        });

        done.setOnClickListener(v -> {
            if (appsFailed || configFailed) {
                if (appsFailed) loadInstalledApps();
                if (configFailed) loadConfigIfNeeded();
                render();
            } else {
                save();
            }
        });
        render();
        loadInstalledApps();
        if (!restored) loadConfigIfNeeded();
    }

    @Override
    protected void onStart() {
        super.onStart();
        App.observe(connectionChanged);
        loadConfigIfNeeded();
    }

    @Override
    protected void onStop() {
        App.stopObserving(connectionChanged);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (configLoaded) {
            state.putStringArrayList(DRAFT_APPS, new ArrayList<>(selected));
            state.putBoolean(DRAFT_LOADED, true);
        }
    }

    @Override
    protected void onDestroy() {
        icons.close();
        super.onDestroy();
    }

    private boolean restoreDraft(Bundle state) {
        ArrayList<String> draft = state == null ? null : state.getStringArrayList(DRAFT_APPS);
        if (draft == null) return false;
        selected.addAll(draft);
        configLoaded = state.getBoolean(DRAFT_LOADED);
        return configLoaded;
    }

    // 读应用列表可能耗时几百毫秒，不能在 onCreate 里同步做
    private void loadInstalledApps() {
        appsFailed = false;
        final PackageManager pm = getPackageManager();
        App.bgExecutor.execute(() -> {
            List<AppItem> items = new ArrayList<>();
            try {
                for (PackageInfo info : pm.getInstalledPackages(0)) {
                    if (info.packageName == null) continue;
                    ApplicationInfo ai = info.applicationInfo;
                    String label = info.packageName;
                    try {
                        if (ai != null) label = ai.loadLabel(pm).toString();
                    } catch (RuntimeException ignored) {
                        // A disappearing package should not break the entire list.
                    }
                    items.add(new AppItem(label, info.packageName));
                }
            } catch (RuntimeException error) {
                Log.w(Constants.TAG, "Could not list installed apps", error);
                runOnUiThread(() -> {
                    if (isActive()) {
                        appsFailed = true;
                        render();
                    }
                });
                return;
            }
            final List<AppItem> loaded = items;
            runOnUiThread(() -> {
                if (!isActive()) return;
                all.clear();
                all.addAll(loaded);
                appsLoaded = true;
                filter();
            });
        });
    }

    private void loadConfigIfNeeded() {
        final XposedService service = App.service();
        if (service == null || configLoaded || loadingConfig) {
            render();
            return;
        }
        configFailed = false;
        loadingConfig = true;
        render();
        App.bgExecutor.execute(() -> {
            Set<String> loaded;
            try {
                SharedPreferences prefs = service.getRemotePreferences(Constants.PKG);
                String saved = prefs.getString(Constants.KEY_APPS, "");
                loaded = PackageRules.parse(saved);
            } catch (RuntimeException error) {
                Log.w(Constants.TAG, "Could not read saved rules", error);
                loaded = null;
            }
            final Set<String> result = loaded;
            runOnUiThread(() -> {
                if (!isActive()) return;
                loadingConfig = false;
                if (App.service() != service) {
                    // 换了一个框架连接，重新读
                    loadConfigIfNeeded();
                    return;
                } else if (result == null) {
                    configFailed = true;
                } else {
                    selected.addAll(result);
                    configLoaded = true;
                    filter();
                }
                render();
            });
        });
    }

    private void save() {
        final XposedService service = App.service();
        if (service == null || !canEdit()) return;
        // 排序后写入：名单稳定，面板里也容易核对
        final String csv = PackageRules.serialize(selected);
        final int count = selected.size();
        saving = true;
        render();
        App.bgExecutor.execute(() -> {
            boolean ok = false;
            try {
                ok = service.getRemotePreferences(Constants.PKG)
                        .edit()
                        .putBoolean(Constants.KEY_ENABLED, true)
                        .putString(Constants.KEY_APPS, csv)
                        .commit();
            } catch (RuntimeException error) {
                Log.w(Constants.TAG, "Could not save rules", error);
            }
            final boolean confirmed = ok;
            runOnUiThread(() -> {
                if (!isActive()) return;
                saving = false;
                if (confirmed) {
                    Toast.makeText(this, getString(R.string.saved, count), Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    // 提交未获确认：保留当前编辑，不要假装成功
                    Toast.makeText(this, getString(R.string.save_error),
                            Toast.LENGTH_LONG).show();
                    render();
                }
            });
        });
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        filtered.clear();
        int mode = filters.getCheckedRadioButtonId();
        for (AppItem item : all) {
            if (mode == R.id.chosen && !selected.contains(item.pkg)) continue;
            if (mode == R.id.other && selected.contains(item.pkg)) continue;
            if (item.searchText.contains(q)) filtered.add(item);
        }
        filtered.sort((a, b) -> {
            boolean as = selected.contains(a.pkg);
            boolean bs = selected.contains(b.pkg);
            if (as != bs) return as ? -1 : 1;
            int order = a.label.compareToIgnoreCase(b.label);
            return order != 0 ? order : a.pkg.compareTo(b.pkg);
        });
        adapter.notifyDataSetChanged();
        render();
    }

    private void render() {
        boolean ready = appsLoaded && configLoaded;
        boolean busy = !ready && !appsFailed && !configFailed && App.service() != null;
        findViewById(R.id.progress).setVisibility(busy ? View.VISIBLE : View.GONE);
        findViewById(R.id.empty).setVisibility(ready && filtered.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.clear).setVisibility(search.length() == 0 ? View.GONE : View.VISIBLE);
        listView.setVisibility(ready ? View.VISIBLE : View.INVISIBLE);
        search.setEnabled(ready && !saving);
        if (appsFailed || configFailed) {
            done.setEnabled(appsFailed || App.service() != null);
            done.setText(getString(R.string.retry));
            editStatus.setText(appsFailed ? getString(R.string.list_error) : getString(R.string.rules_error));
            return;
        }
        boolean editable = canEdit();
        done.setEnabled(editable);
        done.setText(saving ? getString(R.string.saving) : getString(R.string.done_count, selected.size()));
        if (saving) {
            editStatus.setText(getString(R.string.saving));
        } else if (App.service() == null) {
            editStatus.setText(getString(R.string.disconnected));
        } else if (!configLoaded || !appsLoaded) {
            editStatus.setText(getString(R.string.loading));
        } else {
            editStatus.setText(getString(R.string.restart_hint));
        }
    }

    private boolean canEdit() {
        return configLoaded && appsLoaded && App.service() != null && !saving;
    }

    private boolean isActive() {
        return !isFinishing() && !isDestroyed();
    }
}
