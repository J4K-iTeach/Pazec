package com.j4k.pazec;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;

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
 * Pazec V0.1 (BETA)
 * A GeckoView browser with Chrome-like built-in network capture.
 * Capture happens inside Pazec's engine, before TLS encryption and after
 * decryption, so no proxy/certificate is needed for sites opened here.
 * Any VPN app can stay on: Pazec captures before traffic enters the VPN.
 */
public class MainActivity extends Activity {
    private static final String HOME_URL = "resource://android/assets/home.html";
    private static final String EXTENSION_LOCATION = "resource://android/assets/pazec-capture/";
    private static final String EXTENSION_ID = "pazec-capture@j4k.iteach";
    private static final int MAX_CAPTURES = 1500;

    private static final int BG = Color.rgb(7, 19, 31);
    private static final int PANEL = Color.rgb(13, 32, 48);
    private static final int PANEL_2 = Color.rgb(18, 43, 63);
    private static final int TEXT = Color.rgb(238, 247, 243);
    private static final int MUTED = Color.rgb(168, 196, 187);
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
    private Button networkButton;
    private Button desktopButton;
    private ProgressBar progressBar;

    private LinearLayout networkPanel;
    private TextView networkStats;
    private EditText networkSearch;
    private ListView networkList;
    private CaptureAdapter captureAdapter;
    private String activeFilter = "All";
    private boolean capturePaused = false;
    private boolean bodyCapture = true;
    private boolean refreshQueued = false;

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
    private SharedPreferences prefs;
    private int currentTabIndex = 0;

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
        String uaLabel = "Pazec default";

