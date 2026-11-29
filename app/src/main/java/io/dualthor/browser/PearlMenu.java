package io.dualthor.browser;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

final class PearlMenu {
    record Item(String label, int icon, boolean startsGroup, Runnable action) { }

    private PearlMenu() { }

    static void show(View anchor, boolean dark, List<Item> items) {
        Context context = anchor.getContext();
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(context, 7);
        rows.setPadding(padding, padding, padding, padding);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        PopupWindow popup = new PopupWindow(scroll, -2, -2, true);
        popup.setOutsideTouchable(true);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setElevation(dp(context, 10));
        popup.setBackgroundDrawable(surface(context, 19, dark ? 0xff555f6a : 0xffe2e8ed,
                dark ? new int[]{0xff2f3740, 0xff222930} : new int[]{0xffffffff, 0xfff2f6f9}));
        for (Item item : items) {
            if (item.startsGroup() && rows.getChildCount() > 0) {
                View divider = new View(context);
                divider.setBackgroundColor(dark ? 0xff46515b : 0xffe0e8ee);
                LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, dp(context, 1));
                line.setMargins(dp(context, 7), dp(context, 4), dp(context, 7), dp(context, 4));
                rows.addView(divider, line);
            }
            rows.addView(row(context, popup, item, dark), new LinearLayout.LayoutParams(-1, -2));
        }

        int inset = dp(context, 8);
        int width = Math.min(dp(context, 265), Math.max(1, anchor.getRootView().getWidth() - inset * 2));
        int drop = dp(context, 6);
        rows.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int room = Math.max(1, popup.getMaxAvailableHeight(anchor, drop) - inset);
        scroll.setVerticalScrollBarEnabled(rows.getMeasuredHeight() > room);
        popup.setWidth(width);
        popup.setHeight(Math.min(rows.getMeasuredHeight(), room));
        popup.setAnimationStyle(0);
        popup.showAsDropDown(anchor, 0, drop, Gravity.END);
        if (ValueAnimator.areAnimatorsEnabled()) {
            rows.setAlpha(0.72f);
            rows.setTranslationY(-dp(context, 4));
            rows.animate().alpha(1).translationY(0).setDuration(150)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private static TextView row(Context context, PopupWindow popup, Item item, boolean dark) {
        TextView row = new TextView(context) {
            @Override public CharSequence getAccessibilityClassName() { return android.widget.Button.class.getName(); }
        };
        row.setText(item.label());
        row.setTextSize(14);
        row.setTextColor(dark ? 0xfff4f7fa : 0xff252a2f);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setMinHeight(dp(context, 44));
        row.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4));
        row.setMaxLines(2);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setFocusable(true);
        row.setCompoundDrawablePadding(dp(context, 10));
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(item.icon(), 0, 0, 0);
        GradientDrawable mask = surface(context, 12, 0, new int[]{Color.WHITE, Color.WHITE});
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x48b7d2ed : 0x34566d80),
                null, mask));
        row.setOnClickListener(view -> {
            popup.dismiss();
            item.action().run();
        });
        return row;
    }

    private static GradientDrawable surface(Context context, int radius, int border, int[] colors) {
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors);
        surface.setCornerRadius(dp(context, radius));
        if (border != 0) surface.setStroke(dp(context, 1), border);
        return surface;
    }

    private static int dp(Context context, int value) {
        return BrowserDeck.dp(context, value);
    }
}
