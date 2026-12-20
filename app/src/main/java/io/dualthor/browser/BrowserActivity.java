package io.dualthor.browser;

import static io.dualthor.browser.BookmarkLibrary.isWebUrl;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.Presentation;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BrowserActivity extends Activity implements DisplayManager.DisplayListener {
    private static final int MAX_TABS = 6;
    private static final int REQUEST_DEFAULT_BROWSER = 91;
    private static final int REQUEST_OVERLAY = 92;
    private static final Pattern CHROMIUM_VERSION = Pattern.compile("Chrome/([0-9]+)");

    private final ArrayList<Tab> tabs = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private DisplayManager displays;
    private BrowserData data;
    private BookmarkLibrary bookmarks;
    private BrowserDownloads downloads;
    private String bookmarkFolder;
    private String bookmarkQuery = "";
    private boolean bookmarkSortByTitle;
    private FrameLayout page;
    private ProgressBar progress;
    private Tab progressOwner;
    private TextView pageTitle;
    private LinearLayout root;
    private FrameLayout screen;
    private View dualStatus;
    private SingleBrowserBar singleBar;
    private boolean singleControlsOpen;
    private BrowserDeck inlineDeck;
    private BrowserDeck deck;
    private DeckPresentation presentation;
    private int selected;
    private boolean started;
    private View appLinkPrompt;
    private Tab findTab;
    private String findQuery = "";
    private ViewGroup activityContent;
    private boolean floating;
    private int browserDisplayId = Display.DEFAULT_DISPLAY;
    private boolean webPaused;
    private boolean displayListenerRegistered;
    private FloatingShell floatingShell;
    private FrameLayout floatingCard;
    private WindowManager floatingWindowManager;
    private WindowManager.LayoutParams floatingParams;
    private Context floatingWindowContext;
    private Display floatingDisplay;
    private int floatingDisplayWidth;
    private int floatingDisplayHeight;
    private float floatingDensity;
    private int floatingWidthDp;
    private int floatingHeightDp;
    private boolean collapsedToBall;
    private boolean collapsedFromFloating;
    private boolean pendingCollapse;
    private boolean restoreFloatingPosition;
    private int savedFloatingX = -1;
    private int savedFloatingY = -1;
    private View floatingBall;
    private WindowManager floatingBallManager;
    private WindowManager.LayoutParams floatingBallParams;
    private Display floatingBallDisplay;
    private int floatingBallDisplayWidth;
    private int floatingBallDisplayHeight;

    private final Runnable hideProgress = () -> progress.setVisibility(View.INVISIBLE);
    private final Runnable capturePreview = this::captureTabPreview;

    private static final class Tab {
        final WebView web;
        boolean home = true;
        int progress = 100;
        Bitmap preview;
        String previewUrl = "";

        Tab(WebView web) {
            this.web = web;
        }

        String url() {
            String url = web.getUrl();
            return home || url == null || "about:blank".equals(url) ? "" : url;
        }

        String title() {
            if (home) return "起始页";
            String title = web.getTitle();
            if (title != null && !title.trim().isEmpty()) return title;
            String host = Uri.parse(url()).getHost();
            return host == null ? "正在打开…" : host;
        }
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        displays = getSystemService(DisplayManager.class);
        SharedPreferences preferences = getSharedPreferences("browser", MODE_PRIVATE);
        data = new BrowserData(preferences);
        bookmarks = new BookmarkLibrary(preferences);
        downloads = new BrowserDownloads(this, data);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        LinearLayout status = new LinearLayout(this);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(BrowserDeck.dp(this, 13), 0, BrowserDeck.dp(this, 13), 0);
        status.setBackground(BrowserDeck.statusRail(this));
        TextView appLabel = new TextView(this);
        appLabel.setText("浏览器");
        appLabel.setTextSize(12);
        appLabel.setTextColor(BrowserDeck.ACCENT);
        appLabel.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        status.addView(appLabel);
        pageTitle = new TextView(this);
        pageTitle.setSingleLine();
        pageTitle.setEllipsize(TextUtils.TruncateAt.END);
        pageTitle.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        pageTitle.setTextSize(12);
        pageTitle.setTextColor(BrowserDeck.ACCENT);
        pageTitle.setPadding(BrowserDeck.dp(this, 12), 0, 0, 0);
        status.addView(pageTitle, new LinearLayout.LayoutParams(0, -1, 1));
        dualStatus = status;
        top.addView(status, new LinearLayout.LayoutParams(-1, BrowserDeck.dp(this, 30)));
        singleBar = new SingleBrowserBar(this);
        top.addView(singleBar, new LinearLayout.LayoutParams(-1, BrowserDeck.dp(this, 48)));
        page = new FrameLayout(this);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(BrowserDeck.ACCENT));
        top.addView(progress, new LinearLayout.LayoutParams(-1, BrowserDeck.dp(this, 3)));
        top.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(top, new LinearLayout.LayoutParams(0, -1, 1));
        inlineDeck = new BrowserDeck(this, this);
        root.addView(inlineDeck, new LinearLayout.LayoutParams(0, -1, 0.88f));
        deck = inlineDeck;
        screen = new FrameLayout(this);
        screen.addView(root, new FrameLayout.LayoutParams(-1, -1));
        setContentView(screen);
        activityContent = findViewById(android.R.id.content);
        browserDisplayId = getWindowManager().getDefaultDisplay().getDisplayId();
        applyInlineMode();
        applyImmersive(getWindow());

        ArrayList<Bundle> savedTabs = state == null ? null
                : state.getParcelableArrayList("tabs");
        if (savedTabs != null) {
            for (Bundle saved : savedTabs) {
                Tab tab = addTab();
                if (!saved.getBoolean("home", true)) {
                    tab.home = false;
                    if (tab.web.restoreState(saved) == null) {
                        String url = saved.getString("url", "");
                        if (isWebUrl(url)) tab.web.loadUrl(url);
                        else tab.home = true;
                    }
                }
            }
        }
        if (tabs.isEmpty()) addTab();
        selected = state == null ? 0 : Math.min(state.getInt("selected"), tabs.size() - 1);
        renderPage();
        if (state == null) {
            if (Intent.ACTION_VIEW.equals(getIntent().getAction())) openExternalIntent(getIntent());
            else if (isWebUrl(data.homePage())) goHome();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openExternalIntent(intent);
        handler.post(this::updateDisplays);
    }

    private void openExternalIntent(Intent intent) {
        if (!Intent.ACTION_VIEW.equals(intent.getAction())) return;
        Uri link = intent.getData();
        String url = link == null ? null : isBrowserLink(link) ? browserLinkTarget(link) : link.toString();
        if (url == null || !isWebUrl(url)) {
            if (link != null && isBrowserLink(link)) showInvalidBrowserLink();
            return;
        }
        if (!currentTab().home && tabs.size() < MAX_TABS) newTab();
        open(url);
    }

    private static boolean isBrowserLink(Uri link) {
        String scheme = link.getScheme();
        return "fluffybrowser".equalsIgnoreCase(scheme) || "dualbrowser".equalsIgnoreCase(scheme);
    }

    private static String browserLinkTarget(Uri link) {
        if (!link.isHierarchical() || !"open".equals(link.getHost())) return null;
        String destination = link.getQueryParameter("url");
        return destination != null && isWebUrl(destination) ? destination : null;
    }

    private void showInvalidBrowserLink() {
        Toast.makeText(this, "浏览器链接需要有效的 HTTP 或 HTTPS 网址", Toast.LENGTH_SHORT).show();
    }

    private void followBrowserLink(Uri link) {
        String target = browserLinkTarget(link);
        if (target == null) showInvalidBrowserLink();
        else open(target);
    }

    private void confirmAppLink(Uri link) {
        if (isFinishing()) return;
        Intent intent = new Intent(Intent.ACTION_VIEW, link.normalizeScheme())
                .addCategory(Intent.CATEGORY_BROWSABLE);
        if (!hasAppLinkHandler(intent)) {
            showAppLinkUnavailable();
            return;
        }
        if (appLinkPrompt != null) return;

        LinearLayout notice = new LinearLayout(this);
        notice.setGravity(Gravity.CENTER_VERTICAL);
        notice.setPadding(BrowserDeck.dp(this, 12), BrowserDeck.dp(this, 5),
                BrowserDeck.dp(this, 6), BrowserDeck.dp(this, 5));
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xffffffff, 0xffedf2f6});
        surface.setCornerRadius(BrowserDeck.dp(this, 15));
        surface.setStroke(BrowserDeck.dp(this, 1), 0xffcdd6df);
        notice.setBackground(surface);
        notice.setElevation(BrowserDeck.dp(this, 8));

        TextView message = new TextView(this);
        message.setText("打开外部应用？\n" + link);
        message.setTextColor(0xff29313b);
        message.setTextSize(14);
        message.setMaxLines(3);
        message.setEllipsize(TextUtils.TruncateAt.END);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -2, 1);
        textParams.setMarginEnd(BrowserDeck.dp(this, 8));
        notice.addView(message, textParams);
        notice.addView(appLinkAction("取消", this::dismissAppLinkPrompt));
        notice.addView(appLinkAction("打开", () -> {
            dismissAppLinkPrompt();
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                showAppLinkUnavailable();
            }
        }));

        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        int margin = BrowserDeck.dp(this, 12);
        position.setMargins(margin, 0, margin, margin);
        appLinkPrompt = notice;
        screen.addView(notice, position);
    }

    private boolean hasAppLinkHandler(Intent intent) {
        for (ResolveInfo handler : getPackageManager().queryIntentActivities(
                intent, PackageManager.MATCH_DEFAULT_ONLY)) {
            ActivityInfo activity = handler.activityInfo;
            if (activity != null && activity.exported && !getPackageName().equals(activity.packageName)
                    && (activity.permission == null
                    || checkSelfPermission(activity.permission) == PackageManager.PERMISSION_GRANTED)) {
                return true;
            }
        }
        return false;
    }

    private Button appLinkAction(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(0xff253c59);
        button.setMinWidth(BrowserDeck.dp(this, 48));
        button.setMinHeight(BrowserDeck.dp(this, 48));
        button.setBackground(BrowserDeck.statusAction(this));
        button.setPadding(BrowserDeck.dp(this, 10), 0, BrowserDeck.dp(this, 10), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(BrowserDeck.dp(this, 4));
        button.setLayoutParams(params);
        button.setOnClickListener(ignored -> action.run());
        return button;
    }

    private void dismissAppLinkPrompt() {
        if (appLinkPrompt == null) return;
        screen.removeView(appLinkPrompt);
        appLinkPrompt = null;
    }

    private void showAppLinkUnavailable() {
        Toast.makeText(this, "没有可用的应用支持此链接", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        ArrayList<Bundle> savedTabs = new ArrayList<>();
        for (Tab tab : tabs) {
            Bundle saved = new Bundle();
            if (!tab.home) {
                tab.web.saveState(saved);
                saved.putString("url", tab.url());
            }
            saved.putBoolean("home", tab.home);
            savedTabs.add(saved);
        }
        state.putParcelableArrayList("tabs", savedTabs);
        state.putInt("selected", selected);
        super.onSaveInstanceState(state);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (collapsedToBall) {
            dismissBallOverlay();
            collapsedToBall = false;
            collapsedFromFloating = false;
        }
        if (floating) exitFloatingMode(false);
        started = true;
        if (!displayListenerRegistered) {
            displays.registerDisplayListener(this, handler);
            displayListenerRegistered = true;
        }
        updateDisplays();
        if (webPaused) {
            for (Tab tab : tabs) tab.web.onResume();
            webPaused = false;
        }
        queueTabPreview();
    }

    @Override
    protected void onStop() {
        if (floating) {
            super.onStop();
            return;
        }
        handler.removeCallbacks(capturePreview);
        if (findTab != null) deck.showControls();
        started = false;
        if (displayListenerRegistered) {
            displays.unregisterDisplayListener(this);
            displayListenerRegistered = false;
        }
        dismissPresentation();
        for (Tab tab : tabs) tab.web.onPause();
        webPaused = true;
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        floating = false;
        collapsedToBall = false;
        collapsedFromFloating = false;
        restoreFloatingPosition = false;
        dismissBallOverlay();
        if (floatingWindowManager != null && floatingShell != null) {
            try {
                floatingWindowManager.removeViewImmediate(floatingShell);
            } catch (RuntimeException ignored) {
                // The overlay window can already be gone with the activity window.
            }
        }
        floatingWindowManager = null;
        floatingParams = null;
        floatingWindowContext = null;
        floatingDisplay = null;
        floatingShell = null;
        floatingCard = null;
        dismissAppLinkPrompt();
        handler.removeCallbacks(capturePreview);
        handler.removeCallbacks(hideProgress);
        endPageFind();
        page.removeAllViews();
        for (Tab tab : tabs) tab.web.destroy();
        tabs.clear();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) applyImmersive(getWindow());
    }

    @SuppressWarnings("deprecation")
    private static void applyImmersive(Window window) {
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public void onDisplayAdded(int displayId) { updateDisplays(); }
    @Override public void onDisplayRemoved(int displayId) { updateDisplays(); }
    @Override public void onDisplayChanged(int displayId) { updateDisplays(); }

    private void updateDisplays() {
        if (!started) return;
        if (data.singleScreen()) {
            dismissPresentation();
            applyInlineMode();
            return;
        }
        Display target = null;
        for (Display display : displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (display.getDisplayId() != browserDisplayId()
                    && display.getState() != Display.STATE_OFF) {
                target = display;
                break;
            }
        }
        if (presentation != null && presentation.isShowing() && target != null
                && presentation.getDisplay().getDisplayId() == target.getDisplayId()) return;
        dismissPresentation();
        if (target == null) {
            applyInlineMode();
            return;
        }

        DeckPresentation candidate = new DeckPresentation(target);
        candidate.setOnDismissListener(dialog -> {
            if (presentation == candidate) {
                presentation = null;
                showInlineDeck();
            }
        });
        try {
            candidate.show();
            endPageFind();
            presentation = candidate;
            deck = candidate.controls;
            inlineDeck.setVisibility(View.GONE);
            refreshControls();
        } catch (WindowManager.InvalidDisplayException | WindowManager.BadTokenException error) {
            showInlineDeck();
        }
    }

    private void dismissPresentation() {
        if (presentation == null) return;
        DeckPresentation old = presentation;
        presentation = null;
        old.dismiss();
        showInlineDeck();
    }

    private void showInlineDeck() {
        endPageFind();
        inlineDeck.showControls();
        deck = inlineDeck;
        applyInlineMode();
        refreshControls();
    }

    private void applyInlineMode() {
        boolean single = data.singleScreen();
        if (single && inlineDeck.getParent() == root) {
            root.removeView(inlineDeck);
            screen.addView(inlineDeck, new FrameLayout.LayoutParams(-1, -1));
        } else if (!single && inlineDeck.getParent() == screen) {
            screen.removeView(inlineDeck);
            root.addView(inlineDeck, new LinearLayout.LayoutParams(0, -1, 0.88f));
        }
        dualStatus.setVisibility(single ? View.GONE : View.VISIBLE);
        singleBar.setVisibility(single ? View.VISIBLE : View.GONE);
        boolean visible = presentation == null && (!single || singleControlsOpen);
        inlineDeck.setVisibility(visible ? View.VISIBLE : View.GONE);
        root.setImportantForAccessibility(single && visible
                ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (appLinkPrompt != null) appLinkPrompt.bringToFront();
    }

    void hideSingleControls() {
        if (!data.singleScreen() || !singleControlsOpen) return;
        inlineDeck.showControls();
        singleControlsOpen = false;
        applyInlineMode();
        queueTabPreview();
    }

    boolean isSingleScreen() {
        return data.singleScreen();
    }

    private void openSinglePanel() {
        if (!data.singleScreen()) return;
        singleBar.blurAddress();
        singleControlsOpen = true;
        applyInlineMode();
    }

    void showSingleTabs() {
        openSinglePanel();
        refreshControls();
        deck.showTabOverview();
    }

    private final class DeckPresentation extends Presentation {
        BrowserDeck controls;

        DeckPresentation(Display display) {
            super(BrowserActivity.this, display,
                    android.R.style.Theme_Material_Light_NoActionBar);
        }

        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            controls = new BrowserDeck(getContext(), BrowserActivity.this);
            setContentView(controls);
            Window window = getWindow();
            window.setLayout(-1, -1);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            applyImmersive(window);
        }

        @Override
        public void onBackPressed() {
            backAction();
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            return handleGamepad(event) || super.dispatchKeyEvent(event);
        }
    }

    private Tab addTab() {
        Tab tab = createTab();
        tabs.add(tab);
        return tab;
    }

    private Tab createTab() {
        WebView web = new WebView(this);
        Tab tab = new Tab(web);
        web.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (currentTab() == tab) queueTabPreview();
        });
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        applyBrowsingSettings(web);
        web.setDownloadListener((url, agent, disposition, mime, length) -> {
            try {
                downloads.enqueue(url, agent, disposition, mime);
                Toast.makeText(this, "已加入下载", Toast.LENGTH_SHORT).show();
            } catch (IllegalArgumentException | IllegalStateException | SecurityException unavailable) {
                Toast.makeText(this, "无法开始下载", Toast.LENGTH_SHORT).show();
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                Uri link = request.getUrl();
                String url = link.toString();
                if (isWebUrl(url)) return false;
                if (request.isForMainFrame() && request.hasGesture() && currentTab() == tab) {
                    if (isBrowserLink(link)) followBrowserLink(link);
                    else if (AppLinkPolicy.canOpenApp(url, false)) confirmAppLink(link);
                }
                return true;
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean reload) {
                if (!reload && !tab.home && tabs.contains(tab) && isWebUrl(url)) {
                    data.recordVisit(url);
                }
                if (currentTab() == tab) refreshControls();
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (!url.equals(tab.previewUrl)) tab.preview = null;
                if (findTab == tab && !findQuery.isEmpty()) deck.setPageFindQuery(findQuery);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (currentTab() == tab) {
                    refreshControls();
                    queueTabPreview();
                }
                if (findTab == tab && !findQuery.isEmpty()) runPageFind(findQuery);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (currentTab() == tab) refreshControls();
            }

            @Override
            public void onProgressChanged(WebView view, int value) {
                tab.progress = value;
                if (currentTab() == tab) {
                    updateProgress();
                    if (value == 100) queueTabPreview();
                }
            }
        });
        return tab;
    }

    private Tab currentTab() {
        return tabs.isEmpty() ? null : tabs.get(selected);
    }

    private void renderPage() {
        page.removeAllViews();
        Tab tab = currentTab();
        if (tab.home) {
            page.addView(BrowserDeck.createHome(this, data.singleScreen()),
                    new FrameLayout.LayoutParams(-1, -1));
        } else {
            page.addView(tab.web, new FrameLayout.LayoutParams(-1, -1));
        }
        updateProgress();
        refreshControls();
        queueTabPreview();
    }

    private void updateProgress() {
        Tab tab = currentTab();
        boolean samePage = progressOwner == tab;
        progressOwner = tab;
        boolean animate = samePage && ValueAnimator.areAnimatorsEnabled();
        handler.removeCallbacks(hideProgress);
        if (tab.home || (tab.progress == 100 && (!animate || progress.getVisibility() != View.VISIBLE))) {
            progress.setProgress(tab.progress);
            progress.setVisibility(View.INVISIBLE);
            return;
        }
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(tab.progress, animate && tab.progress > progress.getProgress());
        if (tab.progress == 100) handler.postDelayed(hideProgress, 180);
    }

    private void refreshControls() {
        Tab tab = currentTab();
        if (tab == null) return;
        pageTitle.setText(tab.title());
        singleBar.update(tab.url(), tabs.size(), !tab.home, !tab.home && tab.web.canGoForward());
        ArrayList<BrowserDeck.TabPreview> previews = new ArrayList<>();
        for (Tab item : tabs) previews.add(new BrowserDeck.TabPreview(item.title(), item.preview, item.home));
        deck.update(tab.url(), previews, selected, !tab.home,
                !tab.home && tab.web.canGoForward(), bookmarks.contains(tab.url()));
    }

    private void queueTabPreview() {
        handler.removeCallbacks(capturePreview);
        if (started && !floating) handler.postDelayed(capturePreview, 240);
    }

    private void captureTabPreview() {
        if (floating) return;
        Tab tab = currentTab();
        if (!started || singleControlsOpen || tab == null || tab.home || tab.progress < 100
                || tab.web.getParent() != page || !page.isShown()) return;
        String url = tab.url();
        if (url.isEmpty()) return;
        int[] location = new int[2];
        page.getLocationInWindow(location);
        Rect source = new Rect(location[0], location[1],
                location[0] + page.getWidth(), location[1] + page.getHeight());
        View decor = getWindow().getDecorView();
        if (!source.intersect(0, 0, decor.getWidth(), decor.getHeight())) return;
        float scale = Math.min(1f, 384f / Math.max(source.width(), source.height()));
        Bitmap image = Bitmap.createBitmap(Math.max(1, Math.round(source.width() * scale)),
                Math.max(1, Math.round(source.height() * scale)), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(getWindow(), source, image, status -> {
                if (status == PixelCopy.SUCCESS && started && !singleControlsOpen && currentTab() == tab
                        && !tab.home && url.equals(tab.url())) {
                    tab.preview = image;
                    tab.previewUrl = url;
                    refreshControls();
                } else {
                    image.recycle();
                }
            }, handler);
        } catch (IllegalArgumentException surfaceUnavailable) {
            image.recycle();
        }
    }

    void open(String input) {
        String value = input.trim();
        Uri link = Uri.parse(value);
        if (link.getScheme() == null && value.indexOf('：') >= 0) {
            String normalized = normalizeLinkPunctuation(value);
            Uri candidate = Uri.parse(normalized);
            if (isBrowserLink(candidate) || AppLinkPolicy.canOpenApp(normalized, true)) {
                link = candidate;
                value = normalized;
            }
        }
        if (isBrowserLink(link)) {
            followBrowserLink(link);
            return;
        }
        if (AppLinkPolicy.canOpenApp(value, true)) {
            deck.showControls();
            hideSingleControls();
            confirmAppLink(link);
            return;
        }
        String destination = resolveAddress(value, data.searchEngine());
        if (destination == null) {
            Toast.makeText(this, "请输入网址或搜索词", Toast.LENGTH_SHORT).show();
            return;
        }
        deck.showControls();
        hideSingleControls();
        Tab tab = currentTab();
        boolean wasHome = tab.home;
        tab.home = false;
        tab.progress = 0;
        if (!destination.equals(tab.url())) tab.preview = null;
        tab.web.loadUrl(destination);
        if (wasHome) renderPage();
        else updateProgress();
    }

    static String resolveAddress(String input, BrowserData.SearchEngine engine) {
        String value = input.trim();
        if (value.isEmpty()) return null;
        String address = typedAddress(value);
        if (address != null) return address;
        // Chinese input methods can emit full-width punctuation in a typed host or scheme.
        address = typedAddress(normalizeLinkPunctuation(value));
        return address != null ? address : engine.searchUrl + Uri.encode(value);
    }

    private static String normalizeLinkPunctuation(String value) {
        return value.replace('。', '.').replace('．', '.').replace('：', ':').replace('／', '/');
    }

    private static String typedAddress(String value) {
        if (isWebUrl(value)) return value;
        String host = value.split("[/?#]", 2)[0];
        boolean looksLikeHost = host.contains(".") || host.equalsIgnoreCase("localhost")
                || host.matches("(?i)localhost:[0-9]+") || host.startsWith("[");
        String candidate = "https://" + value;
        return looksLikeHost && isWebUrl(candidate) ? candidate : null;
    }

    private void applyBrowsingSettings(WebView web) {
        WebSettings settings = web.getSettings();
        settings.setLoadsImagesAutomatically(data.loadImages());
        String systemAgent = WebSettings.getDefaultUserAgent(this);
        String desktopAgent = data.desktopSites() ? desktopUserAgent(systemAgent) : null;
        String desired = desktopAgent == null ? systemAgent : desktopAgent;
        if (!desired.equals(settings.getUserAgentString())) {
            settings.setUserAgentString(desktopAgent);
        }
    }

    static String desktopUserAgent(String systemUserAgent) {
        Matcher version = CHROMIUM_VERSION.matcher(systemUserAgent);
        if (!version.find()) return null;
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/" + version.group(1) + ".0.0.0 Safari/537.36";
    }

    void showSettings() {
        openSinglePanel();
        deck.showSettings(data.searchEngine(), data.desktopSites(), data.loadImages(),
                !currentTab().url().isEmpty(), data.singleScreen(), singleScreenMoveLabel(),
                isSystemBrowser());
    }

    void setSingleScreen(boolean enabled) {
        if (changeBrowsingMode(enabled)) showSettings();
    }

    void toggleBrowsingMode() {
        changeBrowsingMode(!data.singleScreen());
    }

    private boolean changeBrowsingMode(boolean enabled) {
        if (enabled == data.singleScreen()) return false;
        if (floating) exitFloatingMode(true);
        deck.showControls();
        singleControlsOpen = false;
        data.setSingleScreen(enabled);
        applyInlineMode();
        updateDisplays();
        if (currentTab().home) renderPage();
        if (!enabled && browserDisplayId() != Display.DEFAULT_DISPLAY) {
            Display primary = displays.getDisplay(Display.DEFAULT_DISPLAY);
            if (primary != null) moveBrowserTo(primary);
        }
        return true;
    }

    void editHomePage() {
        openSinglePanel();
        deck.showHomeEditor(data.homePage(), this::saveHomePage);
    }

    private String saveHomePage(String value) {
        String url = value.isEmpty() ? "" : BookmarkLibrary.normalizeUrl(normalizeLinkPunctuation(value));
        if (url == null) return "请输入有效的 HTTP 或 HTTPS 网址";
        data.setHomePage(url);
        showSettings();
        return null;
    }

    private int browserDisplayId() {
        if (floating && floatingDisplay != null) return floatingDisplay.getDisplayId();
        return browserDisplayId;
    }

    private Display otherBrowserDisplay() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)) {
            return null;
        }
        if (browserDisplayId() != Display.DEFAULT_DISPLAY) return displays.getDisplay(Display.DEFAULT_DISPLAY);
        for (Display display : displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (display.getDisplayId() != Display.DEFAULT_DISPLAY) return display;
        }
        return null;
    }

    String singleScreenMoveLabel() {
        if (!data.singleScreen()) return null;
        Display target = otherBrowserDisplay();
        if (target == null) return null;
        return target.getDisplayId() == Display.DEFAULT_DISPLAY ? "移到上屏" : "移到下屏";
    }

    void moveSingleScreen() {
        if (!data.singleScreen()) return;
        Display target = otherBrowserDisplay();
        if (target == null) {
            Toast.makeText(this, "另一块屏幕当前不可用", Toast.LENGTH_SHORT).show();
            return;
        }
        if (floating) {
            moveFloatingTo(target);
            return;
        }
        moveBrowserTo(target);
    }

    void toggleFloating() {
        if (!data.singleScreen()) return;
        if (floating) {
            exitFloatingMode(true);
            return;
        }
        pendingCollapse = false;
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请允许显示在其他应用上层，以开启悬浮模式", Toast.LENGTH_SHORT).show();
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())), REQUEST_OVERLAY);
            } catch (ActivityNotFoundException unavailable) {
                Toast.makeText(this, "无法打开悬浮权限设置", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        enterFloatingMode();
    }

    void collapseToBall() {
        if (!data.singleScreen() || collapsedToBall) return;
        if (!Settings.canDrawOverlays(this)) {
            pendingCollapse = true;
            Toast.makeText(this, "请允许显示在其他应用上层，以使用悬浮球", Toast.LENGTH_SHORT).show();
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())), REQUEST_OVERLAY);
            } catch (ActivityNotFoundException unavailable) {
                pendingCollapse = false;
                Toast.makeText(this, "无法打开悬浮权限设置", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        collapseToBallNow();
    }

    private void collapseToBallNow() {
        if (collapsedToBall || !data.singleScreen()) return;
        singleBar.blurAddress();
        deck.blurAddress();
        boolean fromFloating = floating;
        Display target;
        int centerX = -1;
        int centerY = -1;
        if (fromFloating) {
            if (floatingDisplay == null || floatingParams == null
                    || floatingWindowManager == null || floatingShell == null) {
                exitFloatingMode(true);
                return;
            }
            target = floatingDisplay;
            centerX = floatingParams.x + floatingParams.width / 2;
            centerY = floatingParams.y + floatingParams.height / 2;
        } else {
            target = displays.getDisplay(browserDisplayId);
            if (target == null) target = getWindowManager().getDefaultDisplay();
        }
        if (!showBallOn(target, centerX, centerY)) return;
        if (fromFloating) {
            savedFloatingX = floatingParams.x;
            savedFloatingY = floatingParams.y;
            try {
                floatingWindowManager.removeViewImmediate(floatingShell);
            } catch (RuntimeException ignored) {
                // The overlay window can already be detached by the system.
            }
            floatingWindowManager = null;
            floatingParams = null;
            floatingWindowContext = null;
        } else {
            if (singleControlsOpen) {
                inlineDeck.showControls();
                singleControlsOpen = false;
                applyInlineMode();
            }
            handler.removeCallbacks(capturePreview);
            refreshControls();
            moveTaskToBack(true);
        }
        collapsedToBall = true;
        collapsedFromFloating = fromFloating;
    }

    private boolean showBallOn(Display display, int centerX, int centerY) {
        if (display == null) return false;
        Context windowContext = displayWindowContext(display);
        if (windowContext == null) return false;
        WindowManager wm = windowContext.getSystemService(WindowManager.class);
        if (wm == null) return false;
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        if (metrics.density <= 0) return false;
        floatingBallDisplayWidth = metrics.widthPixels;
        floatingBallDisplayHeight = metrics.heightPixels;
        BallView ball = new BallView(this);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.format = PixelFormat.TRANSLUCENT;
        params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        params.gravity = Gravity.TOP | Gravity.START;
        int size = BrowserDeck.dp(this, FLOATING_BALL_DIAMETER_DP + FLOATING_SHADOW_DP * 2);
        params.width = size;
        params.height = size;
        int maxX = Math.max(0, floatingBallDisplayWidth - size);
        int maxY = Math.max(0, floatingBallDisplayHeight - size);
        int displayId = display.getDisplayId();
        SharedPreferences prefs = getSharedPreferences("browser", MODE_PRIVATE);
        int lastX = prefs.getInt("floating_ball_x_" + displayId, -1);
        int lastY = prefs.getInt("floating_ball_y_" + displayId, -1);
        if (lastX >= 0 && lastY >= 0) {
            params.x = Math.max(0, Math.min(maxX, lastX));
            params.y = Math.max(0, Math.min(maxY, lastY));
        } else if (centerX < 0 || centerY < 0) {
            params.x = maxX / 2;
            params.y = maxY / 2;
        } else {
            params.x = Math.max(0, Math.min(maxX, centerX - size / 2));
            params.y = Math.max(0, Math.min(maxY, centerY - size / 2));
        }
        try {
            wm.addView(ball, params);
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "无法显示悬浮球", Toast.LENGTH_SHORT).show();
            return false;
        }
        saveBallPosition(displayId, params.x, params.y);
        floatingBall = ball;
        floatingBallManager = wm;
        floatingBallParams = params;
        floatingBallDisplay = display;
        return true;
    }

    private void saveBallPosition(int displayId, int x, int y) {
        getSharedPreferences("browser", MODE_PRIVATE).edit()
                .putInt("floating_ball_x_" + displayId, x)
                .putInt("floating_ball_y_" + displayId, y)
                .apply();
    }

    private void dismissBallOverlay() {
        if (floatingBallManager != null && floatingBall != null) {
            try {
                floatingBallManager.removeViewImmediate(floatingBall);
            } catch (RuntimeException ignored) {
                // The overlay window can already be detached by the system.
            }
        }
        floatingBall = null;
        floatingBallManager = null;
        floatingBallParams = null;
        floatingBallDisplay = null;
    }

    private void restoreFromBall() {
        if (!collapsedToBall) return;
        boolean fromFloating = collapsedFromFloating;
        Display ballDisplay = floatingBallDisplay;
        dismissBallOverlay();
        collapsedToBall = false;
        collapsedFromFloating = false;
        if (fromFloating) {
            Display target = ballDisplay;
            if (target == null) target = displays.getDisplay(browserDisplayId);
            if (target == null) target = getWindowManager().getDefaultDisplay();
            restoreFloatingPosition = true;
            if (!showFloatingOn(target)) {
                restoreFloatingPosition = false;
                exitFloatingMode(true);
                return;
            }
            refreshControls();
            return;
        }
        int targetDisplayId = ballDisplay != null ? ballDisplay.getDisplayId() : browserDisplayId;
        Intent resume = new Intent(this, BrowserActivity.class);
        resume.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (targetDisplayId != browserDisplayId) {
                ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(targetDisplayId);
                startActivity(resume, options.toBundle());
                browserDisplayId = targetDisplayId;
            } else {
                startActivity(resume);
            }
        } catch (RuntimeException unavailable) {
            // The task is already coming back to the foreground.
        }
    }

    void closeBrowserWindow() {
        if (collapsedToBall) {
            dismissBallOverlay();
            collapsedToBall = false;
            collapsedFromFloating = false;
        }
        if (floating) exitFloatingMode(false);
        finish();
    }

    private void enterFloatingMode() {
        if (floating || !data.singleScreen()) return;
        singleBar.blurAddress();
        deck.blurAddress();
        if (singleControlsOpen) {
            inlineDeck.showControls();
            singleControlsOpen = false;
            applyInlineMode();
        }
        if (floatingShell == null) buildFloatingShell();
        Display initial = displays.getDisplay(browserDisplayId);
        if (initial == null) initial = getWindowManager().getDefaultDisplay();
        if (!showFloatingOn(initial)) {
            restoreScreenToActivity();
            dropFloatingShell();
            return;
        }
        floating = true;
        singleBar.setFloating(true);
        handler.removeCallbacks(capturePreview);
        refreshControls();
        moveTaskToBack(true);
    }

    private void exitFloatingMode(boolean bringToFront) {
        if (collapsedToBall) {
            dismissBallOverlay();
            collapsedToBall = false;
            collapsedFromFloating = false;
        }
        if (!floating) return;
        int exitDisplayId = floatingDisplay != null ? floatingDisplay.getDisplayId() : browserDisplayId;
        floating = false;
        singleBar.blurAddress();
        deck.blurAddress();
        if (floatingWindowManager != null && floatingShell != null) {
            try {
                floatingWindowManager.removeViewImmediate(floatingShell);
            } catch (RuntimeException ignored) {
                // The overlay window can already be detached by the system.
            }
        }
        restoreScreenToActivity();
        dropFloatingShell();
        floatingWindowManager = null;
        floatingParams = null;
        floatingWindowContext = null;
        floatingDisplay = null;
        singleBar.setFloating(false);
        if (singleControlsOpen) {
            inlineDeck.showControls();
            singleControlsOpen = false;
        }
        applyInlineMode();
        refreshControls();
        if (bringToFront) {
            Intent resume = new Intent(this, BrowserActivity.class);
            resume.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                if (exitDisplayId != browserDisplayId) {
                    ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(exitDisplayId);
                    startActivity(resume, options.toBundle());
                    browserDisplayId = exitDisplayId;
                } else {
                    startActivity(resume);
                }
            } catch (RuntimeException unavailable) {
                // The task is already coming back to the foreground.
            }
        }
    }

    private static final int FLOATING_SHADOW_DP = 10;
    private static final int FLOATING_HANDLE_ZONE_DP = 22;
    private static final int FLOATING_CORNER_RADIUS_DP = 20;
    private static final int FLOATING_GRIP_INSET_DP = 4;
    private static final float FLOATING_GRIP_STROKE_DP = 6f;
    private static final int FLOATING_BALL_DIAMETER_DP = 52;

    private int floatingShadow() {
        return BrowserDeck.dp(this, FLOATING_SHADOW_DP);
    }

    private int floatingTopZone() {
        return BrowserDeck.dp(this, FLOATING_HANDLE_ZONE_DP);
    }

    private int floatingGripInset() {
        return BrowserDeck.dp(this, FLOATING_GRIP_INSET_DP);
    }

    private void buildFloatingShell() {
        activityContent.removeView(screen);
        floatingShell = new FloatingShell(this);
        int shadow = floatingShadow();
        int topZone = floatingTopZone();
        int inset = floatingGripInset();
        FloatingShadow shadowView = new FloatingShadow(this);
        floatingShell.addView(shadowView, new FrameLayout.LayoutParams(-1, -1));
        floatingCard = new FrameLayout(this);
        GradientDrawable cardFace = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xfffcfdfe, 0xffedf2f6});
        cardFace.setCornerRadius(BrowserDeck.dp(this, FLOATING_CORNER_RADIUS_DP));
        floatingCard.setBackground(cardFace);
        floatingCard.setClipToOutline(true);
        GradientDrawable cardEdge = new GradientDrawable();
        cardEdge.setColor(0x00000000);
        cardEdge.setCornerRadius(BrowserDeck.dp(this, FLOATING_CORNER_RADIUS_DP));
        cardEdge.setStroke(Math.max(2, Math.round(1.5f * getResources().getDisplayMetrics().density)),
                0xff9aa7b5);
        floatingCard.setForeground(cardEdge);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(-1, -1);
        cardParams.setMarginStart(shadow);
        cardParams.setMarginEnd(shadow);
        cardParams.topMargin = shadow + topZone;
        cardParams.bottomMargin = shadow;
        floatingShell.addView(floatingCard, cardParams);
        floatingCard.addView(screen, new FrameLayout.LayoutParams(-1, -1));

        CornerGrip grip = new CornerGrip(this);
        FrameLayout.LayoutParams gripParams = new FrameLayout.LayoutParams(
                BrowserDeck.dp(this, 58), BrowserDeck.dp(this, 58), Gravity.BOTTOM | Gravity.END);
        gripParams.setMarginEnd(shadow - inset);
        gripParams.bottomMargin = shadow - inset;
        floatingShell.addView(grip, gripParams);

        MoveHandle handle = new MoveHandle(this);
        FrameLayout.LayoutParams handleParams = new FrameLayout.LayoutParams(
                BrowserDeck.dp(this, 72), topZone, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        handleParams.topMargin = shadow;
        floatingShell.addView(handle, handleParams);
    }

    private boolean showFloatingOn(Display display) {
        if (display == null || floatingShell == null) return false;
        Context windowContext = displayWindowContext(display);
        if (windowContext == null) return false;
        WindowManager wm = windowContext.getSystemService(WindowManager.class);
        if (wm == null) return false;
        DisplayMetrics metrics = new DisplayMetrics();
        display.getRealMetrics(metrics);
        if (metrics.density <= 0) return false;
        floatingDisplayWidth = metrics.widthPixels;
        floatingDisplayHeight = metrics.heightPixels;
        floatingDensity = metrics.density;
        int shadow = floatingShadow();
        int topZone = floatingTopZone();
        int chromeW = shadow * 2;
        int chromeH = shadow * 2 + topZone;
        int maxWdp = Math.max(1, (int) Math.floor((floatingDisplayWidth - chromeW) / metrics.density));
        int maxHdp = Math.max(1, (int) Math.floor((floatingDisplayHeight - chromeH) / metrics.density));
        int minWdp = Math.min(500, maxWdp);
        int minHdp = Math.min(240, maxHdp);
        if (floatingWidthDp == 0 || floatingHeightDp == 0) {
            floatingWidthDp = Math.max(minWdp, Math.min(maxWdp,
                    Math.max(540, Math.round(maxWdp * 0.72f))));
            floatingHeightDp = Math.max(minHdp, Math.min(maxHdp,
                    Math.max(280, Math.round(maxHdp * 0.68f))));
        }
        floatingWidthDp = Math.max(minWdp, Math.min(floatingWidthDp, maxWdp));
        floatingHeightDp = Math.max(minHdp, Math.min(floatingHeightDp, maxHdp));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.format = PixelFormat.TRANSLUCENT;
        params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        params.gravity = Gravity.TOP | Gravity.START;
        params.width = BrowserDeck.dp(this, floatingWidthDp) + chromeW;
        params.height = BrowserDeck.dp(this, floatingHeightDp) + chromeH;
        if (restoreFloatingPosition) {
            restoreFloatingPosition = false;
            int maxX = Math.max(0, floatingDisplayWidth - params.width);
            int maxY = Math.max(0, floatingDisplayHeight - params.height);
            params.x = savedFloatingX < 0 ? maxX / 2 : Math.max(0, Math.min(maxX, savedFloatingX));
            params.y = savedFloatingY < 0 ? maxY / 2 : Math.max(0, Math.min(maxY, savedFloatingY));
            savedFloatingX = -1;
            savedFloatingY = -1;
        } else {
            params.x = Math.max(0, (floatingDisplayWidth - params.width) / 2);
            params.y = Math.max(0, (floatingDisplayHeight - params.height) / 2);
        }
        try {
            wm.addView(floatingShell, params);
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "无法开启悬浮模式", Toast.LENGTH_SHORT).show();
            return false;
        }
        floatingWindowContext = windowContext;
        floatingWindowManager = wm;
        floatingParams = params;
        floatingDisplay = display;
        return true;
    }

    private Context displayWindowContext(Display display) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
        }
        return createDisplayContext(display);
    }

    private void restoreScreenToActivity() {
        if (floatingCard != null && screen.getParent() == floatingCard) floatingCard.removeView(screen);
        if (activityContent != null && screen.getParent() != activityContent) {
            if (screen.getParent() instanceof ViewGroup parent) parent.removeView(screen);
            activityContent.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    private void dropFloatingShell() {
        floatingShell = null;
        floatingCard = null;
    }

    private void moveFloatingTo(Display target) {
        if (!floating || target == null) return;
        if (floatingDisplay != null && floatingDisplay.getDisplayId() == target.getDisplayId()) return;
        singleBar.blurAddress();
        deck.blurAddress();
        if (floatingWindowManager != null && floatingShell != null) {
            try {
                floatingWindowManager.removeViewImmediate(floatingShell);
            } catch (RuntimeException ignored) {
                return;
            }
        }
        Display previous = floatingDisplay;
        floatingWindowManager = null;
        floatingParams = null;
        floatingWindowContext = null;
        floatingDisplay = null;
        if (!showFloatingOn(target) && previous != null) {
            showFloatingOn(previous);
        }
        refreshControls();
    }

    private final class FloatingShadow extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        FloatingShadow(Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float shadow = floatingShadow();
            float top = shadow + floatingTopZone();
            float radius = BrowserDeck.dp(getContext(), FLOATING_CORNER_RADIUS_DP);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff202830);
            paint.setShadowLayer(10 * density, 0, 2 * density, 0x5e000000);
            canvas.drawRoundRect(shadow, top, getWidth() - shadow, getHeight() - shadow,
                    radius, radius, paint);
            paint.clearShadowLayer();
        }
    }

    private final class FloatingShell extends FrameLayout {
        FloatingShell(Context context) {
            super(context);
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            if (handleGamepad(event)) return true;
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) backAction();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
    }

    private final class BallView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable icon;
        private float downX;
        private float downY;
        private int startX;
        private int startY;
        private boolean dragging;

        BallView(Context context) {
            super(context);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setContentDescription("悬浮球，点按恢复窗口");
            icon = context.getDrawable(R.drawable.ic_launcher);
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(1.5f * getResources().getDisplayMetrics().density);
            edgePaint.setColor(0xff9aa7b5);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = BrowserDeck.dp(getContext(), FLOATING_BALL_DIAMETER_DP) / 2f;
            shadowPaint.setStyle(Paint.Style.FILL);
            shadowPaint.setColor(0xff202830);
            shadowPaint.setShadowLayer(10 * density, 0, 2 * density, 0x66000000);
            canvas.drawCircle(cx, cy, radius, shadowPaint);
            shadowPaint.clearShadowLayer();
            fillPaint.setShader(new LinearGradient(0, cy - radius, 0, cy + radius,
                    0xfffcfdfe, 0xffe7eef4, android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, fillPaint);
            fillPaint.setShader(null);
            canvas.drawCircle(cx, cy, radius, edgePaint);
            int iconSize = Math.round(radius * 1.15f);
            int half = iconSize / 2;
            int centerX = Math.round(cx);
            int centerY = Math.round(cy);
            icon.setBounds(centerX - half, centerY - half, centerX + half, centerY + half);
            icon.draw(canvas);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    startX = floatingBallParams != null ? floatingBallParams.x : 0;
                    startY = floatingBallParams != null ? floatingBallParams.y : 0;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                    if (!dragging && dx * dx + dy * dy > slop * slop) dragging = true;
                    if (dragging) moveBallTo(startX + Math.round(dx), startY + Math.round(dy));
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        if (floatingBallParams != null && floatingBallDisplay != null) {
                            saveBallPosition(floatingBallDisplay.getDisplayId(),
                                    floatingBallParams.x, floatingBallParams.y);
                        }
                    } else {
                        restoreFromBall();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && floatingBallParams != null && floatingBallDisplay != null) {
                        saveBallPosition(floatingBallDisplay.getDisplayId(),
                                floatingBallParams.x, floatingBallParams.y);
                    }
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void moveBallTo(int x, int y) {
            if (floatingBallParams == null || floatingBallManager == null || floatingBall == null) return;
            int maxX = Math.max(0, floatingBallDisplayWidth - floatingBallParams.width);
            int maxY = Math.max(0, floatingBallDisplayHeight - floatingBallParams.height);
            x = Math.max(0, Math.min(maxX, x));
            y = Math.max(0, Math.min(maxY, y));
            if (x == floatingBallParams.x && y == floatingBallParams.y) return;
            floatingBallParams.x = x;
            floatingBallParams.y = y;
            try {
                floatingBallManager.updateViewLayout(floatingBall, floatingBallParams);
            } catch (RuntimeException detached) {
                // The overlay was removed while the drag was finishing.
            }
        }
    }

    private final class CornerGrip extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF oval = new RectF();
        private float downX;
        private float downY;
        private int startWidth;
        private int startHeight;

        CornerGrip(Context context) {
            super(context);
            setContentDescription("拖动调整悬浮窗口大小");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float inset = floatingGripInset();
            float stroke = FLOATING_GRIP_STROKE_DP * density;
            float right = getWidth() - inset;
            float bottom = getHeight() - inset;
            float radius = BrowserDeck.dp(getContext(), FLOATING_CORNER_RADIUS_DP);
            float horizontalTail = 14 * density;
            float verticalTail = 16 * density;
            path.reset();
            path.moveTo(right - radius - horizontalTail, bottom);
            path.lineTo(right - radius, bottom);
            oval.set(right - radius * 2, bottom - radius * 2, right, bottom);
            path.arcTo(oval, 90, -90);
            path.lineTo(right, bottom - radius - verticalTail);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(0xff7f8994);
            canvas.drawPath(path, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    if (floatingParams != null) {
                        startWidth = floatingParams.width;
                        startHeight = floatingParams.height;
                    }
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    resizeBy(event.getRawX() - downX, event.getRawY() - downY);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void resizeBy(float dx, float dy) {
            if (floatingParams == null || floatingWindowManager == null || floatingShell == null) return;
            float density = floatingDensity > 0
                    ? floatingDensity : getResources().getDisplayMetrics().density;
            int chromeW = floatingShadow() * 2;
            int chromeH = floatingShadow() * 2 + floatingTopZone();
            int maxWContent = Math.max(1, floatingDisplayWidth - chromeW);
            int maxHContent = Math.max(1, floatingDisplayHeight - chromeH);
            int minW = BrowserDeck.dp(BrowserActivity.this,
                    Math.min(500, (int) Math.floor(maxWContent / density))) + chromeW;
            int minH = BrowserDeck.dp(BrowserActivity.this,
                    Math.min(240, (int) Math.floor(maxHContent / density))) + chromeH;
            int maxW = Math.max(minW, floatingDisplayWidth - floatingParams.x);
            int maxH = Math.max(minH, floatingDisplayHeight - floatingParams.y);
            int width = Math.max(minW, Math.min(maxW, Math.round(startWidth + dx)));
            int height = Math.max(minH, Math.min(maxH, Math.round(startHeight + dy)));
            if (width == floatingParams.width && height == floatingParams.height) return;
            floatingParams.width = width;
            floatingParams.height = height;
            floatingWidthDp = Math.round((width - chromeW) / density);
            floatingHeightDp = Math.round((height - chromeH) / density);
            try {
                floatingWindowManager.updateViewLayout(floatingShell, floatingParams);
            } catch (RuntimeException detached) {
                // The overlay was removed while the drag was finishing.
            }
        }
    }

    private final class MoveHandle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float downX;
        private float downY;
        private int startX;
        private int startY;

        MoveHandle(Context context) {
            super(context);
            setContentDescription("拖动移动悬浮窗口");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            float pillWidth = Math.min(getWidth() - 8 * density, 44 * density);
            float pillHeight = 6 * density;
            float left = (getWidth() - pillWidth) / 2f;
            float top = (getHeight() - pillHeight) / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xff7f8994);
            canvas.drawRoundRect(left, top, left + pillWidth, top + pillHeight,
                    pillHeight / 2f, pillHeight / 2f, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX();
                    downY = event.getRawY();
                    if (floatingParams != null) {
                        startX = floatingParams.x;
                        startY = floatingParams.y;
                    }
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    moveBy(event.getRawX() - downX, event.getRawY() - downY);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void moveBy(float dx, float dy) {
            if (floatingParams == null || floatingWindowManager == null || floatingShell == null) return;
            int maxX = Math.max(0, floatingDisplayWidth - floatingParams.width);
            int maxY = Math.max(0, floatingDisplayHeight - floatingParams.height);
            int x = Math.max(0, Math.min(maxX, Math.round(startX + dx)));
            int y = Math.max(0, Math.min(maxY, Math.round(startY + dy)));
            if (x == floatingParams.x && y == floatingParams.y) return;
            floatingParams.x = x;
            floatingParams.y = y;
            try {
                floatingWindowManager.updateViewLayout(floatingShell, floatingParams);
            } catch (RuntimeException detached) {
                // The overlay was removed while the drag was finishing.
            }
        }
    }

    private void moveBrowserTo(Display target) {
        Intent intent = new Intent(this, BrowserActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ActivityOptions options = ActivityOptions.makeBasic().setLaunchDisplayId(target.getDisplayId());
        try {
            startActivity(intent, options.toBundle());
            browserDisplayId = target.getDisplayId();
            hideSingleControls();
        } catch (SecurityException | IllegalArgumentException unavailable) {
            Toast.makeText(this, "无法切换屏幕，请检查 Thor 的副屏是否开启", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isSystemBrowser() {
        if (Build.VERSION.SDK_INT < 29) return false;
        RoleManager roles = getSystemService(RoleManager.class);
        return roles != null && roles.isRoleHeld(RoleManager.ROLE_BROWSER);
    }

    void requestSystemBrowser() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER) && !isSystemBrowser()) {
                startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER),
                        REQUEST_DEFAULT_BROWSER);
                return;
            }
        }
        startActivityForResult(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                REQUEST_DEFAULT_BROWSER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_DEFAULT_BROWSER) {
            handler.post(this::showSettings);
        } else if (requestCode == REQUEST_OVERLAY) {
            if (Settings.canDrawOverlays(this)) {
                if (pendingCollapse) {
                    pendingCollapse = false;
                    collapseToBallNow();
                } else {
                    enterFloatingMode();
                }
            } else {
                pendingCollapse = false;
                Toast.makeText(this, "未允许显示在其他应用上层，无法使用悬浮功能", Toast.LENGTH_SHORT).show();
            }
        }
    }

    void setSearchEngine(BrowserData.SearchEngine engine) {
        if (data.searchEngine() != engine) data.setSearchEngine(engine);
    }

    void setDesktopSites(boolean enabled) {
        if (data.desktopSites() == enabled) return;
        boolean reloadFinishedPage = currentTab().progress == 100;
        data.setDesktopSites(enabled);
        for (Tab tab : tabs) applyBrowsingSettings(tab.web);
        if (reloadFinishedPage) reload();
    }

    void setLoadImages(boolean enabled) {
        if (data.loadImages() == enabled) return;
        data.setLoadImages(enabled);
        for (Tab tab : tabs) tab.web.getSettings().setLoadsImagesAutomatically(enabled);
        if (!enabled) reload();
    }

    void showHistory() {
        openSinglePanel();
        deck.showHistory(data.recentVisits());
    }

    void clearHistory() {
        data.clearHistory();
        showHistory();
    }

    void showPageInfo() {
        Tab tab = currentTab();
        String url = tab.url();
        if (!isWebUrl(url)) return;
        Uri address = Uri.parse(url);
        deck.showPageInfo(tab.title(), url, address.getScheme());
    }

    void showTools() {
        openSinglePanel();
        deck.showTools(isWebUrl(currentTab().url()), !data.closedTabs().isEmpty());
    }

    void showDownloads() {
        openSinglePanel();
        deck.showDownloads();
    }

    List<BrowserDownloads.Entry> downloads() {
        return downloads.entries();
    }

    void cancelDownload(long id) {
        downloads.cancel(id);
    }

    void openDownload(long id) {
        try {
            Intent intent = downloads.fileIntent(id);
            if (intent != null) {
                startActivity(intent);
                return;
            }
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            // The downloaded file or its viewer can become unavailable.
        }
        Toast.makeText(this, "无法打开此下载文件", Toast.LENGTH_SHORT).show();
    }

    void showPageFind() {
        Tab tab = currentTab();
        if (!isWebUrl(tab.url())) return;
        deck.showPageFind();
        findTab = tab;
        tab.web.setFindListener((ordinal, matches, complete) -> {
            if (findTab == tab && !findQuery.isEmpty()) deck.updatePageFind(ordinal, matches, complete);
        });
    }

    void runPageFind(String value) {
        if (findTab == null) return;
        findQuery = value;
        deck.setPageFindQuery(value);
        if (findQuery.isEmpty()) findTab.web.clearMatches();
        else findTab.web.findAllAsync(findQuery);
    }

    void stepPageFind(boolean forward) {
        if (findTab != null) findTab.web.findNext(forward);
    }

    void endPageFind() {
        if (findTab == null) return;
        findTab.web.setFindListener(null);
        findTab.web.clearMatches();
        findTab = null;
        findQuery = "";
    }

    void showClosedTabs() {
        deck.showClosedTabs(data.closedTabs());
    }

    void restoreClosedTab(String url) {
        if (tabs.size() >= MAX_TABS) {
            Toast.makeText(this, "请先关闭一个标签，最多同时打开 6 个", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!data.removeClosedTab(url)) return;
        newTab();
        open(url);
    }

    void sharePage() {
        Tab tab = currentTab();
        String url = tab.url();
        if (!isWebUrl(url)) return;
        Intent share = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, tab.title())
                .putExtra(Intent.EXTRA_TEXT, url);
        startActivity(Intent.createChooser(share, null));
    }

    void copyAddress(String address) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("网页地址", address));
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, "已复制地址", Toast.LENGTH_SHORT).show();
        }
    }

    void goBack() {
        Tab tab = currentTab();
        if (tab.home) return;
        if (tab.web.canGoBack()) tab.web.goBack();
        else goToStartPage();
    }

    void goForward() {
        if (currentTab().web.canGoForward()) currentTab().web.goForward();
    }

    void reload() {
        if (!currentTab().home) currentTab().web.reload();
    }

    void zoom(boolean in) {
        Tab tab = currentTab();
        if (tab.home) return;
        if (in) tab.web.zoomIn();
        else tab.web.zoomOut();
    }

    void goHome() {
        String homePage = data.homePage();
        if (isWebUrl(homePage)) open(homePage);
        else goToStartPage();
    }

    private void goToStartPage() {
        Tab tab = currentTab();
        hideSingleControls();
        if (tab.home) return;
        if (findTab == tab) deck.showControls();
        page.removeAllViews();
        tabs.set(selected, createTab());
        tab.web.destroy();
        renderPage();
    }

    void newTab() {
        if (tabs.size() >= MAX_TABS) {
            Toast.makeText(this, "最多同时打开 6 个标签", Toast.LENGTH_SHORT).show();
            return;
        }
        addTab();
        selectTab(tabs.size() - 1);
    }

    void selectTab(int index) {
        selected = index;
        deck.showControls();
        hideSingleControls();
        renderPage();
    }

    void closeTab() {
        Tab closing = currentTab();
        data.recordClosedTab(closing.url());
        if (findTab == closing) deck.showControls();
        if (tabs.size() == 1) {
            goToStartPage();
            return;
        }
        page.removeAllViews();
        Tab tab = tabs.remove(selected);
        selected = Math.min(selected, tabs.size() - 1);
        tab.web.destroy();
        renderPage();
    }

    void toggleBookmark() {
        Tab tab = currentTab();
        String url = tab.url();
        if (!isWebUrl(url)) return;
        if (!bookmarks.remove(url)) bookmarks.add(tab.title(), url);
        refreshControls();
    }

    void removeBookmark(String url) {
        if (bookmarks.remove(url)) refreshControls();
        showBookmarks();
    }

    void showBookmarks() {
        showBookmarks(true);
    }

    private void showBookmarks(boolean animate) {
        openSinglePanel();
        deck.showBookmarks(bookmarks.find(bookmarkFolder, bookmarkQuery, bookmarkSortByTitle),
                bookmarks.folders(), bookmarkFolder, bookmarkQuery, bookmarkSortByTitle, animate);
    }

    void showBookmarkFolder(String folder) {
        if (TextUtils.equals(bookmarkFolder, folder)) return;
        bookmarkFolder = folder;
        showBookmarks(false);
    }

    void searchBookmarks() {
        showTextDialog("搜索书签", "名称或网址", bookmarkQuery, "搜索", value -> {
            bookmarkQuery = value;
            showBookmarks();
            return null;
        });
    }

    void clearBookmarkSearch() {
        bookmarkQuery = "";
        showBookmarks();
    }

    void toggleBookmarkSort() {
        bookmarkSortByTitle = !bookmarkSortByTitle;
        showBookmarks();
    }

    void editBookmarkFolder(String folder) {
        showTextDialog(folder == null ? "新建文件夹" : "重命名文件夹",
                "文件夹名称", folder == null ? "" : folder, "保存", value -> {
                    if (value.isEmpty()) return "请输入文件夹名称";
                    if (value.length() > 32) return "名称最多 32 个字符";
                    if (!bookmarks.saveFolder(folder, value)) return "请选择其他文件夹名称";
                    bookmarkFolder = value;
                    if (folder == null) bookmarkQuery = "";
                    showBookmarks();
                    return null;
                });
    }

    void deleteBookmarkFolder(String folder) {
        AlertDialog dialog = new AlertDialog.Builder(dialogContext())
                .setTitle("删除文件夹")
                .setMessage("「" + folder + "」中的书签将移到「未分类」。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, which) -> {
                    if (bookmarks.deleteFolder(folder)) bookmarkFolder = "";
                    showBookmarks();
                })
                .create();
        showDialog(dialog);
    }

    void editBookmark(BookmarkLibrary.Entry entry) {
        deck.showBookmarkEditor(entry, bookmarks.folders());
    }

    String saveBookmark(BookmarkLibrary.Entry entry, String title, String address, String folder) {
        String url = BookmarkLibrary.normalizeUrl(normalizeLinkPunctuation(address));
        if (url == null) return "请输入有效的 HTTP 或 HTTPS 网址";
        if (!bookmarks.update(entry.url(), title, url, folder)) return "这个网址已有书签";
        refreshControls();
        showBookmarks();
        return null;
    }

    private void showTextDialog(String title, String hint, String initialValue,
                                String action, Function<String, String> submit) {
        EditText input = bookmarkField(hint, initialValue, InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.selectAll();
        LinearLayout form = bookmarkForm();
        form.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(dialogContext())
                .setTitle(title)
                .setView(form)
                .setNegativeButton("取消", null)
                .setPositiveButton(action, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            Runnable apply = () -> {
                String error = submit.apply(input.getText().toString().trim());
                if (error == null) dialog.dismiss();
                else input.setError(error);
            };
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> apply.run());
            input.setOnEditorActionListener((view, id, event) -> {
                if (id != EditorInfo.IME_ACTION_DONE) return false;
                apply.run();
                return true;
            });
        });
        input.requestFocus();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        showDialog(dialog);
    }

    private Context dialogContext() {
        if (floating && floatingWindowContext != null) {
            return new ContextThemeWrapper(floatingWindowContext,
                    android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
        }
        return this;
    }

    private void showDialog(AlertDialog dialog) {
        if (floating && floatingWindowContext != null) {
            dialog.getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        }
        dialog.show();
    }

    private EditText bookmarkField(String hint, String value, int inputType) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setHint(hint);
        input.setContentDescription(hint);
        input.setText(value);
        return input;
    }

    private LinearLayout bookmarkForm() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = BrowserDeck.dp(this, 20);
        form.setPadding(padding, 0, padding, 0);
        return form;
    }

    private void backAction() {
        if (deck.dismissPanel()) return;
        if (deck.blurAddress()) return;
        if (data.singleScreen() && singleControlsOpen) {
            hideSingleControls();
            return;
        }
        if (!currentTab().home) goBack();
        else {
            if (floating) exitFloatingMode(false);
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        backAction();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return handleGamepad(event) || super.dispatchKeyEvent(event);
    }

    private boolean handleGamepad(KeyEvent event) {
        if (!event.isFromSource(InputDevice.SOURCE_GAMEPAD)
                && !event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN || currentTab() == null) return false;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BUTTON_L1:
                if (event.getRepeatCount() == 0) goBack();
                return true;
            case KeyEvent.KEYCODE_BUTTON_R1:
                if (event.getRepeatCount() == 0) goForward();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_UP:
                if (currentTab().home) return false;
                int distance = BrowserDeck.dp(this, 48);
                currentTab().web.scrollBy(0, event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN
                        ? distance : -distance);
                return true;
            default:
                return false;
        }
    }
}
