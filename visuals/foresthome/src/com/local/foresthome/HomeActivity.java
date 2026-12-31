package com.local.foresthome;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class HomeActivity extends Activity {
    private MonoIcons.BellIcon bellIcon;
    private MonoIcons.WifiIcon wifiIcon;
    private MonoIcons.BatteryIcon batteryIcon;
    private MonoIcons.BoltIcon boltIcon;
    private List<AppItem> apps = new ArrayList<>();
    private AppAdapter adapter;

    static class AppItem {
        String label;
        String pkg;
        String cls;
        Drawable icon;
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshBar(); }
    };

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        // Subtle dark atmospheric tint over the enchanted forest wallpaper
        root.setBackgroundColor(0x66060D08);

        // Normal Home screen showing ALL apps directly (NO bottom dock!)
        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(22));
        grid.setPadding(dp(20), dp(36), dp(20), dp(42));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        adapter = new AppAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            AppItem item = apps.get(position);
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            i.setClassName(item.pkg, item.cls);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try { startActivity(i); } catch (Throwable ignored) {}
        });
        root.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Razor-thin (24dp, exact original status bar height!) monochromatic white icons-only bottom bar
        // Visible ONLY on Home screen; disappears automatically inside every app.
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), 0, dp(12), 0);
        bar.setBackgroundColor(0x88000000);
        bar.setOnClickListener(v -> expandNotifications(false));

        // Left: monochrome white Bell icon (shows tiny white dot when notifications > 0)
        bellIcon = new MonoIcons.BellIcon(this);
        bellIcon.setOnClickListener(v -> expandNotifications(false));
        bar.addView(bellIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        // Flexible center spacer (minimal subtle handle)
        View leftFill = new View(this);
        bar.addView(leftFill, new LinearLayout.LayoutParams(0, 1, 1f));

        MonoIcons.HandleIcon handle = new MonoIcons.HandleIcon(this);
        handle.setOnClickListener(v -> expandNotifications(false));
        bar.addView(handle, new LinearLayout.LayoutParams(dp(36), dp(20)));

        View rightFill = new View(this);
        bar.addView(rightFill, new LinearLayout.LayoutParams(0, 1, 1f));

        // Right: monochrome white Wi-Fi + Bolt (when charging) + Battery icons
        LinearLayout statusRight = new LinearLayout(this);
        statusRight.setOrientation(LinearLayout.HORIZONTAL);
        statusRight.setGravity(Gravity.CENTER_VERTICAL);
        statusRight.setOnClickListener(v -> expandNotifications(true));

        wifiIcon = new MonoIcons.WifiIcon(this);
        statusRight.addView(wifiIcon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        View sp1 = new View(this);
        statusRight.addView(sp1, new LinearLayout.LayoutParams(dp(8), 1));

        boltIcon = new MonoIcons.BoltIcon(this);
        statusRight.addView(boltIcon, new LinearLayout.LayoutParams(dp(11), dp(14)));

        batteryIcon = new MonoIcons.BatteryIcon(this);
        statusRight.addView(batteryIcon, new LinearLayout.LayoutParams(dp(22), dp(18)));

        bar.addView(statusRight, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(24), Gravity.BOTTOM);
        root.addView(bar, barLp);

        setContentView(root);
        loadApps();
        refreshBar();
    }

    @Override public void onBackPressed() { /* Stay on home screen */ }

    private void expandNotifications(boolean quickSettings) {
        try {
            Object svc = getSystemService("statusbar");
            Class<?> cls = Class.forName("android.app.StatusBarManager");
            Method m = cls.getMethod(quickSettings ? "expandSettingsPanel" : "expandNotificationsPanel");
            m.invoke(svc);
        } catch (Throwable ignored) {}
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN, null);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> ris = pm.queryIntentActivities(i, 0);
        List<AppItem> list = new ArrayList<>();
        for (ResolveInfo ri : ris) {
            if (ri.activityInfo == null) continue;
            if (getPackageName().equals(ri.activityInfo.packageName)) continue;
            AppItem item = new AppItem();
            item.label = String.valueOf(ri.loadLabel(pm));
            item.pkg = ri.activityInfo.packageName;
            item.cls = ri.activityInfo.name;
            item.icon = ri.loadIcon(pm);
            list.add(item);
        }
        Collections.sort(list, Comparator.comparing(a -> a.label.toLowerCase(Locale.ROOT)));
        apps = list;
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void refreshBar() {
        bellIcon.hasNotif = NotifCounterService.count > 0;
        bellIcon.invalidate();

        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int pct = 100;
        boolean chg = false;
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            if (scale > 0 && level >= 0) pct = Math.round(level * 100f / scale);
            chg = (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL);
        }
        batteryIcon.percent = pct;
        batteryIcon.charging = chg;
        batteryIcon.invalidate();
        boltIcon.setVisibility(chg ? View.VISIBLE : View.GONE);

        boolean wifi = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            Network net = cm.getActiveNetwork();
            if (net != null) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(net);
                wifi = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            }
        } catch (Throwable ignored) {}
        wifiIcon.connected = wifi;
        wifiIcon.invalidate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        f.addAction(NotifCounterService.ACTION_NOTIF_CHANGED);
        registerReceiver(receiver, f);
        loadApps();
        refreshBar();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(receiver); } catch (Throwable ignored) {}
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout col;
            ImageView iv;
            TextView tv;
            if (convertView == null) {
                col = new LinearLayout(HomeActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER_HORIZONTAL);
                col.setPadding(dp(4), dp(4), dp(4), dp(4));

                iv = new ImageView(HomeActivity.this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                col.addView(iv, new LinearLayout.LayoutParams(dp(58), dp(58)));

                tv = new TextView(HomeActivity.this);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tv.setTypeface(Typeface.SERIF);
                tv.setShadowLayer(4f, 0f, 1.5f, 0xCC000000);
                tv.setGravity(Gravity.CENTER);
                tv.setMaxLines(1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(0, dp(6), 0, 0);
                col.addView(tv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                col.setTag(new Object[]{iv, tv});
            } else {
                col = (LinearLayout) convertView;
                Object[] h = (Object[]) col.getTag();
                iv = (ImageView) h[0];
                tv = (TextView) h[1];
            }
            AppItem item = apps.get(position);
            iv.setImageDrawable(item.icon);
            tv.setText(item.label);
            return col;
        }
    }
}
