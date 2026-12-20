package io.dualthor.browser;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.app.DownloadManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

final class BrowserDeck extends FrameLayout {
    record TabPreview(String title, Bitmap image, boolean home) { }

    static final int ACCENT = 0xff515b66;
    private static final int INK = 0xff252a2f;
    private static final int MUTED = 0xff535d68;
    private static final int EDGE = 0xffcbd2d9;
    private static final int PAPER = 0xfffcfdfd;
    private static final int SHORTCUT_ICON_SIZE = 34;

    private final BrowserActivity browser;
    private final LinearLayout controls;
    private final LinearLayout tabs;
    private final TextView tabCount;
    private final EditText address;
    private final Runnable showAddressKeyboard = this::showAddressKeyboard;
    private boolean addressKeyboardRequested;
    private final ImageButton back;
    private final ImageButton forward;
    private final ImageButton reload;
    private final ImageButton zoomOut;
    private final ImageButton zoomIn;
    private final ImageButton star;
    private final ArrayList<PreviewCard> tabCards = new ArrayList<>();
    private String currentUrl = "";
    private List<TabPreview> tabPreviews = Collections.emptyList();
    private int activeIndex = -1;
    private View panel;
    private Runnable panelBack;
    private EditText findInput;
    private TextView findCount;
    private Button findPrevious;
    private Button findNext;
    private HorizontalScrollView bookmarkFolderStrip;

