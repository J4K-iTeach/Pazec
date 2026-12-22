package com.j4k.pazec;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebRequestError;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.WebResponse;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pazec V0.6 (BETA)
 * Pazec: Android browser with built-in network capture.
 * Capture happens inside Pazec's engine, before TLS encryption and after
 * decryption, so no proxy/certificate is needed for sites opened here.
 * Any VPN app can stay on: Pazec captures before traffic enters the VPN.
 */
public class MainActivity extends Activity {
    // Home is a native screen only. It is never loaded as a web page:
    // the old home.html page broke offline and leaked its internal
    // resource URL into the address bar.
    private static final String HOME_URL = "pazec://home";
    private static final String EXTENSION_LOCATION = "resource://android/assets/pazec-capture/";
    private static final String EXTENSION_ID = "pazec-capture@j4k.iteach";
    private static final int MAX_CAPTURES = 600;

    // Lemur-style black/gray theme, Pazec emerald accent kept.
    private static final int BG = Color.rgb(18, 18, 20);
    private static final int BORDER = Color.rgb(52, 52, 58);
    private static final int PANEL = Color.rgb(34, 34, 38);
    private static final int PANEL_2 = Color.rgb(44, 44, 49);
    private static final int TEXT = Color.rgb(245, 245, 247);
    private static final int MUTED = Color.rgb(158, 158, 166);
    private static final int ACCENT = Color.rgb(46, 230, 168);
    private static final int BLUE = Color.rgb(83, 178, 255);
    private static final int WARN = Color.rgb(255, 190, 92);
    private static final int BAD = Color.rgb(255, 107, 107);

    private static GeckoRuntime runtime;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Tab> tabs = new ArrayList<>();
    private final List<JSONObject> captures = new ArrayList<>();
    private final Map<String, JSONObject> captureById = new LinkedHashMap<>();
    private final List<JSONObject> filtered = new ArrayList<>();

    private GeckoView geckoView;
    private EditText addressBar;
    private TextView statusChip;
    private Button tabsButton;
    private Button backButton;
    private Button forwardButton;
    private TextView networkLabel;
    private LinearLayout homePanel;
    private LinearLayout toolbarView;
    private LinearLayout bottomBar;
    private LinearLayout toolsPanel;
    private LinearLayout tabsPanel;
    private LinearLayout tabsList;
    private EditText tabSearch;
    private LinearLayout toolsList;
    private int lastCountShown = -1;
    private ProgressBar progressBar;

    private LinearLayout networkPanel;
    private TextView networkStats;
    private EditText networkSearch;
    private ListView networkList;
    private CaptureAdapter captureAdapter;
    private String activeFilter = "All";
    private boolean capturePaused = true;
    private Button networkPauseButton;
    private Button captureFloat;
    private boolean holdSuppressClick;
    private boolean bodyCapture = true;
    private boolean refreshQueued = false;

    private LinearLayout listPanel;
    private TextView listTitle;
    private LinearLayout listItems;
    private Button listClearButton;
    private LinearLayout detailPanel;
    private TextView detailTitle;
    private TextView detailBody;
    private JSONObject selectedCapture;
    private String detailTab = "Overview";
    private String snippetLanguage = "cURL";
    private boolean includeSecrets = false;

    private WebExtension captureExtension;
    private WebExtension.Port capturePort;
    private GeckoSession.PermissionDelegate.Callback pendingAndroidPermission;
    private GeckoResult<GeckoSession.PromptDelegate.PromptResponse> pendingFileResult;
    private GeckoSession.PromptDelegate.FilePrompt pendingFilePrompt;
    private SharedPreferences prefs;
    private int currentTabIndex = 0;
    private boolean updateDialogShown;
    private boolean fullScreen;
    private static boolean crashLoggerInstalled;
    private final java.util.Queue<Object[]> pendingPermissionQueue =
            new java.util.ArrayDeque<>();

    private static final class Tab {
        final GeckoSession session;
        String title = "New tab";
        String url = HOME_URL;
        boolean canGoBack;
        boolean canGoForward;
        boolean desktop;
        boolean privateMode;
        boolean javascript = true;
        boolean trackingProtection;
        boolean loading;
        boolean popup;
        boolean active;
        boolean painted;
        int paintRecoveries;
        long lastCrashReload;
        String uaLabel = "Pazec default";
        Bitmap favicon;
        String faviconHost;

        Tab(GeckoSession session) {
            this.session = session;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pazec", MODE_PRIVATE);
        installCrashLogger();
        bodyCapture = prefs.getBoolean("bodyCapture", true);
        capturePaused = true;
        buildUi();

        if (runtime == null) {
            // No separate extensions process: on low-memory phones like
            // the A05 the extra process gets content processes killed,
            // which shows as blank/glitching pages.
            // Low-memory phone tuning: one content process instead of
            // fission/isolated processes; hardware WebRender because
            // software rendering made real websites lag.
            GeckoRuntimeSettings settings = new GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(true)
                    .fissionEnabled(false)
                    .isolatedProcessEnabled(false)
                    .lowMemoryDetection(true)
                    .configFilePath(writeGeckoConfig())
                    .build();
            runtime = GeckoRuntime.create(this, settings);
            try {
                runtime.getSettings().setFontSizeFactor(
                        prefs.getFloat("fontSizeFactor", 1f));
            } catch (Exception ignored) {}
        }
        installCaptureExtension();

        String startUrl = HOME_URL;
        Intent intent = getIntent();
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            startUrl = intent.getData().toString();
        }
        createTab(startUrl, true);
        updateStatusChip();
        handler.postDelayed(() -> checkForUpdates(false), 2500);
            }

