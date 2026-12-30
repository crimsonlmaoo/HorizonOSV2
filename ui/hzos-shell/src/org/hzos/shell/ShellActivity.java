package org.hzos.shell;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A clean-room, AOSP-only home shell for a dual-eye shared-panel VR display.
 *
 * On a single 3664x1920 panel where the left half feeds the left lens and the
 * right half feeds the right lens, the home UI is rendered once per eye half
 * (identical side-by-side panes) so each eye sees a complete, correctly scaled
 * interface. On an ordinary single-view display it renders one pane.
 */
public final class ShellActivity extends Activity {
    private static final String TAG = "HzosShell";
    private static final int MAX_APP_TILES = 12;
    /** Global UI scale; the per-eye pane already halves the layout width. */
    private static final float UI_SCALE = 0.90f;
    private final Handler handler = new Handler();
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("EEE, MMM d  ·  h:mm a", Locale.getDefault());
    private final List<TextView> clockViews = new ArrayList<>();
    private final List<TextView> batteryViews = new ArrayList<>();
    private final List<FrameLayout> panes = new ArrayList<>();
    private final List<View> activePanels = new ArrayList<>();
    private FrameLayout root;
    private SoundPool soundPool;
    private final Set<Integer> loadedSounds = new HashSet<>();
    private int focusSound;
    private int clickSound;
    private int backSound;
    private int panelOpenSound;
    private long lastFocusSoundAt;

    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            String clock = clockFormat.format(new Date());
            String battery = readBatteryLabel();
            for (TextView view : clockViews) view.setText(clock);
            for (TextView view : batteryViews) view.setText(battery);
            handler.postDelayed(this, 30_000L);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        initializeSounds();
        setImmersiveMode();
        setContentView(R.layout.activity_shell);
        root = findViewById(R.id.shell_root);
        root.setBackgroundColor(0xFF080B13);
        root.setFocusableInTouchMode(true);
        root.setKeepScreenOn(true);
        root.addView(new EnvironmentBackground(), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        boolean dualEye = width >= 2400 && width > height * 3 / 2;
        LinearLayout stereo = new LinearLayout(this);
        stereo.setOrientation(LinearLayout.HORIZONTAL);
        int paneCount = dualEye ? 2 : 1;
        for (int i = 0; i < paneCount; i++) {
            FrameLayout pane = new FrameLayout(this);
            pane.addView(buildHome(), new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            stereo.addView(pane, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
            panes.add(pane);
        }
        root.addView(stereo, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Log.i(TAG, "home panes=" + paneCount + " display=" + width + "x" + height);
        handler.post(clockTick);
    }

    @Override protected void onResume() {
        super.onResume();
        if (soundPool != null) soundPool.autoResume();
        setImmersiveMode();
        handler.removeCallbacks(clockTick);
        handler.post(clockTick);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(clockTick);
        if (soundPool != null) soundPool.autoPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
        loadedSounds.clear();
        super.onDestroy();
    }

    private void initializeSounds() {
        focusSound = resourceId("hzos_ui_focus", "raw");
        clickSound = resourceId("hzos_ui_click", "raw");
        backSound = resourceId("hzos_ui_back", "raw");
        panelOpenSound = resourceId("hzos_ui_panel_open", "raw");
        if (focusSound == 0 && clickSound == 0 && backSound == 0 && panelOpenSound == 0) return;

        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        soundPool = new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attributes).build();
        soundPool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override public void onLoadComplete(SoundPool pool, int sampleId, int status) {
                if (status == 0) loadedSounds.add(sampleId);
                else Log.w(TAG, "v71 UI sound failed to load: " + sampleId + " status=" + status);
            }
        });
        focusSound = loadSound(focusSound);
        clickSound = loadSound(clickSound);
        backSound = loadSound(backSound);
        panelOpenSound = loadSound(panelOpenSound);
    }

    private int loadSound(int resourceId) {
        if (resourceId == 0 || soundPool == null) return 0;
        try {
            return soundPool.load(this, resourceId, 1);
        } catch (RuntimeException error) {
            Log.w(TAG, "v71 UI sound unavailable", error);
            return 0;
        }
    }