    BrowserDeck(Context context, BrowserActivity browser) {
        super(context);
        this.browser = browser;
        setClipChildren(false);
        setBackground(new PearlWallpaper(context, false));

        controls = column();
        ScrollView scroll = scroll(controls);
        scroll.setFillViewport(true);
        LinearLayout menu = new LinearLayout(context);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setClipChildren(false);
        menu.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addView(menu, new LayoutParams(-1, -1));

        LinearLayout header = row();
        View appIcon = new View(context);
        appIcon.setBackgroundResource(R.drawable.ic_launcher);
        header.addView(appIcon, new LinearLayout.LayoutParams(dp(context, 30), dp(context, 30)));
        TextView name = label("FluffyBrowser", 21, INK);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setSingleLine(true);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, -2, 1);
        nameParams.leftMargin = dp(context, 8);
        header.addView(name, nameParams);
        tabCount = label("", 12, MUTED);
        int chipInset = dp(context, 8);
        tabCount.setPadding(chipInset, dp(context, 3), chipInset, dp(context, 3));
        tabCount.setBackground(surface(0xb8ffffff, 0xaad7dce1, 12));
        header.addView(tabCount);
        ImageButton screenMode = iconKey(R.drawable.ic_single_screen, "切换到单屏浏览",
                browser::toggleBrowsingMode);
        screenMode.setBackground(keyBackground(false, 18));
        fixed(header, screenMode, 44, 44);
        Button settings = key("设置", null, false, browser::showSettings);
        settings.setBackground(keyBackground(false, 18));
        settings.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_settings, 0, 0, 0);
        settings.setCompoundDrawablePadding(dp(context, 3));
        fixed(header, settings, 83, 44);
        controls.addView(header);

        LinearLayout tabRow = row();
        HorizontalScrollView strip = new HorizontalScrollView(context);
        strip.setHorizontalScrollBarEnabled(false);
        tabs = new LinearLayout(context);
        tabs.setClipChildren(false);
        tabs.setClipToPadding(false);
        int previewInset = dp(context, 4);
        tabs.setPadding(previewInset, previewInset, previewInset, previewInset);
        strip.addView(tabs, new FrameLayout.LayoutParams(-2, -1));
        TextView galleryTitle = label("标签管理", 15, INK);
        galleryTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tabRow.addView(galleryTitle, new LinearLayout.LayoutParams(0, -2, 1));
        fixed(tabRow, iconKey(R.drawable.ic_new_tab, "新建标签", browser::newTab), 42, 44);
        fixed(tabRow, iconKey(R.drawable.ic_close_tab, "关闭当前标签", browser::closeTab), 42, 44);
        star = iconKey(R.drawable.ic_favorite, "收藏当前网页", browser::toggleBookmark);
        fixed(tabRow, star, 42, 44);
        Button tools = key("工具", null, false, browser::showTools);
        tools.setBackground(keyBackground(false, 16));
        fixed(tabRow, tools, 55, 44);
        address = new EditText(context);
        address.setHint("输入网址或搜索词");
        address.setContentDescription("地址栏");
        address.setSingleLine(true);
        address.setTextSize(15);
        address.setTextColor(INK);
        address.setHintTextColor(MUTED);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setSelectAllOnFocus(true);
        address.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        address.setPadding(dp(context, 14), 0, dp(context, 12), 0);
        address.setBackground(keyBackground(false, 22));
        address.setElevation(dp(context, 2));
        address.setCompoundDrawablePadding(dp(context, 9));
        address.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_address, 0, 0, 0);
        address.setOnClickListener(view -> {
            if (address.requestFocus()) {
                addressKeyboardRequested = true;
                post(showAddressKeyboard);
            }
        });
        address.setOnFocusChangeListener((view, focused) -> {
            if (!focused) {
                cancelAddressKeyboardRequest();
                address.setText(currentUrl);
            }
        });
        address.setOnEditorActionListener((view, action, event) -> {
            boolean enter = event != null && event.getAction() == KeyEvent.ACTION_UP
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (action != EditorInfo.IME_ACTION_GO && !enter) return false;
            String input = address.getText().toString();
            blurAddress();
            browser.open(input);
            return true;
        });
        addSection(controls, address, 9);
        addSection(controls, tabRow, 9);
        LinearLayout.LayoutParams galleryParams = new LinearLayout.LayoutParams(-1, dp(context, 115), 1);
        galleryParams.topMargin = dp(context, 6);
        galleryParams.bottomMargin = dp(context, 10);
        controls.addView(strip, galleryParams);

        LinearLayout shortcuts = row();
        applyCapsule(shortcuts);
        int wrapContent = LinearLayout.LayoutParams.WRAP_CONTENT;
        weighted(shortcuts, labeledKey(R.drawable.ic_bookmarks, "书签", browser::showBookmarks), wrapContent);
        weighted(shortcuts, labeledKey(R.drawable.ic_download, "下载", browser::showDownloads), wrapContent);
        weighted(shortcuts, labeledKey(R.drawable.ic_history, "历史", browser::showHistory), wrapContent);
        weighted(shortcuts, labeledKey(R.drawable.ic_home, "主页", browser::goHome), wrapContent);
        controls.addView(shortcuts, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout navigation = row();
        applyCapsule(navigation);
        back = navigationKey(R.drawable.ic_back, "后退", browser::goBack);
        forward = navigationKey(R.drawable.ic_forward, "前进", browser::goForward);
        reload = navigationKey(R.drawable.ic_reload, "刷新", browser::reload);
        segment(navigation, back);
        segment(navigation, forward);
        segment(navigation, reload);
        zoomOut = navigationKey(R.drawable.ic_zoom_out, "缩小网页", () -> browser.zoom(false));
        zoomIn = navigationKey(R.drawable.ic_zoom_in, "放大网页", () -> browser.zoom(true));
        segment(navigation, zoomOut);
        segment(navigation, zoomIn);
        LinearLayout.LayoutParams navigationParams = new LinearLayout.LayoutParams(-1, -2);
        navigationParams.setMargins(dp(context, 14), 0, dp(context, 14), dp(context, 14));
        menu.addView(navigation, navigationParams);
    }

    void update(String url, List<TabPreview> previews, int selected,
                boolean hasPage, boolean canForward, boolean bookmarked) {
        currentUrl = url;
        if (!address.hasFocus() && !TextUtils.equals(url, address.getText().toString())) {
            address.setText(url);
        }
        enableIcon(back, hasPage);
        enableIcon(forward, canForward);
        enableIcon(reload, hasPage);
        enableIcon(zoomOut, hasPage);
        enableIcon(zoomIn, hasPage);
        enableIcon(star, !url.isEmpty());
        boolean favorited = bookmarked && !url.isEmpty();
        if (star.isSelected() != favorited) {
            star.setSelected(favorited);
            star.setImageResource(favorited ? R.drawable.ic_favorited : R.drawable.ic_favorite);
            String favoriteLabel = favorited ? "已收藏，点按取消收藏" : "收藏当前网页";
            star.setContentDescription(favoriteLabel);
            star.setTooltipText(favoriteLabel);
        }
        if (selected == activeIndex && previews.equals(tabPreviews)) return;
        boolean reveal = selected != activeIndex || previews.size() != tabPreviews.size();
        activeIndex = selected;
        tabPreviews = previews;
        tabCount.setText(previews.size() + " 个标签");
        while (tabCards.size() > previews.size()) {
            int last = tabCards.size() - 1;
            tabs.removeView(tabCards.remove(last));
        }
        while (tabCards.size() < previews.size()) {
            PreviewCard card = new PreviewCard(tabCards.size());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(getContext(), 158), -1);
            params.rightMargin = dp(getContext(), 8);
            tabs.addView(card, params);
            tabCards.add(card);
        }
        for (int i = 0; i < previews.size(); i++) tabCards.get(i).bind(previews.get(i), i == selected);
        if (reveal) {
            PreviewCard selectedTab = tabCards.get(selected);
            selectedTab.post(() -> revealTab(selectedTab));
        }
    }

    private void revealTab(View tab) {
        if (tab.getParent() != tabs || !tab.isSelected()) return;
        HorizontalScrollView strip = (HorizontalScrollView) tabs.getParent();
        int current = strip.getScrollX();
        int destination = Math.min(tab.getLeft(), Math.max(current, tab.getRight() - strip.getWidth()));
        if (destination == current) return;
        if (ValueAnimator.areAnimatorsEnabled()) strip.smoothScrollTo(destination, 0);
        else strip.scrollTo(destination, 0);
    }

    private final class PreviewCard extends LinearLayout {
        private final ImageView image;
        private final TextView title;
        private TabPreview bound;

        PreviewCard(int index) {
            super(BrowserDeck.this.getContext());
            setOrientation(VERTICAL);
            setFocusable(true);
            setOnClickListener(ignored -> browser.selectTab(index));
            applyKeyMotion(this);
            StateListDrawable face = new StateListDrawable();
            if (ValueAnimator.areAnimatorsEnabled()) {
                face.setEnterFadeDuration(135);
                face.setExitFadeDuration(135);
            }
            face.addState(new int[]{android.R.attr.state_selected}, keyBackground(true, 13));
            face.addState(new int[]{}, keyBackground(false, 13));
            setBackground(face);
            setElevation(dp(getContext(), 2));
            int inset = dp(getContext(), 5);
            setPadding(inset, inset, inset, dp(getContext(), 3));

            image = new ImageView(getContext());
            image.setBackground(surface(0xfff7fafc, 0xffe0e7ed, 8));
            image.setClipToOutline(true);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(image, new LinearLayout.LayoutParams(-1, 0, 1));
            title = label("", 12, INK);
            title.setGravity(Gravity.CENTER_VERTICAL);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            title.setPadding(dp(getContext(), 4), 0, dp(getContext(), 4), 0);
            addView(title, new LinearLayout.LayoutParams(-1, dp(getContext(), 25)));
        }

        void bind(TabPreview preview, boolean current) {
            if (!preview.equals(bound)) {
                bound = preview;
                if (preview.image() == null) {
                    image.setScaleType(ImageView.ScaleType.CENTER);
                    image.setImageResource(preview.home() ? R.drawable.ic_launcher : R.drawable.ic_address);
                } else {
                    image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    image.setImageBitmap(preview.image());
                }
                title.setText(preview.title());
            }
            setSelected(current);
            title.setTypeface(Typeface.DEFAULT, current ? Typeface.BOLD : Typeface.NORMAL);
            setContentDescription((current ? "当前标签：" : "切换到标签：") + preview.title());
        }

        @Override
        public CharSequence getAccessibilityClassName() {
            return Button.class.getName();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && address != null
                && address.hasFocus() && !insideAddress(event)) {
            blurAddress();
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean insideAddress(MotionEvent event) {
        Rect bounds = new Rect();
        offsetDescendantRectToMyCoords(address, bounds);
        return bounds.contains((int) event.getX(), (int) event.getY());
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && addressKeyboardRequested) post(showAddressKeyboard);
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAddressKeyboardRequest();
        super.onDetachedFromWindow();
    }

    boolean blurAddress() {
        cancelAddressKeyboardRequest();
        if (!address.hasFocus()) return false;
        getContext().getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(address.getWindowToken(), 0);
        address.clearFocus();
        return true;
    }

    private void showAddressKeyboard() {
        if (!addressKeyboardRequested || !hasWindowFocus()) return;
        addressKeyboardRequested = false;
        if (!address.isShown() || !address.hasFocus()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = address.getWindowInsetsController();
            if (controller != null) {
                controller.show(WindowInsets.Type.ime());
                return;
            }
        }
        getContext().getSystemService(InputMethodManager.class)
                .showSoftInput(address, InputMethodManager.SHOW_IMPLICIT);
    }

    private void cancelAddressKeyboardRequest() {
        addressKeyboardRequested = false;
        removeCallbacks(showAddressKeyboard);
    }

    void showBookmarks(List<BookmarkLibrary.Entry> entries, List<String> folders, String activeFolder,
                       String query, boolean sortByTitle, boolean animate) {
        int previousScroll = !animate && bookmarkFolderStrip != null ? bookmarkFolderStrip.getScrollX() : 0;
        LinearLayout list = panelColumn("书签", this::leavePanel);
        HorizontalScrollView selector = new HorizontalScrollView(getContext());
        selector.setHorizontalScrollBarEnabled(false);
        LinearLayout choices = row();
        selector.addView(choices, new FrameLayout.LayoutParams(-2, -2));
        addFolderChoice(choices, "全部", null, activeFolder);
        addFolderChoice(choices, "未分类", "", activeFolder);
        for (String folder : folders) addFolderChoice(choices, folder, folder, activeFolder);
        addSection(list, selector, 8);

        LinearLayout tools = row();
        weighted(tools, key("搜索", null, false, browser::searchBookmarks), 44);
        weighted(tools, key(sortByTitle ? "按名称" : "按时间", "切换书签排序", false,
                browser::toggleBookmarkSort), 44);
        weighted(tools, key("新建文件夹", null, false, () -> browser.editBookmarkFolder(null)), 44);
        addSection(list, tools, 6);
        if (!query.isEmpty()) {
            LinearLayout activeSearch = row();
            TextView filter = label("搜索 · " + query, 14, MUTED);
            filter.setSingleLine(true);
            filter.setEllipsize(TextUtils.TruncateAt.END);
            activeSearch.addView(filter, new LinearLayout.LayoutParams(0, -2, 1));
            fixed(activeSearch, key("清除", "清除搜索", false, browser::clearBookmarkSearch), 66, 44);
            addSection(list, activeSearch, 6);
        }
        if (activeFolder != null && !activeFolder.isEmpty()) {
            LinearLayout folderActions = row();
            weighted(folderActions, key("重命名", "重命名文件夹", false,
                    () -> browser.editBookmarkFolder(activeFolder)), 44);
            weighted(folderActions, key("删除文件夹", null, false,
                    () -> browser.deleteBookmarkFolder(activeFolder)), 44);
            addSection(list, folderActions, 6);
        }

        addSection(list, label(entries.size() + " 个书签", 13, MUTED), 9);
        if (entries.isEmpty()) {
            String empty = !query.isEmpty() ? "没有匹配的书签"
                    : activeFolder == null ? "打开网页后，点标签管理旁的星形图标添加书签。" : "这个文件夹里还没有书签。";
            addSection(list, label(empty, 14, MUTED), 8);
        }
        for (BookmarkLibrary.Entry entry : entries) {
            LinearLayout item = row();
            LinearLayout details = new LinearLayout(getContext());
            details.setOrientation(LinearLayout.VERTICAL);
            int padding = dp(getContext(), 9);
            details.setPadding(padding, padding, padding, padding);
            details.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28515e69),
                    surface(PAPER, EDGE, 13), null));
            TextView title = label(entry.title(), 15, INK);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            TextView address = label(entry.url(), 12, MUTED);
            address.setSingleLine(true);
            address.setEllipsize(TextUtils.TruncateAt.END);
            details.addView(title);
            details.addView(address);
            details.setContentDescription(entry.title() + "，" + entry.url());
            details.setFocusable(true);
            details.setOnClickListener(view -> browser.open(entry.url()));
            item.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            fixed(item, key("编辑", "编辑书签 " + entry.title(), false,
                    () -> browser.editBookmark(entry)), 56, 44);
            fixed(item, key("移除", "移除书签 " + entry.title(), false,
                    () -> browser.removeBookmark(entry.url())), 56, 44);
            addSection(list, item, 6);
        }
        showPanel(list, this::leavePanel, animate);
        bookmarkFolderStrip = selector;
        if (!animate) selector.post(() -> selector.scrollTo(previousScroll, 0));
    }

    void showBookmarkEditor(BookmarkLibrary.Entry entry, List<String> folders) {
        LinearLayout editor = panelColumn("编辑书签", browser::showBookmarks);
        LinearLayout form = panelCard();
        EditText title = editorField(form, "书签名称", entry.title(), InputType.TYPE_CLASS_TEXT);
        EditText address = editorField(form, "网页网址", entry.url(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addSection(form, label("归属文件夹", 14, INK), 9);
        Button folder = panelLink(entry.folder().isEmpty() ? "未分类" : entry.folder(), () -> {});
        ArrayList<PearlMenu.Item> choices = new ArrayList<>();
        String[] selectedFolder = {entry.folder()};
        choices.add(new PearlMenu.Item("未分类", R.drawable.ic_files_folder, false, () -> {
            selectedFolder[0] = "";
            folder.setText("未分类");
        }));
        for (String name : folders) {
            choices.add(new PearlMenu.Item(name, R.drawable.ic_files_folder, false, () -> {
                selectedFolder[0] = name;
                folder.setText(name);
            }));
        }
        folder.setOnClickListener(view -> PearlMenu.show(view, false, choices));
        addSection(form, folder, 5);
        addSection(editor, form, 9);
        addSection(editor, key("保存", null, true, () -> {
            String error = browser.saveBookmark(entry, title.getText().toString(),
                    address.getText().toString(), selectedFolder[0]);
            if (error != null) address.setError(error);
        }), 9);
        showPanel(editor, browser::showBookmarks);
    }

    void showHomeEditor(String url, Function<String, String> save) {
        LinearLayout editor = panelColumn("设置主页", browser::showSettings);
        LinearLayout form = panelCard();
        EditText address = editorField(form, "主页网址", url,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addSection(form, label("留空使用内置起始页", 13, MUTED), 6);
        addSection(editor, form, 9);
        addSection(editor, key("保存", null, true, () -> {
            String error = save.apply(address.getText().toString().trim());
            if (error != null) address.setError(error);
        }), 9);
        showPanel(editor, browser::showSettings);
    }

    private EditText editorField(LinearLayout form, String fieldLabel, String value, int inputType) {
        addSection(form, label(fieldLabel, 14, INK), 7);
        EditText input = new EditText(getContext());
        input.setInputType(inputType);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setText(value);
        input.setTextColor(INK);
        input.setTextSize(15);
        input.setContentDescription(fieldLabel);
        input.setMinHeight(dp(getContext(), 44));
        input.setBackground(BrowserDeck.statusAction(getContext()));
        int padding = dp(getContext(), 11);
        input.setPadding(padding, 0, padding, 0);
        addSection(form, input, 5);
        return input;
    }

    private void addFolderChoice(LinearLayout choices, String label, String folder, String activeFolder) {
        boolean selected = TextUtils.equals(folder, activeFolder);
        Button choice = key(label, null, selected, () -> browser.showBookmarkFolder(folder));
        choice.setSelected(selected);
        choice.setMaxWidth(dp(getContext(), 150));
        choice.setBackground(keyBackground(selected, 18));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(getContext(), 44));
        params.rightMargin = dp(getContext(), 4);
        choices.addView(choice, params);
        if (selected) choice.post(() -> {
            if (choice.getParent() == choices && choices.getParent() instanceof HorizontalScrollView strip) {
                strip.scrollTo(choice.getLeft(), 0);
            }
        });
    }

    void showSettings(BrowserData.SearchEngine selectedEngine, boolean desktopSites,
                      boolean loadImages, boolean hasPage, boolean singleScreen,
                      String moveLabel, boolean systemBrowser) {
        LinearLayout settings = panelColumn("设置", this::leavePanel);

        LinearLayout browsing = panelCard();
        browsing.addView(cardTitle("浏览与屏幕"));
        browsing.addView(settingSwitch("单屏浏览", singleScreen, browser::setSingleScreen));
        if (singleScreen && moveLabel != null) {
            addSection(browsing, panelLink(moveLabel, browser::moveSingleScreen), 6);
        }
        addDivider(browsing, 4);
        browsing.addView(settingSwitch("请求桌面版网页", desktopSites, browser::setDesktopSites));
        addDivider(browsing, 4);
        browsing.addView(settingSwitch("加载网页图片", loadImages, browser::setLoadImages));

        LinearLayout search = panelCard();
        search.addView(cardTitle("搜索引擎"));
        LinearLayout firstEngines = row();
        LinearLayout secondEngines = row();
        ArrayList<Button> options = new ArrayList<>();
        for (BrowserData.SearchEngine engine : BrowserData.SearchEngine.values()) {
            Button option = key(engine.label, null, engine == selectedEngine, () -> {
                browser.setSearchEngine(engine);
                for (Button other : options) {
                    styleEngine(other, TextUtils.equals(other.getText(), engine.label));
                }
            });
            styleEngine(option, engine == selectedEngine);
            options.add(option);
            weighted(engine.ordinal() < 2 ? firstEngines : secondEngines, option, 44);
        }
        addSection(search, firstEngines, 6);
        addSection(search, secondEngines, 5);

        Button defaultBrowser = panelLink(systemBrowser ? "默认浏览器 · 已启用" : "设为系统默认浏览器",
                browser::requestSystemBrowser);
        Button homePage = panelLink("设置主页", browser::editHomePage);
        Button info = panelLink("页面信息", browser::showPageInfo);
        info.setEnabled(hasPage);

        if (widePanel()) {
            LinearLayout columns = new LinearLayout(getContext());
            columns.setOrientation(LinearLayout.HORIZONTAL);
            columns.setBaselineAligned(false);
            columns.setClipChildren(false);
            columns.setClipToPadding(false);
            LinearLayout left = new LinearLayout(getContext());
            left.setOrientation(LinearLayout.VERTICAL);
            LinearLayout right = new LinearLayout(getContext());
            right.setOrientation(LinearLayout.VERTICAL);
            addSection(left, browsing, 0);
            addSection(left, info, 9);
            addSection(right, search, 0);
            addSection(right, defaultBrowser, 9);
            addSection(right, homePage, 8);
            LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(0, -2, 1);
            leftParams.rightMargin = dp(getContext(), 6);
            columns.addView(left, leftParams);
            LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -2, 1);
            rightParams.leftMargin = dp(getContext(), 6);
            columns.addView(right, rightParams);
            LinearLayout.LayoutParams columnsParams = new LinearLayout.LayoutParams(-1, -2);
            columnsParams.topMargin = dp(getContext(), 9);
            settings.addView(columns, columnsParams);
        } else {
            addSection(settings, browsing, 9);
            addSection(settings, search, 9);
            addSection(settings, defaultBrowser, 8);
            addSection(settings, homePage, 8);
            addSection(settings, info, 8);
        }
        showPanel(settings);
    }

    private TextView cardTitle(String text) {
        TextView title = label(text, 14, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        int inset = dp(getContext(), 4);
        title.setPadding(inset, 0, inset, dp(getContext(), 2));
        return title;
    }

    private void addDivider(LinearLayout parent, int gap) {
        View divider = new View(getContext());
        divider.setBackgroundColor(0xffe5e9ed);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(getContext(), 1));
        params.topMargin = dp(getContext(), gap);
        params.bottomMargin = dp(getContext(), gap);
        parent.addView(divider, params);
    }

    private boolean widePanel() {
        int width = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        return width >= dp(getContext(), 700);
    }

    private void styleEngine(Button option, boolean selected) {
        option.setSelected(selected);
        option.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        option.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        option.setCompoundDrawablePadding(dp(getContext(), 6));
        option.setCompoundDrawablesRelativeWithIntrinsicBounds(
                selected ? R.drawable.ic_choice_selected : R.drawable.ic_choice, 0, 0, 0);
        option.setBackground(keyBackground(selected, 12));
    }

    private Switch settingSwitch(String text, boolean enabled, java.util.function.Consumer<Boolean> change) {
        Switch toggle = new Switch(getContext());
        toggle.setText(text);
        toggle.setTextSize(15);
        toggle.setTextColor(INK);
        toggle.setChecked(enabled);
        toggle.setMinHeight(dp(getContext(), 44));
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setPadding(dp(getContext(), 4), 0, dp(getContext(), 4), 0);
        toggle.setSplitTrack(false);
        toggle.setSwitchMinWidth(dp(getContext(), 42));
        int thumbInset = dp(getContext(), 2);
        toggle.setThumbDrawable(new InsetDrawable(
                switchPart(20, 20, 0xffffffff, 0xffe4e9ee, 0xffc9d2db),
                0, thumbInset, 0, thumbInset));
        StateListDrawable track = new StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked},
                switchPart(42, 25, 0xff687681, 0xff43515d, 0xff475561));
        track.addState(new int[]{},
                switchPart(42, 25, 0xffedf0f3, 0xffd9e0e6, 0xffb8c2cc));
        toggle.setTrackDrawable(track);
        toggle.setOnCheckedChangeListener((button, checked) -> change.accept(checked));
        return toggle;
    }

    private GradientDrawable switchPart(int width, int height, int highlight, int base, int edge) {
        GradientDrawable shape = surface(base, edge, 18);
        shape.setColors(new int[]{highlight, base});
        shape.setSize(dp(getContext(), width), dp(getContext(), height));
        return shape;
    }

    void showHistory(List<String> urls) {
        LinearLayout history = panelColumn("最近访问", this::leavePanel);
        if (urls.isEmpty()) {
            addSection(history, label("暂无浏览记录", 14, MUTED), 14);
        } else {
            addSection(history, key("清空最近访问", null, false, this::confirmClearHistory), 10);
            for (String url : urls) addSection(history, pageLink(url), 6);
        }
        showPanel(history);
    }

    void showTools(boolean hasPage, boolean hasClosedTabs) {
        LinearLayout tools = panelColumn("浏览工具", this::leavePanel);
        Button find = panelLink("页内查找", browser::showPageFind);
        find.setEnabled(hasPage);
        addSection(tools, find, 9);
        Button closed = panelLink("最近关闭的标签", browser::showClosedTabs);
        closed.setEnabled(hasClosedTabs);
        addSection(tools, closed, 7);
        Button share = panelLink("分享当前网址", browser::sharePage);
        share.setEnabled(hasPage);
        addSection(tools, share, 7);
        showPanel(tools);
    }

    void showDownloads() {
        LinearLayout downloads = panelColumn("下载管理", this::leavePanel);
        LinearLayout rows = new LinearLayout(getContext());
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setClipChildren(false);
        addSection(downloads, rows, 6);
        showPanel(downloads);
        rows.post(new Runnable() {
            private List<BrowserDownloads.Entry> displayed;

            @Override
            public void run() {
                if (!rows.isAttachedToWindow()) return;
                List<BrowserDownloads.Entry> entries = browser.downloads();
                if (!entries.equals(displayed)) {
                    displayed = entries;
                    rows.removeAllViews();
                    if (entries.isEmpty()) addSection(rows, label("暂无下载", 14, MUTED), 6);
                    for (BrowserDownloads.Entry entry : entries) addDownloadRow(rows, entry);
                }
                if (entries.stream().anyMatch(BrowserDownloads.Entry::active)) {
                    rows.postDelayed(this, 1000);
                }
            }
        });
    }

    private void addDownloadRow(LinearLayout rows, BrowserDownloads.Entry entry) {
        LinearLayout item = row();
        LinearLayout details = panelCard();
        TextView name = label(entry.name(), 15, INK);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(name);
        String status = switch (entry.status()) {
            case DownloadManager.STATUS_SUCCESSFUL -> "下载完成";
            case DownloadManager.STATUS_RUNNING -> "下载中";
            case DownloadManager.STATUS_PAUSED -> "已暂停";
            case DownloadManager.STATUS_FAILED -> "下载失败";
            default -> "等待下载";
        };
        if (entry.bytes() > 0) {
            status += " · " + Formatter.formatShortFileSize(getContext(), entry.bytes());
            if (entry.active() && entry.total() > 0) {
                status += " / " + Formatter.formatShortFileSize(getContext(), entry.total());
            }
        }
        addSection(details, label(status, 13, MUTED), 4);
        item.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
        if (entry.status() == DownloadManager.STATUS_SUCCESSFUL) {
            fixed(item, key("打开", "打开 " + entry.name(), false,
                    () -> browser.openDownload(entry.id())), 60, 44);
        } else if (entry.active()) {
            fixed(item, key("取消", "取消下载 " + entry.name(), false,
                    () -> browser.cancelDownload(entry.id())), 60, 44);
        }
        addSection(rows, item, 6);
    }

    void showPageFind() {
        LinearLayout find = panelColumn("页内查找", browser::showTools);
        LinearLayout search = panelCard();
        LinearLayout query = row();
        EditText input = new EditText(getContext());
        input.setSingleLine(true);
        input.setHint("输入要查找的文字");
        input.setTextSize(15);
        input.setTextColor(INK);
        input.setPadding(dp(getContext(), 10), 0, dp(getContext(), 8), 0);
        input.setBackground(surface(PAPER, EDGE, 12));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        Runnable submit = () -> {
            getContext().getSystemService(InputMethodManager.class)
                    .hideSoftInputFromWindow(input.getWindowToken(), 0);
            browser.runPageFind(input.getText().toString().trim());
        };
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            submit.run();
            return true;
        });
        query.addView(input, new LinearLayout.LayoutParams(0, dp(getContext(), 45), 1));
        fixed(query, key("查找", null, true, submit), 60, 45);
        search.addView(query);
        TextView count = label("在上屏网页中查找", 14, MUTED);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addSection(search, count, 10);
        LinearLayout navigation = row();
        Button previous = key("上一个", null, false, () -> browser.stepPageFind(false));
        Button next = key("下一个", null, false, () -> browser.stepPageFind(true));
        previous.setEnabled(false);
        next.setEnabled(false);
        weighted(navigation, previous, 44);
        weighted(navigation, next, 44);
        addSection(search, navigation, 9);
        addSection(find, search, 9);
        showPanel(find, browser::showTools);
        findInput = input;
        findCount = count;
        findPrevious = previous;
        findNext = next;
    }

    void setPageFindQuery(String query) {
        if (findInput == null) return;
        findCount.setText(query.isEmpty() ? "在上屏网页中查找" : "正在查找…");
        findPrevious.setEnabled(false);
        findNext.setEnabled(false);
    }

    void updatePageFind(int ordinal, int matches, boolean complete) {
        if (findCount == null) return;
        if (!complete) return;
        findCount.setText(matches == 0 ? "没有匹配结果" : (ordinal + 1) + " / " + matches + " 处匹配");
        findPrevious.setEnabled(matches > 1);
        findNext.setEnabled(matches > 1);
    }

    void showClosedTabs(List<String> urls) {
        LinearLayout closed = panelColumn("最近关闭的标签", browser::showTools);
        if (urls.isEmpty()) addSection(closed, label("暂无已关闭的网页", 14, MUTED), 12);
        for (String url : urls) {
            Button item = panelLink(url, () -> browser.restoreClosedTab(url));
            item.setContentDescription("重新打开 " + url);
            addSection(closed, item, 6);
        }
        showPanel(closed, browser::showTools);
    }

    void showTabOverview() {
        LinearLayout overview = panelColumn("标签页", this::leavePanel);
        LinearLayout actions = row();
        weighted(actions, key("新建标签", null, true, browser::newTab), 44);
        weighted(actions, key("关闭当前标签", null, false, () -> {
            browser.closeTab();
            browser.showSingleTabs();
        }), 44);
        addSection(overview, actions, 8);
        HorizontalScrollView strip = new HorizontalScrollView(getContext());
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout cards = new LinearLayout(getContext());
        cards.setClipChildren(false);
        cards.setClipToPadding(false);
        int previewInset = dp(getContext(), 4);
        cards.setPadding(previewInset, previewInset, previewInset, previewInset);
        strip.addView(cards, new FrameLayout.LayoutParams(-2, -1));
        for (int i = 0; i < tabPreviews.size(); i++) {
            PreviewCard card = new PreviewCard(i);
            card.bind(tabPreviews.get(i), i == activeIndex);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(getContext(), 166), -1);
            params.rightMargin = dp(getContext(), 8);
            cards.addView(card, params);
        }
        LinearLayout.LayoutParams previews = new LinearLayout.LayoutParams(-1, dp(getContext(), 128));
        previews.topMargin = dp(getContext(), 10);
        overview.addView(strip, previews);
        showPanel(overview);
        if (activeIndex >= 0 && activeIndex < cards.getChildCount()) {
            View active = cards.getChildAt(activeIndex);
            strip.post(() -> strip.scrollTo(Math.max(0, active.getRight() - strip.getWidth()), 0));
        }
    }

    private void confirmClearHistory() {
        LinearLayout confirm = panelColumn("清空最近访问", browser::showHistory);
        addSection(confirm, label("清除这台设备上的最近访问记录。", 15, MUTED), 15);
        addSection(confirm, key("清空记录", null, true, browser::clearHistory), 12);
        showPanel(confirm, browser::showHistory);
    }

    void showPageInfo(String title, String url, String scheme) {
        LinearLayout info = panelColumn("页面信息", browser::showSettings);
        LinearLayout details = panelCard();
        TextView name = label(title, 17, INK);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        details.addView(name);
        addSection(details, label(url, 14, MUTED), 6);
        addSection(details, label("地址协议 · " + scheme.toUpperCase(java.util.Locale.ROOT), 13, MUTED), 6);
        addSection(info, details, 9);
        addSection(info, key("复制地址", null, true, () -> browser.copyAddress(url)), 8);
        showPanel(info, browser::showSettings);
    }

    private Button pageLink(String url) {
        return panelLink(url, () -> browser.open(url));
    }

    private Button panelLink(String text, Runnable action) {
        Button item = key(text, null, false, action);
        item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        item.setBackground(keyBackground(false, 13));
        item.setCompoundDrawablePadding(dp(getContext(), 8));
        item.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_row_next, 0);
        return item;
    }

    private LinearLayout panelCard() {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        int inset = dp(getContext(), 9);
        card.setPadding(inset, inset, inset, inset);
        GradientDrawable glass = surface(PAPER, 0xffdbe4ea, 17);
        glass.setColors(new int[]{0xffffffff, 0xfff8fafc, 0xffedf2f6});
        card.setBackground(glass);
        card.setElevation(dp(getContext(), 2));
        return card;
    }

    private LinearLayout panelColumn(String title, Runnable backAction) {
        LinearLayout panel = column();
        LinearLayout header = row();
        TextView name = label(title, 22, INK);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = key("‹  返回", "返回", false, backAction);
        back.setBackground(keyBackground(false, 22));
        fixed(header, back, 74, 44);
        panel.addView(header);
        return panel;
    }

    private void showPanel(LinearLayout content) {
        showPanel(content, this::leavePanel);
    }

    private void leavePanel() {
        if (browser.isSingleScreen()) browser.hideSingleControls();
        else showControls();
    }

    private void showPanel(LinearLayout content, Runnable backAction) {
        showPanel(content, backAction, true);
    }

    private void showPanel(LinearLayout content, Runnable backAction, boolean animate) {
        blurAddress();
        removePanel();
        getChildAt(0).animate().cancel();
        getChildAt(0).setVisibility(GONE);
        ScrollView scroll = scroll(content);
        scroll.setFillViewport(true);
        panel = scroll;
        panelBack = backAction;
        addView(panel, new LayoutParams(-1, -1));
        if (animate) animateArrival(panel, dp(getContext(), 12));
    }

    boolean dismissPanel() {
        if (panel == null) return false;
        panelBack.run();
        return true;
    }

    void showControls() {
        blurAddress();
        boolean wasCovered = panel != null;
        removePanel();
        View menu = getChildAt(0);
        menu.setVisibility(VISIBLE);
        if (wasCovered) animateArrival(menu, -dp(getContext(), 7));
    }

    private void removePanel() {
        if (panel != null) {
            bookmarkFolderStrip = null;
            if (panel.findFocus() instanceof EditText input && input != findInput) {
                getContext().getSystemService(InputMethodManager.class)
                        .hideSoftInputFromWindow(input.getWindowToken(), 0);
            }
            if (findCount != null) {
                getContext().getSystemService(InputMethodManager.class)
                        .hideSoftInputFromWindow(findInput.getWindowToken(), 0);
                findInput = null;
                findCount = null;
                findPrevious = null;
                findNext = null;
                browser.endPageFind();
            }
            panel.animate().cancel();
            removeView(panel);
            panel = null;
            panelBack = null;
        }
    }

    private static void animateArrival(View view, float offset) {
        view.animate().cancel();
        view.setAlpha(1);
        view.setTranslationY(0);
        view.setScaleX(1);
        view.setScaleY(1);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        view.setAlpha(0.78f);
        view.setTranslationY(offset);
        view.setScaleX(0.985f);
        view.setScaleY(0.985f);
        view.animate().alpha(1).translationY(0).scaleX(1).scaleY(1)
                .setDuration(185).setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    static View createHome(Context context, boolean singleScreen) {
        FrameLayout home = new FrameLayout(context);
        home.setBackground(new PearlWallpaper(context, true));

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        int inset = dp(context, 24);
        card.setPadding(inset, inset, inset, inset);
        GradientDrawable pearl = surface(context, PAPER, 0xffe1e6e9, 24);
        pearl.setColors(new int[]{0xfbffffff, 0xedf3f5f7, 0xf6ffffff});
        card.setBackground(pearl);
        card.setElevation(dp(context, 5));
        View logo = new View(context);
        logo.setBackgroundResource(io.dualthor.browser.R.drawable.ic_launcher);
        card.addView(logo, new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)));
        TextView title = new TextView(context);
        title.setText(R.string.app_name);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(INK);
        title.setTextSize(25);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(0, dp(context, 10), 0, 0);
        card.addView(title, new LinearLayout.LayoutParams(-2, -2));
        TextView description = new TextView(context);
        description.setText(singleScreen ? "在地址栏输入网址或搜索词" : "从控制面板输入网址或搜索词");
        description.setGravity(Gravity.CENTER);
        description.setTextColor(MUTED);
        description.setTextSize(13);
        description.setPadding(0, dp(context, 4), 0, 0);
        card.addView(description, new LinearLayout.LayoutParams(-2, -2));
        LayoutParams cardParams = new LayoutParams(-2, -2, Gravity.CENTER);
        cardParams.setMargins(dp(context, 12), 0, dp(context, 12), 0);
        home.addView(card, cardParams);
        animateArrival(card, dp(context, 5));
        return home;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        int padding = dp(getContext(), 14);
        column.setPadding(padding, padding, padding, padding);
        return column;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        return row;
    }

    private ScrollView scroll(View content) {
        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private TextView label(String text, int size, int color) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }

    private Button key(String text, String description, boolean primary, Runnable action) {
        Button button = new Button(getContext());
        button.setText(text);
        button.setContentDescription(description);
        button.setTextSize(14);
        if (primary) button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setAllCaps(false);
        button.setSingleLine();
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(getContext(), 8), 0, dp(getContext(), 8), 0);
        applyKeyMotion(button);
        button.setTextColor(new ColorStateList(new int[][]{
                new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xff626d76, INK}));
        button.setBackground(keyBackground(primary, 7));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private void applyKeyMotion(View button) {
        button.setStateListAnimator(null);
        if (ValueAnimator.areAnimatorsEnabled()) {
            StateListAnimator motion = new StateListAnimator();
            motion.addState(new int[]{android.R.attr.state_pressed, android.R.attr.state_enabled},
                    keyMotion(button, 0.965f, dp(getContext(), 1), true));
            motion.addState(new int[]{}, keyMotion(button, 1, 0, false));
            button.setStateListAnimator(motion);
        }
    }

    private AnimatorSet keyMotion(View key, float scale, float offset, boolean pressed) {
        AnimatorSet animation = new AnimatorSet();
        animation.playTogether(ObjectAnimator.ofFloat(key, View.SCALE_X, scale),
                ObjectAnimator.ofFloat(key, View.SCALE_Y, scale),
                ObjectAnimator.ofFloat(key, View.TRANSLATION_Y, offset));
        animation.setDuration(pressed ? 60 : 170);
        animation.setInterpolator(pressed ? new DecelerateInterpolator() : new OvershootInterpolator(0.8f));
        return animation;
    }

    private ImageButton navigationKey(int icon, String description, Runnable action) {
        ImageButton button = iconKey(icon, description, action);
        button.setBackground(capsuleKey());
        return button;
    }

    private ImageButton iconKey(int icon, String description, Runnable action) {
        ImageButton button = new ImageButton(getContext());
        button.setImageResource(icon);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int inset = dp(getContext(), 8);
        button.setPadding(inset, inset, inset, inset);
        button.setContentDescription(description);
        button.setTooltipText(description);
        button.setBackground(keyBackground(false, 7));
        applyKeyMotion(button);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private static void enableIcon(ImageButton button, boolean enabled) {
        button.setEnabled(enabled);
        button.setImageAlpha(enabled ? 255 : 110);
    }

    private Button labeledKey(int icon, String text, Runnable action) {
        Button button = key(text, null, false, action);
        button.setBackground(capsuleKey());
        button.setGravity(Gravity.CENTER);
        button.setTextSize(14);
        button.setSingleLine(false);
        button.setMaxLines(2);
        button.setMinHeight(dp(getContext(), 64));
        int padding = dp(getContext(), 5);
        button.setPadding(padding, padding, padding, padding);
        button.setCompoundDrawablePadding(dp(getContext(), 4));
        setLabelIcon(button, icon);
        return button;
    }

    private void setLabelIcon(Button button, int resource) {
        Drawable icon = statefulIcon(resource, SHORTCUT_ICON_SIZE);
        int size = dp(getContext(), SHORTCUT_ICON_SIZE);
        icon.setBounds(0, 0, size, size);
        button.setCompoundDrawablesRelative(null, icon, null, null);
    }

    private Drawable statefulIcon(int resource, int size) {
        Drawable dimmed = sizedIcon(resource, size);
        dimmed.setAlpha(110);
        StateListDrawable icon = new StateListDrawable();
        icon.addState(new int[]{-android.R.attr.state_enabled}, dimmed);
        icon.addState(new int[]{}, sizedIcon(resource, size));
        return icon;
    }

    private Drawable sizedIcon(int resource, int size) {
        Drawable glyph = getContext().getDrawable(resource).mutate();
        LayerDrawable icon = new LayerDrawable(new Drawable[]{glyph});
        int pixels = dp(getContext(), size);
        icon.setLayerSize(0, pixels, pixels);
        return icon;
    }

    private void applyCapsule(LinearLayout rail) {
        GradientDrawable shell = surface(0xb0e9edf0, 0xa6ffffff, 48);
        shell.setColors(new int[]{0xf8ffffff, 0xbbdfe5ea, 0xeafbfcfd});
        GradientDrawable glaze = surface(0xc9f5f7f8, 0xaaffffff, 47);
        glaze.setColors(new int[]{0xe8fcfdfe, 0x9bdfe5ea, 0xeaf7f9fa});
        LayerDrawable capsule = new LayerDrawable(new Drawable[]{shell, glaze});
        int edge = dp(getContext(), 2);
        capsule.setLayerInset(1, edge, edge, edge, edge);
        rail.setBackground(capsule);
        rail.setPadding(dp(getContext(), 9), edge, dp(getContext(), 9), edge);
        rail.setElevation(dp(getContext(), 2));
    }

    private Drawable capsuleKey() {
        return new RippleDrawable(ColorStateList.valueOf(0x28515e69), null,
                surface(0xffffffff, 0xffffffff, 26));
    }

    private StateListDrawable keyBackground(boolean primary, int radius) {
        StateListDrawable state = new StateListDrawable();
        state.addState(new int[]{-android.R.attr.state_enabled},
                keyFace(false, radius, 0xffc9d0d7, new int[]{0xfff3f5f6, 0xffe6eaed}));
        state.addState(new int[]{android.R.attr.state_pressed},
                keyFace(primary, radius, 0xff8a959e,
                        primary ? new int[]{0xffd0d7de, 0xfff1f3f5}
                                : new int[]{0xffdde3e8, 0xfff5f7f8}));
        int[] face = primary ? new int[]{0xfffafbfc, 0xffe7edf1, 0xffd6dfe7}
                : new int[]{0xffffffff, 0xfff8fafb, 0xffedf1f4};
        state.addState(new int[]{android.R.attr.state_focused},
                keyFace(primary, radius, 0xff74828e, face));
        state.addState(new int[]{}, keyFace(primary, radius, primary ? 0xff8794a0 : EDGE, face));
        return state;
    }

    private LayerDrawable keyFace(boolean primary, int radius, int outline, int[] colors) {
        GradientDrawable rim = surface(primary ? 0xff9daab4 : 0xffd8dfe4, outline, radius);
        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        face.setCornerRadius(dp(getContext(), radius - 1));
        LayerDrawable cap = new LayerDrawable(new GradientDrawable[]{rim, face});
        int inset = dp(getContext(), 1);
        cap.setLayerInset(1, inset, inset, inset, dp(getContext(), 2));
        return cap;
    }

    static GradientDrawable statusRail(Context context) {
        GradientDrawable rail = surface(context, PAPER, 0xffdde2e6, 0);
        rail.setColors(new int[]{0xfffeffff, 0xfff7f9fa, 0xfff0f3f5});
        return rail;
    }

    static Drawable statusAction(Context context) {
        GradientDrawable face = surface(context, PAPER, EDGE, 14);
        face.setColors(new int[]{0xffffffff, 0xffedf1f4});
        return new RippleDrawable(ColorStateList.valueOf(0x28515e69), face, null);
    }

    static Drawable fileWallpaper(Context context) {
        return new PearlWallpaper(context, false);
    }

    private static final class PearlWallpaper extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arc = new Path();
        private final boolean upper;
        private final int dotStep;
        private final float dotRadius;
        private Shader base;
        private Shader rimShade;
        private Shader reflection;
        private int alpha = 255;

        PearlWallpaper(Context context, boolean upper) {
            this.upper = upper;
            dotStep = dp(context, 13);
            dotRadius = dp(context, 1) * 0.75f;
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            float w = Math.max(1, bounds.width());
            float h = Math.max(1, bounds.height());
            float span = Math.max(w, h);
            base = new LinearGradient(0, 0, w, h, upper
                    ? new int[]{0xfffbfcfd, 0xfff1f4f6, 0xffe8edf1, 0xfffbfcfd}
                    : new int[]{0xfffdfefe, 0xfff4f6f8, 0xffeaf0f3, 0xfffbfdfe},
                    null, Shader.TileMode.CLAMP);
            rimShade = new RadialGradient(w * 0.94f, h * 0.14f, span * 0.76f,
                    0x63c4cdd5, 0x00c4cdd5, Shader.TileMode.CLAMP);
            reflection = new RadialGradient(w * 0.13f, h * 0.9f, span * 0.67f,
                    0xe8ffffff, 0x00ffffff, Shader.TileMode.CLAMP);
            arc.reset();
            arc.moveTo(-w * 0.05f, h * 0.7f);
            arc.cubicTo(w * 0.23f, h * 0.15f, w * 0.62f, h * 1.08f, w * 1.08f, h * 0.34f);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            canvas.clipRect(0, 0, b.width(), b.height());
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(alpha);
            paint.setShader(base);
            canvas.drawRect(0, 0, b.width(), b.height(), paint);
            paint.setShader(rimShade);
            canvas.drawRect(0, 0, b.width(), b.height(), paint);
            paint.setShader(reflection);
            canvas.drawRect(0, 0, b.width(), b.height(), paint);
            paint.setShader(null);
            paint.setColor(0x55ffffff);
            paint.setAlpha(85 * alpha / 255);
            for (int y = dotStep / 2; y < b.height(); y += dotStep) {
                for (int x = dotStep / 2; x < b.width(); x += dotStep) {
                    canvas.drawCircle(x, y, dotRadius, paint);
                }
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, dotRadius * 2));
            paint.setAlpha(135 * alpha / 255);
            canvas.drawPath(arc, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private void segment(LinearLayout rail, View button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(getContext(), 45), 1);
        if (rail.getChildCount() > 0) params.leftMargin = dp(getContext(), 1);
        rail.addView(button, params);
    }

    private void addSection(LinearLayout parent, View child, int gap) {
        int height = child instanceof Button || child instanceof EditText ? dp(getContext(), 45) : -2;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = dp(getContext(), gap);
        parent.addView(child, params);
    }

    private void fixed(LinearLayout parent, View child, int width, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(getContext(), width), dp(getContext(), height));
        params.leftMargin = dp(getContext(), 4);
        parent.addView(child, params);
    }

    private void weighted(LinearLayout parent, View child, int height) {
        int layoutHeight = height >= 0 ? dp(getContext(), height) : height;
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, layoutHeight, 1);
        if (parent.getChildCount() > 0) params.leftMargin = dp(getContext(), 4);
        parent.addView(child, params);
    }

    private GradientDrawable surface(int color, int border, int radius) {
        return surface(getContext(), color, border, radius);
    }

    private static GradientDrawable surface(Context context, int color, int border, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radius));
        shape.setStroke(dp(context, 1), border);
        return shape;
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