    private void installCrashLogger() {
        // Activity recreation must not stack another wrapper each time,
        // or one crash gets appended to the log once per recreation.
        if (crashLoggerInstalled) return;
        crashLoggerInstalled = true;
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                java.io.StringWriter trace = new java.io.StringWriter();
                error.printStackTrace(new java.io.PrintWriter(trace));
                File file = new File(getFilesDir(), "pazec-crash.log");
                try (FileWriter writer = new FileWriter(file, true)) {
                    writer.write("\n=== " + new java.util.Date() + " ===\n");
                    writer.write("Pazec " + installedVersionCode() + " – "
                            + Build.MANUFACTURER + " " + Build.MODEL
                            + " – Android " + Build.VERSION.RELEASE + "\n");
                    writer.write(trace.toString());
                }
            } catch (Exception ignored) {}
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    private void sendCrashLog() {
        String log = "";
        try {
            File file = new File(getFilesDir(), "pazec-crash.log");
            if (file.exists()) {
                byte[] bytes = java.nio.file.Files.readAllBytes(file.toPath());
                log = new String(bytes, StandardCharsets.UTF_8);
                if (log.length() > 12000) log = log.substring(log.length() - 12000);
            }
        } catch (Exception ignored) {}
        if (log.isEmpty()) log = "No crash recorded yet. Describe the problem here:";
        Intent email = new Intent(Intent.ACTION_SENDTO,
                Uri.parse("mailto:j4kiteach@gmail.com"));
        email.putExtra(Intent.EXTRA_SUBJECT, "Pazec crash log – support");
        email.putExtra(Intent.EXTRA_TEXT,
                "Pazec support report\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL
                        + "\nAndroid: " + Build.VERSION.RELEASE + "\n\n" + log);
        try {
            startActivity(email);
        } catch (Exception e) {
            copyText(log, "Crash log copied – send to j4kiteach@gmail.com");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        reactivatePage();
        // Also check on resume (throttled hourly): if the app was
        // already open when a new version released, the startup-only
        // check would never show the update popup.
        long lastCheck = prefs == null ? 0 : prefs.getLong("lastUpdateCheck", 0);
        if (System.currentTimeMillis() - lastCheck > 60L * 60 * 1000) {
            if (prefs != null) prefs.edit()
                    .putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
            handler.postDelayed(() -> checkForUpdates(false), 1500);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            createTab(intent.getData().toString(), true);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (pendingFileResult != null && pendingFilePrompt != null) {
            try { pendingFileResult.complete(pendingFilePrompt.dismiss()); }
            catch (Exception ignored) {}
            pendingFileResult = null;
            pendingFilePrompt = null;
        }
        if (pendingAndroidPermission != null) {
            try { pendingAndroidPermission.reject(); } catch (Exception ignored) {}
            pendingAndroidPermission = null;
        }
        for (Object[] queued : pendingPermissionQueue) {
            try {
                ((GeckoSession.PermissionDelegate.Callback) queued[1]).reject();
            } catch (Exception ignored) {}
        }
        pendingPermissionQueue.clear();
        // Sessions belong to this activity instance; a recreated activity
        // builds its own tabs, so leaving these open only leaks Gecko
        // sessions (and this activity, via their delegates).
        for (Tab tab : tabs) {
            try { tab.session.close(); } catch (Exception ignored) {}
        }
        tabs.clear();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- UI

    private String writeGeckoConfig() {
        try {
            java.io.File file = new java.io.File(getFilesDir(), "pazec-geckoview-config.yaml");
            try (java.io.FileWriter writer = new java.io.FileWriter(file)) {
                writer.write("prefs:\n");
                writer.write("  gfx.webrender.software: false\n");
                writer.write("  layers.acceleration.force-enabled: true\n");
                writer.write("  image.mem.decodeondraw: true\n");
                writer.write("  fission.autostart: false\n");
                writer.write("  dom.ipc.processCount: 1\n");
                // Faster real websites: HTTP/3, DNS prefetch and
                // preconnect warm up connections early, bigger disk
                // cache makes repeat visits instant, autoplay off
                // stops heavy video competing with first paint.
                writer.write("  network.http.http3.enable: true\n");
                writer.write("  network.dns.disablePrefetch: false\n");
                writer.write("  network.preconnect: true\n");
                writer.write("  browser.cache.disk.capacity: 262144\n");
                writer.write("  media.autoplay.default: 5\n");
                writer.write("  image.mem.max_decoded_image_kb: 65536\n");
            }
            return file.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        // Actual system inset per device: no overlap, no excess gap.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, 0);
            return insets;
        });

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // Browser toolbar, familiar like Chrome / Firefox / DuckDuckGo:
        // navigation, one address pill, tab count, menu.
        LinearLayout toolbar = row();
        toolbarView = toolbar;
        toolbar.setPadding(dp(10), dp(6), dp(6), dp(6));
        // Real-browser layout like Chrome / DuckDuckGo: address bar,
        // tab count, and the three-dot menu on the right. Navigation
        // actions live in the menu and on the system back button.
        backButton = navButton(IconView.BACK);
        forwardButton = navButton(IconView.FORWARD);

        LinearLayout addressBox = row();
        addressBox.setPadding(dp(10), 0, dp(6), 0);
        addressBox.setBackground(bordered(PANEL, 999, BORDER));
        IconView lock = new IconView(this, IconView.LOCK, ACCENT);
        addressBox.addView(lock, new LinearLayout.LayoutParams(dp(16), dp(16)));
        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setHint("Search or enter address");
        addressBar.setHintTextColor(MUTED);
        addressBar.setTextColor(TEXT);
        addressBar.setTextSize(16);
        addressBar.setSelectAllOnFocus(true);
        addressBar.setPadding(dp(7), dp(7), dp(4), dp(7));
        addressBar.setBackgroundColor(Color.TRANSPARENT);
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (addressBar.hasFocus()) showAddressSuggestions(s.toString());
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        addressBar.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigate(addressBar.getText().toString());
                return true;
            }
            return false;
        });
        addressBox.addView(addressBar, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams addressParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        addressParams.setMargins(0, 0, dp(6), 0);
        toolbar.addView(addressBox, addressParams);

        // Tabs button lives in the bottom bar, not the top toolbar.
        // No three-dot menu on top (Menu lives in the bottom bar).
        // Reload takes its place: useful on every website and not
        // duplicated in the bottom navigation or home shortcuts.
        FrameLayout reload = new FrameLayout(this);
        reload.setBackground(bordered(PANEL, 12, BORDER));
        IconView reloadIcon = new IconView(this, IconView.RELOAD, TEXT);
        FrameLayout.LayoutParams reloadIconParams =
                new FrameLayout.LayoutParams(dp(20), dp(20));
        reloadIconParams.gravity = Gravity.CENTER;
        reload.addView(reloadIcon, reloadIconParams);
        LinearLayout.LayoutParams reloadParams =
                new LinearLayout.LayoutParams(dp(44), dp(44));
        reloadParams.setMargins(dp(4), 0, 0, 0);
        reload.setLayoutParams(reloadParams);
        reload.setOnClickListener(v -> {
            if (!tabs.isEmpty() && hasWebPage()) currentTab().session.reload();
        });
        toolbar.addView(reload);
        main.addView(toolbar);


        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        // Always present at fixed height: toggling GONE/VISIBLE
        // resized the Gecko surface on every load and glitched paint.
        progressBar.setProgress(0);
        main.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(3)));

        geckoView = new GeckoView(this);
        geckoView.setBackgroundColor(BG);
        // No coverUntilFirstPaint: if Gecko misses the first-paint
        // notification the cover stays forever and the page is blank
        // dark even though it loaded (smmflare.com screenshot).
        main.addView(geckoView, new LinearLayout.LayoutParams(-1, 0, 1));

        // Lemur-style bottom bar, Pazec own version. It is part of
        // the layout from startup, so the Gecko surface is sized
        // once and never resized during page loads.
        bottomBar = row();
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setBackgroundColor(PANEL);
        bottomBar.setPadding(dp(18), dp(6), dp(18), dp(6));
        bottomBar.addView(bottomNavButton(IconView.HOME, () -> navigate(HOME_URL)));
        // No + in the bottom navigation; new tab lives in Tools and the Tabs panel.
        LinearLayout tabsSlot = new LinearLayout(this);
        tabsSlot.setGravity(Gravity.CENTER);
        tabsButton = smallButton("1");
        tabsButton.setTextSize(13);
        tabsButton.setTypeface(Typeface.DEFAULT_BOLD);
        tabsButton.setPadding(0, 0, 0, 0);
        tabsButton.setBackground(bordered(PANEL_2, 8, BORDER));
        tabsButton.setOnClickListener(v -> showTabs());
        tabsSlot.addView(tabsButton, new LinearLayout.LayoutParams(dp(30), dp(30)));
        tabsSlot.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1));
        bottomBar.addView(tabsSlot);
        bottomBar.addView(bottomNavButton(IconView.NETWORK, () -> {
            networkPanel.setVisibility(View.VISIBLE);
            refreshNetwork();
        }));
        bottomBar.addView(bottomNavButton(IconView.MENU, this::showTools));
        main.addView(bottomBar, new LinearLayout.LayoutParams(-1, dp(56)));


        buildHomePanel(root);
        buildNetworkPanel(root);
        buildDetailPanel(root);
        buildToolsPanel(root);
        buildTabsPanel(root);
        buildListPanel(root);
        captureFloat = smallButton("Capture: 0");
        captureFloat.setTextSize(13);
        captureFloat.setPadding(dp(8), 0, dp(8), 0);
        captureFloat.setSingleLine(true);
        captureFloat.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams floatParams = new FrameLayout.LayoutParams(dp(148), dp(40));
        floatParams.gravity = Gravity.TOP | Gravity.START;
        int screenW0 = getResources().getDisplayMetrics().widthPixels;
        int screenH0 = getResources().getDisplayMetrics().heightPixels;
        floatParams.leftMargin = Math.max(dp(10), Math.min(
                prefs.getInt("floatX", screenW0 - dp(158)), screenW0 - dp(158)));
        floatParams.topMargin = Math.max(dp(60), Math.min(
                prefs.getInt("floatY", screenH0 - dp(180)), screenH0 - dp(120)));
        root.addView(captureFloat, floatParams);
        captureFloat.setOnLongClickListener(v -> true);
        captureFloat.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean moved;
            private boolean holdOpened;
            private Runnable holdUi;
            @Override public boolean onTouch(View v, MotionEvent e) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = e.getRawX(); downY = e.getRawY();
                    startX = lp.leftMargin; startY = lp.topMargin; moved = false; holdOpened = false;
                    holdUi = () -> {
                        holdOpened = true;
                        toolsPanel.setVisibility(View.GONE);
                        networkPanel.setVisibility(View.VISIBLE);
                        refreshNetwork();
                        toast("Capture UI");
                    };
                    handler.postDelayed(holdUi, 500);
                    return false;
                }
                if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    int dx = (int) (e.getRawX() - downX);
                    int dy = (int) (e.getRawY() - downY);
                    if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) {
                        moved = true;
                        if (holdUi != null) handler.removeCallbacks(holdUi);
                    }
                    if (moved) {
                        int screenW = getResources().getDisplayMetrics().widthPixels;
                        int screenH = getResources().getDisplayMetrics().heightPixels;
                        lp.leftMargin = Math.max(0, Math.min(startX + dx, screenW - dp(148)));
                        lp.topMargin = Math.max(dp(60), Math.min(startY + dy, screenH - dp(120)));
                        v.setLayoutParams(lp);
                        return true;
                    }
                    return false;
                }
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    if (holdUi != null) handler.removeCallbacks(holdUi);
                    if (holdOpened) holdSuppressClick = true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP && moved) {
                    int screenW = getResources().getDisplayMetrics().widthPixels;
                    lp.leftMargin = lp.leftMargin + dp(60) < screenW / 2 ? dp(10) : screenW - dp(158);
                    v.setLayoutParams(lp);
                    prefs.edit().putInt("floatX", lp.leftMargin).putInt("floatY", lp.topMargin).apply();
                    return true;
                }
                return false;
            }
        });
        captureFloat.setOnClickListener(v -> {
            // The click after a 0.5s hold must not also toggle capture:
            // hold opens the Capture UI only, tap toggles only.
            if (holdSuppressClick) { holdSuppressClick = false; return; }
            setCaptureEnabled(capturePaused);
            toast(capturePaused ? "Capture OFF" : "Capture ON");
        });
        updateCaptureFloat();
        setContentView(root);
    }

    /** Native welcome screen: visible instantly at startup, no page
     *  loading. Gecko loads behind it; navigating hides it. */
    private void buildHomePanel(FrameLayout root) {
        homePanel = new LinearLayout(this);
        homePanel.setOrientation(LinearLayout.VERTICAL);
        homePanel.setGravity(Gravity.CENTER);
        homePanel.setBackgroundColor(BG);
        homePanel.setPadding(dp(28), dp(28), dp(28), dp(34));
        WordmarkView title = new WordmarkView(this);
        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(-2, dp(64));
        titleParams.gravity = Gravity.CENTER_HORIZONTAL;
        homePanel.addView(title, titleParams);
        LinearLayout searchRow = row();
        searchRow.setPadding(dp(16), dp(4), dp(4), dp(4));
        searchRow.setBackground(bordered(PANEL, 999, BORDER));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(56));
        searchParams.setMargins(0, dp(26), 0, 0);
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Search or enter address");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(16);
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigate(input.getText().toString());
                return true;
            }
            return false;
        });
        searchRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        Button go = smallButton("Go");
        go.setTextColor(Color.rgb(4, 37, 27));
        go.setBackground(bordered(ACCENT, 999, ACCENT));
        go.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(44)));
        go.setOnClickListener(v -> navigate(input.getText().toString()));
        searchRow.addView(go);
        homePanel.addView(searchRow, searchParams);
        LinearLayout shortcuts = row();
        shortcuts.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams shortcutParams =
                new LinearLayout.LayoutParams(-1, -2);
        shortcutParams.setMargins(0, dp(30), 0, 0);
        shortcuts.addView(homeShortcut(IconView.BOOKMARK, "Bookmarks", this::showBookmarks));
        shortcuts.addView(homeShortcut(IconView.HISTORY, "History", this::showHistory));
        shortcuts.addView(homeShortcut(IconView.EXPORT, "Downloads", this::showDownloads));
        // No Network shortcut on home; Network stays in the bottom bar.
        homePanel.addView(shortcuts, shortcutParams);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -1);
        params.topMargin = 0;
        // Stop above the 56dp bottom bar: a full-height overlay
        // covered it, so Home/New tab/Network/Menu were untappable
        // on the home screen.
        params.bottomMargin = dp(56);
        root.addView(homePanel, params);
    }

    private LinearLayout homeShortcut(int iconType, String label, Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        LinearLayout circle = new LinearLayout(this);
        circle.setGravity(Gravity.CENTER);
        circle.setBackground(bordered(PANEL, 999, BORDER));
        circle.addView(new IconView(this, iconType, TEXT),
                new LinearLayout.LayoutParams(dp(24), dp(24)));
        item.addView(circle, new LinearLayout.LayoutParams(dp(58), dp(58)));
        TextView name = text(label, 12, MUTED, false);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(7), 0, 0);
        item.addView(name);
        item.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        item.setLayoutParams(params);
        return item;
    }

    private boolean isHomeUrl(String url) {
        return url == null || url.startsWith(HOME_URL)
                || url.contains("android/assets/home.html");
    }

    private void showHome(Tab tab) {
        tab.url = HOME_URL;
        tab.title = "New tab";
        tab.loading = false;
        try { tab.session.loadUri("about:blank"); } catch (Exception ignored) {}
        if (tab == currentTab()) {
            if (!addressBar.hasFocus()) addressBar.setText("");
            updateHomePanel();
        }
    }

    private void updateHomePanel() {
        if (homePanel == null || tabs.isEmpty()) return;
        boolean home = isHomeUrl(currentTab().url);
        homePanel.setVisibility(home ? View.VISIBLE : View.GONE);
        // No top search/address bar on the home screen: the native
        // home search pill is the only search there. The toolbar
        // returns on real web pages (and stays hidden in fullscreen).
        if (toolbarView != null) {
            toolbarView.setVisibility(home || fullScreen ? View.GONE : View.VISIBLE);
        }
    }

    private LinearLayout bottomNavButton(int iconType, Runnable action) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER);
        item.addView(new IconView(this, iconType, TEXT),
                new LinearLayout.LayoutParams(dp(24), dp(24)));
        item.setOnClickListener(v -> action.run());
        item.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1));
        return item;
    }

    private Button navButton(int iconType) {
        Button button = new Button(this);
        button.setText("");
        button.setAllCaps(false);
        button.setBackground(bordered(PANEL, 12, BORDER));
        button.setCompoundDrawablesWithIntrinsicBounds(
                new IconDrawable(this, iconType, TEXT), null, null, null);
        button.setMinWidth(0); button.setMinHeight(0);
        button.setMinimumWidth(0); button.setMinimumHeight(0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
        params.setMargins(dp(2), 0, dp(2), 0);
        button.setLayoutParams(params);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private LinearLayout toolContainer(int iconType, String label, int color,
                                       View.OnClickListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(2), dp(7), dp(2), dp(6));
        box.setBackground(bordered(PANEL, 14, BORDER));
        box.setOnClickListener(listener);
        IconView icon = new IconView(this, iconType, color);
        box.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView text = text(label, 11, color, true);
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(true);
        box.addView(text);
        return box;
    }

    private void updateNetworkLabel() {
        int count = captures.size();
        if (networkLabel != null && count != lastCountShown) {
            lastCountShown = count;
            networkLabel.setText(count == 0 ? "Network" : "Network " + count);
        }
    }

    private void buildNetworkPanel(FrameLayout root) {
        networkPanel = new LinearLayout(this);
        networkPanel.setOrientation(LinearLayout.VERTICAL);
        networkPanel.setBackground(roundedTop(PANEL, 22));
        networkPanel.setElevation(dp(8));
        networkPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        networkPanel.setVisibility(View.GONE);

        LinearLayout header = row();
        header.addView(text("Network", 20, TEXT, true));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        networkPanel.addView(header);

        networkStats = text("0 requests", 12, MUTED, false);
        networkPanel.addView(networkStats);

        networkSearch = new EditText(this);
        networkSearch.setSingleLine(true);
        networkSearch.setHint("Search requests");
        networkSearch.setHintTextColor(MUTED);
        networkSearch.setTextColor(TEXT);
        networkSearch.setTextSize(13);
        networkSearch.setPadding(dp(12), dp(8), dp(12), dp(8));
        networkSearch.setBackground(bordered(PANEL_2, 999, BORDER));
        networkSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { refreshNetworkSoon(); }
            public void afterTextChanged(Editable s) {}
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, -2);
        searchParams.topMargin = dp(8);
        networkPanel.addView(networkSearch, searchParams);

        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = row();
        String[] names = {"All", "API", "Fetch/XHR", "WebSocket", "GraphQL", "Media", "Errors"};
        for (String name : names) {
            Button b = smallButton(name);
            b.setOnClickListener(v -> {
                activeFilter = name;
                refreshNetwork();
            });
            filters.addView(b);
        }
        filterScroll.addView(filters);
        networkPanel.addView(filterScroll);

        networkList = new ListView(this);
        networkList.setDividerHeight(dp(1));
        captureAdapter = new CaptureAdapter();
        networkList.setAdapter(captureAdapter);
        networkList.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < filtered.size()) showDetail(filtered.get(position));
        });
        networkPanel.addView(networkList, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout actions = row();
        Button pause = smallButton(capturePaused ? "Enable" : "Pause");
        networkPauseButton = pause;
        pause.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1));
        pause.setOnClickListener(v -> {
            setCaptureEnabled(capturePaused);
            pause.setText(capturePaused ? "Enable" : "Pause");
        });
        Button clear = smallButton("Clear");
        clear.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1));
        clear.setOnClickListener(v -> {
            captures.clear();
            captureById.clear();
            refreshNetwork();
            updateCaptureFloat();
        });
        Button export = smallButton("Export HAR");
        export.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1));
        export.setOnClickListener(v -> exportHar());
        Button bodies = smallButton(bodyCapture ? "Bodies ON" : "Bodies OFF");
        bodies.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1));
        bodies.setOnClickListener(v -> {
            bodyCapture = !bodyCapture;
            prefs.edit().putBoolean("bodyCapture", bodyCapture).apply();
            bodies.setText(bodyCapture ? "Bodies ON" : "Bodies OFF");
            sendCaptureSettings();
            toast(bodyCapture ? "Response body capture ON" : "Body capture OFF — faster on heavy pages");
        });
        actions.addView(pause, weight());
        actions.addView(clear, weight());
        actions.addView(export, weight());
        actions.addView(bodies, weight());
        networkPanel.addView(actions);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.78f);
        root.addView(networkPanel, params);
    }

    private void buildDetailPanel(FrameLayout root) {
        detailPanel = new LinearLayout(this);
        detailPanel.setOrientation(LinearLayout.VERTICAL);
        detailPanel.setBackgroundColor(BG);
        detailPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        detailPanel.setVisibility(View.GONE);

        LinearLayout header = row();
        Button back = smallButton("‹ Back");
        back.setOnClickListener(v -> detailPanel.setVisibility(View.GONE));
        header.addView(back);
        detailTitle = text("Request", 16, TEXT, true);
        detailTitle.setSingleLine(true);
        header.addView(detailTitle, new LinearLayout.LayoutParams(0, -2, 1));
        detailPanel.addView(header);

        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabsRow = row();
        for (String name : new String[]{"Overview", "Request", "Response", "Code"}) {
            Button b = smallButton(name);
            b.setOnClickListener(v -> {
                detailTab = name;
                renderDetail();
            });
            tabsRow.addView(b);
        }
        Button language = smallButton("Language");
        language.setOnClickListener(v -> chooseSnippetLanguage());
        tabsRow.addView(language);
        Button secrets = smallButton("Secrets OFF");
        secrets.setOnClickListener(v -> {
            includeSecrets = !includeSecrets;
            secrets.setText(includeSecrets ? "Secrets ON" : "Secrets OFF");
            renderDetail();
        });
        tabsRow.addView(secrets);
        tabScroll.addView(tabsRow);
        detailPanel.addView(tabScroll);

        ScrollView scroll = new ScrollView(this);
        detailBody = text("", 12, TEXT, false);
        detailBody.setTypeface(Typeface.MONOSPACE);
        detailBody.setTextIsSelectable(true);
        detailBody.setPadding(dp(4), dp(10), dp(4), dp(20));
        scroll.addView(detailBody);
        detailPanel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout actions = row();
        Button copy = smallButton("Copy");
        copy.setOnClickListener(v -> copyText(detailBody.getText().toString(), "Copied"));
        Button share = smallButton("Share");
        share.setOnClickListener(v -> shareText(detailBody.getText().toString()));
        Button replay = smallButton("Replay");
        replay.setOnClickListener(v -> replaySelected());
        actions.addView(copy, weight());
        actions.addView(share, weight());
        actions.addView(replay, weight());
        detailPanel.addView(actions);

        root.addView(detailPanel, new FrameLayout.LayoutParams(-1, -1));
    }

    // ------------------------------------------------------------- Browser

    private Tab currentTab() {
        return tabs.get(currentTabIndex);
    }

    private Tab createTab(String url, boolean select) {
        return createTab(url, select, false);
    }

    private Tab createTab(String url, boolean select, boolean privateMode) {
        return createTab(url, select, privateMode, true);
    }

    private Tab createTab(String url, boolean select, boolean privateMode, boolean load) {
        GeckoSessionSettings settings = new GeckoSessionSettings.Builder()
                .usePrivateMode(privateMode)
                .allowJavascript(true)
                .build();
        GeckoSession session = new GeckoSession(settings);
        Tab tab = new Tab(session);
        tab.privateMode = privateMode;
        if (privateMode) tab.title = "Private tab";
        tab.url = url;
        applySavedUserAgent(tab);
        // Low-memory guard: cap live sessions so Android does not kill
        // the visible content process (blank page) on 4 GB phones.
        while (tabs.size() >= 8) {
            Tab oldest = null;
            for (Tab t : tabs) if (t != currentTab() && !t.privateMode) { oldest = t; break; }
            if (oldest == null) break;
            int removedIndex = tabs.indexOf(oldest);
            tabs.remove(oldest);
            if (removedIndex < currentTabIndex) currentTabIndex--;
            try { oldest.session.close(); } catch (Exception ignored) {}
        }
        tabs.add(tab);
        attachDelegates(tab);
        session.open(runtime);
        applyExtensionDelegate(tab);
        if (select) selectTab(tabs.size() - 1);
        else setTabActive(tab, false);
        if (isHomeUrl(url)) {
            tab.url = HOME_URL;
            url = "about:blank";
        }
        if (load && url != null) {
            // Loading before the GeckoView has a real size hits the
            // zero device-rect race: WebRender believes there is
            // nothing to render and the page stays blank. Wait for
            // layout first.
            final String loadUrl = url;
            if (geckoView.getWidth() > 0 && geckoView.getHeight() > 0) {
                session.loadUri(loadUrl);
            } else {
                geckoView.post(() -> session.loadUri(loadUrl));
            }
        }
        updateTabsButton();
        return tab;
    }

    private void fetchFavicon(Tab tab) {
        if (tab.privateMode || tab.url == null
                || !(tab.url.startsWith("http://") || tab.url.startsWith("https://"))) return;
        final URI uri;
        final String host;
        try {
            uri = new URI(tab.url);
            host = uri.getHost();
        } catch (Exception e) { return; }
        if (host == null || host.equals(tab.faviconHost)) return;
        tab.faviconHost = host;
        // Keep the site's own scheme, port and IPv6 brackets: forcing
        // https://host broke http-only sites, custom ports and IPv6.
        String authority = host.contains(":") ? "[" + host + "]" : host;
        if (uri.getPort() > 0) authority += ":" + uri.getPort();
        final String faviconUrl = uri.getScheme() + "://" + authority + "/favicon.ico";
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(faviconUrl).openConnection();
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("User-Agent", "Pazec/0.6");
                byte[] bytes;
                try (InputStream in = conn.getInputStream();
                     java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int read;
                    // A favicon is tiny; cap the download so a hostile or
                    // broken /favicon.ico cannot exhaust memory.
                    while ((read = in.read(buffer)) > 0 && out.size() < 256 * 1024) {
                        out.write(buffer, 0, Math.min(read, 256 * 1024 - out.size()));
                    }
                    bytes = out.toByteArray();
                }
                // Decode downsampled: the tab icon is shown at 22dp, a
                // full-size decode of a huge image is wasted memory.
                android.graphics.BitmapFactory.Options bounds =
                        new android.graphics.BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                int sample = 1;
                while (bounds.outWidth / (sample * 2) >= 64
                        && bounds.outHeight / (sample * 2) >= 64) sample *= 2;
                android.graphics.BitmapFactory.Options options =
                        new android.graphics.BitmapFactory.Options();
                options.inSampleSize = sample;
                Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.length, options);
                if (bitmap == null) throw new java.io.IOException("no favicon");
                handler.post(() -> {
                    // The tab may have moved to another site while the
                    // fetch was in flight; never show a stale favicon.
                    if (!host.equals(tab.faviconHost)) return;
                    tab.favicon = bitmap;
                    if (tabsPanel.getVisibility() == View.VISIBLE) showTabs();
                });
            } catch (Exception e) {
                // Allow a retry on the next navigation to this host
                // instead of remembering the failure forever.
                handler.post(() -> {
                    if (host.equals(tab.faviconHost)) tab.faviconHost = null;
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        currentTabIndex = index;
        Tab tab = currentTab();
        // Only the visible tab may be active. Keeping every tab active
        // makes Gecko composite background pages too, which showed up
        // as intermittent blank white/black screens on the A05.
        for (Tab other : tabs) if (other != tab) setTabActive(other, false);
        // Do NOT coverUntilFirstPaint here: on an already-painted
        // session (tab switch, popup closed, back) no new first paint
        // may come, so the dark cover stayed forever - page showed
        // for a second, then blank. Cover is set once at startup.
        geckoView.setSession(tab.session);
        setTabActive(tab, true);
        geckoView.postInvalidate();
        addressBar.setText(displayUrl(tab.url));
        updateHomePanel();
        backButton.setEnabled(tab.canGoBack);
        forwardButton.setEnabled(tab.canGoForward);
        updateTabsButton();
    }

    private void attachDelegates(Tab tab) {
        tab.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession session, String url,
                                         List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                                         Boolean hasUserGesture) {
                if (isHomeUrl(url)) {
                    tab.url = HOME_URL;
                } else if (url != null && url.startsWith("about:blank")
                        && isHomeUrl(tab.url)) {
                    tab.url = HOME_URL;
                } else if (url != null && !url.startsWith("data:text/html")) {
                    tab.url = url;
                    recordHistory(tab, url);
                    if (tab.popup && tab != currentTab()
                            && (url.startsWith("http://") || url.startsWith("https://"))) {
                        int idx = tabs.indexOf(tab);
                        if (idx >= 0) selectTab(idx);
                    }
                }
                if (tab == currentTab() && !addressBar.hasFocus()) {
                    addressBar.setText(displayUrl(tab.url));
                }
                if (tab == currentTab()) updateHomePanel();
                fetchFavicon(tab);
            }

            @Override
            public void onCanGoBack(GeckoSession session, boolean canGoBack) {
                tab.canGoBack = canGoBack;
                if (tab == currentTab()) backButton.setEnabled(canGoBack);
            }

            @Override
            public void onCanGoForward(GeckoSession session, boolean canGoForward) {
                tab.canGoForward = canGoForward;
                if (tab == currentTab()) forwardButton.setEnabled(canGoForward);
            }

            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession session, LoadRequest request) {
                String uri = request == null ? null : request.uri;
                // Home-page search always uses the engine chosen NOW in
                // Tools, never the engine baked into the already-loaded
                // welcome page. That stale page was why Bing kept
                // appearing after changing the search engine.
                if (uri != null && (uri.startsWith("https://pazec.search/")
                        || uri.startsWith("pazec://search"))) {
                    String q = Uri.parse(uri).getQueryParameter("q");
                    if (q != null && !q.trim().isEmpty()) {
                        try {
                            tab.session.loadUri(searchUrl()
                                    + java.net.URLEncoder.encode(q.trim(), "UTF-8"));
                        } catch (Exception ignored) {
                            tab.session.loadUri(searchUrl() + q.trim().replace(" ", "+"));
                        }
                    }
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }
                if (uri != null && (uri.startsWith("pazec://home")
                        || uri.contains("android/assets/home.html"))) {
                    showHome(tab);
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }
                if (uri == null || uri.startsWith("http://") || uri.startsWith("https://")
                        || uri.startsWith("about:") || uri.startsWith("data:")
                        || uri.startsWith("resource:") || uri.startsWith("blob:")) {
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                }
                // External app links (payment apps etc.) must not crash Pazec.
                try {
                    Intent external = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
                    String fallback = external.getStringExtra("browser_fallback_url");
                    // A web page must not aim an intent at a specific
                    // component inside another app; let Android resolve
                    // the scheme/action like other browsers do.
                    external.setComponent(null);
                    external.setSelector(null);
                    external.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(external);
                    } catch (Exception noApp) {
                        if (fallback != null && fallback.startsWith("http")) {
                            tab.session.loadUri(fallback);
                        } else {
                            toast("This link needs another app");
                        }
                    }
                } catch (Exception ignored) {
                    toast("This link needs another app");
                }
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession session, String uri) {
                try {
                    boolean blankPopup = uri == null || uri.isEmpty()
                            || uri.startsWith("about:blank");
                    // A popup from a private tab must stay private, or
                    // its history/cookies land in the normal profile.
                    Tab created = createTab(blankPopup ? HOME_URL : uri,
                            !blankPopup, tab.privateMode, false);
                    created.popup = true;
                    return GeckoResult.fromValue(created.session);
                } catch (Exception e) {
                    return GeckoResult.fromValue(session);
                }
            }

            @Override
            public GeckoResult<String> onLoadError(GeckoSession session, String uri,
                                                   WebRequestError error) {
                // A failed load must show a real Pazec error page with
                // Retry, never a silent blank white/black screen.
                if (isHomeUrl(uri) || (uri != null && uri.startsWith("resource:"))) {
                    showHome(tab);
                    return GeckoResult.fromValue("data:text/html;charset=utf-8,"
                            + Uri.encode("<!doctype html><html><body style='background:#121214'>"
                            + "</body></html>"));
                }
                if (uri == null || uri.startsWith("data:")) {
                    return null;
                }
                tab.loading = false;
                tab.url = uri;
                if (tab == currentTab() && !addressBar.hasFocus()) {
                    addressBar.setText(displayUrl(uri));
                }
                String safe = uri.replace("&", "&amp;").replace("\"", "&quot;")
                        .replace("<", "&lt;").replace(">", "&gt;");
                String html = "<!doctype html><html><head><meta charset=utf-8>"
                        + "<meta name=viewport content='width=device-width,initial-scale=1'>"
                        + "<style>html{background:#121214}body{margin:0;font-family:system-ui,sans-serif;"
                        + "background:#121214;color:#f5f5f7;display:flex;align-items:center;"
                        + "justify-content:center;min-height:100vh;padding:24px;text-align:center}"
                        + "a{display:inline-block;margin:8px;padding:12px 22px;border-radius:999px;"
                        + "background:#2ee6a8;color:#04251b;font-weight:800;text-decoration:none}"
                        + "p{color:#9e9ea6;line-height:1.55;word-break:break-all}</style></head><body><main>"
                        + "<h1>Page could not load</h1><p>Check your connection or VPN, then retry.</p><p>"
                        + safe + "</p><a href=\"" + safe + "\">Retry</a>"
                        + "<a href=\"pazec://home\">Pazec home</a></main></body></html>";
                return GeckoResult.fromValue(
                        "data:text/html;charset=utf-8," + Uri.encode(html));
            }
        });

        tab.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession session, String url) {
                tab.loading = true;
                tab.painted = false;
                tab.paintRecoveries = 0;
                schedulePaintWatchdog(tab, url);
                if (tab == currentTab()) {
                    progressBar.setProgress(8);
                }
            }

            @Override
            public void onProgressChange(GeckoSession session, int progress) {
                if (tab == currentTab()) progressBar.setProgress(progress);
            }

            @Override
            public void onPageStop(GeckoSession session, boolean success) {
                tab.loading = false;
                if (tab == currentTab()) progressBar.setProgress(0);
            }
        });

        tab.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession session, String title) {
                if (title != null && !title.trim().isEmpty()) tab.title = title;
            }

            @Override
            public void onFullScreen(GeckoSession session, boolean fullScreen) {
                MainActivity.this.fullScreen = fullScreen;
                // Video fullscreen: hide Pazec chrome, restore after.
                updateHomePanel();
                if (bottomBar != null) {
                    bottomBar.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
                }
                if (captureFloat != null) {
                    captureFloat.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
                }
                if (!fullScreen) reactivatePage();
            }

            @Override
            public void onFirstContentfulPaint(GeckoSession session) {
                tab.painted = true;
                tab.paintRecoveries = 0;
            }

            @Override
            public void onPaintStatusReset(GeckoSession session) {
                tab.painted = false;
                if (tab == currentTab() && !tab.loading) {
                    // Paint was cleared while visible: gentle repaint,
                    // and one guarded reload only if nothing paints back.
                    handler.postDelayed(() -> {
                        if (tab == currentTab() && !tab.painted && !tab.loading
                                && System.currentTimeMillis() - tab.lastCrashReload > 15000) {
                            tab.lastCrashReload = System.currentTimeMillis();
                            try { session.reload(); } catch (Exception ignored) {}
                        }
                    }, 1600);
                }
            }

            @Override
            public void onExternalResponse(GeckoSession session, WebResponse response) {
                saveDownload(response);
            }

            @Override
            public void onContextMenu(GeckoSession session, int screenX, int screenY,
                                      GeckoSession.ContentDelegate.ContextElement element) {
                java.util.List<String> labels = new ArrayList<>();
                java.util.List<Runnable> actions = new ArrayList<>();
                if (element.linkUri != null && element.linkUri.startsWith("http")) {
                    labels.add("Open link in new tab");
                    actions.add(() -> createTab(element.linkUri, true));
                    labels.add("Copy link");
                    actions.add(() -> copyText(element.linkUri, "Link copied"));
                }
                if (element.srcUri != null && element.srcUri.startsWith("http")) {
                    labels.add("Open media in new tab");
                    actions.add(() -> createTab(element.srcUri, true));
                    labels.add("Copy media link");
                    actions.add(() -> copyText(element.srcUri, "Media link copied"));
                }
                if (labels.isEmpty()) return;
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(element.title != null ? element.title : "Pazec")
                        .setItems(labels.toArray(new String[0]),
                                (d, which) -> actions.get(which).run())
                        .show();
            }

            @Override
            public void onCloseRequest(GeckoSession session) {
                // Merchant/payment windows closing must not exit Pazec.
                if (tabs.size() <= 1) {
                    reactivatePage();
                    return;
                }
                closeTab(tab);
            }

            @Override
            public void onCrash(GeckoSession session) {
                long now = System.currentTimeMillis();
                if (now - tab.lastCrashReload > 10000) {
                    tab.lastCrashReload = now;
                    toast("Page crashed - reloading");
                    try { session.reload(); } catch (Exception ignored) {}
                } else {
                    toast("Page keeps crashing - tap Reload in Tools");
                }
                if (tab == currentTab()) reactivatePage();
            }

            @Override
            public void onKill(GeckoSession session) {
                long now = System.currentTimeMillis();
                if (now - tab.lastCrashReload > 3000) {
                    tab.lastCrashReload = now;
                    try { session.reload(); } catch (Exception ignored) {}
                }
                if (tab == currentTab()) reactivatePage();
            }
        });

        tab.session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override
            public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession session, AlertPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title == null ? "Pazec" : prompt.title)
                        .setMessage(prompt.message)
                        .setPositiveButton("OK", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .show();
                return result;
            }
            @Override
            public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession session, ButtonPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title == null ? "Pazec" : prompt.title)
                        .setMessage(prompt.message)
                        .setPositiveButton("OK", (d, w) -> result.complete(prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE)))
                        .setNegativeButton("Cancel", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .show();
                return result;
            }
            @Override
            public GeckoResult<PromptResponse> onTextPrompt(GeckoSession session, TextPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                EditText input = new EditText(MainActivity.this);
                input.setText(prompt.defaultValue == null ? "" : prompt.defaultValue);
                input.setPadding(dp(18), dp(12), dp(18), dp(12));
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title == null ? "Pazec" : prompt.title)
                        .setMessage(prompt.message)
                        .setView(input)
                        .setPositiveButton("OK", (d, w) ->
                                result.complete(prompt.confirm(input.getText().toString())))
                        .setNegativeButton("Cancel", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .show();
                return result;
            }
            @Override
            public GeckoResult<PromptResponse> onAuthPrompt(GeckoSession session, AuthPrompt prompt) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                LinearLayout layout = new LinearLayout(MainActivity.this);
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(dp(18), dp(8), dp(18), dp(8));
                EditText username = new EditText(MainActivity.this);
                username.setHint("Username");
                EditText password = new EditText(MainActivity.this);
                password.setHint("Password");
                password.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                layout.addView(username);
                layout.addView(password);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.title == null ? "Sign in" : prompt.title)
                        .setMessage(prompt.message)
                        .setView(layout)
                        .setPositiveButton("Sign in", (d, w) -> result.complete(prompt.confirm(
                                username.getText().toString(), password.getText().toString())))
                        .setNegativeButton("Cancel", (d, w) -> result.complete(prompt.dismiss()))
                        .setOnCancelListener(d -> result.complete(prompt.dismiss()))
                        .show();
                return result;
            }
            @Override
            public GeckoResult<PromptResponse> onFilePrompt(GeckoSession session, FilePrompt prompt) {
                if (pendingFileResult != null) {
                    return GeckoResult.fromValue(prompt.dismiss());
                }
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,
                                prompt.type == FilePrompt.Type.MULTIPLE);
                if (prompt.mimeTypes != null && prompt.mimeTypes.length > 0) {
                    pick.putExtra(Intent.EXTRA_MIME_TYPES, prompt.mimeTypes);
                }
                try {
                    pendingFileResult = result;
                    pendingFilePrompt = prompt;
                    startActivityForResult(pick, 420);
                } catch (Exception e) {
                    pendingFileResult = null;
                    pendingFilePrompt = null;
                    result.complete(prompt.dismiss());
                }
                return result;
            }
        });

        tab.session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public GeckoResult<Integer> onContentPermissionRequest(
                    GeckoSession session, GeckoSession.PermissionDelegate.ContentPermission perm) {
                // Automatic allowance directed by the owner: no
                // "Allow this site" popup interrupts browsing.
                return GeckoResult.fromValue(
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW);
            }

            @Override
            public void onAndroidPermissionsRequest(GeckoSession session, String[] permissions,
                                                    Callback callback) {
                if (permissions == null || permissions.length == 0) {
                    callback.grant();
                    return;
                }
                boolean allGranted = true;
                for (String permission : permissions) {
                    if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                        allGranted = false;
                        break;
                    }
                }
                if (allGranted) {
                    callback.grant();
                } else if (pendingAndroidPermission != null) {
                    // A second request used to overwrite the first
                    // callback, leaving that site waiting forever.
                    pendingPermissionQueue.add(new Object[]{permissions, callback});
                } else {
                    pendingAndroidPermission = callback;
                    requestPermissions(permissions, 42);
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 420 && pendingFileResult != null && pendingFilePrompt != null) {
            try {
                // Check ClipData first: some pickers set both data and
                // ClipData for a multi-selection, and taking data first
                // silently uploaded only the first file.
                if (resultCode == RESULT_OK && data != null
                        && data.getClipData() != null && data.getClipData().getItemCount() > 1) {
                    java.util.List<Uri> uris = new ArrayList<>();
                    for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                        uris.add(data.getClipData().getItemAt(i).getUri());
                    }
                    pendingFileResult.complete(pendingFilePrompt.confirm(
                            this, uris.toArray(new Uri[0])));
                } else if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    pendingFileResult.complete(pendingFilePrompt.confirm(this, data.getData()));
                } else if (resultCode == RESULT_OK && data != null
                        && data.getClipData() != null && data.getClipData().getItemCount() == 1
                        && data.getClipData().getItemAt(0).getUri() != null) {
                    pendingFileResult.complete(pendingFilePrompt.confirm(
                            this, data.getClipData().getItemAt(0).getUri()));
                } else {
                    pendingFileResult.complete(pendingFilePrompt.dismiss());
                }
            } catch (Exception e) {
                try { pendingFileResult.complete(pendingFilePrompt.dismiss()); }
                catch (Exception ignored) {}
            }
            pendingFileResult = null;
            pendingFilePrompt = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 42 && pendingAndroidPermission != null) {
            boolean granted = grantResults.length > 0;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) granted = false;
            }
            if (granted) pendingAndroidPermission.grant();
            else pendingAndroidPermission.reject();
            pendingAndroidPermission = null;
            Object[] next = pendingPermissionQueue.poll();
            if (next != null) {
                pendingAndroidPermission =
                        (GeckoSession.PermissionDelegate.Callback) next[1];
                requestPermissions((String[]) next[0], 42);
            }
        }
    }

    private void closeTab(Tab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        boolean wasCurrent = index == currentTabIndex;
        tabs.remove(index);
        try { tab.session.close(); } catch (Exception ignored) {}
        if (tabs.isEmpty()) {
            createTab(HOME_URL, true);
        } else if (wasCurrent) {
            selectTab(Math.min(index, tabs.size() - 1));
        } else {
            if (index < currentTabIndex) currentTabIndex--;
            updateTabsButton();
        }
    }

    private void showTabs() {
        // Fresh open shows every tab; a leftover query would filter
        // the grid while the search box still showed the old text.
        if (tabSearch != null && tabSearch.getText().length() > 0) {
            tabSearch.setText("");
        }
        showTabs("");
    }

    private void showTabs(String query) {
        tabsList.removeAllViews();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.US);
        LinearLayout gridRow = null;
        int col = 0;
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab tab = tabs.get(i);
            String title = tab.title == null || tab.title.isEmpty() ? "New tab" : tab.title;
            String url = displayUrl(tab.url);
            if (!q.isEmpty() && !title.toLowerCase(Locale.US).contains(q)
                    && !url.toLowerCase(Locale.US).contains(q)) continue;
            boolean current = i == currentTabIndex;
            if (col == 0) {
                gridRow = row();
                tabsList.addView(gridRow, new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(8), dp(6), dp(8), dp(8));
            card.setBackground(bordered(current ? PANEL_2 : PANEL, 18,
                    current ? ACCENT : BORDER));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            card.setLayoutParams(params);
            LinearLayout head = row();
            head.setGravity(Gravity.CENTER_VERTICAL);
            if (tab.favicon != null && !tab.privateMode) {
                ImageView favicon = new ImageView(this);
                favicon.setImageBitmap(tab.favicon);
                favicon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                head.addView(favicon, new LinearLayout.LayoutParams(dp(20), dp(20)));
            } else {
                head.addView(new IconView(this,
                        tab.privateMode ? IconView.PRIVATE : IconView.HOME,
                        current ? ACCENT : MUTED),
                        new LinearLayout.LayoutParams(dp(20), dp(20)));
            }
            TextView titleView = text(tab.privateMode ? "Private" : title, 13, TEXT, true);
            titleView.setSingleLine(true);
            titleView.setPadding(dp(8), 0, dp(4), 0);
            head.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1));
            Button closeTab = closeButton();
            closeTab.setOnClickListener(v -> {
                closeTab(tabs.get(index));
                if (tabsPanel.getVisibility() == View.VISIBLE) showTabs();
            });
            head.addView(closeTab);
            card.addView(head);
            LinearLayout preview = new LinearLayout(this);
            preview.setGravity(Gravity.CENTER);
            preview.setOrientation(LinearLayout.VERTICAL);
            preview.setBackground(bordered(BG, 14, BORDER));
            preview.setPadding(dp(10), dp(14), dp(10), dp(14));
            TextView previewTitle = text(url.isEmpty() ? "Pazec" : title, 16, TEXT, true);
            previewTitle.setGravity(Gravity.CENTER);
            previewTitle.setSingleLine(true);
            preview.addView(previewTitle);
            TextView urlView = text(url.isEmpty() ? "Home" : url, 11, MUTED, false);
            urlView.setGravity(Gravity.CENTER);
            urlView.setSingleLine(true);
            urlView.setPadding(0, dp(5), 0, 0);
            preview.addView(urlView);
            LinearLayout.LayoutParams previewParams =
                    new LinearLayout.LayoutParams(-1, dp(118));
            previewParams.setMargins(0, dp(6), 0, 0);
            card.addView(preview, previewParams);
            card.setOnClickListener(v -> {
                tabsPanel.setVisibility(View.GONE);
                selectTab(index);
            });
            gridRow.addView(card);
            col = (col + 1) % 2;
        }
        if (col == 1 && gridRow != null) {
            View filler = new View(this);
            LinearLayout.LayoutParams fillerParams =
                    new LinearLayout.LayoutParams(0, 1, 1);
            fillerParams.setMargins(dp(4), dp(4), dp(4), dp(4));
            gridRow.addView(filler, fillerParams);
        }
        tabsPanel.setVisibility(View.VISIBLE);
    }

    private void navigate(String input) {
        String url = normalizeUrl(input);
        if (url.isEmpty()) return;
        addressBar.clearFocus();
        loadInCurrent(url);
    }

    private void loadInCurrent(String url) {
        Tab tab = currentTab();
        if (isHomeUrl(url)) {
            showHome(tab);
            return;
        }
        tab.url = url;
        updateHomePanel();
        addressBar.setText(displayUrl(url));
        if (geckoView.getWidth() > 0 && geckoView.getHeight() > 0) {
            tab.session.loadUri(url);
        } else {
            geckoView.post(() -> tab.session.loadUri(url));
        }
    }

    private String normalizeUrl(String input) {
        String q = input == null ? "" : input.trim();
        if (q.isEmpty()) return "";
        if (q.equals("pazec://home")) return HOME_URL;
        if (q.matches("(?i)^https?://.*")) return q;
        if (!q.contains(" ") && (q.contains(".") || q.startsWith("localhost")
                || q.matches("^[A-Za-z0-9-]+:\\d+(/.*)?$"))) {
            boolean local = q.startsWith("localhost") || q.startsWith("127.")
                    || q.startsWith("192.168.") || q.startsWith("10.")
                    || q.matches("^172\\.(1[6-9]|2[0-9]|3[01])\\..*");
            return (local ? "http://" : "https://") + q;
        }
        try {
            return searchUrl() + java.net.URLEncoder.encode(q, "UTF-8");
        } catch (Exception e) {
            return searchUrl() + q.replace(" ", "+");
        }
    }

    private String displayUrl(String url) {
        if (isHomeUrl(url) || url.startsWith("resource://")
                || url.startsWith("data:text/html")
                || url.startsWith("about:blank")) return "";
        if (url.startsWith("about:reader?url=")) {
            // Show the article address, never the internal reader URL.
            return Uri.decode(url.substring("about:reader?url=".length()));
        }
        return url;
    }

    private void toggleDesktop() {
        Tab tab = currentTab();
        tab.desktop = !tab.desktop;
        // A saved mobile User-Agent override used to win over desktop
        // mode, so the layout never changed. Desktop mode now sends a
        // real desktop User-Agent; mobile restores the saved profile.
        if (tab.desktop) {
            tab.session.getSettings().setUserAgentMode(
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP);
            tab.session.getSettings().setUserAgentOverride(
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36");
        } else {
            String savedUa = prefs.getString("uaValue", "");
            boolean savedDesktop = prefs.getBoolean("uaDesktop", false);
            tab.session.getSettings().setUserAgentMode(savedDesktop
                    ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                    : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
            tab.session.getSettings().setUserAgentOverride(
                    savedUa.isEmpty() ? null : savedUa);
        }
        tab.session.reload();
        toast(tab.desktop ? "Desktop mode ON" : "Mobile mode ON");
    }

    // ------------------------------------------------------------- Capture

    private final WebExtension.MessageDelegate messageDelegate = new WebExtension.MessageDelegate() {
        @Override
        public GeckoResult<Object> onMessage(String nativeApp, Object message,
                                             WebExtension.MessageSender sender) {
            if (message instanceof JSONObject) handleNativeMessage((JSONObject) message);
            return null;
        }

        @Override
        public void onConnect(WebExtension.Port port) {
            capturePort = port;
            port.setDelegate(new WebExtension.PortDelegate() {
                @Override
                public void onPortMessage(Object message, WebExtension.Port p) {
                    if (message instanceof JSONObject) handleNativeMessage((JSONObject) message);
                }

                @Override
                public void onDisconnect(WebExtension.Port p) {
                    if (capturePort == p) capturePort = null;
                }
            });
            sendCaptureSettings();
        }
    };

    private void installCaptureExtension() {
        runtime.getWebExtensionController()
                .ensureBuiltIn(EXTENSION_LOCATION, EXTENSION_ID)
                .accept(extension -> {
                    captureExtension = extension;
                    extension.setMessageDelegate(messageDelegate, "pazec");
                    for (Tab tab : tabs) applyExtensionDelegate(tab);
                }, error -> toast("Capture extension failed to start"));
    }

    private void applyExtensionDelegate(Tab tab) {
        if (captureExtension == null) return;
        try {
            tab.session.getWebExtensionController()
                    .setMessageDelegate(captureExtension, messageDelegate, "pazec");
        } catch (Exception ignored) {}
    }

    private void updateCaptureFloat() {
        if (captureFloat == null) return;
        // Capture events refresh this label often; forcing it VISIBLE
        // brought the pill back over fullscreen video.
        captureFloat.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
        captureFloat.setText("Capture: " + captures.size() + (capturePaused ? " OFF" : " ON"));
        captureFloat.setTextSize(13);
        captureFloat.setTextColor(capturePaused ? MUTED : ACCENT);
        captureFloat.setBackground(bordered(PANEL, 12, capturePaused ? BORDER : ACCENT));
        updateNetworkLabel();
    }

    private void setCaptureEnabled(boolean enabled) {
        capturePaused = !enabled;
        prefs.edit().putBoolean("captureEnabled", enabled).apply();
        sendCaptureSettings();
        updateCaptureFloat();
        updateStatusChip();
    }

    private void saveDownload(WebResponse response) {
        if (response == null || response.body == null) {
            toast("Download failed");
            return;
        }
        String name = "pazec-download";
        try {
            String disposition = response.headers == null ? null
                    : response.headers.get("content-disposition");
            if (disposition != null && disposition.contains("filename=")) {
                name = disposition.substring(disposition.indexOf("filename=") + 9)
                        .replace("\"", "").trim();
            } else if (response.uri != null) {
                String path = Uri.parse(response.uri).getLastPathSegment();
                if (path != null && !path.isEmpty()) name = path;
            }
        } catch (Exception ignored) {}
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "pazec-download";
        }
        final String fileName = name;
        toast("Downloading " + fileName);
        new Thread(() -> {
            Uri item = null;
            try {
                OutputStream out;
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                    values.put(MediaStore.Downloads.RELATIVE_PATH,
                            Environment.DIRECTORY_DOWNLOADS + "/Pazec");
                    values.put(MediaStore.Downloads.IS_PENDING, 1);
                    item = getContentResolver().insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    out = getContentResolver().openOutputStream(item);
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir != null && !dir.exists()) dir.mkdirs();
                    out = new java.io.FileOutputStream(new File(dir, fileName));
                }
                if (out == null) throw new java.io.IOException("no output");
                byte[] buffer = new byte[65536];
                int read;
                try (InputStream in = response.body; OutputStream output = out) {
                    while ((read = in.read(buffer)) > 0) output.write(buffer, 0, read);
                }
                if (item != null) {
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(item, done, null, null);
                }
                handler.post(() -> toast("Downloaded to Downloads/Pazec: " + fileName));
            } catch (Exception e) {
                try { response.body.close(); } catch (Exception ignored) {}
                // Remove the pending MediaStore row, or a failed
                // download stays invisible-but-present forever.
                if (item != null) {
                    try { getContentResolver().delete(item, null, null); }
                    catch (Exception ignored) {}
                }
                handler.post(() -> toast("Download failed: " + fileName));
            }
        }).start();
    }

    private void schedulePaintWatchdog(Tab tab, String url) {
        // If a page loads but never paints (blank dark screen), first
        // force a compositor resume cycle, then one guarded reload.
        handler.postDelayed(() -> {
            if (tab != currentTab() || tab.painted) return;
            if (url == null || !url.equals(tab.url)) return;
            if (tab.paintRecoveries >= 2) return;
            tab.paintRecoveries++;
            // Force a resize/composite cycle only. Toggling setActive
            // here cleared Gecko's cached paint resources and made
            // the blank page worse.
            geckoView.requestLayout();
            geckoView.invalidate();
            handler.postDelayed(() -> {
                if (tab == currentTab() && !tab.painted && url.equals(tab.url)) {
                    try { tab.session.reload(); } catch (Exception ignored) {}
                }
            }, 2500);
        }, 2500);
        handler.postDelayed(() -> {
            if (tab == currentTab() && url != null && url.equals(tab.url)
                    && tab.loading && !tab.painted
                    && System.currentTimeMillis() - tab.lastCrashReload > 15000) {
                tab.lastCrashReload = System.currentTimeMillis();
                try { tab.session.reload(); } catch (Exception ignored) {}
            }
        }, 7000);
    }

    private int installedVersionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) { return 0; }
    }

    private void checkForUpdates(boolean manual) {
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(
                        "https://raw.githubusercontent.com/J4K-iTeach/Pazec/main/docs/version.json?t="
                                + System.currentTimeMillis())
                        .openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                StringBuilder body = new StringBuilder();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buffer = new byte[4096];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        body.append(new String(buffer, 0, read, "UTF-8"));
                    }
                }
                JSONObject info = new JSONObject(body.toString());
                int latest = info.optInt("versionCode", 0);
                String name = info.optString("versionName", "");
                // Updates open the GitHub release page, never a
                // direct .apk download inside Pazec.
                String releaseUrl = info.optString("releaseUrl",
                        "https://github.com/J4K-iTeach/Pazec/releases/tag/pazec-latest");
                String notes = info.optString("notes", "");
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (latest > installedVersionCode()) {
                        long snooze = prefs.getLong("updateSnoozeUntil", 0);
                        if (!manual && System.currentTimeMillis() < snooze) return;
                        // Only remember "shown" once it really shows, and
                        // a manual check must always be able to show it:
                        // the old order let a snoozed auto-check block
                        // every later manual check in the same session.
                        if (updateDialogShown && !manual) return;
                        updateDialogShown = true;
                        final String finalReleaseUrl = releaseUrl;
                        new AlertDialog.Builder(this)
                                .setTitle("Pazec update available")
                                .setMessage("Version " + name + " is ready.\n\n" + notes)
                                .setPositiveButton("Open release", (d, w) -> {
                                    try {
                                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(finalReleaseUrl)));
                                    } catch (Exception e) { toast("Open the Pazec GitHub release to download"); }
                                })
                                .setNegativeButton("Later", (d, w) -> prefs.edit()
                                        .putLong("updateSnoozeUntil",
                                                System.currentTimeMillis() + 24L * 60 * 60 * 1000)
                                        .apply())
                                .show();
                    } else if (manual) {
                        toast("Pazec is up to date");
                    }
                });
            } catch (Exception e) {
                if (manual) handler.post(() -> toast("Could not check for updates"));
            }
        }).start();
    }

    private void setTabActive(Tab tab, boolean active) {
        // Gecko clears cached paint resources when a session is paused.
        // Toggling setActive repeatedly (resume, page stop, back, tab
        // select all did it) is what made pages glitch/blank on the A05.
        // Only call it on a real state change.
        if (tab.active == active) return;
        tab.active = active;
        try { tab.session.setActive(active); } catch (Exception ignored) {}
    }

    private void reactivatePage() {
        if (!tabs.isEmpty()) setTabActive(currentTab(), true);
        if (geckoView != null) {
            geckoView.invalidate();
            // Never steal focus from the address bar while typing:
            // that made the top search UI glitch/move.
        }
    }

    private String searchUrl() {
        String engine = prefs == null ? "Bing" : prefs.getString("searchEngine", "Bing");
        switch (engine) {
            case "Google": return "https://www.google.com/search?q=";
            case "DuckDuckGo": return "https://duckduckgo.com/?q=";
            case "Yahoo": return "https://search.yahoo.com/search?p=";
            case "Brave": return "https://search.brave.com/search?q=";
            default: return "https://www.bing.com/search?q=";
        }
    }

    private void chooseSearchEngine() {
        String[] engines = {"Bing", "Google", "DuckDuckGo", "Yahoo", "Brave"};
        new AlertDialog.Builder(this)
                .setTitle("Search engine")
                .setItems(engines, (d, which) -> {
                    prefs.edit().putString("searchEngine", engines[which]).apply();
                    toast("Search engine: " + engines[which]);
                    // Native home search reads the chosen engine at
                    // search time, so nothing needs reloading.
                })
                .show();
    }

    private void sendCaptureSettings() {
        if (capturePort == null) return;
        try {
            JSONObject settings = new JSONObject();
            settings.put("captureEnabled", !capturePaused);
            settings.put("bodyCaptureEnabled", bodyCapture);
            String preset = prefs.getString("locationPreset", "");
            if (!preset.isEmpty()) settings.put("locationPreset", new JSONObject(preset));
            settings.put("customHeaderEnabled", prefs.getBoolean("customHeaderEnabled", false));
            settings.put("customHeaderName", prefs.getString("customHeaderName", ""));
            settings.put("customHeaderValue", prefs.getString("customHeaderValue", ""));
            settings.put("blockedDomains", new JSONArray(prefs.getString("blockedDomains", "[]")));
            capturePort.postMessage(settings);
        } catch (Exception ignored) {}
    }

    private void handleNativeMessage(JSONObject message) {
        String type = message.optString("type", "");
        if ("batch".equals(type)) {
            JSONArray events = message.optJSONArray("events");
            if (events == null) return;
            for (int i = 0; i < events.length(); i++) {
                JSONObject event = events.optJSONObject(i);
                if (event != null) mergeCaptureEvent(event);
            }
        } else if ("pageEvent".equals(type)) {
            JSONObject event = message.optJSONObject("event");
            if (event != null) mergeCaptureEvent(event);
        } else if ("ready".equals(type)) {
            updateStatusChip();
            return;
        }
        refreshNetworkSoon();
    }

    private void trimCaptures() {
        while (captures.size() > MAX_CAPTURES) {
            JSONObject removed = captures.remove(0);
            captureById.remove(removed.optString("id"));
        }
    }

    private void mergeCaptureEvent(JSONObject event) {
        // No capturePaused gate here: the extension only emits while
        // capture is ON, and it flushes its queue when switched OFF.
        // Dropping events while paused threw away that final flush
        // (the last ~300 ms of requests) every time capture stopped.
        String id = event.optString("requestId", "");
        if (id.isEmpty()) id = "req-" + System.nanoTime();
        JSONObject capture = captureById.get(id);
        if (capture == null) {
            capture = new JSONObject();
            try {
                capture.put("id", id);
                capture.put("startedAt", event.optLong("timeStamp", System.currentTimeMillis()));
                capture.put("method", "GET");
                capture.put("statusCode", 0);
                capture.put("resourceType", "other");
            } catch (Exception ignored) {}
            captures.add(capture);
            captureById.put(id, capture);
            trimCaptures();
        }

        try {
            String kind = event.optString("kind", "");
            copyIfPresent(event, capture, "url");
            copyIfPresent(event, capture, "method");
            copyIfPresent(event, capture, "resourceType");
            copyIfPresent(event, capture, "originUrl");
            copyIfPresent(event, capture, "documentUrl");
            copyIfPresent(event, capture, "ip");
            if (event.has("fromCache")) capture.put("fromCache", event.optBoolean("fromCache"));
            if (event.has("statusCode")) capture.put("statusCode", event.optInt("statusCode"));
            if (event.has("statusLine")) capture.put("statusLine", event.optString("statusLine"));
            if (event.has("requestHeaders")) capture.put("requestHeaders", event.optJSONObject("requestHeaders"));
            if (event.has("responseHeaders")) capture.put("responseHeaders", event.optJSONObject("responseHeaders"));
            if (event.has("requestBody") && !event.optString("requestBody").isEmpty()) {
                capture.put("requestBody", event.optString("requestBody"));
            }
            if (event.has("responseBody")) capture.put("responseBody", event.optString("responseBody"));
            if (event.has("responseSize")) capture.put("responseSize", event.optLong("responseSize"));
            if (event.has("redirectUrl")) capture.put("redirectUrl", event.optString("redirectUrl"));
            if (event.has("error")) capture.put("error", event.optString("error"));

            if ("completed".equals(kind) || "error".equals(kind) || "responseBody".equals(kind)) {
                long end = event.optLong("timeStamp", System.currentTimeMillis());
                capture.put("endedAt", end);
                capture.put("durationMs", Math.max(0, end - capture.optLong("startedAt", end)));
            }
            if ("websocket".equals(kind) && capture.optInt("statusCode") == 0) capture.put("statusCode", 101);
            if ("sse".equals(kind) && capture.optInt("statusCode") == 0) capture.put("statusCode", 200);
            if (event.has("url") || event.has("resourceType")
                    || event.has("responseHeaders") || event.has("requestBody")) {
                capture.put("api", isApi(capture));
                capture.put("graphql", isGraphQl(capture));
            }
        } catch (Exception ignored) {}
    }

    private void copyIfPresent(JSONObject from, JSONObject to, String key) throws Exception {
        if (from.has(key) && !from.optString(key).isEmpty()) to.put(key, from.optString(key));
    }

    private boolean isApi(JSONObject capture) {
        String type = capture.optString("resourceType", "");
        String url = capture.optString("url", "").toLowerCase(Locale.ROOT);
        JSONObject headers = capture.optJSONObject("responseHeaders");
        String contentType = headers == null ? "" : headers.optString("content-type",
                headers.optString("Content-Type", "")).toLowerCase(Locale.ROOT);
        return type.equals("xmlhttprequest") || type.equals("fetch") || type.equals("websocket")
                || type.equals("eventsource") || url.contains("/api/") || url.contains("graphql")
                || contentType.contains("json");
    }

    private boolean isGraphQl(JSONObject capture) {
        String body = capture.optString("requestBody", "");
        String url = capture.optString("url", "").toLowerCase(Locale.ROOT);
        return url.contains("graphql") || body.contains("\"operationName\"")
                || body.contains("\"query\"") && body.contains("mutation");
    }

    private void refreshNetworkSoon() {
        if (refreshQueued) return;
        refreshQueued = true;
        handler.postDelayed(() -> {
            refreshQueued = false;
            if (networkPanel.getVisibility() == View.VISIBLE) refreshNetwork();
            updateNetworkLabel();
            updateCaptureFloat();
        }, 500);
    }

    private void refreshNetwork() {
        filtered.clear();
        String query = networkSearch == null ? "" : networkSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        int api = 0;
        int errors = 0;
        long bytes = 0;
        // Newest first, like Chrome DevTools when watching live traffic.
        for (int i = captures.size() - 1; i >= 0; i--) {
            JSONObject capture = captures.get(i);
            if (capture.optBoolean("api")) api++;
            if (capture.optInt("statusCode") >= 400 || capture.has("error")) errors++;
            bytes += capture.optLong("responseSize", capture.optString("responseBody", "").length());
            if (matchesFilter(capture) && matchesQuery(capture, query)) filtered.add(capture);
        }
        captureAdapter.notifyDataSetChanged();
        if (networkPauseButton != null) {
            networkPauseButton.setText(capturePaused ? "Enable" : "Pause");
        }
        networkStats.setText(captures.size() + " requests – " + api + " API – " + errors
                + " errors – " + humanBytes(bytes) + " captured – " + activeFilter);
        updateNetworkLabel();
    }

    private boolean matchesFilter(JSONObject capture) {
        String type = capture.optString("resourceType", "");
        switch (activeFilter) {
            case "API": return capture.optBoolean("api");
            case "Fetch/XHR": return type.equals("xmlhttprequest") || type.equals("fetch");
            case "WebSocket": return type.equals("websocket") || type.equals("eventsource");
            case "GraphQL": return capture.optBoolean("graphql");
            case "Media": return type.equals("image") || type.equals("media") || type.equals("font");
            case "Errors": return capture.optInt("statusCode") >= 400 || capture.has("error");
            default: return true;
        }
    }

    private boolean matchesQuery(JSONObject capture, String query) {
        if (query.isEmpty()) return true;
        String reqBody = capture.optString("requestBody");
        String resBody = capture.optString("responseBody");
        if (reqBody.length() > 3000) reqBody = reqBody.substring(0, 3000);
        if (resBody.length() > 3000) resBody = resBody.substring(0, 3000);
        String haystack = (capture.optString("method") + " " + capture.optInt("statusCode") + " "
                + capture.optString("resourceType") + " " + capture.optString("url") + " "
                + reqBody + " " + resBody).toLowerCase(Locale.ROOT);
        if (haystack.contains(query)) return true;
        JSONObject headers = capture.optJSONObject("requestHeaders");
        return headers != null && headers.toString().toLowerCase(Locale.ROOT).contains(query);
    }

    private void toggleNetworkPanel() {
        boolean show = networkPanel.getVisibility() != View.VISIBLE;
        networkPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) refreshNetwork();
    }

    private final class CaptureAdapter extends BaseAdapter {
        public int getCount() { return filtered.size(); }
        public Object getItem(int position) { return filtered.get(position); }
        public long getItemId(int position) { return position; }

        public View getView(int position, View convertView, ViewGroup parent) {
            TextView row = convertView instanceof TextView ? (TextView) convertView : new TextView(MainActivity.this);
            JSONObject capture = filtered.get(position);
            int status = capture.optInt("statusCode");
            String statusText = status == 0 ? "Pending" : String.valueOf(status);
            String method = capture.optString("method", "GET");
            String type = capture.optString("resourceType", "other");
            if (capture.optBoolean("graphql")) type = "graphql";
            else if (capture.optBoolean("api") && type.equals("xmlhttprequest")) type = "fetch/xhr";
            long size = capture.optLong("responseSize", capture.optString("responseBody", "").length());
            long duration = capture.optLong("durationMs", 0);
            row.setText(method + "  |  " + statusText + "  |  " + type + "  |  " + hostPath(capture.optString("url"))
                    + "\n" + (size > 0 ? humanBytes(size) : "Size pending") + (duration > 0 ? "  –  " + duration + " ms" : "")
                    + (capture.optBoolean("fromCache") ? "  –  Cache" : "")
                    + (capture.has("error") ? "  –  " + capture.optString("error") : ""));
            row.setTextColor(status >= 400 || capture.has("error") ? BAD : status >= 300 ? WARN : TEXT);
            row.setTextSize(12);
            row.setPadding(dp(8), dp(9), dp(8), dp(9));
            row.setBackgroundColor(position % 2 == 0 ? PANEL : BG);
            return row;
        }
    }

    // -------------------------------------------------------------- Detail

    private void showDetail(JSONObject capture) {
        selectedCapture = capture;
        detailTab = "Overview";
        detailTitle.setText(capture.optString("method", "GET") + " " + hostPath(capture.optString("url")));
        detailPanel.setVisibility(View.VISIBLE);
        renderDetail();
    }

    private void renderDetail() {
        if (selectedCapture == null) return;
        JSONObject c = selectedCapture;
        String content;
        switch (detailTab) {
            case "Request":
                content = c.optString("method", "GET") + " " + c.optString("url") + "\n\n"
                        + "Request headers\n" + headersText(c.optJSONObject("requestHeaders"), includeSecrets)
                        + "\n\nPayload\n" + prettyMaybeJson(c.optString("requestBody", "(empty)"));
                break;
            case "Response":
                content = "Status: " + c.optInt("statusCode") + " " + c.optString("statusLine") + "\n\n"
                        + "Response headers\n" + headersText(c.optJSONObject("responseHeaders"), includeSecrets)
                        + "\n\nBody\n" + prettyMaybeJson(c.optString("responseBody",
                        bodyCapture ? "(no body captured for this resource type)" : "(body capture is OFF)"));
                break;
            case "Code":
                content = "// " + snippetLanguage + (includeSecrets ? " (secrets included)" : " (secrets redacted)")
                        + "\n\n" + Snippets.generate(snippetLanguage, c, includeSecrets);
                break;
            default:
                content = "URL: " + c.optString("url")
                        + "\nMethod: " + c.optString("method")
                        + "\nStatus: " + c.optInt("statusCode") + " " + c.optString("statusLine")
                        + "\nType: " + c.optString("resourceType")
                        + (c.optBoolean("api") ? " (API)" : "")
                        + (c.optBoolean("graphql") ? " (GraphQL)" : "")
                        + "\nDuration: " + c.optLong("durationMs") + " ms"
                        + "\nStarted: " + new java.util.Date(c.optLong("startedAt")).toString()
                        + "\nSize: " + humanBytes(c.optLong("responseSize", c.optString("responseBody", "").length()))
                        + "\nFrom cache: " + c.optBoolean("fromCache")
                        + (c.optString("ip").isEmpty() ? "" : "\nRemote IP: " + c.optString("ip"))
                        + (c.optString("redirectUrl").isEmpty() ? "" : "\nRedirect: " + c.optString("redirectUrl"))
                        + (c.optString("error").isEmpty() ? "" : "\nError: " + c.optString("error"))
                        + "\nOrigin: " + c.optString("originUrl")
                        + "\nDocument: " + c.optString("documentUrl");
                break;
        }
        detailBody.setText(content);
    }

    private String headersText(JSONObject headers, boolean includeSecrets) {
        if (headers == null || headers.length() == 0) return "(none captured yet)";
        StringBuilder sb = new StringBuilder();
        Iterator<String> keys = headers.keys();
        while (keys.hasNext()) {
            String name = keys.next();
            String lower = name.toLowerCase(Locale.ROOT);
            String value = headers.optString(name);
            if (!includeSecrets && (lower.equals("authorization") || lower.equals("cookie")
                    || lower.contains("token") || lower.contains("api-key"))) {
                value = "<redacted — tap Secrets ON to reveal>";
            }
            sb.append(name).append(": ").append(value).append("\n");
        }
        return sb.toString().trim();
    }

    private String prettyMaybeJson(String body) {
        if (body == null || body.isEmpty()) return "(empty)";
        String trimmed = body.trim();
        try {
            if (trimmed.startsWith("{")) return new JSONObject(trimmed).toString(2);
            if (trimmed.startsWith("[")) return new JSONArray(trimmed).toString(2);
        } catch (Exception ignored) {}
        return body;
    }

    private void chooseSnippetLanguage() {
        new AlertDialog.Builder(this)
                .setTitle("Code snippet language")
                .setItems(Snippets.LANGUAGES, (dialog, which) -> {
                    snippetLanguage = Snippets.LANGUAGES[which];
                    detailTab = "Code";
                    renderDetail();
                })
                .show();
    }

    private void replaySelected() {
        if (selectedCapture == null) return;
        replayCapture(selectedCapture);
    }

    private void replayCapture(JSONObject capture) {
        toast("Replaying request…");
        new Thread(() -> {
            long started = System.currentTimeMillis();
            int status = 0;
            String responseBody = "";
            String error = "";
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(capture.optString("url")).openConnection();
                connection.setRequestMethod(capture.optString("method", "GET"));
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setInstanceFollowRedirects(false);
                JSONObject headers = capture.optJSONObject("requestHeaders");
                if (headers != null) {
                    Iterator<String> keys = headers.keys();
                    while (keys.hasNext()) {
                        String name = keys.next();
                        String lower = name.toLowerCase(Locale.ROOT);
                        if (lower.equals("host") || lower.equals("content-length") || lower.equals("accept-encoding")) continue;
                        connection.setRequestProperty(name, headers.optString(name));
                    }
                }
                String body = capture.optString("requestBody", "");
                if (!body.isEmpty() && !capture.optString("method", "GET").equalsIgnoreCase("GET")) {
                    connection.setDoOutput(true);
                    try (OutputStream out = connection.getOutputStream()) {
                        out.write(body.getBytes(StandardCharsets.UTF_8));
                    }
                }
                status = connection.getResponseCode();
                InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                responseBody = readCapped(stream, 256 * 1024);
                connection.disconnect();
            } catch (Exception e) {
                error = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            final int finalStatus = status;
            final String finalBody = responseBody;
            final String finalError = error;
            handler.post(() -> {
                try {
                    JSONObject replay = new JSONObject(capture.toString());
                    replay.put("id", "replay-" + System.currentTimeMillis());
                    replay.put("resourceType", "replay");
                    replay.put("statusCode", finalStatus);
                    replay.put("responseBody", finalBody);
                    replay.put("durationMs", System.currentTimeMillis() - started);
                    if (!finalError.isEmpty()) replay.put("error", finalError);
                    captures.add(replay);
                    captureById.put(replay.optString("id"), replay);
                    trimCaptures();
                    selectedCapture = replay;
                    detailTab = "Response";
                    renderDetail();
                    refreshNetworkSoon();
                    toast(finalError.isEmpty() ? "Replay done: HTTP " + finalStatus : "Replay failed");
                } catch (Exception ignored) {}
            });
        }).start();
    }

    private String readCapped(InputStream stream, int cap) throws Exception {
        if (stream == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1 && sb.length() < cap) {
                sb.append(buffer, 0, Math.min(read, cap - sb.length()));
            }
        }
        return sb.toString();
    }

    private void exportHar() {
        try {
            JSONArray entries = new JSONArray();
            for (JSONObject capture : captures) {
                JSONObject entry = new JSONObject();
                entry.put("startedDateTime", new java.util.Date(capture.optLong("startedAt")).toInstant().toString());
                entry.put("time", capture.optLong("durationMs"));
                JSONObject request = new JSONObject();
                request.put("method", capture.optString("method", "GET"));
                request.put("url", capture.optString("url"));
                request.put("headers", headerArray(capture.optJSONObject("requestHeaders")));
                if (!capture.optString("requestBody").isEmpty()) {
                    JSONObject postData = new JSONObject();
                    postData.put("text", capture.optString("requestBody"));
                    request.put("postData", postData);
                }
                JSONObject response = new JSONObject();
                response.put("status", capture.optInt("statusCode"));
                response.put("headers", headerArray(capture.optJSONObject("responseHeaders")));
                JSONObject content = new JSONObject();
                content.put("text", capture.optString("responseBody"));
                content.put("size", capture.optLong("responseSize", capture.optString("responseBody").length()));
                response.put("content", content);
                entry.put("request", request);
                entry.put("response", response);
                entry.put("_pazecType", capture.optString("resourceType"));
                entries.put(entry);
            }
            JSONObject log = new JSONObject();
            log.put("version", "1.2");
            log.put("creator", new JSONObject().put("name", "Pazec").put("version", "0.6.0-beta"));
            log.put("entries", entries);
            JSONObject har = new JSONObject().put("log", log);

            File external = getExternalFilesDir(null);
            if (external == null) throw new java.io.IOException("storage unavailable");
            File dir = new File(external, "Pazec");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, "pazec-capture-" + System.currentTimeMillis() + ".har");
            try (FileWriter writer = new FileWriter(file)) {
                writer.write(har.toString(2));
            }
            copyText(file.getAbsolutePath(), "HAR saved. Path copied");
            toast("HAR saved: " + file.getName());
        } catch (Exception e) {
            toast("Export failed: " + e.getMessage());
        }
    }

    private JSONArray headerArray(JSONObject headers) throws Exception {
        JSONArray array = new JSONArray();
        if (headers == null) return array;
        Iterator<String> keys = headers.keys();
        while (keys.hasNext()) {
            String name = keys.next();
            array.put(new JSONObject().put("name", name).put("value", headers.optString(name)));
        }
        return array;
    }

    // --------------------------------------------------------------- Tools

    private void buildToolsPanel(FrameLayout root) {
        toolsPanel = new LinearLayout(this);
        toolsPanel.setOrientation(LinearLayout.VERTICAL);
        toolsPanel.setBackground(roundedTop(PANEL, 22));
        toolsPanel.setElevation(dp(10));
        toolsPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        toolsPanel.setVisibility(View.GONE);

        LinearLayout header = row();
        header.addView(text("Tools", 18, TEXT, true));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        toolsPanel.addView(header);

        ScrollView scroll = new ScrollView(this);
        toolsList = new LinearLayout(this);
        toolsList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(toolsList);
        toolsPanel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.84f);
        root.addView(toolsPanel, params);
    }


    private void buildTabsPanel(FrameLayout root) {
        tabsPanel = new LinearLayout(this);
        tabsPanel.setOrientation(LinearLayout.VERTICAL);
        tabsPanel.setBackground(roundedTop(PANEL, 22));
        tabsPanel.setElevation(dp(10));
        tabsPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        tabsPanel.setVisibility(View.GONE);

        LinearLayout header = row();
        header.addView(text("Tabs", 18, TEXT, true));
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        Button newTab = smallButton("+ New tab");
        newTab.setOnClickListener(v -> {
            tabsPanel.setVisibility(View.GONE);
            createTab(HOME_URL, true);
        });
        header.addView(newTab);
        tabsPanel.addView(header);
        tabSearch = new EditText(this);
        tabSearch.setSingleLine(true);
        tabSearch.setHint("Search your tabs");
        tabSearch.setHintTextColor(MUTED);
        tabSearch.setTextColor(TEXT);
        tabSearch.setTextSize(15);
        tabSearch.setPadding(dp(18), dp(12), dp(18), dp(12));
        tabSearch.setBackground(bordered(PANEL_2, 999, BORDER));
        LinearLayout.LayoutParams tabSearchParams =
                new LinearLayout.LayoutParams(-1, dp(52));
        tabSearchParams.setMargins(0, dp(12), 0, dp(8));
        tabSearch.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {
                showTabs(c.toString());
            }
            public void afterTextChanged(android.text.Editable e) {}
        });
        tabsPanel.addView(tabSearch, tabSearchParams);

        ScrollView scroll = new ScrollView(this);
        tabsList = new LinearLayout(this);
        tabsList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(tabsList);
        tabsPanel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.84f);
        root.addView(tabsPanel, params);
    }

    private void addToolSection(String title) {
        TextView label = text(title.toUpperCase(Locale.ROOT), 11, ACCENT, true);
        label.setPadding(dp(4), dp(11), dp(4), dp(5));
        toolsList.addView(label);
    }

    private void addToolRow(int iconType, String title, String subtitle, Runnable action) {
        LinearLayout box = row();
        box.setPadding(dp(9), dp(7), dp(9), dp(7));
        box.setBackground(bordered(PANEL_2, 16, BORDER));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(56));
        params.setMargins(0, dp(3), 0, dp(3));
        box.setLayoutParams(params);

        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(bordered(BG, 12, BORDER));
        IconView icon = new IconView(this, iconType, ACCENT);
        iconBox.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
        box.addView(iconBox, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, dp(6), 0);
        TextView titleView = text(title, 14, TEXT, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(titleView);
        TextView sub = text(subtitle, 11, MUTED, false);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(sub);
        box.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        TextView chevron = text("›", 20, MUTED, false);
        chevron.setGravity(Gravity.CENTER);
        box.addView(chevron, new LinearLayout.LayoutParams(dp(20), -1));
        box.setClickable(true);
        box.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Color.argb(70, 46, 230, 168)),
                null, null));
        box.setOnClickListener(v -> {
            toolsPanel.setVisibility(View.GONE);
            action.run();
        });
        toolsList.addView(box);
    }

    private void showTools() {
        Tab tab = currentTab();
        toolsList.removeAllViews();

        // Fixed order, one home for every tool: Page, Library,
        // Share, Settings, User-Agent, Privacy and location,
        // Network capture, Developer tools, About.
        addToolSection("Page");
        addToolRow(IconView.RELOAD, "Reload", "Reload this page",
                () -> currentTab().session.reload());
        addToolRow(IconView.FORWARD, "Forward", "Go forward in history",
                () -> currentTab().session.goForward());
        addToolRow(IconView.HOME, "Home", "Pazec welcome page",
                () -> loadInCurrent(HOME_URL));
        addToolRow(IconView.PLUS, "New tab", "Open a new tab",
                () -> createTab(HOME_URL, true));
        addToolRow(IconView.PRIVATE, "Private tab", "Browse without saving history",
                () -> createTab(HOME_URL, true, true));
        addToolRow(IconView.DESKTOP, tab.desktop ? "Mobile mode" : "Desktop mode",
                "Switch page layout", this::toggleDesktop);
        addToolRow(IconView.TRANSLATE, "Translate page", "Translate with Google Translate",
                this::translatePage);
        addToolRow(IconView.SOURCE, "Reader mode", "Clean article view", this::readerMode);
        addToolRow(IconView.SEARCH, "Find in page", "Search text on this page", this::findInPage);

        addToolSection("Library");
        addToolRow(IconView.BOOKMARK, "Bookmarks", "Open a saved page", this::showBookmarks);
        addToolRow(IconView.BOOKMARK, "Add bookmark", "Save this page", this::addBookmark);
        addToolRow(IconView.HISTORY, "History", "Pages visited in Pazec", this::showHistory);
        addToolRow(IconView.EXPORT, "Downloads", "Files in Downloads/Pazec", this::showDownloads);

        addToolSection("Share");
        addToolRow(IconView.SHARE, "Share page", "Send this page link", () -> {
            if (hasWebPage()) shareText(currentTab().url);
            else toast("Open a website first");
        });
        addToolRow(IconView.COPY, "Copy link", "Copy this page address", () -> {
            if (hasWebPage()) copyText(currentTab().url, "Link copied");
            else toast("Open a website first");
        });
        addToolRow(IconView.COPY, "Copy page title", "Copy the current page title", () -> {
            copyText(currentTab().title == null ? "" : currentTab().title,
                    "Title copied");
        });
        addToolRow(IconView.QR, "QR code", "QR code for this page", this::showQrCode);
        addToolRow(IconView.SHARE, "Open in other app", "Open this page outside Pazec", () -> {
            if (!hasWebPage()) { toast("Open a website first"); return; }
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentTab().url)));
            } catch (Exception e) { toast("No other app can open this page"); }
        });

        addToolSection("Settings");
        addToolRow(IconView.SEARCH, "Search engine",
                "Current: " + prefs.getString("searchEngine", "Bing"),
                this::chooseSearchEngine);
        addToolRow(IconView.PLUS, "Text size", "Current: "
                + Math.round(prefs.getFloat("fontSizeFactor", 1f) * 100) + "%",
                this::chooseTextSize);
        addToolRow(IconView.JS, "JavaScript",
                tab.javascript ? "Currently ON" : "Currently OFF",
                this::toggleJavascript);
        addToolRow(IconView.SHIELD, "Tracking protection",
                tab.trackingProtection ? "Currently ON" : "Currently OFF",
                this::toggleTrackingProtection);
        addToolRow(IconView.CLEAR, "Clear browsing data",
                "Cookies, cache and history", this::clearBrowsingData);

        addToolSection("User-Agent");
        addToolRow(IconView.UA, "User-Agent changer", "Current: " + tab.uaLabel,
                this::chooseUserAgentCategory);
        addToolRow(IconView.UA, "Custom User-Agent", "Paste your own User-Agent",
                this::customUserAgent);
        addToolRow(IconView.RANDOM, "Random device", "Apply a random device profile",
                this::randomUserAgent);
        addToolRow(IconView.CHECK, "Check my User-Agent", "Verify what sites see",
                () -> loadInCurrent("https://httpbin.org/user-agent"));

        addToolSection("Privacy and location");
        addToolRow(IconView.VPN, "VPN and location status", "Capture works with any VPN",
                this::showVpnLocation);
        addToolRow(IconView.IP, "Check IP and location", "See the IP sites see",
                () -> loadInCurrent("https://ipwho.is/"));
        addToolRow(IconView.LOCATION, "Location preset",
                "Current: " + locationPresetLabel(), this::chooseLocationPreset);

        addToolSection("Network capture");
        addToolRow(IconView.NETWORK, "Network capture",
                captures.size() + " requests captured", this::toggleNetworkPanel);
        addToolRow(IconView.HEADER, "Custom request header",
                "Add a header to API requests", this::customRequestHeader);
        addToolRow(IconView.BLOCK, "Block current domain",
                "Stop requests to this domain", this::blockCurrentDomain);
        addToolRow(IconView.CLEAR, "Clear blocked domains", "Remove all block rules", () -> {
            prefs.edit().putString("blockedDomains", "[]").apply();
            sendCaptureSettings();
            toast("Blocked domains cleared");
        });
        addToolRow(IconView.CURL, "Import cURL and replay", "Paste a cURL command",
                this::importCurl);
        addToolRow(IconView.SOURCE, "View page source", "Inspect the page HTML", () -> {
            if (hasWebPage()) loadInCurrent("view-source:" + currentTab().url);
            else toast("Open a website first");
        });

        addToolSection("Developer tools");
        addToolRow(IconView.SOURCE, "Base64 encode / decode",
                "Convert text to and from Base64", () -> showTextTool("Base64"));
        addToolRow(IconView.SOURCE, "JSON formatter",
                "Pretty-print and validate JSON", () -> showTextTool("JSON"));
        addToolRow(IconView.SOURCE, "URL encode / decode",
                "Percent-encode a URL or query", () -> showTextTool("URL"));
        addToolRow(IconView.SHIELD, "SHA-256 hash", "Hash any text",
                () -> showTextTool("SHA-256"));

        addToolSection("About");
        addToolRow(IconView.CHECK, "Check for updates",
                "Open the latest Pazec release", () -> checkForUpdates(true));
        addToolRow(IconView.EXPORT, "Send crash log",
                "Report a problem to J4K iTeach support", this::sendCrashLog);
        addToolRow(IconView.ABOUT, "About Pazec", "Version, features and support",
                this::showAbout);

        toolsPanel.setVisibility(View.VISIBLE);
    }

    /** Small developer text tools: Base64, JSON, URL, SHA-256. */
    private void showTextTool(String kind) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(18), dp(12), dp(18), dp(4));
        EditText input = new EditText(this);
        input.setHint("Paste text here");
        input.setMinLines(3);
        input.setGravity(Gravity.TOP);
        layout.addView(input);
        TextView output = text("", 13, TEXT, false);
        output.setPadding(0, dp(12), 0, dp(4));
        output.setTextIsSelectable(true);
        ScrollView outputScroll = new ScrollView(this);
        outputScroll.addView(output);
        layout.addView(outputScroll, new LinearLayout.LayoutParams(-1, dp(160)));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(kind + " tool")
                .setView(layout)
                .setPositiveButton("Copy result", null)
                .setNegativeButton("Close", null)
                .create();
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER);
        if ("Base64".equals(kind) || "URL".equals(kind)) {
            Button encode = smallButton("Encode");
            encode.setOnClickListener(v -> output.setText(
                    runTextTool(kind, true, input.getText().toString())));
            Button decode = smallButton("Decode");
            decode.setOnClickListener(v -> output.setText(
                    runTextTool(kind, false, input.getText().toString())));
            actions.addView(encode);
            actions.addView(decode);
        } else {
            Button run = smallButton("JSON".equals(kind) ? "Format" : "Hash");
            run.setOnClickListener(v -> output.setText(
                    runTextTool(kind, true, input.getText().toString())));
            actions.addView(run);
        }
        layout.addView(actions);
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    if (output.getText().length() == 0) { toast("No result yet"); return; }
                    copyText(output.getText().toString(), "Result copied");
                }));
        dialog.show();
    }

    private String runTextTool(String kind, boolean encode, String value) {
        try {
            switch (kind) {
                case "Base64":
                    return encode
                            ? android.util.Base64.encodeToString(
                                    value.getBytes("UTF-8"), android.util.Base64.NO_WRAP)
                            : new String(android.util.Base64.decode(
                                    value.trim(), android.util.Base64.DEFAULT), "UTF-8");
                case "URL":
                    return encode
                            ? java.net.URLEncoder.encode(value, "UTF-8")
                            : java.net.URLDecoder.decode(value, "UTF-8");
                case "JSON":
                    String trimmed = value.trim();
                    return trimmed.startsWith("[")
                            ? new JSONArray(trimmed).toString(2)
                            : new JSONObject(trimmed).toString(2);
                case "SHA-256":
                    byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes("UTF-8"));
                    StringBuilder hex = new StringBuilder();
                    for (byte b : hash) hex.append(String.format("%02x", b));
                    return hex.toString();
                default:
                    return value;
            }
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    private void showAbout() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(dp(22), dp(18), dp(22), dp(8));
        // About shows our own platform icon: the Hex Core logo,
        // same foreground as the launcher icon.
        LinearLayout iconBox = new LinearLayout(this);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(bordered(PANEL_2, 20, BORDER));
        ImageView platformIcon = new ImageView(this);
        platformIcon.setImageResource(R.drawable.ic_launcher_foreground);
        platformIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconBox.addView(platformIcon,
                new LinearLayout.LayoutParams(dp(56), dp(56)));
        layout.addView(iconBox, new LinearLayout.LayoutParams(dp(72), dp(72)));
        TextView name = text("Pazec", 24, TEXT, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(12), 0, 0);
        layout.addView(name);
        String versionName = "0.6.9-beta";
        try {
            versionName = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {}
        TextView version = text("Version " + versionName
                        + " – Powered by J4K iTeach, Inc.",
                12, MUTED, false);
        version.setGravity(Gravity.CENTER);
        layout.addView(version);
        TextView features = text(
                "\nBuilt-in network and API capture\n"
                        + "No proxy and no certificate inside Pazec\n"
                        + "Works with any VPN and location\n"
                        + "49-device User-Agent changer\n"
                        + "Code snippets in 14 languages\n\n"
                        + "Support: j4kiteach@gmail.com",
                13, TEXT, false);
        features.setGravity(Gravity.CENTER);
        layout.addView(features);
        new AlertDialog.Builder(this)
                .setView(layout)
                .setPositiveButton("Check for updates", (d, w) -> checkForUpdates(true))
                .setNeutralButton("Send crash log", (d, w) -> sendCrashLog())
                .setNegativeButton("Close", null)
                .show();
    }

    private void chooseUserAgentCategory() {
        List<String> categories = new ArrayList<>();
        for (UserAgents.Entry entry : UserAgents.all()) {
            if (!categories.contains(entry.category)) categories.add(entry.category);
        }
        categories.add("Reset to Pazec default");
        categories.add("Custom User-Agent");
        categories.add("Random device");
        String[] labels = categories.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("User-Agent changer\nCurrent: " + currentTab().uaLabel)
                .setItems(labels, (dialog, which) -> {
                    String choice = labels[which];
                    if (choice.equals("Reset to Pazec default")) {
                        applyUserAgent("Pazec default", null, false, true);
                    } else if (choice.equals("Custom User-Agent")) {
                        customUserAgent();
                    } else if (choice.equals("Random device")) {
                        randomUserAgent();
                    } else {
                        chooseUserAgent(choice);
                    }
                })
                .show();
    }

    private void chooseUserAgent(String category) {
        List<UserAgents.Entry> entries = new ArrayList<>();
        for (UserAgents.Entry entry : UserAgents.all()) {
            if (entry.category.equals(category)) entries.add(entry);
        }
        String[] labels = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) labels[i] = entries.get(i).label;
        new AlertDialog.Builder(this)
                .setTitle(category + " — choose device")
                .setItems(labels, (dialog, which) -> {
                    UserAgents.Entry entry = entries.get(which);
                    applyUserAgent(entry.label, entry.userAgent, entry.desktop, true);
                })
                .show();
    }

    private void applySavedUserAgent(Tab tab) {
        String label = prefs.getString("uaLabel", "Pazec default");
        String ua = prefs.getString("uaValue", "");
        boolean desktop = prefs.getBoolean("uaDesktop", false);
        tab.uaLabel = label;
        tab.desktop = desktop;
        tab.session.getSettings().setUserAgentMode(desktop
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        tab.session.getSettings().setUserAgentOverride(ua.isEmpty() ? null : ua);
    }

    private void applyUserAgent(String label, String ua, boolean desktop, boolean reload) {
        Tab tab = currentTab();
        tab.uaLabel = label;
        tab.desktop = desktop;
        tab.session.getSettings().setUserAgentMode(desktop
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        tab.session.getSettings().setUserAgentOverride(ua);
        prefs.edit()
                .putString("uaLabel", label)
                .putString("uaValue", ua == null ? "" : ua)
                .putBoolean("uaDesktop", desktop)
                .apply();
        toast("User-Agent: " + label);
        if (reload) tab.session.reload();
    }

    private void customUserAgent() {
        EditText input = new EditText(this);
        input.setHint("Paste custom User-Agent");
        input.setText(prefs.getString("uaValue", ""));
        input.setSelection(input.getText().length());
        input.setPadding(dp(18), dp(12), dp(18), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Custom User-Agent")
                .setView(input)
                .setPositiveButton("Apply", (dialog, which) -> {
                    String ua = input.getText().toString().trim();
                    if (!ua.isEmpty()) applyUserAgent("Custom", ua, ua.toLowerCase(Locale.ROOT).contains("windows")
                            || ua.toLowerCase(Locale.ROOT).contains("macintosh"), true);
                })
                .setNeutralButton("Reset", (dialog, which) -> applyUserAgent("Pazec default", null, false, true))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void randomUserAgent() {
        List<UserAgents.Entry> entries = UserAgents.all();
        UserAgents.Entry entry = entries.get((int) (Math.random() * entries.size()));
        applyUserAgent(entry.label, entry.userAgent, entry.desktop, true);
    }

    private void toggleJavascript() {
        Tab tab = currentTab();
        tab.javascript = !tab.javascript;
        tab.session.getSettings().setAllowJavascript(tab.javascript);
        tab.session.reload();
        toast("JavaScript " + (tab.javascript ? "ON" : "OFF"));
    }

    private void toggleTrackingProtection() {
        Tab tab = currentTab();
        tab.trackingProtection = !tab.trackingProtection;
        tab.session.getSettings().setUseTrackingProtection(tab.trackingProtection);
        tab.session.reload();
        toast("Tracking protection " + (tab.trackingProtection ? "ON" : "OFF"));
    }

    private void recordHistory(Tab tab, String url) {
        if (tab.privateMode || url == null || !url.startsWith("http")
                || isHomeUrl(url)) return;
        try {
            JSONArray history = new JSONArray(prefs.getString("history", "[]"));
            JSONObject first = history.length() > 0 ? history.optJSONObject(0) : null;
            if (first != null && url.equals(first.optString("url"))) return;
            JSONArray updated = new JSONArray();
            updated.put(new JSONObject().put("title", tab.title).put("url", url));
            for (int i = 0; i < history.length() && updated.length() < 80; i++) updated.put(history.get(i));
            prefs.edit().putString("history", updated.toString()).apply();
        } catch (Exception ignored) {}
    }

    private boolean hasWebPage() {
        String url = tabs.isEmpty() ? "" : currentTab().url;
        return url != null && !isHomeUrl(url)
                && (url.startsWith("http://") || url.startsWith("https://"));
    }

    private void addBookmark() {
        if (!hasWebPage()) { toast("Open a website first"); return; }
        try {
            JSONArray bookmarks = new JSONArray(prefs.getString("bookmarks", "[]"));
            for (int i = 0; i < bookmarks.length(); i++) {
                if (currentTab().url.equals(bookmarks.optJSONObject(i).optString("url"))) {
                    toast("Already bookmarked");
                    return;
                }
            }
            bookmarks.put(new JSONObject().put("title", currentTab().title).put("url", currentTab().url));
            prefs.edit().putString("bookmarks", bookmarks.toString()).apply();
            toast("Bookmark added");
        } catch (Exception ignored) {}
    }


    /** Full-screen list screen with an exit button, used by
     *  Downloads, History and Bookmarks instead of small dialogs. */
    private void buildListPanel(FrameLayout root) {
        listPanel = new LinearLayout(this);
        listPanel.setOrientation(LinearLayout.VERTICAL);
        listPanel.setBackgroundColor(BG);
        listPanel.setPadding(dp(16), dp(14), dp(16), dp(14));
        listPanel.setVisibility(View.GONE);

        LinearLayout header = row();
        listTitle = text("Downloads", 22, TEXT, true);
        header.addView(listTitle, new LinearLayout.LayoutParams(0, -2, 1));
        Button exit = closeButton();
        exit.setOnClickListener(v -> listPanel.setVisibility(View.GONE));
        header.addView(exit);
        listPanel.addView(header);

        ScrollView scroll = new ScrollView(this);
        listItems = new LinearLayout(this);
        listItems.setOrientation(LinearLayout.VERTICAL);
        listItems.setPadding(0, dp(10), 0, dp(10));
        scroll.addView(listItems);
        listPanel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        listClearButton = smallButton("Clear");
        listClearButton.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(46)));
        listPanel.addView(listClearButton);

        root.addView(listPanel, new FrameLayout.LayoutParams(-1, -1));
    }

    private void showListPanel(String title, java.util.List<String> labels,
                               java.util.List<String> sublabels, String emptyText,
                               java.util.function.IntConsumer onPick, Runnable onClear) {
        listTitle.setText(title);
        listItems.removeAllViews();
        if (labels.isEmpty()) {
            TextView empty = text(emptyText, 15, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(60), dp(20), dp(20));
            listItems.addView(empty);
        }
        for (int i = 0; i < labels.size(); i++) {
            final int index = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(14), dp(12), dp(14), dp(12));
            item.setBackground(bordered(PANEL, 14, BORDER));
            TextView label = text(labels.get(i), 15, TEXT, true);
            label.setSingleLine(true);
            item.addView(label);
            if (sublabels != null && i < sublabels.size()
                    && sublabels.get(i) != null && !sublabels.get(i).isEmpty()) {
                TextView sub = text(sublabels.get(i), 12, MUTED, false);
                sub.setSingleLine(true);
                sub.setPadding(0, dp(3), 0, 0);
                item.addView(sub);
            }
            item.setOnClickListener(v -> {
                listPanel.setVisibility(View.GONE);
                onPick.accept(index);
            });
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(-1, -2);
            params.setMargins(0, 0, 0, dp(8));
            listItems.addView(item, params);
        }
        if (onClear == null) {
            listClearButton.setVisibility(View.GONE);
        } else {
            listClearButton.setVisibility(View.VISIBLE);
            listClearButton.setText("Clear " + title.toLowerCase(Locale.ROOT));
            listClearButton.setOnClickListener(v -> {
                onClear.run();
                listPanel.setVisibility(View.GONE);
            });
        }
        toolsPanel.setVisibility(View.GONE);
        listPanel.setVisibility(View.VISIBLE);
        listPanel.bringToFront();
    }

    private void showBookmarks() {
        showSavedPages("Bookmarks", "bookmarks");
    }

    private android.widget.ListPopupWindow suggestionPopup;

    private void showAddressSuggestions(String typed) {
        String query = typed == null ? "" : typed.trim().toLowerCase();
        if (query.length() < 2) {
            if (suggestionPopup != null) suggestionPopup.dismiss();
            return;
        }
        java.util.List<String> matches = new ArrayList<>();
        for (String key : new String[]{"history", "bookmarks"}) {
            try {
                JSONArray saved = new JSONArray(prefs.getString(key, "[]"));
                for (int i = 0; i < saved.length() && matches.size() < 6; i++) {
                    JSONObject item = saved.optJSONObject(i);
                    if (item == null) continue;
                    String url = item.optString("url", "");
                    String title = item.optString("title", "");
                    if ((url.toLowerCase().contains(query)
                            || title.toLowerCase().contains(query))
                            && !matches.contains(url)) {
                        matches.add(url);
                    }
                }
            } catch (Exception ignored) {}
        }
        if (matches.isEmpty()) {
            if (suggestionPopup != null) suggestionPopup.dismiss();
            return;
        }
        if (suggestionPopup == null) {
            suggestionPopup = new android.widget.ListPopupWindow(this);
            suggestionPopup.setAnchorView(addressBar);
            suggestionPopup.setModal(false);
        }
        suggestionPopup.setAdapter(new android.widget.ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, matches));
        suggestionPopup.setOnItemClickListener((parent, view, position, id) -> {
            suggestionPopup.dismiss();
            navigate(matches.get(position));
        });
        try { suggestionPopup.show(); } catch (Exception ignored) {}
    }

    private void findInPage() {
        if (!hasWebPage()) { toast("Open a website first."); return; }
        EditText input = new EditText(this);
        input.setHint("Text to find");
        input.setPadding(dp(18), dp(12), dp(18), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Find in page")
                .setView(input)
                .setPositiveButton("Find", (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) return;
                    try {
                        currentTab().session.getFinder().find(text, 0).accept(
                                result -> runOnUiThread(() -> toast(result != null && result.found
                                        ? "Match " + result.current + " of " + result.total
                                        : "No match found")),
                                error -> runOnUiThread(() -> toast("Find failed on this page.")));
                    } catch (Exception e) {
                        toast("Find failed on this page.");
                    }
                })
                .setNeutralButton("Clear", (d, w) -> {
                    try { currentTab().session.getFinder().clear(); } catch (Exception ignored) {}
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void readerMode() {
        String url = currentTab().url;
        if (url != null && url.startsWith("about:reader")) {
            toast("Reader mode is already on.");
            return;
        }
        if (!hasWebPage()) { toast("Open a website first."); return; }
        loadInCurrent("about:reader?url=" + Uri.encode(url));
    }

    private void showDownloads() {
        new Thread(() -> {
            java.util.List<String> names = new ArrayList<>();
            java.util.List<Uri> uris = new ArrayList<>();
            try {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    Uri collection = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                    try (android.database.Cursor cursor = getContentResolver().query(collection,
                            new String[]{android.provider.MediaStore.Downloads._ID,
                                    android.provider.MediaStore.Downloads.DISPLAY_NAME,
                                    android.provider.MediaStore.Downloads.RELATIVE_PATH},
                            null, null,
                            android.provider.MediaStore.Downloads.DATE_ADDED + " DESC")) {
                        while (cursor != null && cursor.moveToNext() && names.size() < 50) {
                            String path = cursor.getString(2);
                            if (path == null || !path.contains("Pazec")) continue;
                            names.add(cursor.getString(1));
                            uris.add(android.content.ContentUris.withAppendedId(
                                    collection, cursor.getLong(0)));
                        }
                    }
                }
            } catch (Exception ignored) {}
            runOnUiThread(() -> showListPanel("Downloads", names, null,
                    "No downloads yet. Files you download save to Downloads/Pazec.",
                    which -> {
                        try {
                            Intent open = new Intent(Intent.ACTION_VIEW, uris.get(which));
                            open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(open);
                        } catch (Exception e) {
                            toast("No app can open this file.");
                        }
                    }, null));
        }).start();
    }

    private void clearBrowsingData() {
        new AlertDialog.Builder(this)
                .setTitle("Clear browsing data?")
                .setMessage("Cookies, cache, site data and Pazec history will be removed. "
                        + "You may be signed out of websites.")
                .setPositiveButton("Clear", (d, w) -> {
                    try {
                        if (runtime != null) {
                            runtime.getStorageController()
                                    .clearData(StorageController.ClearFlags.ALL);
                        }
                    } catch (Exception ignored) {}
                    prefs.edit().remove("history").apply();
                    toast("Browsing data cleared.");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseTextSize() {
        String[] labels = {"85%", "100%", "115%", "130%", "150%"};
        float[] factors = {0.85f, 1f, 1.15f, 1.3f, 1.5f};
        new AlertDialog.Builder(this)
                .setTitle("Text size")
                .setItems(labels, (d, which) -> {
                    prefs.edit().putFloat("fontSizeFactor", factors[which]).apply();
                    try {
                        if (runtime != null) {
                            runtime.getSettings().setFontSizeFactor(factors[which]);
                        }
                    } catch (Exception ignored) {}
                    toast("Text size: " + labels[which]);
                })
                .show();
    }

    private void showHistory() {
        showSavedPages("History", "history");
    }

    private void showSavedPages(String title, String key) {
        try {
            JSONArray pages = new JSONArray(prefs.getString(key, "[]"));
            java.util.List<String> labels = new ArrayList<>();
            java.util.List<String> urls = new ArrayList<>();
            for (int i = 0; i < pages.length(); i++) {
                JSONObject page = pages.optJSONObject(i);
                if (page == null) continue;
                String url = page.optString("url");
                if (isHomeUrl(url)) continue;
                labels.add(page.optString("title", "Page"));
                urls.add(url);
            }
            showListPanel(title, labels, urls,
                    "No " + title.toLowerCase(Locale.ROOT) + " yet.",
                    which -> loadInCurrent(urls.get(which)),
                    () -> {
                        prefs.edit().remove(key).apply();
                        toast(title + " cleared");
                    });
        } catch (Exception ignored) {}
    }

    private void showQrCode() {
        if (!hasWebPage()) { toast("Open a website first"); return; }
        try {
            String encoded = java.net.URLEncoder.encode(currentTab().url, "UTF-8");
            loadInCurrent("https://api.qrserver.com/v1/create-qr-code/?size=720x720&data=" + encoded);
        } catch (Exception ignored) {}
    }

    private void translatePage() {
        if (!hasWebPage()) { toast("Open a website first"); return; }
        try {
            URI uri = new URI(currentTab().url);
            String host = uri.getHost();
            if (host == null || host.endsWith(".translate.goog")) {
                toast("This page is already translated");
                return;
            }
            // translate.goog encoding: a real hyphen becomes "--" and
            // a dot becomes "-" (foo--example-com = foo-example.com).
            // Replacing dots only sent hyphenated domains to the wrong
            // host, e.g. my-site.com -> my.site.com's translation.
            String translatedHost = host.replace("-", "--").replace(".", "-")
                    + ".translate.goog";
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty()
                    ? "/" : uri.getRawPath();
            String query = (uri.getRawQuery() == null ? "" : uri.getRawQuery() + "&")
                    + "_x_tr_sl=auto&_x_tr_tl=en&_x_tr_hl=en";
            loadInCurrent("https://" + translatedHost + path + "?" + query);
            toast("Translating page to English");
        } catch (Exception e) {
            toast("Could not translate this page");
        }
    }

    private void customRequestHeader() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(18), dp(8), dp(18), dp(8));
        EditText name = new EditText(this);
        name.setHint("Header name, example X-Pazec-Test");
        name.setText(prefs.getString("customHeaderName", ""));
        EditText value = new EditText(this);
        value.setHint("Header value");
        value.setText(prefs.getString("customHeaderValue", ""));
        layout.addView(name);
        layout.addView(value);
        new AlertDialog.Builder(this)
                .setTitle("Custom request header")
                .setMessage("Added to requests from Pazec. Useful for API testing.")
                .setView(layout)
                .setPositiveButton("Enable", (dialog, which) -> {
                    if (name.getText().toString().trim().isEmpty()) {
                        toast("Enter a header name first");
                        return;
                    }
                    // An invalid header name (spaces, colon) can make
                    // Gecko reject requests; only accept token names.
                    if (!name.getText().toString().trim()
                            .matches("[!#$%&'*+\\-.^_`|~0-9A-Za-z]+")) {
                        toast("Header name cannot contain spaces or a colon");
                        return;
                    }
                    prefs.edit()
                            .putBoolean("customHeaderEnabled", true)
                            .putString("customHeaderName", name.getText().toString().trim())
                            .putString("customHeaderValue", value.getText().toString())
                            .apply();
                    sendCaptureSettings();
                    toast("Custom header ON");
                })
                .setNeutralButton("Disable", (dialog, which) -> {
                    prefs.edit().putBoolean("customHeaderEnabled", false).apply();
                    sendCaptureSettings();
                    toast("Custom header OFF");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void blockCurrentDomain() {
        try {
            String host = new URI(currentTab().url).getHost();
            if (host == null || host.isEmpty()) {
                toast("No domain to block on this page");
                return;
            }
            JSONArray blocked = new JSONArray(prefs.getString("blockedDomains", "[]"));
            for (int i = 0; i < blocked.length(); i++) {
                if (host.equals(blocked.optString(i))) {
                    toast("Already blocked: " + host);
                    return;
                }
            }
            blocked.put(host);
            prefs.edit().putString("blockedDomains", blocked.toString()).apply();
            sendCaptureSettings();
            toast("Blocked: " + host);
        } catch (Exception ignored) {}
    }

    private void importCurl() {
        EditText input = new EditText(this);
        input.setHint("Paste cURL command");
        input.setMinLines(4);
        input.setPadding(dp(18), dp(12), dp(18), dp(12));
        new AlertDialog.Builder(this)
                .setTitle("Import cURL and replay")
                .setView(input)
                .setPositiveButton("Replay", (dialog, which) -> {
                    JSONObject capture = parseCurl(input.getText().toString());
                    if (capture == null) {
                        toast("Could not read that cURL command");
                        return;
                    }
                    captures.add(capture);
                    captureById.put(capture.optString("id"), capture);
                    trimCaptures();
                    updateCaptureFloat();
                    selectedCapture = capture;
                    detailPanel.setVisibility(View.VISIBLE);
                    detailTab = "Request";
                    renderDetail();
                    replayCapture(capture);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private JSONObject parseCurl(String command) {
        try {
            List<String> tokens = shellTokens(command.replace("\\\n", " "));
            if (tokens.isEmpty() || !tokens.get(0).equals("curl")) return null;
            JSONObject capture = new JSONObject();
            JSONObject headers = new JSONObject();
            String method = "GET";
            String url = "";
            String body = "";
            for (int i = 1; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if ((token.equals("-X") || token.equals("--request")) && i + 1 < tokens.size()) {
                    method = tokens.get(++i).toUpperCase(Locale.ROOT);
                } else if (token.startsWith("-X") && token.length() > 2) {
                    method = token.substring(2).toUpperCase(Locale.ROOT);
                } else if ((token.equals("-b") || token.equals("--cookie")) && i + 1 < tokens.size()) {
                    headers.put("Cookie", tokens.get(++i));
                } else if (token.equals("--data-urlencode") && i + 1 < tokens.size()) {
                    String data = tokens.get(++i);
                    int eq = data.indexOf('=');
                    try {
                        data = eq > 0
                                ? data.substring(0, eq + 1) + java.net.URLEncoder
                                        .encode(data.substring(eq + 1), "UTF-8")
                                : java.net.URLEncoder.encode(data, "UTF-8");
                    } catch (Exception ignored) {}
                    body = body.isEmpty() ? data : body + "&" + data;
                    if (method.equals("GET")) method = "POST";
                } else if ((token.equals("-H") || token.equals("--header")) && i + 1 < tokens.size()) {
                    String header = tokens.get(++i);
                    int colon = header.indexOf(':');
                    if (colon > 0) headers.put(header.substring(0, colon).trim(), header.substring(colon + 1).trim());
                } else if ((token.equals("-d") || token.equals("--data") || token.equals("--data-raw")
                        || token.equals("--data-binary")) && i + 1 < tokens.size()) {
                    String data = tokens.get(++i);
                    // Repeated -d flags join with & in real curl.
                    body = body.isEmpty() ? data : body + "&" + data;
                    if (method.equals("GET")) method = "POST";
                } else if (token.startsWith("http://") || token.startsWith("https://")) {
                    url = token;
                }
            }
            if (url.isEmpty()) return null;
            capture.put("id", "curl-" + System.currentTimeMillis());
            capture.put("method", method);
            capture.put("url", url);
            capture.put("resourceType", "curl-import");
            capture.put("requestHeaders", headers);
            capture.put("requestBody", body);
            capture.put("startedAt", System.currentTimeMillis());
            capture.put("api", true);
            return capture;
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> shellTokens(String command) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        char quote = 0;
        boolean escaped = false;
        boolean hasToken = false;
        for (int i = 0; i < command.length(); i++) {
            char c = command.charAt(i);
            if (escaped) {
                current.append(c);
                escaped = false;
            } else if (c == '\\' && quote != '\'') {
                escaped = true;
            } else if (quote != 0) {
                if (c == quote) quote = 0;
                else current.append(c);
            } else if (c == '\'' || c == '"') {
                quote = c;
                // An empty quoted argument ('' or "") is still an
                // argument; dropping it shifted every later token.
                hasToken = true;
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0 || hasToken) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    hasToken = false;
                }
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0 || hasToken) tokens.add(current.toString());
        return tokens;
    }

    private boolean isVpnActive() {
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network network = manager.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        } catch (Exception e) {
            return false;
        }
    }

    private String locationPresetLabel() {
        String preset = prefs.getString("locationPreset", "");
        if (preset.isEmpty()) return "Real GPS";
        try {
            return new JSONObject(preset).optString("label", "Preset");
        } catch (Exception e) {
            return "Preset";
        }
    }

    private void showVpnLocation() {
        boolean vpn = isVpnActive();
        new AlertDialog.Builder(this)
                .setTitle("VPN / Location")
                .setMessage("VPN: " + (vpn ? "ON — capture still works inside Pazec" : "OFF")
                        + "\nBrowser location: " + locationPresetLabel()
                        + "\nCapture: " + (capturePaused ? "OFF" : "ON")
                        + "\nBody capture: " + (bodyCapture ? "ON" : "OFF")
                        + "\n\nTip: turn on any VPN, then open IP check. The site sees the VPN IP/location, "
                        + "while Pazec Network still captures the real API requests accurately.")
                .setPositiveButton("IP check", (d, w) -> loadInCurrent("https://ipwho.is/"))
                .setNeutralButton("Location preset", (d, w) -> chooseLocationPreset())
                .setNegativeButton("Close", null)
                .show();
        updateStatusChip();
    }

    private void chooseLocationPreset() {
        String[] labels = {"Real GPS", "Manila, Philippines", "Singapore", "Tokyo, Japan",
                "Los Angeles, USA", "London, UK", "Sydney, Australia"};
        double[][] coords = {
                {0, 0}, {14.5995, 120.9842}, {1.3521, 103.8198}, {35.6762, 139.6503},
                {34.0522, -118.2437}, {51.5074, -0.1278}, {-33.8688, 151.2093}
        };
        new AlertDialog.Builder(this)
                .setTitle("Browser location preset")
                .setItems(labels, (dialog, which) -> {
                    try {
                        if (which == 0) {
                            prefs.edit().remove("locationPreset").apply();
                            if (capturePort != null) {
                                capturePort.postMessage(new JSONObject()
                                        .put("locationPreset", new JSONObject().put("label", "Real GPS")));
                            }
                        } else {
                            JSONObject preset = new JSONObject()
                                    .put("label", labels[which])
                                    .put("lat", coords[which][0])
                                    .put("lng", coords[which][1]);
                            prefs.edit().putString("locationPreset", preset.toString()).apply();
                            sendCaptureSettings();
                        }
                        updateStatusChip();
                        toast("Location: " + labels[which] + " — reloading page");
                        currentTab().session.reload();
                    } catch (Exception ignored) {}
                })
                .show();
    }

    private void updateStatusChip() {
        updateCaptureFloat();
        if (statusChip == null) return;
        String capture = capturePaused ? "Capture OFF" : "Capture ON";
        statusChip.setText(capture + (isVpnActive() ? " – VPN" : "") + " – " + locationPresetLabel());
        statusChip.setTextColor(capturePaused ? WARN : ACCENT);
        updateCaptureFloat();
    }

    private void updateTabsButton() {
        if (tabsButton != null) tabsButton.setText(String.valueOf(tabs.size()));
    }

    // -------------------------------------------------------------- Helpers

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Tap anywhere outside an open bottom sheet (Network, Tools,
        // Tabs) closes it, like Lemur/Chrome sheets.
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            LinearLayout[] sheets = {tabsPanel, toolsPanel, networkPanel};
            for (LinearLayout sheet : sheets) {
                if (sheet != null && sheet.getVisibility() == View.VISIBLE) {
                    int[] loc = new int[2];
                    sheet.getLocationOnScreen(loc);
                    if (event.getRawY() < loc[1]) {
                        sheet.setVisibility(View.GONE);
                        return true;
                    }
                    break;
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (listPanel != null && listPanel.getVisibility() == View.VISIBLE) {
            listPanel.setVisibility(View.GONE);
        } else if (detailPanel.getVisibility() == View.VISIBLE) {
            detailPanel.setVisibility(View.GONE);
        } else if (tabsPanel.getVisibility() == View.VISIBLE) {
            tabsPanel.setVisibility(View.GONE);
        } else if (toolsPanel.getVisibility() == View.VISIBLE) {
            toolsPanel.setVisibility(View.GONE);
        } else if (networkPanel.getVisibility() == View.VISIBLE) {
            networkPanel.setVisibility(View.GONE);
        } else if (!tabs.isEmpty() && currentTab().canGoBack) {
            setTabActive(currentTab(), true);
            currentTab().session.goBack();
            // Keep the session/history exactly like Chrome: repaint
            // only. Reloading home here caused the blank flash and
            // lost the page state the user went back to.
        } else {
            super.onBackPressed();
        }
    }

    private String hostPath(String url) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost() == null ? "" : uri.getHost();
            String path = uri.getPath() == null || uri.getPath().isEmpty() ? "/" : uri.getPath();
            if (path.length() > 42) path = path.substring(0, 42) + "…";
            return host + path;
        } catch (Exception e) {
            return url == null ? "" : url;
        }
    }

    private String humanBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0);
    }

    private void copyText(String text, String message) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Pazec", text));
        toast(message);
    }

    private void shareText(String text) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(intent, "Share from Pazec"));
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(42), 1);
        params.setMargins(dp(2), dp(6), dp(2), dp(2));
        return params;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private Button smallButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setTextColor(TEXT);
        button.setAllCaps(false);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setBackground(bordered(PANEL_2, 18, BORDER));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(36));
        params.setMargins(dp(3), dp(4), dp(3), dp(4));
        button.setLayoutParams(params);
        return button;
    }

    private Button iconButton(String label) {
        Button button = smallButton(label);
        button.setTextSize(16);
        button.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
        params.setMargins(dp(3), dp(4), dp(3), dp(4));
        button.setLayoutParams(params);
        return button;
    }

    private Button closeButton() {
        Button button = new Button(this);
        button.setText("✕");
        button.setTextSize(14);
        button.setTextColor(TEXT);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(0, 0, 0, 0);
        button.setIncludeFontPadding(false);
        button.setBackground(bordered(PANEL_2, 12, BORDER));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
        params.setMargins(0, 0, 0, 0);
        button.setLayoutParams(params);
        return button;
    }

    private Button bottomButton(String label) {
        Button button = smallButton(label);
        button.setTextSize(12);
        button.setPadding(dp(4), dp(9), dp(4), dp(9));
        return button;
    }

    private GradientDrawable bordered(int color, int radiusDp, int borderColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), borderColor);
        return drawable;
    }


    /** Pazec wordmark, Option 1: white bold letters with the Hex
     *  Core logo itself as the letter "a". */
    private static final class WordmarkView extends View {
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hexPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float textSize;
        private float width;
        private float baseline;

        WordmarkView(Context context) {
            super(context);
            float density = context.getResources().getDisplayMetrics().density;
            textSize = 52f * density;
            textPaint.setColor(TEXT);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextSize(textSize);
            hexPaint.setStyle(Paint.Style.FILL);
        }

        private float hexWidth() { return textSize * 0.78f; }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            float p = textPaint.measureText("P");
            float zec = textPaint.measureText("zec");
            width = p + hexWidth() + zec + textSize * 0.04f;
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            baseline = -fm.ascent;
            int height = (int) Math.ceil(fm.descent - fm.ascent);
            setMeasuredDimension((int) Math.ceil(width), height);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float x = 0f;
            canvas.drawText("P", x, baseline, textPaint);
            x += textPaint.measureText("P") + textSize * 0.02f;
            // The "a" is the Pazec Hex Core logo itself: emerald
            // hexagon outline, three API nodes with links, white core.
            float hw = hexWidth();
            float hh = textSize * 0.78f;
            float cy = baseline - hh / 2f;
            float cx = x + hw / 2f;
            Path hex = new Path();
            for (int i = 0; i < 6; i++) {
                double angle = Math.PI / 3 * i - Math.PI / 2;
                float px = cx + (float) Math.cos(angle) * hw / 2f;
                float py = cy + (float) Math.sin(angle) * hh / 2f;
                if (i == 0) hex.moveTo(px, py); else hex.lineTo(px, py);
            }
            hex.close();
            hexPaint.setShader(null);
            hexPaint.setStyle(Paint.Style.STROKE);
            hexPaint.setStrokeWidth(textSize * 0.085f);
            hexPaint.setStrokeCap(Paint.Cap.ROUND);
            hexPaint.setStrokeJoin(Paint.Join.ROUND);
            hexPaint.setColor(Color.rgb(52, 211, 153));
            canvas.drawPath(hex, hexPaint);
            float[][] nodes = {
                    {cx, cy - hh * 0.24f},
                    {cx - hw * 0.25f, cy + hh * 0.18f},
                    {cx + hw * 0.25f, cy + hh * 0.18f}};
            hexPaint.setStrokeWidth(textSize * 0.05f);
            hexPaint.setColor(Color.rgb(167, 243, 208));
            for (float[] node : nodes) canvas.drawLine(cx, cy, node[0], node[1], hexPaint);
            hexPaint.setStyle(Paint.Style.FILL);
            hexPaint.setColor(Color.rgb(52, 211, 153));
            for (float[] node : nodes) {
                canvas.drawCircle(node[0], node[1], textSize * 0.085f, hexPaint);
            }
            hexPaint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, textSize * 0.11f, hexPaint);
            hexPaint.setColor(Color.rgb(3, 32, 24));
            canvas.drawCircle(cx, cy, textSize * 0.055f, hexPaint);
            x += hw + textSize * 0.02f;
            canvas.drawText("zec", x, baseline, textPaint);
        }
    }

    /** Drawn symbol icons: clean line symbols, never emoji. */
    private static final class IconView extends View {
        static final int HOME = 1, NETWORK = 2, UA = 3, VPN = 4, TOOLS = 5,
                BACK = 6, FORWARD = 7, RELOAD = 8, LOCK = 9, MENU = 10,
                PRIVATE = 11, BOOKMARK = 12, HISTORY = 13, QR = 14, TRANSLATE = 15,
                SOURCE = 16, JS = 17, SHIELD = 18, HEADER = 19, BLOCK = 20,
                CURL = 21, IP = 22, LOCATION = 23, DESKTOP = 24, BODY = 25,
                PAUSE = 26, EXPORT = 27, CLEAR = 28, ABOUT = 29, RANDOM = 30,
                CHECK = 31, PLUS = 32, SHARE = 33, COPY = 34, SEARCH = 35;
        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context context, int type, int color) {
            super(context);
            this.type = type;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float u = Math.min(w, h) / 24f;
            paint.setStrokeWidth(1.9f * u);
            Path path = new Path();
            switch (type) {
                case HOME:
                    path.moveTo(4*u,11*u); path.lineTo(12*u,4*u); path.lineTo(20*u,11*u);
                    path.moveTo(6*u,9.5f*u); path.lineTo(6*u,20*u); path.lineTo(18*u,20*u); path.lineTo(18*u,9.5f*u);
                    break;
                case NETWORK: case RANDOM:
                    // Centered node triangle: lines first, filled nodes
                    // on top so joints look clean at small sizes.
                    path.moveTo(12*u,6.5f*u); path.lineTo(6.5f*u,16.5f*u);
                    path.moveTo(12*u,6.5f*u); path.lineTo(17.5f*u,16.5f*u);
                    path.moveTo(6.5f*u,16.5f*u); path.lineTo(17.5f*u,16.5f*u);
                    canvas.drawPath(path, paint);
                    path.reset();
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(12*u,6.5f*u,2.7f*u,paint);
                    canvas.drawCircle(6.5f*u,16.5f*u,2.7f*u,paint);
                    canvas.drawCircle(17.5f*u,16.5f*u,2.7f*u,paint);
                    paint.setStyle(Paint.Style.STROKE);
                    break;
                case UA:
                    canvas.drawRoundRect(new RectF(7*u,3*u,17*u,21*u),2*u,2*u,paint);
                    path.moveTo(10.5f*u,18*u); path.lineTo(13.5f*u,18*u);
                    break;
                case VPN: case SHIELD:
                    path.moveTo(12*u,3*u); path.lineTo(19*u,6*u); path.lineTo(19*u,12*u);
                    path.cubicTo(19*u,17*u,16*u,19.5f*u,12*u,21*u);
                    path.cubicTo(8*u,19.5f*u,5*u,17*u,5*u,12*u);
                    path.lineTo(5*u,6*u); path.close();
                    path.moveTo(9*u,12*u); path.lineTo(11.2f*u,14.2f*u); path.lineTo(15.2f*u,9.8f*u);
                    break;
                case TOOLS:
                    path.moveTo(4*u,7*u); path.lineTo(20*u,7*u);
                    path.moveTo(4*u,12*u); path.lineTo(20*u,12*u);
                    path.moveTo(4*u,17*u); path.lineTo(20*u,17*u);
                    canvas.drawCircle(9*u,7*u,2.2f*u,paint);
                    canvas.drawCircle(15*u,12*u,2.2f*u,paint);
                    canvas.drawCircle(8*u,17*u,2.2f*u,paint);
                    break;
                case BACK:
                    path.moveTo(15*u,5*u); path.lineTo(8*u,12*u); path.lineTo(15*u,19*u);
                    break;
                case FORWARD:
                    path.moveTo(5*u,12*u); path.lineTo(17*u,12*u);
                    path.moveTo(12*u,6*u); path.lineTo(18*u,12*u); path.lineTo(12*u,18*u);
                    break;
                case RELOAD:
                    // Circular arrow with a filled triangle head,
                    // clearly different from the History clock.
                    canvas.drawArc(new RectF(4.8f*u,4.8f*u,19.2f*u,19.2f*u),-25,278,false,paint);
                    Path head = new Path();
                    head.moveTo(18.7f*u,5.8f*u); head.lineTo(20.1f*u,10.3f*u);
                    head.lineTo(15.8f*u,10.1f*u); head.close();
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawPath(head, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    break;
                case LOCK:
                    canvas.drawRoundRect(new RectF(6*u,10*u,18*u,20*u),2*u,2*u,paint);
                    path.moveTo(8.5f*u,10*u); path.lineTo(8.5f*u,7.5f*u);
                    path.cubicTo(8.5f*u,4.8f*u,15.5f*u,4.8f*u,15.5f*u,7.5f*u);
                    path.lineTo(15.5f*u,10*u);
                    canvas.drawCircle(12*u,15*u,1.4f*u,paint);
                    break;
                case MENU:
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(12*u,5.5f*u,1.7f*u,paint);
                    canvas.drawCircle(12*u,12*u,1.7f*u,paint);
                    canvas.drawCircle(12*u,18.5f*u,1.7f*u,paint);
                    paint.setStyle(Paint.Style.STROKE);
                    break;
                case PRIVATE:
                    canvas.drawArc(new RectF(3*u,6*u,21*u,18*u),0,180,false,paint);
                    canvas.drawArc(new RectF(3*u,6*u,21*u,18*u),180,180,false,paint);
                    canvas.drawCircle(12*u,12*u,3.2f*u,paint);
                    path.moveTo(3*u,4*u); path.lineTo(21*u,20*u);
                    break;
                case BOOKMARK:
                    path.moveTo(7*u,3.5f*u); path.lineTo(17*u,3.5f*u); path.lineTo(17*u,20.5f*u);
                    path.lineTo(12*u,16*u); path.lineTo(7*u,20.5f*u); path.close();
                    break;
                case HISTORY:
                    // Clean full clock: ring plus hands, no arrow,
                    // so it never reads as the Refresh icon.
                    canvas.drawCircle(12*u,12*u,7.2f*u,paint);
                    path.moveTo(12*u,8*u); path.lineTo(12*u,12*u);
                    path.lineTo(15.4f*u,14.4f*u);
                    break;
                case QR:
                    canvas.drawRect(4*u,4*u,10*u,10*u,paint);
                    canvas.drawRect(14*u,4*u,20*u,10*u,paint);
                    canvas.drawRect(4*u,14*u,10*u,20*u,paint);
                    path.moveTo(14*u,14*u); path.lineTo(17*u,14*u); path.lineTo(17*u,17*u);
                    path.moveTo(20*u,17*u); path.lineTo(20*u,20*u); path.lineTo(14*u,20*u);
                    break;
                case TRANSLATE: case IP:
                    canvas.drawCircle(12*u,12*u,8.5f*u,paint);
                    path.moveTo(3.5f*u,12*u); path.lineTo(20.5f*u,12*u);
                    canvas.drawOval(new RectF(8*u,3.5f*u,16*u,20.5f*u),paint);
                    break;
                case SOURCE:
                    path.moveTo(8*u,7*u); path.lineTo(3.5f*u,12*u); path.lineTo(8*u,17*u);
                    path.moveTo(16*u,7*u); path.lineTo(20.5f*u,12*u); path.lineTo(16*u,17*u);
                    path.moveTo(13.5f*u,4.5f*u); path.lineTo(10.5f*u,19.5f*u);
                    break;
                case JS:
                    canvas.drawRoundRect(new RectF(3.5f*u,3.5f*u,20.5f*u,20.5f*u),3*u,3*u,paint);
                    path.moveTo(10*u,8*u); path.lineTo(10*u,15*u);
                    path.cubicTo(10*u,17*u,7.5f*u,17*u,6.5f*u,15.5f*u);
                    path.moveTo(17.5f*u,9.5f*u);
                    path.cubicTo(16.5f*u,8*u,13.5f*u,8*u,13.5f*u,10*u);
                    path.cubicTo(13.5f*u,12*u,17.5f*u,12*u,17.5f*u,14*u);
                    path.cubicTo(17.5f*u,16.5f*u,13.5f*u,16.5f*u,13*u,15*u);
                    break;
                case SHARE:
                    canvas.drawCircle(6*u,12*u,2.6f*u,paint);
                    canvas.drawCircle(17*u,5.5f*u,2.6f*u,paint);
                    canvas.drawCircle(17*u,18.5f*u,2.6f*u,paint);
                    path.moveTo(8.3f*u,10.8f*u); path.lineTo(14.7f*u,6.7f*u);
                    path.moveTo(8.3f*u,13.2f*u); path.lineTo(14.7f*u,17.3f*u);
                    break;
                case COPY:
                    canvas.drawRoundRect(new RectF(8*u,8*u,20*u,20*u),2*u,2*u,paint);
                    path.moveTo(16*u,8*u); path.lineTo(16*u,6*u);
                    path.cubicTo(16*u,4.9f*u,15.1f*u,4*u,14*u,4*u);
                    path.lineTo(6*u,4*u);
                    path.cubicTo(4.9f*u,4*u,4*u,4.9f*u,4*u,6*u);
                    path.lineTo(4*u,14*u);
                    path.cubicTo(4*u,15.1f*u,4.9f*u,16*u,6*u,16*u);
                    path.lineTo(8*u,16*u);
                    break;
                case HEADER: case BODY:
                    path.moveTo(5*u,5*u); path.lineTo(19*u,5*u);
                    path.moveTo(5*u,10*u); path.lineTo(19*u,10*u);
                    path.moveTo(5*u,15*u); path.lineTo(14*u,15*u);
                    path.moveTo(5*u,20*u); path.lineTo(11*u,20*u);
                    break;
                case BLOCK:
                    canvas.drawCircle(12*u,12*u,8.5f*u,paint);
                    path.moveTo(6*u,6*u); path.lineTo(18*u,18*u);
                    break;
                case CURL:
                    path.moveTo(4*u,6*u); path.lineTo(9*u,6*u); path.lineTo(9*u,18*u); path.lineTo(4*u,18*u);
                    path.moveTo(20*u,6*u); path.lineTo(15*u,6*u); path.lineTo(15*u,18*u); path.lineTo(20*u,18*u);
                    path.moveTo(11*u,12*u); path.lineTo(13*u,12*u);
                    break;
                case LOCATION:
                    path.moveTo(12*u,21*u);
                    path.cubicTo(12*u,21*u,5*u,14.5f*u,5*u,9.5f*u);
                    path.cubicTo(5*u,5.5f*u,8.2f*u,3*u,12*u,3*u);
                    path.cubicTo(15.8f*u,3*u,19*u,5.5f*u,19*u,9.5f*u);
                    path.cubicTo(19*u,14.5f*u,12*u,21*u,12*u,21*u);
                    canvas.drawCircle(12*u,9.5f*u,2.8f*u,paint);
                    break;
                case DESKTOP:
                    canvas.drawRoundRect(new RectF(3.5f*u,5*u,20.5f*u,16*u),2*u,2*u,paint);
                    path.moveTo(9*u,20*u); path.lineTo(15*u,20*u);
                    path.moveTo(12*u,16*u); path.lineTo(12*u,20*u);
                    break;
                case PAUSE:
                    path.moveTo(9*u,5*u); path.lineTo(9*u,19*u);
                    path.moveTo(15*u,5*u); path.lineTo(15*u,19*u);
                    break;
                case EXPORT:
                    path.moveTo(12*u,4*u); path.lineTo(12*u,15*u);
                    path.moveTo(7.5f*u,10.5f*u); path.lineTo(12*u,15.5f*u); path.lineTo(16.5f*u,10.5f*u);
                    path.moveTo(5*u,19*u); path.lineTo(19*u,19*u);
                    break;
                case CLEAR:
                    path.moveTo(5*u,7*u); path.lineTo(19*u,7*u);
                    path.moveTo(9*u,7*u); path.lineTo(9*u,4.5f*u); path.lineTo(15*u,4.5f*u); path.lineTo(15*u,7*u);
                    path.moveTo(7*u,7*u); path.lineTo(8*u,20*u); path.lineTo(16*u,20*u); path.lineTo(17*u,7*u);
                    break;
                case ABOUT:
                    canvas.drawCircle(12*u,12*u,8.5f*u,paint);
                    path.moveTo(12*u,11*u); path.lineTo(12*u,16.5f*u);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(12*u,7.8f*u,1.4f*u,paint);
                    paint.setStyle(Paint.Style.STROKE);
                    break;
                case CHECK:
                    path.moveTo(5*u,12.5f*u); path.lineTo(10*u,17.5f*u); path.lineTo(19*u,6.5f*u);
                    break;
                case SEARCH:
                    canvas.drawCircle(10.5f*u,10.5f*u,6.5f*u,paint);
                    path.moveTo(15.5f*u,15.5f*u); path.lineTo(20.5f*u,20.5f*u);
                    break;
                case PLUS:
                    path.moveTo(12*u,5*u); path.lineTo(12*u,19*u);
                    path.moveTo(5*u,12*u); path.lineTo(19*u,12*u);
                    break;
                default:
                    canvas.drawCircle(12*u,12*u,7*u,paint);
                    break;
            }
            canvas.drawPath(path, paint);
        }
    }

    /** IconView rendered as a drawable for toolbar buttons. */
    private static final class IconDrawable extends android.graphics.drawable.Drawable {
        private final IconView view;
        IconDrawable(Context context, int type, int color) {
            view = new IconView(context, type, color);
            int size = Math.round(22 * context.getResources().getDisplayMetrics().density);
            setBounds(0, 0, size, size);
        }
        @Override public void draw(Canvas canvas) {
            view.measure(
                    View.MeasureSpec.makeMeasureSpec(getBounds().width(), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(getBounds().height(), View.MeasureSpec.EXACTLY));
            view.layout(0, 0, getBounds().width(), getBounds().height());
            view.draw(canvas);
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return getBounds().width(); }
        @Override public int getIntrinsicHeight() { return getBounds().height(); }
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private GradientDrawable roundedTop(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float r = dp(radiusDp);
        drawable.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return drawable;
    }
}
