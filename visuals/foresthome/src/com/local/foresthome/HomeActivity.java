package com.local.foresthome;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class HomeActivity extends Activity {
    private int gridCols = 6;
    private int gridRows = 8;
    private static final int APPWIDGET_HOST_ID = 1024;
    private static final int REQUEST_BIND_WIDGET = 101;
    private static final int REQUEST_CONFIGURE_WIDGET = 102;
    private static final String PREFS = "forest_home";
    private static final String KEY_PINNED = "pinned_apps";
    private static final String KEY_WIDGETS = "widgets";

    private AppWidgetManager appWidgetManager;
    private AppWidgetHost appWidgetHost;
    private int pendingWidgetId = -1;
    private int pendingWidgetCol = 0;
    private int pendingWidgetRow = 0;
    private int pendingWidgetSpanX = 2;
    private int pendingWidgetSpanY = 2;
    private AppWidgetProviderInfo pendingProvider;

    private FrameLayout root;
    private FrameLayout homeCanvas;
    private View cellHighlight;
    private LinearLayout removeZone;
    private FrameLayout drawerOverlay;
    private FrameLayout widgetPickerOverlay;
    private FrameLayout homeActionOverlay;
    private ScrollView appScroll;
    private LinearLayout appRowsContainer;
    private ListView widgetListView;

    private LinearLayout bottomBar;
    private FrameLayout menuTapArea;
    private FrameLayout bellTapArea;
    private LinearLayout statusRightArea;
    private MonoIcons.MenuIcon menuIcon;
    private MonoIcons.BellIcon bellIcon;
    private MonoIcons.WifiIcon wifiIcon;
    private MonoIcons.BoltIcon boltIcon;
    private MonoIcons.BatteryIcon batteryIcon;

    private boolean menuOpen = false;
    private boolean widgetPickerOpen = false;
    private boolean homeActionOpen = false;
    private int lastEmptyTapCol = 0;
    private int lastEmptyTapRow = 0;

    private int gridLeft, gridTop, cellW, cellH;
    private int barHeightPx;
    private int touchSlop;
    private int longPressMs;

    private List<AppItem> apps = new ArrayList<>();
    private final List<PinnedApp> pinnedApps = new ArrayList<>();
    private final List<PlacedWidget> placedWidgets = new ArrayList<>();
    private final List<WidgetEntry> widgetEntries = new ArrayList<>();
    private WidgetAdapter widgetAdapter;

    // Active drag state (app dragged from drawer OR existing home app OR widget)
    private DragState drag;
    private PlacedWidget editingWidget;
    private FrameLayout widgetEditOverlay;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable homeLongPressRunnable;
    private float homeDownX, homeDownY;
    private boolean homeMoved;

    static class AppItem {
        String label;
        String pkg;
        String cls;
        Drawable icon;
    }

    static class PinnedApp {
        String label;
        String pkg;
        String cls;
        int col;
        int row;
        Drawable icon;
        View view;
    }

    static class PlacedWidget {
        int id;
        int col;
        int row;
        int spanX;
        int spanY;
        View wrapper;
        AppWidgetHostView hostView;
    }

    static class WidgetEntry {
        AppWidgetProviderInfo info;
        String appName;
        String label;
        Drawable preview;
        int spanX;
        int spanY;
    }

    static class DragState {
        boolean movedEnough;
        float startX, startY;
        // One of these is non-null
        AppItem fromDrawer;
        PinnedApp pinned;
        PlacedWidget widget;

        View ghost;
        int ghostW, ghostH;
        int spanX = 1, spanY = 1;
        int targetCol = 0, targetRow = 0;
        boolean overRemove = false;
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshBar(); }
    };

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private int pxToDp(int px) {
        float d = getResources().getDisplayMetrics().density;
        return Math.round(px / (d > 0 ? d : 1f));
    }

    private GradientDrawable roundRect(int fill, int strokeColor, int strokePx, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        if (strokePx > 0) gd.setStroke(strokePx, strokeColor);
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        longPressMs = ViewConfiguration.getLongPressTimeout();
        barHeightPx = dp(24);

        appWidgetManager = AppWidgetManager.getInstance(this);
        appWidgetHost = new AppWidgetHost(this, APPWIDGET_HOST_ID);

        computeGridMetrics();

        root = new FrameLayout(this);
        // Clean enchanted forest wallpaper with subtle atmospheric dark tint
        root.setBackgroundColor(0x3D060D08);

        // 1. Home canvas holding pinned apps & widgets
        homeCanvas = new FrameLayout(this);
        root.addView(homeCanvas, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle cell drop highlight (visible only while dragging)
        cellHighlight = new View(this);
        cellHighlight.setBackground(roundRect(0x33FFFFFF, 0xCCFFFFFF, dp(1.5f), 8));
        cellHighlight.setVisibility(View.GONE);
        homeCanvas.addView(cellHighlight, new FrameLayout.LayoutParams(cellW, cellH));

        // Touch handler on empty homeCanvas: swipe up opens app menu, long-press opens Add Widget sheet
        homeCanvas.setOnTouchListener((v, ev) -> {
            if (menuOpen || widgetPickerOpen || homeActionOpen || drag != null) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (editingWidget != null) {
                        clearWidgetEdit();
                    }
                    homeDownX = ev.getX();
                    homeDownY = ev.getY();
                    homeMoved = false;
                    lastEmptyTapCol = clampCol(xToCol(ev.getX()), 1);
                    lastEmptyTapRow = clampRow(yToRow(ev.getY()), 1);
                    if (homeLongPressRunnable != null) handler.removeCallbacks(homeLongPressRunnable);
                    homeLongPressRunnable = () -> {
                        if (!homeMoved && drag == null && !menuOpen && !widgetPickerOpen) {
                            homeCanvas.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            showHomeActionSheet();
                        }
                    };
                    handler.postDelayed(homeLongPressRunnable, longPressMs);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(ev.getX() - homeDownX, ev.getY() - homeDownY) > touchSlop) {
                        homeMoved = true;
                        if (homeLongPressRunnable != null) handler.removeCallbacks(homeLongPressRunnable);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (homeLongPressRunnable != null) handler.removeCallbacks(homeLongPressRunnable);
                    float dy = homeDownY - ev.getY();
                    float dx = Math.abs(homeDownX - ev.getX());
                    if (dy > dp(56) && dy > dx * 1.3f) {
                        setMenuOpen(true, true);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (homeLongPressRunnable != null) handler.removeCallbacks(homeLongPressRunnable);
                    return true;
                default:
                    return false;
            }
        });

        // 2. Top-center monochrome drop-to-remove zone (shown ONLY while dragging an existing Home item)
        removeZone = new LinearLayout(this);
        removeZone.setOrientation(LinearLayout.HORIZONTAL);
        removeZone.setGravity(Gravity.CENTER);
        removeZone.setPadding(dp(18), dp(8), dp(18), dp(8));
        removeZone.setBackground(roundRect(0xAA0A140D, 0xCCFFFFFF, dp(1), 20));
        removeZone.setVisibility(View.GONE);
        MonoIcons.TrashIcon trash = new MonoIcons.TrashIcon(this);
        removeZone.addView(trash, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView rmLabel = new TextView(this);
        rmLabel.setText("Remove");
        rmLabel.setTextColor(Color.WHITE);
        rmLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        rmLabel.setTypeface(Typeface.SERIF);
        rmLabel.setPadding(dp(8), 0, 0, 0);
        removeZone.addView(rmLabel);
        FrameLayout.LayoutParams rmLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        rmLp.topMargin = dp(20);
        root.addView(removeZone, rmLp);

        // 3. Translucent app-menu overlay (hidden until left Menu icon is pressed or swipe up)
        buildDrawerOverlay();
        root.addView(drawerOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 4. Home long-press action sheet (Add Widget / Open Apps)
        buildHomeActionOverlay();
        root.addView(homeActionOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 5. Built-in dark translucent Widget Picker overlay
        buildWidgetPickerOverlay();
        root.addView(widgetPickerOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 6. Razor-thin (24dp) monochrome white icons-only bottom bar (Home screen only)
        bottomBar = buildBottomBar();
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, barHeightPx, Gravity.BOTTOM);
        root.addView(bottomBar, barLp);
        installGestureExclusions();

        setContentView(root);

        loadApps();
        loadPinnedApps();
        loadWidgets();
        refreshBar();
    }

    private void computeGridMetrics() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean landscape = dm.widthPixels > dm.heightPixels;
        gridCols = landscape ? 8 : 6;
        gridRows = landscape ? 6 : 8;
        int padX = dp(16);
        int padTop = dp(20);
        int padBottom = barHeightPx + dp(20);
        gridLeft = padX;
        gridTop = padTop;
        int usableW = Math.max(dp(200), dm.widthPixels - padX * 2);
        int usableH = Math.max(dp(200), dm.heightPixels - padTop - padBottom);
        cellW = usableW / gridCols;
        cellH = usableH / gridRows;
    }

    private void installGestureExclusions() {
        if (Build.VERSION.SDK_INT < 29 || bottomBar == null) return;
        bottomBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            List<Rect> rects = new ArrayList<>();
            int h = b - t;
            int w = r - l;
            if (h > 0 && w > 0) {
                // Exclude left Menu tap area and right Bell/Wi-Fi/Battery cluster from edge-back gesture
                // (Android caps vertical exclusion per edge at 200dp; our bar is only 24dp!)
                rects.add(new Rect(0, 0, Math.min(w, dp(96)), h));
                rects.add(new Rect(Math.max(0, w - dp(160)), 0, w, h));
                bottomBar.setSystemGestureExclusionRects(rects);
            }
        });
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (drag != null) finishDrag(false);
        clearWidgetEdit();
        computeGridMetrics();
        // Wait one layout pass so DisplayMetrics / root dimensions are fully updated for new orientation
        root.post(() -> {
            computeGridMetrics();
            for (PinnedApp p : pinnedApps) {
                positionPinnedAppView(p);
            }
            for (PlacedWidget w : placedWidgets) {
                positionWidgetView(w);
            }
            rebuildAppMenu();
            if (bottomBar != null) bottomBar.requestLayout();
        });
    }

    private LinearLayout buildBottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        // Symmetric safe horizontal insets so edge-back gestures don't swallow corner taps
        bar.setPadding(dp(10), 0, dp(14), 0);
        bar.setBackgroundColor(0x88000000);
        bar.setClickable(true);

        // Extreme left: monochrome white Menu (3x3 grid / X when open) icon
        menuTapArea = new FrameLayout(this);
        menuTapArea.setContentDescription("Apps");
        menuTapArea.setOnClickListener(v -> {
            if (widgetPickerOpen) setWidgetPickerOpen(false);
            if (homeActionOpen) setHomeActionOpen(false);
            setMenuOpen(!menuOpen, true);
        });
        menuIcon = new MonoIcons.MenuIcon(this);
        menuTapArea.addView(menuIcon, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        bar.addView(menuTapArea, new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT));

        // Flexible empty center space (tapping opens notification shade)
        View centerSpace = new View(this);
        centerSpace.setOnClickListener(v -> expandNotifications(false));
        bar.addView(centerSpace, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        // Right cluster: Bell (to the left of Wi-Fi) + Wi-Fi + Bolt (when charging) + Battery
        bellTapArea = new FrameLayout(this);
        bellTapArea.setContentDescription("Notifications");
        bellTapArea.setOnClickListener(v -> expandNotifications(false));
        bellIcon = new MonoIcons.BellIcon(this);
        bellTapArea.addView(bellIcon, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        bar.addView(bellTapArea, new LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.MATCH_PARENT));

        statusRightArea = new LinearLayout(this);
        statusRightArea.setOrientation(LinearLayout.HORIZONTAL);
        statusRightArea.setGravity(Gravity.CENTER_VERTICAL);
        statusRightArea.setPadding(dp(4), 0, 0, 0);
        statusRightArea.setOnClickListener(v -> expandNotifications(true));

        wifiIcon = new MonoIcons.WifiIcon(this);
        statusRightArea.addView(wifiIcon, new LinearLayout.LayoutParams(dp(17), dp(17)));

        View sp1 = new View(this);
        statusRightArea.addView(sp1, new LinearLayout.LayoutParams(dp(8), 1));

        boltIcon = new MonoIcons.BoltIcon(this);
        statusRightArea.addView(boltIcon, new LinearLayout.LayoutParams(dp(10), dp(13)));

        batteryIcon = new MonoIcons.BatteryIcon(this);
        statusRightArea.addView(batteryIcon, new LinearLayout.LayoutParams(dp(21), dp(17)));

        bar.addView(statusRightArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        return bar;
    }

    private void buildDrawerOverlay() {
        drawerOverlay = new FrameLayout(this);
        drawerOverlay.setBackgroundColor(0xC8060D08);
        drawerOverlay.setVisibility(View.GONE);
        drawerOverlay.setAlpha(0f);

        appScroll = new ScrollView(this);
        appScroll.setFillViewport(true);
        appScroll.setVerticalScrollBarEnabled(false);
        appScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        // Centered dynamically both horizontally AND vertically above the 24dp bottom bar
        appRowsContainer = new LinearLayout(this);
        appRowsContainer.setOrientation(LinearLayout.VERTICAL);
        appRowsContainer.setGravity(Gravity.CENTER);
        appRowsContainer.setPadding(dp(24), dp(28), dp(24), barHeightPx + dp(28));
        appRowsContainer.setOnClickListener(v -> {
            if (drag == null) setMenuOpen(false, true);
        });

        appScroll.addView(appRowsContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        drawerOverlay.addView(appScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void rebuildAppMenu() {
        if (appRowsContainer == null) return;
        appRowsContainer.removeAllViews();
        int n = apps.size();
        if (n == 0) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean landscape = dm.widthPixels > dm.heightPixels;
        int availW = Math.max(dp(240), dm.widthPixels - dp(48));
        int maxCols = Math.max(1, Math.min(landscape ? 7 : 5, availW / dp(128)));
        int cols;
        if (n <= 4) {
            cols = n;
        } else if (landscape && n <= 14) {
            cols = Math.min((int) Math.ceil(n / 2.0), maxCols);
        } else if (n <= 16) {
            cols = Math.min(4, maxCols);
        } else {
            cols = maxCols;
        }

        int gapX = dp(18);
        int gapY = dp(landscape ? 20 : 24);
        int itemW = Math.min(dp(128), (availW - gapX * (cols - 1)) / cols);
        int iconSize = dp(landscape ? 56 : 60);

        for (int start = 0; start < n; start += cols) {
            int end = Math.min(n, start + cols);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            row.setOnClickListener(v -> {
                if (drag == null) setMenuOpen(false, true);
            });

            for (int i = start; i < end; i++) {
                final AppItem item = apps.get(i);
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(6), dp(6), dp(6), dp(6));

                ImageView iv = new ImageView(this);
                iv.setImageDrawable(item.icon);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(iv, new LinearLayout.LayoutParams(iconSize, iconSize));

                TextView tv = new TextView(this);
                tv.setText(item.label);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                tv.setTypeface(Typeface.SERIF);
                tv.setShadowLayer(4f, 0f, 1.5f, 0xCC000000);
                tv.setGravity(Gravity.CENTER);
                tv.setMaxLines(1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(0, dp(7), 0, 0);
                cell.addView(tv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                cell.setOnClickListener(v -> {
                    if (drag != null) return;
                    launchApp(item.pkg, item.cls);
                    setMenuOpen(false, false);
                });
                cell.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    int[] loc = new int[2];
                    v.getLocationOnScreen(loc);
                    startAppDragFromDrawer(item, loc[0] + v.getWidth() / 2f, loc[1] + v.getHeight() / 2f);
                    return true;
                });

                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        itemW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > start) cellLp.leftMargin = gapX;
                row.addView(cell, cellLp);
            }

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (start > 0) rowLp.topMargin = gapY;
            appRowsContainer.addView(row, rowLp);
        }
    }

    private void buildHomeActionOverlay() {
        homeActionOverlay = new FrameLayout(this);
        homeActionOverlay.setBackgroundColor(0x88000000);
        homeActionOverlay.setVisibility(View.GONE);
        homeActionOverlay.setOnClickListener(v -> setHomeActionOpen(false));

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(18), dp(20), dp(18));
        sheet.setBackground(roundRect(0xEE0B140E, 0x55FFFFFF, dp(1), 14));
        sheet.setClickable(true);

        sheet.addView(makeActionRow(new MonoIcons.WidgetIcon(this), "Add Widget", () -> {
            setHomeActionOpen(false);
            openWidgetPicker();
        }), new LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT));

        View div = new View(this);
        div.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.75f)));
        divLp.topMargin = dp(4);
        divLp.bottomMargin = dp(4);
        sheet.addView(div, divLp);

        sheet.addView(makeActionRow(new MonoIcons.MenuIcon(this), "All Apps", () -> {
            setHomeActionOpen(false);
            setMenuOpen(true, true);
        }), new LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT));

        homeActionOverlay.addView(sheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    private LinearLayout makeActionRow(View icon, String text, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(12), dp(10), dp(12));
        row.setOnClickListener(v -> action.run());
        row.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(Typeface.SERIF);
        tv.setPadding(dp(14), 0, 0, 0);
        row.addView(tv);
        return row;
    }

    private void buildWidgetPickerOverlay() {
        widgetPickerOverlay = new FrameLayout(this);
        widgetPickerOverlay.setBackgroundColor(0xE0060D08);
        widgetPickerOverlay.setVisibility(View.GONE);
        widgetPickerOverlay.setOnClickListener(v -> setWidgetPickerOpen(false));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(24), dp(20), dp(36));
        panel.setClickable(true);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(14));

        TextView title = new TextView(this);
        title.setText("Widgets");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.SERIF);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        MonoIcons.MenuIcon closeBtn = new MonoIcons.MenuIcon(this);
        closeBtn.open = true;
        FrameLayout closeTap = new FrameLayout(this);
        closeTap.addView(closeBtn, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        closeTap.setOnClickListener(v -> setWidgetPickerOpen(false));
        header.addView(closeTap, new LinearLayout.LayoutParams(dp(40), dp(40)));

        panel.addView(header);

        widgetListView = new ListView(this);
        widgetListView.setDividerHeight(dp(10));
        widgetListView.setDivider(null);
        widgetListView.setVerticalScrollBarEnabled(false);
        widgetAdapter = new WidgetAdapter();
        widgetListView.setAdapter(widgetAdapter);
        widgetListView.setOnItemClickListener((parent, view, position, id) -> {
            WidgetEntry entry = widgetEntries.get(position);
            setWidgetPickerOpen(false);
            beginAddWidget(entry);
        });
        panel.addView(widgetListView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        widgetPickerOverlay.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showHomeActionSheet() {
        setHomeActionOpen(true);
    }

    private void setHomeActionOpen(boolean open) {
        homeActionOpen = open;
        homeActionOverlay.setVisibility(open ? View.VISIBLE : View.GONE);
    }

    private void openWidgetPicker() {
        loadWidgetProviders();
        setWidgetPickerOpen(true);
    }

    private void setWidgetPickerOpen(boolean open) {
        widgetPickerOpen = open;
        widgetPickerOverlay.setVisibility(open ? View.VISIBLE : View.GONE);
    }

    private void setMenuOpen(boolean open, boolean animate) {
        if (menuOpen == open) return;
        menuOpen = open;
        menuIcon.open = open;
        menuIcon.invalidate();
        drawerOverlay.animate().cancel();
        if (open) {
            clearWidgetEdit();
            loadApps();
            drawerOverlay.setVisibility(View.VISIBLE);
            if (animate) {
                drawerOverlay.animate().alpha(1f).setDuration(140).start();
            } else {
                drawerOverlay.setAlpha(1f);
            }
        } else {
            if (animate) {
                drawerOverlay.animate().alpha(0f).setDuration(120)
                        .withEndAction(() -> {
                            if (!menuOpen) drawerOverlay.setVisibility(View.GONE);
                        }).start();
            } else {
                drawerOverlay.setAlpha(0f);
                drawerOverlay.setVisibility(View.GONE);
            }
        }
    }

    // ---- Drag Controller (handles drawer→Home, Home app move/remove, Widget move/remove) ----

    private void startAppDragFromDrawer(AppItem item, float x, float y) {
        if (drag != null) return;
        DragState ds = new DragState();
        ds.fromDrawer = item;
        ds.ghostW = dp(64);
        ds.ghostH = dp(64);
        ds.spanX = 1;
        ds.spanY = 1;
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(item.icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAlpha(0.92f);
        ds.ghost = iv;
        root.addView(iv, new FrameLayout.LayoutParams(ds.ghostW, ds.ghostH));
        drag = ds;
        setMenuOpen(false, true);
        updateDragPosition(x, y);
    }

    private void startPinnedAppDrag(PinnedApp pinned, float x, float y) {
        if (drag != null) return;
        clearWidgetEdit();
        DragState ds = new DragState();
        ds.pinned = pinned;
        ds.ghostW = dp(64);
        ds.ghostH = dp(64);
        ds.spanX = 1;
        ds.spanY = 1;
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(pinned.icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAlpha(0.92f);
        ds.ghost = iv;
        if (pinned.view != null) pinned.view.setAlpha(0.25f);
        root.addView(iv, new FrameLayout.LayoutParams(ds.ghostW, ds.ghostH));
        drag = ds;
        removeZone.setVisibility(View.VISIBLE);
        updateDragPosition(x, y);
    }

    private void startWidgetDrag(PlacedWidget pw, float x, float y) {
        if (drag != null) return;
        clearWidgetEdit();
        DragState ds = new DragState();
        ds.widget = pw;
        ds.startX = x;
        ds.startY = y;
        ds.movedEnough = false;
        ds.ghostW = Math.max(cellW, pw.spanX * cellW);
        ds.ghostH = Math.max(cellH, pw.spanY * cellH);
        ds.spanX = pw.spanX;
        ds.spanY = pw.spanY;
        View box = new View(this);
        box.setBackground(roundRect(0x44FFFFFF, 0xEEFFFFFF, dp(2), 10));
        ds.ghost = box;
        if (pw.wrapper != null) pw.wrapper.setAlpha(0.35f);
        root.addView(box, new FrameLayout.LayoutParams(ds.ghostW, ds.ghostH));
        drag = ds;
        removeZone.setVisibility(View.VISIBLE);
        updateDragPosition(x, y);
    }

    private void updateDragPosition(float x, float y) {
        if (drag == null) return;
        if (!drag.movedEnough && Math.hypot(x - drag.startX, y - drag.startY) > touchSlop * 2) {
            drag.movedEnough = true;
        }
        drag.ghost.setX(x - drag.ghostW / 2f);
        drag.ghost.setY(y - drag.ghostH / 2f);

        boolean canRemove = (drag.pinned != null || drag.widget != null);
        boolean overRm = canRemove && y < dp(88) && Math.abs(x - root.getWidth() / 2f) < dp(120);
        drag.overRemove = overRm;
        if (canRemove) {
            removeZone.setBackground(roundRect(
                    overRm ? 0xDD441111 : 0xAA0A140D,
                    overRm ? 0xFFFF6666 : 0xCCFFFFFF, dp(overRm ? 2 : 1), 20));
        }

        if (overRm) {
            cellHighlight.setVisibility(View.GONE);
            return;
        }

        int col = clampCol(xToCol(x - (drag.spanX - 1) * cellW / 2f), drag.spanX);
        int row = clampRow(yToRow(y - (drag.spanY - 1) * cellH / 2f), drag.spanY);
        drag.targetCol = col;
        drag.targetRow = row;

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cellHighlight.getLayoutParams();
        lp.width = drag.spanX * cellW - dp(8);
        lp.height = drag.spanY * cellH - dp(8);
        lp.leftMargin = gridLeft + col * cellW + dp(4);
        lp.topMargin = gridTop + row * cellH + dp(4);
        cellHighlight.setLayoutParams(lp);
        cellHighlight.setVisibility(View.VISIBLE);
    }

    private void finishDrag(boolean commit) {
        if (drag == null) return;
        DragState ds = drag;
        drag = null;
        root.removeView(ds.ghost);
        cellHighlight.setVisibility(View.GONE);
        removeZone.setVisibility(View.GONE);

        if (ds.fromDrawer != null) {
            if (commit) {
                int[] spot = findNearestFreeCell(ds.targetCol, ds.targetRow, 1, 1, null, null);
                PinnedApp p = new PinnedApp();
                p.label = ds.fromDrawer.label;
                p.pkg = ds.fromDrawer.pkg;
                p.cls = ds.fromDrawer.cls;
                p.icon = ds.fromDrawer.icon;
                p.col = spot[0];
                p.row = spot[1];
                pinnedApps.add(p);
                addPinnedAppView(p);
                savePinnedApps();
            }
        } else if (ds.pinned != null) {
            if (commit && ds.overRemove) {
                if (ds.pinned.view != null) homeCanvas.removeView(ds.pinned.view);
                pinnedApps.remove(ds.pinned);
                savePinnedApps();
            } else {
                if (commit) {
                    int[] spot = findNearestFreeCell(ds.targetCol, ds.targetRow, 1, 1, ds.pinned, null);
                    ds.pinned.col = spot[0];
                    ds.pinned.row = spot[1];
                    positionPinnedAppView(ds.pinned);
                    savePinnedApps();
                }
                if (ds.pinned.view != null) ds.pinned.view.setAlpha(1f);
            }
        } else if (ds.widget != null) {
            if (commit && ds.overRemove) {
                removeWidget(ds.widget);
            } else {
                if (commit && ds.movedEnough) {
                    ds.widget.col = clampCol(ds.targetCol, ds.widget.spanX);
                    ds.widget.row = clampRow(ds.targetRow, ds.widget.spanY);
                    positionWidgetView(ds.widget);
                    saveWidgets();
                }
                if (ds.widget.wrapper != null) ds.widget.wrapper.setAlpha(1f);
                if (commit && !ds.movedEnough) {
                    // Quick hold-and-release without dragging shows resize controls instead of opening widget
                    showWidgetEditControls(ds.widget);
                }
            }
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (drag != null) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    updateDragPosition(ev.getRawX(), ev.getRawY());
                    return true;
                case MotionEvent.ACTION_UP:
                    updateDragPosition(ev.getRawX(), ev.getRawY());
                    finishDrag(true);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    finishDrag(false);
                    return true;
            }
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    private int xToCol(float x) {
        return (int) Math.floor((x - gridLeft) / Math.max(1f, cellW));
    }

    private int yToRow(float y) {
        return (int) Math.floor((y - gridTop) / Math.max(1f, cellH));
    }

    private int clampCol(int col, int spanX) {
        return Math.max(0, Math.min(gridCols - Math.max(1, spanX), col));
    }

    private int clampRow(int row, int spanY) {
        return Math.max(0, Math.min(gridRows - Math.max(1, spanY), row));
    }

    private boolean rectOverlaps(int c1, int r1, int w1, int h1, int c2, int r2, int w2, int h2) {
        return c1 < c2 + w2 && c1 + w1 > c2 && r1 < r2 + h2 && r1 + h1 > r2;
    }

    private boolean isAreaFree(int col, int row, int spanX, int spanY, PinnedApp skipApp, PlacedWidget skipW) {
        if (col < 0 || row < 0 || col + spanX > gridCols || row + spanY > gridRows) return false;
        for (PinnedApp p : pinnedApps) {
            if (p == skipApp) continue;
            if (rectOverlaps(col, row, spanX, spanY, p.col, p.row, 1, 1)) return false;
        }
        for (PlacedWidget w : placedWidgets) {
            if (w == skipW) continue;
            if (rectOverlaps(col, row, spanX, spanY, w.col, w.row, w.spanX, w.spanY)) return false;
        }
        return true;
    }

    private int[] findNearestFreeCell(int prefCol, int prefRow, int spanX, int spanY,
                                      PinnedApp skipApp, PlacedWidget skipW) {
        int pc = clampCol(prefCol, spanX);
        int pr = clampRow(prefRow, spanY);
        if (isAreaFree(pc, pr, spanX, spanY, skipApp, skipW)) return new int[]{pc, pr};
        int bestC = pc, bestR = pr, bestD = Integer.MAX_VALUE;
        for (int r = 0; r <= gridRows - spanY; r++) {
            for (int c = 0; c <= gridCols - spanX; c++) {
                if (isAreaFree(c, r, spanX, spanY, skipApp, skipW)) {
                    int d = (c - pc) * (c - pc) + (r - pr) * (r - pr);
                    if (d < bestD) { bestD = d; bestC = c; bestR = r; }
                }
            }
        }
        return new int[]{bestC, bestR};
    }

    // ---- Pinned Apps on Home ----

    private void addPinnedAppView(PinnedApp p) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(dp(4), dp(4), dp(4), dp(4));

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(p.icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        col.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));

        TextView tv = new TextView(this);
        tv.setText(p.label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.SERIF);
        tv.setShadowLayer(4f, 0f, 1.5f, 0xCC000000);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(0, dp(4), 0, 0);
        col.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        col.setOnClickListener(v -> launchApp(p.pkg, p.cls));
        col.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            startPinnedAppDrag(p, loc[0] + v.getWidth() / 2f, loc[1] + v.getHeight() / 2f);
            return true;
        });

        p.view = col;
        homeCanvas.addView(col);
        positionPinnedAppView(p);
    }

    private void positionPinnedAppView(PinnedApp p) {
        if (p.view == null) return;
        int dc = clampCol(p.col, 1);
        int dr = clampRow(p.row, 1);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(cellW, cellH);
        lp.leftMargin = gridLeft + dc * cellW;
        lp.topMargin = gridTop + dr * cellH;
        p.view.setLayoutParams(lp);
    }

    private void savePinnedApps() {
        try {
            JSONArray arr = new JSONArray();
            for (PinnedApp p : pinnedApps) {
                JSONObject o = new JSONObject();
                o.put("label", p.label);
                o.put("pkg", p.pkg);
                o.put("cls", p.cls);
                o.put("col", p.col);
                o.put("row", p.row);
                arr.put(o);
            }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_PINNED, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private void loadPinnedApps() {
        for (PinnedApp p : pinnedApps) {
            if (p.view != null) homeCanvas.removeView(p.view);
        }
        pinnedApps.clear();
        String raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_PINNED, null);
        if (raw == null || raw.isEmpty()) return;
        PackageManager pm = getPackageManager();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String pkg = o.getString("pkg");
                String cls = o.getString("cls");
                try {
                    PinnedApp p = new PinnedApp();
                    p.pkg = pkg;
                    p.cls = cls;
                    p.label = o.optString("label", pkg);
                    p.col = Math.max(0, o.optInt("col", 0));
                    p.row = Math.max(0, o.optInt("row", 0));
                    p.icon = pm.getActivityIcon(new ComponentName(pkg, cls));
                    pinnedApps.add(p);
                    addPinnedAppView(p);
                } catch (Throwable ignored) {
                    // App was uninstalled
                }
            }
        } catch (Throwable ignored) {}
    }

    // ---- Android Widgets (AppWidgetHost) ----

    private int[] estimateSpans(AppWidgetProviderInfo info) {
        float cellWDp = pxToDp(cellW);
        float cellHDp = pxToDp(cellH);
        int minWDp = pxToDp(info.minWidth);
        int minHDp = pxToDp(info.minHeight);
        int sx = Math.max(1, Math.min(gridCols, (int) Math.ceil((minWDp + 12f) / Math.max(40f, cellWDp))));
        int sy = Math.max(1, Math.min(gridRows, (int) Math.ceil((minHDp + 12f) / Math.max(40f, cellHDp))));
        return new int[]{sx, sy};
    }

    private void loadWidgetProviders() {
        widgetEntries.clear();
        PackageManager pm = getPackageManager();
        List<AppWidgetProviderInfo> providers = appWidgetManager.getInstalledProviders();
        for (AppWidgetProviderInfo info : providers) {
            if (info == null || info.provider == null) continue;
            WidgetEntry e = new WidgetEntry();
            e.info = info;
            e.label = info.loadLabel(pm);
            try {
                e.appName = String.valueOf(pm.getApplicationLabel(
                        pm.getApplicationInfo(info.provider.getPackageName(), 0)));
            } catch (Throwable t) {
                e.appName = info.provider.getPackageName();
            }
            try {
                e.preview = info.loadPreviewImage(this, DisplayMetrics.DENSITY_MEDIUM);
            } catch (Throwable ignored) {}
            if (e.preview == null) {
                try {
                    e.preview = info.loadIcon(this, DisplayMetrics.DENSITY_MEDIUM);
                } catch (Throwable ignored) {}
            }
            int[] sp = estimateSpans(info);
            e.spanX = sp[0];
            e.spanY = sp[1];
            widgetEntries.add(e);
        }
        Collections.sort(widgetEntries, Comparator.comparing(
                e -> (e.appName + " " + e.label).toLowerCase(Locale.ROOT)));
        if (widgetAdapter != null) widgetAdapter.notifyDataSetChanged();
    }

    private void beginAddWidget(WidgetEntry entry) {
        int id = appWidgetHost.allocateAppWidgetId();
        int[] spot = findNearestFreeCell(lastEmptyTapCol, lastEmptyTapRow, entry.spanX, entry.spanY, null, null);
        pendingWidgetId = id;
        pendingProvider = entry.info;
        pendingWidgetCol = spot[0];
        pendingWidgetRow = spot[1];
        pendingWidgetSpanX = entry.spanX;
        pendingWidgetSpanY = entry.spanY;

        boolean allowed = appWidgetManager.bindAppWidgetIdIfAllowed(id, entry.info.provider);
        if (allowed) {
            configureOrPlacePendingWidget();
        } else {
            Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, entry.info.provider);
            try {
                startActivityForResult(intent, REQUEST_BIND_WIDGET);
            } catch (Throwable t) {
                cleanupPendingWidget();
                Toast.makeText(this, "Cannot bind widget", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void configureOrPlacePendingWidget() {
        if (pendingProvider != null && pendingProvider.configure != null) {
            Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
            intent.setComponent(pendingProvider.configure);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId);
            try {
                startActivityForResult(intent, REQUEST_CONFIGURE_WIDGET);
                return;
            } catch (Throwable ignored) {}
        }
        finalizePendingWidget();
    }

    private void finalizePendingWidget() {
        if (pendingWidgetId < 0) return;
        AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(pendingWidgetId);
        if (info == null) {
            cleanupPendingWidget();
            return;
        }
        PlacedWidget pw = new PlacedWidget();
        pw.id = pendingWidgetId;
        pw.col = clampCol(pendingWidgetCol, pendingWidgetSpanX);
        pw.row = clampRow(pendingWidgetRow, pendingWidgetSpanY);
        pw.spanX = pendingWidgetSpanX;
        pw.spanY = pendingWidgetSpanY;
        pendingWidgetId = -1;
        pendingProvider = null;

        placedWidgets.add(pw);
        attachWidgetView(pw, info);
        saveWidgets();
    }

    private void cleanupPendingWidget() {
        if (pendingWidgetId >= 0) {
            try { appWidgetHost.deleteAppWidgetId(pendingWidgetId); } catch (Throwable ignored) {}
        }
        pendingWidgetId = -1;
        pendingProvider = null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_BIND_WIDGET) {
            if (resultCode == RESULT_OK) {
                configureOrPlacePendingWidget();
            } else {
                cleanupPendingWidget();
            }
        } else if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            if (resultCode == RESULT_OK) {
                finalizePendingWidget();
            } else {
                cleanupPendingWidget();
            }
        }
    }

    private void attachWidgetView(PlacedWidget pw, AppWidgetProviderInfo info) {
        AppWidgetHostView hv = appWidgetHost.createView(getApplicationContext(), pw.id, info);
        hv.setAppWidget(pw.id, info);

        FrameLayout wrapper = new FrameLayout(this) {
            private float downX, downY;
            private long downTime;
            private boolean triggered;
            private final Runnable lpRun = () -> {
                if (!triggered && drag == null) {
                    triggered = true;
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    // Cancel child widget press so releasing NEVER opens the widget
                    MotionEvent cancel = MotionEvent.obtain(
                            downTime, android.os.SystemClock.uptimeMillis(),
                            MotionEvent.ACTION_CANCEL, downX, downY, 0);
                    hv.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    startWidgetDrag(pw, downX, downY);
                }
            };

            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (editingWidget == pw) {
                    return super.dispatchTouchEvent(ev);
                }
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        downTime = ev.getDownTime();
                        triggered = false;
                        handler.postDelayed(lpRun, longPressMs);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!triggered && Math.hypot(ev.getRawX() - downX, ev.getRawY() - downY) > touchSlop) {
                            handler.removeCallbacks(lpRun);
                        }
                        if (triggered) return true;
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(lpRun);
                        if (triggered) return true;
                        break;
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        wrapper.addView(hv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pw.hostView = hv;
        pw.wrapper = wrapper;
        homeCanvas.addView(wrapper);
        positionWidgetView(pw);
    }

    private void positionWidgetView(PlacedWidget pw) {
        if (pw.wrapper == null) return;
        int dsx = Math.min(pw.spanX, gridCols);
        int dsy = Math.min(pw.spanY, gridRows);
        int dc = clampCol(pw.col, dsx);
        int dr = clampRow(pw.row, dsy);
        int wPx = dsx * cellW - dp(6);
        int hPx = dsy * cellH - dp(6);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(wPx, hPx);
        lp.leftMargin = gridLeft + dc * cellW + dp(3);
        lp.topMargin = gridTop + dr * cellH + dp(3);
        pw.wrapper.setLayoutParams(lp);
        if (pw.hostView != null) {
            int wDp = pxToDp(wPx);
            int hDp = pxToDp(hPx);
            Bundle opts = new Bundle();
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wDp);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wDp);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, hDp);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, hDp);
            try { pw.hostView.updateAppWidgetOptions(opts); } catch (Throwable ignored) {}
        }
        if (editingWidget == pw && widgetEditOverlay != null) {
            widgetEditOverlay.setLayoutParams(new FrameLayout.LayoutParams(lp));
        }
    }

    private void showWidgetEditControls(PlacedWidget pw) {
        clearWidgetEdit();
        editingWidget = pw;

        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackground(roundRect(0x28000000, 0xEEFFFFFF, dp(1.5f), 10));

        // Top toolbar row: Move, -W, +W, -H, +H, Remove, Done
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(dp(6), dp(4), dp(6), dp(4));
        controls.setBackground(roundRect(0xDD0A140D, 0xAAFFFFFF, dp(1), 16));

        controls.addView(makeChip("Move", () -> {
            int[] loc = new int[2];
            pw.wrapper.getLocationOnScreen(loc);
            startWidgetDrag(pw, loc[0] + pw.wrapper.getWidth() / 2f, loc[1] + pw.wrapper.getHeight() / 2f);
        }));
        controls.addView(makeChip("W-", () -> resizeWidget(pw, -1, 0)));
        controls.addView(makeChip("W+", () -> resizeWidget(pw, +1, 0)));
        controls.addView(makeChip("H-", () -> resizeWidget(pw, 0, -1)));
        controls.addView(makeChip("H+", () -> resizeWidget(pw, 0, +1)));

        FrameLayout rmTap = new FrameLayout(this);
        rmTap.setPadding(dp(8), dp(4), dp(8), dp(4));
        rmTap.addView(new MonoIcons.TrashIcon(this), new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        rmTap.setOnClickListener(v -> removeWidget(pw));
        controls.addView(rmTap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)));

        controls.addView(makeChip("Done", this::clearWidgetEdit));

        overlay.addView(controls, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        overlay.setOnClickListener(v -> clearWidgetEdit());
        widgetEditOverlay = overlay;
        homeCanvas.addView(overlay);
        positionWidgetView(pw);
    }

    private TextView makeChip(String label, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(Typeface.SERIF);
        tv.setPadding(dp(7), dp(4), dp(7), dp(4));
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    private void resizeWidget(PlacedWidget pw, int dx, int dy) {
        int newSX = Math.max(1, Math.min(gridCols, pw.spanX + dx));
        int newSY = Math.max(1, Math.min(gridRows, pw.spanY + dy));
        pw.spanX = newSX;
        pw.spanY = newSY;
        pw.col = clampCol(pw.col, pw.spanX);
        pw.row = clampRow(pw.row, pw.spanY);
        positionWidgetView(pw);
        saveWidgets();
    }

    private void clearWidgetEdit() {
        if (widgetEditOverlay != null) {
            homeCanvas.removeView(widgetEditOverlay);
            widgetEditOverlay = null;
        }
        editingWidget = null;
    }

    private void removeWidget(PlacedWidget pw) {
        clearWidgetEdit();
        if (pw.wrapper != null) homeCanvas.removeView(pw.wrapper);
        placedWidgets.remove(pw);
        try { appWidgetHost.deleteAppWidgetId(pw.id); } catch (Throwable ignored) {}
        saveWidgets();
    }

    private void saveWidgets() {
        try {
            JSONArray arr = new JSONArray();
            for (PlacedWidget w : placedWidgets) {
                JSONObject o = new JSONObject();
                o.put("id", w.id);
                o.put("col", w.col);
                o.put("row", w.row);
                o.put("spanX", w.spanX);
                o.put("spanY", w.spanY);
                arr.put(o);
            }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_WIDGETS, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private void loadWidgets() {
        clearWidgetEdit();
        for (PlacedWidget w : placedWidgets) {
            if (w.wrapper != null) homeCanvas.removeView(w.wrapper);
        }
        placedWidgets.clear();
        String raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_WIDGETS, null);
        if (raw == null || raw.isEmpty()) return;
        boolean dirty = false;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                int id = o.getInt("id");
                AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(id);
                if (info == null) {
                    dirty = true;
                    continue;
                }
                PlacedWidget pw = new PlacedWidget();
                pw.id = id;
                pw.spanX = Math.max(1, Math.min(8, o.optInt("spanX", 2)));
                pw.spanY = Math.max(1, Math.min(8, o.optInt("spanY", 2)));
                pw.col = Math.max(0, o.optInt("col", 0));
                pw.row = Math.max(0, o.optInt("row", 0));
                placedWidgets.add(pw);
                attachWidgetView(pw, info);
            }
        } catch (Throwable ignored) {}
        if (dirty) saveWidgets();
    }

    // ---- Common Launcher Methods ----

    private void launchApp(String pkg, String cls) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setClassName(pkg, cls);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(i); } catch (Throwable ignored) {}
    }

    @Override
    public void onBackPressed() {
        if (editingWidget != null) {
            clearWidgetEdit();
        } else if (widgetPickerOpen) {
            setWidgetPickerOpen(false);
        } else if (homeActionOpen) {
            setHomeActionOpen(false);
        } else if (menuOpen) {
            setMenuOpen(false, true);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        clearWidgetEdit();
        if (widgetPickerOpen) setWidgetPickerOpen(false);
        if (homeActionOpen) setHomeActionOpen(false);
        if (menuOpen) setMenuOpen(false, true);
    }

    @Override
    protected void onStart() {
        super.onStart();
        try { appWidgetHost.startListening(); } catch (Throwable ignored) {}
    }

    @Override
    protected void onStop() {
        super.onStop();
        try { appWidgetHost.stopListening(); } catch (Throwable ignored) {}
        clearWidgetEdit();
        if (menuOpen) setMenuOpen(false, false);
        if (widgetPickerOpen) setWidgetPickerOpen(false);
        if (homeActionOpen) setHomeActionOpen(false);
    }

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
        rebuildAppMenu();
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

    private class WidgetAdapter extends BaseAdapter {
        @Override public int getCount() { return widgetEntries.size(); }
        @Override public Object getItem(int i) { return widgetEntries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            ImageView iv;
            TextView title, sub;
            if (convertView == null) {
                row = new LinearLayout(HomeActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                row.setBackground(roundRect(0x55122018, 0x33FFFFFF, dp(1), 10));

                iv = new ImageView(HomeActivity.this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(iv, new LinearLayout.LayoutParams(dp(96), dp(58)));

                LinearLayout txt = new LinearLayout(HomeActivity.this);
                txt.setOrientation(LinearLayout.VERTICAL);
                txt.setPadding(dp(14), 0, 0, 0);

                title = new TextView(HomeActivity.this);
                title.setTextColor(Color.WHITE);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                title.setTypeface(Typeface.SERIF);
                title.setMaxLines(1);
                title.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(title);

                sub = new TextView(HomeActivity.this);
                sub.setTextColor(0xBBFFFFFF);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                sub.setTypeface(Typeface.SERIF);
                sub.setPadding(0, dp(2), 0, 0);
                txt.addView(sub);

                row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.setTag(new Object[]{iv, title, sub});
            } else {
                row = (LinearLayout) convertView;
                Object[] h = (Object[]) row.getTag();
                iv = (ImageView) h[0];
                title = (TextView) h[1];
                sub = (TextView) h[2];
            }
            WidgetEntry e = widgetEntries.get(position);
            iv.setImageDrawable(e.preview);
            title.setText(e.label);
            sub.setText(e.appName + "  ·  " + e.spanX + "×" + e.spanY);
            return row;
        }
    }
}