        Tab(GeckoSession session) {
            this.session = session;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("pazec", MODE_PRIVATE);
        bodyCapture = prefs.getBoolean("bodyCapture", true);
        buildUi();

        if (runtime == null) runtime = GeckoRuntime.create(this);
        installCaptureExtension();

        String startUrl = HOME_URL;
        Intent intent = getIntent();
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            startUrl = intent.getData().toString();
        }
        createTab(startUrl, true);
        updateStatusChip();
        Toast.makeText(this, "Pazec capture ready — no certificate needed", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            createTab(intent.getData().toString(), true);
        }
    }

    // ---------------------------------------------------------------- UI

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = row();
        top.setPadding(dp(14), dp(10), dp(10), dp(4));
        TextView logo = text("Pazec", 24, TEXT, true);
        top.addView(logo);
        TextView beta = text(" V0.1 BETA", 11, ACCENT, true);
        top.addView(beta);
        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        tabsButton = smallButton("Tabs 1");
        tabsButton.setOnClickListener(v -> showTabs());
        top.addView(tabsButton);
        main.addView(top);

        LinearLayout statusRow = row();
        statusRow.setPadding(dp(14), 0, dp(14), dp(2));
        statusChip = text("Capture ON", 11, ACCENT, true);
        statusChip.setSingleLine(true);
        statusChip.setPadding(dp(9), dp(4), dp(9), dp(4));
        statusChip.setBackground(rounded(PANEL_2, 999));
        statusRow.addView(statusChip);
        TextView noCert = text("  No certificate • VPN-ready", 11, MUTED, false);
        noCert.setSingleLine(true);
        statusRow.addView(noCert);
        main.addView(statusRow);

        LinearLayout addressRow = row();
        addressRow.setPadding(dp(8), dp(4), dp(8), dp(6));
        backButton = iconButton("‹");
        backButton.setOnClickListener(v -> currentTab().session.goBack());
        forwardButton = iconButton("›");
        forwardButton.setOnClickListener(v -> currentTab().session.goForward());
        Button reload = iconButton("↻");
        reload.setOnClickListener(v -> currentTab().session.reload());
        addressRow.addView(backButton);
        addressRow.addView(forwardButton);
        addressRow.addView(reload);

        addressBar = new EditText(this);
        addressBar.setSingleLine(true);
        addressBar.setHint("Search or enter URL");
        addressBar.setHintTextColor(MUTED);
        addressBar.setTextColor(TEXT);
        addressBar.setTextSize(15);
        addressBar.setPadding(dp(14), dp(9), dp(14), dp(9));
        addressBar.setBackground(rounded(PANEL, 999));
        addressBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        addressBar.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                navigate(addressBar.getText().toString());
                return true;
            }
            return false;
        });
        addressRow.addView(addressBar, new LinearLayout.LayoutParams(0, -2, 1));
        Button go = smallButton("Go");
        go.setOnClickListener(v -> navigate(addressBar.getText().toString()));
        addressRow.addView(go);
        main.addView(addressRow);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        main.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(3)));

        geckoView = new GeckoView(this);
        main.addView(geckoView, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bottom = row();
        bottom.setPadding(dp(8), dp(7), dp(8), dp(10));
        bottom.setBackgroundColor(BG);
        Button home = bottomButton("Home");
        home.setOnClickListener(v -> loadInCurrent(HOME_URL));
        networkButton = bottomButton("Network 0");
        networkButton.setTextColor(ACCENT);
        networkButton.setOnClickListener(v -> toggleNetworkPanel());
        desktopButton = bottomButton("UA");
        desktopButton.setOnClickListener(v -> chooseUserAgentCategory());
        Button vpn = bottomButton("VPN / Loc");
        vpn.setOnClickListener(v -> showVpnLocation());
        Button tools = bottomButton("Tools");
        tools.setOnClickListener(v -> showTools());
        bottom.addView(home, weight());
        bottom.addView(networkButton, weight());
        bottom.addView(desktopButton, weight());
        bottom.addView(vpn, weight());
        bottom.addView(tools, weight());
        main.addView(bottom);

        buildNetworkPanel(root);
        buildDetailPanel(root);
        setContentView(root);
    }

    private void buildNetworkPanel(FrameLayout root) {
        networkPanel = new LinearLayout(this);
        networkPanel.setOrientation(LinearLayout.VERTICAL);
        networkPanel.setBackground(roundedTop(PANEL, 22));
        networkPanel.setPadding(dp(14), dp(12), dp(14), dp(12));
        networkPanel.setVisibility(View.GONE);

        LinearLayout header = row();
        header.addView(text("Network", 20, TEXT, true));
        TextView sub = text("  Chrome-like capture", 12, MUTED, false);
        header.addView(sub);
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        Button close = smallButton("✕");
        close.setOnClickListener(v -> networkPanel.setVisibility(View.GONE));
        header.addView(close);
        networkPanel.addView(header);

        networkStats = text("0 requests", 12, MUTED, false);
        networkPanel.addView(networkStats);

        networkSearch = new EditText(this);
        networkSearch.setSingleLine(true);
        networkSearch.setHint("Filter by domain, path, method, status, header or body");
        networkSearch.setHintTextColor(MUTED);
        networkSearch.setTextColor(TEXT);
        networkSearch.setTextSize(13);
        networkSearch.setPadding(dp(12), dp(8), dp(12), dp(8));
        networkSearch.setBackground(rounded(PANEL_2, 14));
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
        Button pause = smallButton("Pause");
        pause.setOnClickListener(v -> {
            capturePaused = !capturePaused;
            pause.setText(capturePaused ? "Resume" : "Pause");
            sendCaptureSettings();
            updateStatusChip();
        });
        Button clear = smallButton("Clear");
        clear.setOnClickListener(v -> {
            captures.clear();
            captureById.clear();
            refreshNetwork();
            updateStatusChip();
        });
        Button export = smallButton("Export HAR");
        export.setOnClickListener(v -> exportHar());
        Button bodies = smallButton(bodyCapture ? "Bodies ON" : "Bodies OFF");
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
        tabs.add(tab);
        attachDelegates(tab);
        session.open(runtime);
        applyExtensionDelegate(tab);
        session.loadUri(url);
        if (select) selectTab(tabs.size() - 1);
        updateTabsButton();
        return tab;
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        currentTabIndex = index;
        Tab tab = currentTab();
        geckoView.setSession(tab.session);
        addressBar.setText(displayUrl(tab.url));
        backButton.setEnabled(tab.canGoBack);
        forwardButton.setEnabled(tab.canGoForward);
        desktopButton.setText("UA");
        updateTabsButton();
    }

    private void attachDelegates(Tab tab) {
        tab.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession session, String url,
                                         List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                                         Boolean hasUserGesture) {
                if (url != null) {
                    tab.url = url;
                    recordHistory(tab, url);
                }
                if (tab == currentTab() && !addressBar.hasFocus()) {
                    addressBar.setText(displayUrl(tab.url));
                }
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
            public GeckoResult<GeckoSession> onNewSession(GeckoSession session, String uri) {
                Tab created = createTab(uri, true);
                return GeckoResult.fromValue(created.session);
            }
        });

        tab.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession session, String url) {
                if (tab == currentTab()) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(8);
                }
            }

            @Override
            public void onProgressChange(GeckoSession session, int progress) {
                if (tab == currentTab()) progressBar.setProgress(progress);
            }

            @Override
            public void onPageStop(GeckoSession session, boolean success) {
                if (tab == currentTab()) progressBar.setVisibility(View.GONE);
                updateStatusChip();
            }
        });

        tab.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession session, String title) {
                if (title != null && !title.trim().isEmpty()) tab.title = title;
            }

            @Override
            public void onCloseRequest(GeckoSession session) {
                closeTab(tab);
            }
        });

        tab.session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public GeckoResult<Integer> onContentPermissionRequest(
                    GeckoSession session, GeckoSession.PermissionDelegate.ContentPermission perm) {
                GeckoResult<Integer> result = new GeckoResult<>();
                String kind = perm.permission == GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION
                        ? "location" : "a site permission";
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Allow " + kind + "?")
                        .setMessage((perm.uri == null ? "This site" : perm.uri) + " is requesting " + kind + ".")
                        .setPositiveButton("Allow", (d, w) -> result.complete(
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW))
                        .setNegativeButton("Block", (d, w) -> result.complete(
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY))
                        .setOnCancelListener(d -> result.complete(
                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY))
                        .show();
                return result;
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
                } else {
                    pendingAndroidPermission = callback;
                    requestPermissions(permissions, 42);
                }
            }
        });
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
        }
    }

    private void closeTab(Tab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        tabs.remove(index);
        try { tab.session.close(); } catch (Exception ignored) {}
        if (tabs.isEmpty()) {
            createTab(HOME_URL, true);
        } else {
            selectTab(Math.min(index, tabs.size() - 1));
        }
        updateTabsButton();
    }

    private void showTabs() {
        String[] labels = new String[tabs.size() + 2];
        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            labels[i] = (i == currentTabIndex ? "● " : "○ ") + (tab.privateMode ? "Private • " : "")
                    + tab.title + "\n" + displayUrl(tab.url) + "\nUA: " + tab.uaLabel;
        }
        labels[tabs.size()] = "+ New tab";
        labels[tabs.size() + 1] = "Close current tab";
        new AlertDialog.Builder(this)
                .setTitle("Tabs")
                .setItems(labels, (dialog, which) -> {
                    if (which < tabs.size()) selectTab(which);
                    else if (which == tabs.size()) createTab(HOME_URL, true);
                    else closeTab(currentTab());
                })
                .show();
    }

    private void navigate(String input) {
        String url = normalizeUrl(input);
        if (url.isEmpty()) return;
        addressBar.clearFocus();
        loadInCurrent(url);
    }

    private void loadInCurrent(String url) {
        Tab tab = currentTab();
        tab.url = url;
        addressBar.setText(displayUrl(url));
        tab.session.loadUri(url);
    }

    private String normalizeUrl(String input) {
        String q = input == null ? "" : input.trim();
        if (q.isEmpty()) return "";
        if (q.equals("pazec://home")) return HOME_URL;
        if (q.matches("(?i)^https?://.*")) return q;
        if (!q.contains(" ") && q.contains(".")) return "https://" + q;
        try {
            return "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(q, "UTF-8");
        } catch (Exception e) {
            return "https://duckduckgo.com/?q=" + q.replace(" ", "+");
        }
    }

    private String displayUrl(String url) {
        if (url == null || HOME_URL.equals(url)) return "pazec://home";
        return url;
    }

    private void toggleDesktop() {
        Tab tab = currentTab();
        tab.desktop = !tab.desktop;
        tab.session.getSettings().setUserAgentMode(tab.desktop
                ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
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
        updateStatusChip();
    }

    private void mergeCaptureEvent(JSONObject event) {
        if (capturePaused) return;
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
            while (captures.size() > MAX_CAPTURES) {
                JSONObject removed = captures.remove(0);
                captureById.remove(removed.optString("id"));
            }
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
            capture.put("api", isApi(capture));
            capture.put("graphql", isGraphQl(capture));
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
            networkButton.setText("Network " + captures.size());
        }, 220);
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
        networkStats.setText(captures.size() + " requests • " + api + " API • " + errors
                + " errors • " + humanBytes(bytes) + " captured bodies • " + activeFilter);
        networkButton.setText("Network " + captures.size());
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
        String haystack = (capture.optString("method") + " " + capture.optInt("statusCode") + " "
                + capture.optString("resourceType") + " " + capture.optString("url") + " "
                + capture.optString("requestBody") + " " + capture.optString("responseBody")).toLowerCase(Locale.ROOT);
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
            String statusText = status == 0 ? "…" : String.valueOf(status);
            String method = capture.optString("method", "GET");
            String type = capture.optString("resourceType", "other");
            if (capture.optBoolean("graphql")) type = "graphql";
            else if (capture.optBoolean("api") && type.equals("xmlhttprequest")) type = "fetch/xhr";
            long size = capture.optLong("responseSize", capture.optString("responseBody", "").length());
            long duration = capture.optLong("durationMs", 0);
            row.setText(method + "  " + statusText + "  " + type + "  •  " + hostPath(capture.optString("url"))
                    + "\n" + humanBytes(size) + (duration > 0 ? "  •  " + duration + " ms" : "")
                    + (capture.optBoolean("fromCache") ? "  •  cache" : "")
                    + (capture.has("error") ? "  •  " + capture.optString("error") : ""));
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
            log.put("creator", new JSONObject().put("name", "Pazec").put("version", "0.1.0-beta"));
            log.put("entries", entries);
            JSONObject har = new JSONObject().put("log", log);

            File dir = new File(getExternalFilesDir(null), "Pazec");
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

    private void showTools() {
        Tab tab = currentTab();
        String[] items = {
                "User-Agent changer — " + tab.uaLabel,
                "Custom User-Agent",
                "Random device User-Agent",
                "Check my User-Agent",
                "Private tab",
                "Bookmarks",
                "History",
                "Add bookmark",
                "QR code for this page",
                "Translate this page",
                "View page source",
                tab.javascript ? "JavaScript: ON" : "JavaScript: OFF",
                tab.trackingProtection ? "Tracking protection: ON" : "Tracking protection: OFF",
                "Custom request header",
                "Block current domain",
                "Clear blocked domains",
                "Import cURL and replay",
                "VPN / location status",
                "Check IP and location",
                "Location preset",
                tab.desktop ? "Mobile mode" : "Desktop mode",
                bodyCapture ? "Turn body capture OFF (faster)" : "Turn body capture ON",
                capturePaused ? "Resume capture" : "Pause capture",
                "Export HAR",
                "Clear captured requests",
                "About Pazec"
        };
        new AlertDialog.Builder(this)
                .setTitle("Pazec Advanced Tools")
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0: chooseUserAgentCategory(); break;
                        case 1: customUserAgent(); break;
                        case 2: randomUserAgent(); break;
                        case 3: loadInCurrent("https://httpbin.org/user-agent"); break;
                        case 4: createTab(HOME_URL, true, true); break;
                        case 5: showBookmarks(); break;
                        case 6: showHistory(); break;
                        case 7: addBookmark(); break;
                        case 8: showQrCode(); break;
                        case 9: translatePage(); break;
                        case 10: loadInCurrent("view-source:" + currentTab().url); break;
                        case 11: toggleJavascript(); break;
                        case 12: toggleTrackingProtection(); break;
                        case 13: customRequestHeader(); break;
                        case 14: blockCurrentDomain(); break;
                        case 15:
                            prefs.edit().putString("blockedDomains", "[]").apply();
                            sendCaptureSettings();
                            toast("Blocked domains cleared");
                            break;
                        case 16: importCurl(); break;
                        case 17: showVpnLocation(); break;
                        case 18: loadInCurrent("https://ipwho.is/"); break;
                        case 19: chooseLocationPreset(); break;
                        case 20: toggleDesktop(); break;
                        case 21:
                            bodyCapture = !bodyCapture;
                            prefs.edit().putBoolean("bodyCapture", bodyCapture).apply();
                            sendCaptureSettings();
                            toast(bodyCapture ? "Body capture ON" : "Body capture OFF");
                            break;
                        case 22:
                            capturePaused = !capturePaused;
                            sendCaptureSettings();
                            updateStatusChip();
                            break;
                        case 23: exportHar(); break;
                        case 24:
                            captures.clear();
                            captureById.clear();
                            refreshNetworkSoon();
                            break;
                        default:
                            new AlertDialog.Builder(this)
                                    .setTitle("Pazec V0.1 (BETA)")
                                    .setMessage("Powered by J4K iTeach, Inc.\n\n"
                                            + "Built-in network capture like Chrome DevTools. "
                                            + "No proxy and no certificate for sites opened in Pazec.\n\n"
                                            + "Any VPN app works normally. Capture stays accurate because "
                                            + "Pazec reads traffic inside its own engine before it enters the VPN.")
                                    .setPositiveButton("OK", null)
                                    .show();
                            break;
                    }
                })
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
        if (tab.privateMode || url == null || !url.startsWith("http")) return;
        try {
            JSONArray history = new JSONArray(prefs.getString("history", "[]"));
            if (history.length() > 0 && url.equals(history.optJSONObject(0).optString("url"))) return;
            JSONArray updated = new JSONArray();
            updated.put(new JSONObject().put("title", tab.title).put("url", url));
            for (int i = 0; i < history.length() && updated.length() < 80; i++) updated.put(history.get(i));
            prefs.edit().putString("history", updated.toString()).apply();
        } catch (Exception ignored) {}
    }

    private void addBookmark() {
        try {
            JSONArray bookmarks = new JSONArray(prefs.getString("bookmarks", "[]"));
            bookmarks.put(new JSONObject().put("title", currentTab().title).put("url", currentTab().url));
            prefs.edit().putString("bookmarks", bookmarks.toString()).apply();
            toast("Bookmark added");
        } catch (Exception ignored) {}
    }

    private void showBookmarks() {
        showSavedPages("Bookmarks", "bookmarks");
    }

    private void showHistory() {
        showSavedPages("History", "history");
    }

    private void showSavedPages(String title, String key) {
        try {
            JSONArray pages = new JSONArray(prefs.getString(key, "[]"));
            if (pages.length() == 0) {
                toast("No " + title.toLowerCase(Locale.ROOT) + " yet");
                return;
            }
            String[] labels = new String[pages.length()];
            for (int i = 0; i < pages.length(); i++) {
                JSONObject page = pages.optJSONObject(i);
                labels[i] = page.optString("title", "Page") + "\n" + page.optString("url");
            }
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setItems(labels, (dialog, which) -> {
                        JSONObject page = pages.optJSONObject(which);
                        if (page != null) loadInCurrent(page.optString("url"));
                    })
                    .setNeutralButton("Clear", (dialog, which) -> {
                        prefs.edit().remove(key).apply();
                        toast(title + " cleared");
                    })
                    .show();
        } catch (Exception ignored) {}
    }

    private void showQrCode() {
        try {
            String encoded = java.net.URLEncoder.encode(currentTab().url, "UTF-8");
            loadInCurrent("https://api.qrserver.com/v1/create-qr-code/?size=720x720&data=" + encoded);
        } catch (Exception ignored) {}
    }

    private void translatePage() {
        try {
            String encoded = java.net.URLEncoder.encode(currentTab().url, "UTF-8");
            loadInCurrent("https://translate.google.com/translate?sl=auto&tl=en&u=" + encoded);
        } catch (Exception ignored) {}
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
                } else if ((token.equals("-H") || token.equals("--header")) && i + 1 < tokens.size()) {
                    String header = tokens.get(++i);
                    int colon = header.indexOf(':');
                    if (colon > 0) headers.put(header.substring(0, colon).trim(), header.substring(colon + 1).trim());
                } else if ((token.equals("-d") || token.equals("--data") || token.equals("--data-raw")
                        || token.equals("--data-binary")) && i + 1 < tokens.size()) {
                    body = tokens.get(++i);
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
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) tokens.add(current.toString());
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
                        + "\nCapture: " + (capturePaused ? "PAUSED" : "ON")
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
        if (statusChip == null) return;
        String capture = capturePaused ? "Capture PAUSED" : "Capture ON";
        statusChip.setText(capture + (isVpnActive() ? " • VPN" : "") + " • " + locationPresetLabel());
        statusChip.setTextColor(capturePaused ? WARN : ACCENT);
    }

    private void updateTabsButton() {
        if (tabsButton != null) tabsButton.setText("Tabs " + tabs.size());
    }

    // -------------------------------------------------------------- Helpers

    @Override
    public void onBackPressed() {
        if (detailPanel.getVisibility() == View.VISIBLE) {
            detailPanel.setVisibility(View.GONE);
        } else if (networkPanel.getVisibility() == View.VISIBLE) {
            networkPanel.setVisibility(View.GONE);
        } else if (!tabs.isEmpty() && currentTab().canGoBack) {
            currentTab().session.goBack();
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
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(2), 0, dp(2), 0);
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
        button.setPadding(dp(10), dp(6), dp(10), dp(6));
        button.setBackground(rounded(PANEL_2, 999));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(dp(3), dp(4), dp(3), dp(4));
        button.setLayoutParams(params);
        return button;
    }

    private Button iconButton(String label) {
        Button button = smallButton(label);
        button.setTextSize(18);
        button.setPadding(dp(8), dp(2), dp(8), dp(4));
        return button;
    }

    private Button bottomButton(String label) {
        Button button = smallButton(label);
        button.setTextSize(12);
        button.setPadding(dp(4), dp(9), dp(4), dp(9));
        return button;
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
