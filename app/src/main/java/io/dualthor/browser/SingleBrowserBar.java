package io.dualthor.browser;

import android.content.res.ColorStateList;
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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class SingleBrowserBar extends LinearLayout {
    private final EditText address;
    private final ImageButton back;
    private final ImageButton forward;
    private final ImageButton reload;
    private final ImageButton floatButton;
    private final Drawable floatNormalFace;
    private final Drawable floatActiveFace;
    private final Button tabs;
    private final Runnable showAddressKeyboard = this::showAddressKeyboard;
    private String currentAddress = "";
    private boolean addressKeyboardRequested;
    private boolean floating;

    SingleBrowserBar(BrowserActivity browser) {
        super(browser);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(4), 0, dp(4), 0);
        setBackground(BrowserDeck.statusRail(browser));
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);

        back = addIcon(R.drawable.ic_single_back, "后退", ignored -> browser.goBack());
        forward = addIcon(R.drawable.ic_single_forward, "前进", ignored -> browser.goForward());
        reload = addIcon(R.drawable.ic_single_reload, "刷新", ignored -> browser.reload());
        addIcon(R.drawable.ic_home, "主页", ignored -> browser.goHome());

        address = new EditText(browser);
        address.setHint("输入网址或搜索词");
        address.setContentDescription("地址栏");
        address.setSingleLine(true);
        address.setTextSize(14);
        address.setTextColor(0xff252a2f);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setSelectAllOnFocus(true);
        StateListDrawable addressBackground = new StateListDrawable();
        addressBackground.addState(new int[]{android.R.attr.state_focused},
                insetFace(8, 0xff9caec2, 0xfff0f5f9, 0xffffffff));
        addressBackground.addState(new int[]{},
                insetFace(8, 0xffcdd4da, 0xffeef1f4, 0xfffcfdfe));
        address.setBackground(addressBackground);
        address.setPadding(dp(11), 0, dp(11), 0);
        address.setCompoundDrawablePadding(dp(6));
        address.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_address, 0, 0, 0);
        LayoutParams inputParams = new LayoutParams(0, -1, 1);
        inputParams.setMarginStart(dp(3));
        inputParams.setMarginEnd(dp(3));
        addView(address, inputParams);
        address.setOnClickListener(view -> {
            if (address.requestFocus()) {
                addressKeyboardRequested = true;
                post(showAddressKeyboard);
            }
        });
        address.setOnFocusChangeListener((view, focused) -> {
            if (!focused) {
                cancelAddressKeyboardRequest();
                if (!TextUtils.equals(currentAddress, address.getText())) address.setText(currentAddress);
            }
        });
        address.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getAction() == KeyEvent.ACTION_UP
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                String input = address.getText().toString();
                blurAddress();
                browser.open(input);
                return true;
            }
            return false;
        });

        floatNormalFace = feedback(buttonFace());
        floatActiveFace = feedback(insetFace(9, 0xff86a9d8, 0xffe6f1ff, 0xffd2e4fa));
        floatButton = addIcon(R.drawable.ic_float_window, "悬浮模式", ignored -> browser.toggleFloating());
        floatButton.setBackground(floatNormalFace);
        floatButton.setOnLongClickListener(view -> {
            blurAddress();
            browser.collapseToBall();
            return true;
        });

        tabs = new Button(browser);
        tabs.setTextColor(0xff43367f);
        tabs.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        tabs.setTypeface(Typeface.DEFAULT_BOLD);
        tabs.setIncludeFontPadding(false);
        tabs.setSingleLine(true);
        tabs.setGravity(Gravity.CENTER);
        LayerDrawable tabFace = new LayerDrawable(new Drawable[]{
                buttonFace(),
                getResources().getDrawable(R.drawable.ic_single_tabs, browser.getTheme())
        });
        tabFace.setLayerSize(1, dp(26), dp(26));
        tabFace.setLayerGravity(1, Gravity.CENTER);
        tabs.setBackground(feedback(tabFace));
        tabs.setPadding(0, dp(3), dp(2), 0);
        addAction(tabs, "标签页", ignored -> browser.showSingleTabs());
        addIcon(R.drawable.ic_new_tab, "新建标签", ignored -> browser.newTab());
        addIcon(R.drawable.ic_close_tab, "关闭当前标签", ignored -> browser.closeTab());
        addIcon(R.drawable.ic_files_more, "浏览器菜单", anchor -> showMenu(browser, anchor));
    }

    void update(String url, int tabCount, boolean hasPage, boolean canForward) {
        currentAddress = url;
        if (!address.hasFocus() && !TextUtils.equals(url, address.getText())) address.setText(url);
        setEnabled(back, hasPage);
        setEnabled(forward, canForward);
        setEnabled(reload, hasPage);
        tabs.setText(String.valueOf(tabCount));
        tabs.setContentDescription("标签页，已打开 " + tabCount + " 个");
    }

    void setFloating(boolean active) {
        if (floating == active) return;
        floating = active;
        String label = active ? "退出悬浮模式" : "悬浮模式";
        floatButton.setContentDescription(label);
        floatButton.setTooltipText(label);
        floatButton.setBackground(active ? floatActiveFace : floatNormalFace);
    }

    void blurAddress() {
        cancelAddressKeyboardRequest();
        if (!address.hasFocus()) return;
        getContext().getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(address.getWindowToken(), 0);
        requestFocus();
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

    private void showMenu(BrowserActivity browser, View anchor) {
        List<PearlMenu.Item> items = new ArrayList<>();
        String moveLabel = browser.singleScreenMoveLabel();
        if (moveLabel != null) {
            items.add(new PearlMenu.Item(moveLabel, R.drawable.ic_files_swap, false,
                    browser::moveSingleScreen));
        }
        items.add(new PearlMenu.Item("切换到双屏", R.drawable.ic_dual_screen, false,
                browser::toggleBrowsingMode));
        Collections.addAll(items,
                new PearlMenu.Item("收藏或移除当前页", R.drawable.ic_favorite, true, browser::toggleBookmark),
                new PearlMenu.Item("书签", R.drawable.ic_bookmarks, false, browser::showBookmarks),
                new PearlMenu.Item("历史", R.drawable.ic_history, false, browser::showHistory),
                new PearlMenu.Item("下载", R.drawable.ic_files_document, false, browser::showDownloads),
                new PearlMenu.Item("网页工具", R.drawable.ic_files_more, true, browser::showTools),
                new PearlMenu.Item("设置", R.drawable.ic_settings, false, browser::showSettings),
                new PearlMenu.Item("关闭", R.drawable.ic_close_tab, true, browser::closeBrowserWindow));
        PearlMenu.show(anchor, false, items);
    }

    private ImageButton addIcon(int res, String name, View.OnClickListener action) {
        ImageButton button = new ImageButton(getContext());
        button.setImageResource(res);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setBackground(feedback(buttonFace()));
        button.setPadding(0, 0, 0, 0);
        addAction(button, name, action);
        return button;
    }

    private InsetDrawable buttonFace() {
        return insetFace(9, 0xffc7cfd6, 0xffffffff, 0xffe7ebef);
    }

    private InsetDrawable insetFace(int radius, int outline, int top, int bottom) {
        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, bottom});
        face.setCornerRadius(dp(radius));
        face.setStroke(dp(1), outline);
        return new InsetDrawable(face, dp(2), dp(7), dp(2), dp(7));
    }

    private RippleDrawable feedback(Drawable face) {
        return new RippleDrawable(ColorStateList.valueOf(0x3155647b), face, null);
    }

    private void addAction(View button, String name, View.OnClickListener action) {
        button.setContentDescription(name);
        button.setTooltipText(name);
        button.setOnClickListener(view -> {
            blurAddress();
            action.onClick(view);
        });
        addView(button, new LayoutParams(dp(44), -1));
    }

    private static void setEnabled(ImageButton button, boolean enabled) {
        button.setEnabled(enabled);
        button.setImageAlpha(enabled ? 255 : 100);
    }

    private int dp(int value) {
        return BrowserDeck.dp(getContext(), value);
    }
}
