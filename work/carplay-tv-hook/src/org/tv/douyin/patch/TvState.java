package org.tv.douyin.patch;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v5 empty / loading / error / guide state: large muted icon, title, optional subtitle and an
 * optional action pill (white only while focused). Replaces bare text pills, which read as
 * focused buttons. Centered column; the caller places it and toggles visibility via {@link #set}.
 */
public final class TvState extends LinearLayout {
    private final TextView icon, title, sub, action;
    private String key = "";

    public TvState(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setTag("carplay-tv-state");
        icon = TvStyle.icon(c, "", 72, 0x80ffffff);
        addView(icon, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        title = TvStyle.keep(TvStyle.text(c, "", 30, TvStyle.INK, true));
        title.setGravity(Gravity.CENTER);
        LayoutParams tp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        tp.topMargin = TvStyle.px(c, 20);
        addView(title, tp);
        sub = TvStyle.keep(TvStyle.text(c, "", 22, TvStyle.MUTED, false));
        sub.setGravity(Gravity.CENTER);
        LayoutParams sp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        sp.topMargin = TvStyle.px(c, 10);
        addView(sub, sp);
        action = TvStyle.keep(TvStyle.text(c, "", 24, TvStyle.INK, true));
        action.setGravity(Gravity.CENTER);
        action.setPadding(TvStyle.px(c, 40), 0, TvStyle.px(c, 40), 0);
        LayoutParams ap = new LayoutParams(LayoutParams.WRAP_CONTENT, TvStyle.px(c, 60));
        ap.topMargin = TvStyle.px(c, 28);
        addView(action, ap);
        setVisibility(GONE);
    }

    /** Show a state; null/empty title hides the view. {@code focused} styles the action pill. */
    public void set(String iconName, String titleText, String subText, String actionText, boolean focused) {
        if (titleText == null || titleText.isEmpty()) { setVisibility(GONE); key = ""; return; }
        String k = iconName + '\u0001' + titleText + '\u0001' + subText + '\u0001' + actionText + '\u0001' + focused;
        if (k.equals(key) && getVisibility() == VISIBLE) return;
        key = k;
        Context c = getContext();
        boolean hasIcon = iconName != null && !iconName.isEmpty();
        icon.setVisibility(hasIcon ? VISIBLE : GONE);
        if (hasIcon) { TextView glyph = TvStyle.icon(c, iconName, 72, 0x80ffffff); icon.setText(glyph.getText()); icon.setTypeface(glyph.getTypeface()); }
        title.setText(titleText);
        sub.setText(subText == null ? "" : subText);
        sub.setVisibility(subText == null || subText.isEmpty() ? GONE : VISIBLE);
        boolean hasAction = actionText != null && !actionText.isEmpty();
        action.setVisibility(hasAction ? VISIBLE : GONE);
        if (hasAction) {
            action.setText(actionText);
            action.setBackground(TvStyle.pill(c, focused ? TvStyle.FOCUS_FILL : 0x1fffffff));
            action.setTextColor(focused ? TvStyle.FOCUS_INK : TvStyle.INK);
            action.setScaleX(focused ? 1.04f : 1f); action.setScaleY(focused ? 1.04f : 1f);
        }
        if (getVisibility() != VISIBLE) { setAlpha(0f); setVisibility(VISIBLE); animate().alpha(1f).setDuration(TvStyle.IN_MS).start(); }
    }

    public void hide() { set(null, null, null, null, false); }
}