    private void playUiSound(int soundId) {
        if (soundId == 0 || soundPool == null || !loadedSounds.contains(soundId)) return;
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audio == null || audio.getStreamVolume(AudioManager.STREAM_SYSTEM) <= 0
                || audio.isStreamMute(AudioManager.STREAM_SYSTEM)) return;
        try {
            soundPool.play(soundId, 0.22f, 0.22f, 1, 0, 1.0f);
        } catch (RuntimeException error) {
            Log.w(TAG, "v71 UI sound playback failed", error);
        }
    }

    private void playFocusSound() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastFocusSoundAt < 100L) return;
        lastFocusSoundAt = now;
        playUiSound(focusSound);
    }

    private int resourceId(String name, String type) {
        return getResources().getIdentifier(name, type, getPackageName());
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) setImmersiveMode();
    }

    @SuppressWarnings("deprecation")
    private void setImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private View buildHome() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(28), dp(20), dp(28), dp(20));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int glyphId = resourceId("hzos_icon_quest_glyph", "drawable");
        if (glyphId != 0) {
            ImageView glyph = new ImageView(this);
            glyph.setImageResource(glyphId);
            glyph.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams glyphLp = new LinearLayout.LayoutParams(dp(23), dp(23));
            glyphLp.rightMargin = dp(8);
            top.addView(glyph, glyphLp);
        }
        TextView brand = text("HZOS  /  HOME", 13, 0xFFE5E9F3, true);
        brand.setLetterSpacing(0.12f);
        top.addView(brand, new LinearLayout.LayoutParams(0, dp(42), 1f));
        TextView clock = text("", 15, 0xFFF4F6FC, true);
        clock.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        top.addView(clock, new LinearLayout.LayoutParams(dp(190), dp(42)));
        clockViews.add(clock);
        TextView battery = text(readBatteryLabel(), 13, 0xFFB7C0D2, false);
        battery.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        LinearLayout.LayoutParams batteryLp = new LinearLayout.LayoutParams(dp(110), dp(42));
        batteryLp.leftMargin = dp(10);
        top.addView(battery, batteryLp);
        batteryViews.add(battery);
        Button quick = actionButton("Quick settings", "Open quick settings", new Runnable() {
            @Override public void run() { showQuickPanel(); }
        });
        LinearLayout.LayoutParams quickLp = new LinearLayout.LayoutParams(dp(142), dp(42));
        quickLp.leftMargin = dp(10);
        top.addView(quick, quickLp);
        page.addView(top);

        TextView title = text(getString(R.string.home_title), 34, 0xFFF8F9FE, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(48));
        titleLp.topMargin = dp(22);
        page.addView(title, titleLp);
        TextView subtitle = text(getString(R.string.home_subtitle), 15, 0xFFB7C0D2, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(28));
        page.addView(subtitle, subLp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(16));
        card.setBackgroundResource(R.drawable.panel_background);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        cardLp.topMargin = dp(18);
        cardLp.bottomMargin = dp(14);
        page.addView(card, cardLp);
        TextView heading = text("Apps", 17, 0xFFE9ECF6, true);
        card.addView(heading, new LinearLayout.LayoutParams(-1, dp(28)));

        ScrollView scroller = new ScrollView(this);
        scroller.setFillViewport(true);
        card.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, dp(6), 0, 0);
        scroller.addView(grid, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        populateApps(grid);

        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER);
        dock.setBackgroundResource(R.drawable.panel_background);
        dock.setPadding(dp(10), dp(8), dp(10), dp(8));
        addDockItem(dock, "2D panel", "Open a local WebView panel", new Runnable() {
            @Override public void run() { showWebPanel(); }
        });
        addDockItem(dock, "Settings", "Open AOSP system settings", new Runnable() {
            @Override public void run() { showSettingsPanel(); }
        });
        addDockItem(dock, "Quick controls", "Open quick settings", new Runnable() {
            @Override public void run() { showQuickPanel(); }
        });
        page.addView(dock, new LinearLayout.LayoutParams(-1, dp(58)));
        return page;
    }

    private void populateApps(LinearLayout grid) {
        List<ResolveInfo> apps = new ArrayList<>();
        Intent query = new Intent(Intent.ACTION_MAIN);
        query.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo info : getPackageManager().queryIntentActivities(query, PackageManager.MATCH_DEFAULT_ONLY)) {
            if (info.activityInfo != null && !getPackageName().equals(info.activityInfo.packageName)) apps.add(info);
        }
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo left, ResolveInfo right) {
                String a = String.valueOf(left.loadLabel(getPackageManager()));
                String b = String.valueOf(right.loadLabel(getPackageManager()));
                return a.compareToIgnoreCase(b);
            }
        });
        addSystemUxTile(apps);
        Log.i(TAG, "launcher apps=" + apps.size());

        final int columns = 4;
        int count = Math.min(MAX_APP_TILES, apps.size());
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row, new LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            final ResolveInfo info = apps.get(i);
            LinearLayout tile = new LinearLayout(this);
            tile.setGravity(Gravity.CENTER);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(dp(10), dp(8), dp(10), dp(8));
            tile.setBackgroundResource(R.drawable.app_tile_background);
            tile.setClickable(true);
            tile.setFocusable(true);
            CharSequence label = info.loadLabel(getPackageManager());
            if (info.activityInfo != null && "com.oculus.systemux".equals(info.activityInfo.packageName)) {
                label = "Device setup";
            }
            tile.setContentDescription("Launch " + label);
            Drawable icon = loadTileIcon(info, label);
            ImageView image = new ImageView(this);
            image.setImageDrawable(icon);
            image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            tile.addView(image, new LinearLayout.LayoutParams(dp(44), dp(44)));
            TextView name = text(String.valueOf(label), 13, 0xFFF4F6FC, true);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-1, dp(25));
            nameLp.topMargin = dp(6);
            tile.addView(name, nameLp);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    playUiSound(clickSound);
                    launch(info);
                }
            });
            tile.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View view, boolean hasFocus) {
                    if (hasFocus) playFocusSound();
                }
            });
            tile.setOnHoverListener(new View.OnHoverListener() {
                @Override public boolean onHover(View view, MotionEvent event) {
                    if (event.getAction() == MotionEvent.ACTION_HOVER_ENTER) playFocusSound();
                    return false;
                }
            });

            LinearLayout.LayoutParams cell = new LinearLayout.LayoutParams(0, dp(96), 1f);
            cell.setMargins(dp(5), dp(5), dp(5), dp(5));
            row.addView(tile, cell);
        }
        if (count == 0) {
            TextView empty = text("No launcher apps are visible yet. Use Settings to configure the base image.",
                    14, 0xFFB7C0D2, false);
            empty.setPadding(dp(8), dp(14), dp(8), dp(14));
            grid.addView(empty, new LinearLayout.LayoutParams(-1, dp(52)));
        }
    }

    /** Surfaces the real v71 SystemUX device-pairing screen as a home tile when it is installed. */
    private void addSystemUxTile(List<ResolveInfo> apps) {
        ComponentName devicePairing = new ComponentName("com.oculus.systemux",
                "com.oculus.panelapp.devicepairing.DevicePairingActivity");
        try {
            ActivityInfo activityInfo = getPackageManager().getActivityInfo(devicePairing, 0);
            if (activityInfo == null) return;
            for (ResolveInfo existing : apps) {
                if (existing.activityInfo != null
                        && devicePairing.getPackageName().equals(existing.activityInfo.packageName)
                        && devicePairing.getClassName().equals(existing.activityInfo.name)) return;
            }
            ResolveInfo info = new ResolveInfo();
            info.activityInfo = activityInfo;
            apps.add(info);
        } catch (PackageManager.NameNotFoundException | RuntimeException error) {
            Log.i(TAG, "v71 SystemUX device setup tile unavailable: " + error);
        }
    }

    private Drawable loadTileIcon(ResolveInfo info, CharSequence label) {
        String text = String.valueOf(label).toLowerCase(Locale.ROOT);
        String packageName = info.activityInfo == null ? "" : info.activityInfo.packageName.toLowerCase(Locale.ROOT);
        if (packageName.equals("com.oculus.systemux")) {
            // The SystemUX launcher icon is a near-black square that vanishes on the dark tile;
            // use the staged v71 Meta glyph instead.
            int glyphId = resourceId("hzos_icon_quest_glyph", "drawable");
            if (glyphId != 0) {
                try {
                    return getDrawable(glyphId);
                } catch (RuntimeException error) {
                    Log.w(TAG, "v71 Meta glyph unavailable", error);
                }
            }
        }
        String key = null;
        if (text.contains("calendar") || packageName.contains("calendar")) key = "calendar";
        else if (text.contains("clock") || packageName.contains("clock")) key = "clock";
        else if (text.contains("message") || text.contains("sms") || packageName.contains("messag")) key = "messaging";
        else if (text.contains("phone") || text.contains("dialer") || packageName.contains("dialer")) key = "phone";
        else if (text.contains("settings") || packageName.contains("settings")) key = "settings";
        if (key != null) {
            int customId = resourceId("hzos_icon_" + key, "drawable");
            if (customId != 0) {
                try {
                    Drawable icon = getDrawable(customId);
                    if (icon != null) {
                        // v71 framework permission glyphs are grayscale+alpha masks meant to be tinted
                        // by the host UI; the Settings launcher icon is already full color.
                        if (!"settings".equals(key)) {
                            icon = icon.mutate();
                            icon.setTint(0xFFDCE6FF);
                        }
                        return icon;
                    }
                } catch (RuntimeException error) {
                    Log.w(TAG, "v71 tile icon unavailable: " + key, error);
                }
            }
        }
        return info.loadIcon(getPackageManager());
    }

    private void launch(ResolveInfo info) {
        if (info.activityInfo == null) return;
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setComponent(new ComponentName(info.activityInfo.packageName, info.activityInfo.name));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "This app cannot be opened from the current system image.", Toast.LENGTH_SHORT).show();
        }
    }

    private interface PanelFactory { View create(); }

    private void showQuickPanel() {
        showPanel(new PanelFactory() {
            @Override public View create() { return buildQuickPanel(); }
        }, Gravity.TOP | Gravity.END, dp(410));
    }

    private View buildQuickPanel() {
        LinearLayout content = panelContent("Quick settings", "System controls are provided by the AOSP settings service.");
        addPanelAction(content, "Wi-Fi settings", Settings.ACTION_WIFI_SETTINGS);
        addPanelAction(content, "Bluetooth settings", Settings.ACTION_BLUETOOTH_SETTINGS);
        addPanelAction(content, "Display settings", Settings.ACTION_DISPLAY_SETTINGS);
        addPanelAction(content, "All settings", Settings.ACTION_SETTINGS);
        return content;
    }

    private void showSettingsPanel() {
        showPanel(new PanelFactory() {
            @Override public View create() { return buildSettingsPanel(); }
        }, Gravity.CENTER, dp(490));
    }

    private View buildSettingsPanel() {
        LinearLayout content = panelContent("HZOS settings", "This shell keeps device policy and authentication in Android system services.");
        addPanelAction(content, "Network", Settings.ACTION_WIFI_SETTINGS);
        addPanelAction(content, "Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS);
        addPanelAction(content, "Display and accessibility", Settings.ACTION_DISPLAY_SETTINGS);
        addPanelAction(content, "System settings", Settings.ACTION_SETTINGS);
        return content;
    }

    private LinearLayout panelContent(String title, String hint) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(18), dp(22), dp(20));
        TextView titleView = text(title, 22, 0xFFF7F8FC, true);
        content.addView(titleView, new LinearLayout.LayoutParams(-1, dp(38)));
        TextView hintView = text(hint, 13, 0xFFB7C0D2, false);
        hintView.setMaxLines(3);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-1, -2);
        hintLp.bottomMargin = dp(14);
        content.addView(hintView, hintLp);
        return content;
    }

    private void addPanelAction(LinearLayout content, String label, final String action) {
        Button button = actionButton(label, label, new Runnable() {
            @Override public void run() { dismissPanel(); openSettings(action); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.topMargin = dp(6);
        content.addView(button, lp);
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException | SecurityException error) {
            Toast.makeText(this, "The requested settings screen is not available in this image.", Toast.LENGTH_SHORT).show();
        }
    }

    private void showWebPanel() {
        showPanel(new PanelFactory() {
            @Override public View create() { return buildWebPanel(); }
        }, Gravity.CENTER, dp(620));
    }

    private View buildWebPanel() {
        LinearLayout content = panelContent("2D panel preview", "Local WebView placeholder for future flat Android surfaces.");
        WebView web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        web.setBackgroundColor(0xFF111827);
        web.loadDataWithBaseURL(null,
                "<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"
                        + "<style>body{font:20px sans-serif;color:#eef;background:#111827;padding:24px}"
                        + "small{color:#aab7ce}</style><h2>HZOS 2D surface</h2>"
                        + "<p>This is a local placeholder. A future compositor bridge can present an Android app here.</p>"
                        + "<small>No remote content or proprietary assets are loaded.</small>",
                "text/html", "UTF-8", null);
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(-1, dp(235));
        webLp.bottomMargin = dp(12);
        content.addView(web, webLp);
        Button close = actionButton("Close panel", "Close 2D panel", new Runnable() {
            @Override public void run() { dismissPanel(); }
        });
        content.addView(close, new LinearLayout.LayoutParams(-1, dp(46)));
        return content;
    }

    /** Shows one identical panel instance in each eye pane, or one on single-view displays. */
    private void showPanel(PanelFactory factory, int gravity, int width) {
        dismissPanel();
        playUiSound(panelOpenSound);
        for (FrameLayout pane : panes) {
            final FrameLayout scrim = new FrameLayout(this);
            scrim.setBackgroundColor(0xB9000000);
            scrim.setClickable(true);
            scrim.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { dismissPanel(); }
            });
            View content = factory.create();
            content.setBackgroundResource(R.drawable.panel_background);
            content.setClickable(true);
            content.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) { /* consume panel taps */ }
            });
            FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(width,
                    FrameLayout.LayoutParams.WRAP_CONTENT, gravity);
            panelLp.setMargins(dp(20), dp(18), dp(20), dp(18));
            scrim.addView(content, panelLp);
            pane.addView(scrim, new FrameLayout.LayoutParams(-1, -1));
            activePanels.add(scrim);
        }
    }

    private void dismissPanel() {
        if (activePanels.isEmpty()) return;
        playUiSound(backSound);
        for (View panel : activePanels) {
            if (panel.getParent() instanceof FrameLayout) ((FrameLayout) panel.getParent()).removeView(panel);
        }
        activePanels.clear();
    }

    private void addDockItem(LinearLayout dock, String label, String description, final Runnable action) {
        Button button = actionButton(label, description, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.setMargins(dp(5), 0, dp(5), 0);
        dock.addView(button, lp);
    }

    private Button actionButton(String label, String description, final Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(13));
        button.setTextColor(0xFFF4F6FC);
        button.setAllCaps(false);
        button.setContentDescription(description);
        button.setBackgroundResource(R.drawable.app_tile_background);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(10), 0, dp(10), 0);
        button.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                playUiSound(clickSound);
                action.run();
            }
        });
        return button;
    }

    private TextView text(String value, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, sp(size));
        view.setTextColor(color);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return view;
    }

    private String readBatteryLabel() {
        Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery == null) return "Battery";
        int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level < 0 || scale <= 0) return "Battery";
        return Math.max(0, Math.min(100, level * 100 / scale)) + "% battery";
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density * UI_SCALE);
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity * UI_SCALE;
    }

    @Override public void onBackPressed() {
        if (!activePanels.isEmpty()) dismissPanel();
        else super.onBackPressed();
    }

    /** Procedurally drawn environment; it contains no imported Horizon imagery. */
    private final class EnvironmentBackground extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        EnvironmentBackground() { super(ShellActivity.this); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            paint.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    new int[]{0xFF151B33, 0xFF111726, 0xFF080B13}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(new RadialGradient(w * 0.72f, h * 0.12f, Math.max(w, h) * 0.68f,
                    new int[]{0x665A4CA8, 0x0010182B}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(new RadialGradient(w * 0.18f, h * 0.82f, Math.max(w, h) * 0.55f,
                    new int[]{0x33418A9B, 0x00081018}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            paint.setColor(0x227F8BA8);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            Path arc = new Path();
            arc.moveTo(-w * 0.05f, h * 0.94f);
            arc.cubicTo(w * 0.25f, h * 0.62f, w * 0.72f, h * 0.62f, w * 1.05f, h * 0.93f);
            canvas.drawPath(arc, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
