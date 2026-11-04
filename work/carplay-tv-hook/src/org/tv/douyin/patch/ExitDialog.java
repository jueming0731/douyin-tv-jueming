package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v5 screen 10 exit confirmation: centered translucent sheet (640px, tinted by the video colour)
 * over a 60% dim, '退出抖音？' / '正在播放的视频会停止', pills 取消 (default) and 退出.
 * LEFT/RIGHT choose, OK applies (退出 finishes the activity), BACK cancels back to the layer
 * underneath (the channel list). No Dialog/Window is created; it is a {@link TvUi.Layer}.
 *
 * <p>The spec note "连按两下返回即可退出" contradicts "返回等于取消"; this layer implements the
 * explicit rule (BACK cancels). Exiting always needs an affirmative OK on 退出.
 */
public final class ExitDialog implements TvUi.Layer {
    private static final int CANCEL = 0, EXIT = 1;
    private final TvUi.Host host;
    private final FrameLayout root;
    private final View dim;
    private final LinearLayout card;
    private final TextView[] pills = new TextView[2];
    private int selected = CANCEL;
    private boolean resolving;

    public ExitDialog(TvUi.Host host) {
        this.host = host;
        Context c = host.activity();
        root = new FrameLayout(c);
        root.setClipChildren(false);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dim = new View(c);
        dim.setBackgroundColor(TvStyle.SCRIM_STRONG);
        root.addView(dim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card = TvStyle.column(c);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = TvStyle.px(c, 48);
        card.setPadding(pad, TvStyle.px(c, 52), pad, pad);
        card.setElevation(TvStyle.px(c, 40));
        root.addView(card, TvStyle.frame(TvStyle.px(c, 640), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView mark = TvStyle.icon(c, "logout", 40, TvStyle.INK);
        mark.setBackground(TvStyle.pill(c, 0x1fffffff));
        card.addView(mark, new LinearLayout.LayoutParams(TvStyle.px(c, 88), TvStyle.px(c, 88)));
        TextView title = TvStyle.text(c, "退出抖音？", 36, TvStyle.INK, true);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = TvStyle.px(c, 24);
        card.addView(title, titleParams);
        TextView detail = TvStyle.text(c, "正在播放的视频会停止", 24, TvStyle.MUTED, false);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = TvStyle.px(c, 14);
        card.addView(detail, detailParams);

        LinearLayout buttons = TvStyle.line(c);
        buttons.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = TvStyle.px(c, 40);
        card.addView(buttons, rowParams);
        for (int i = 0; i < pills.length; i++) {
            TextView pill = TvStyle.text(c, i == CANCEL ? "取消" : "退出", 28, TvStyle.INK, false);
            pill.setGravity(Gravity.CENTER);
            pill.setSingleLine(true);
            pill.setMinWidth(TvStyle.px(c, 200));
            int h = TvStyle.px(c, 32);
            pill.setPadding(h, 0, h, 0);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, TvStyle.px(c, 68));
            if (i > 0) params.leftMargin = TvStyle.px(c, 24);
            pills[i] = pill;
            buttons.addView(pill, params);
        }
    }

    @Override public View view() { return root; }

    @Override public void onOpen() {
        Context c = root.getContext();
        resolving = false;
        selected = CANCEL;
        card.setBackground(TvStyle.sheet(c, host.tint(), 44));
        paint();
        root.setVisibility(View.VISIBLE);
        TvStyle.enter(dim, 0);
        TvStyle.enter(card, 0);
    }

    @Override public void onClose() {
        TvStyle.exit(card, 0, null);
        TvStyle.exit(dim, 0, null);
    }

    @Override public boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        boolean owned = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_UP
                || code == KeyEvent.KEYCODE_DPAD_DOWN || ok(code) || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
                || code == KeyEvent.KEYCODE_MENU;
        if (!owned) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0 || resolving) return true;
        if (code == KeyEvent.KEYCODE_DPAD_LEFT && selected != CANCEL) { selected = CANCEL; paint(); }
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT && selected != EXIT) { selected = EXIT; paint(); }
        else if (ok(code)) apply(selected == EXIT);
        else if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) apply(false);
        // UP/DOWN/MENU stay inside the dialog; nothing falls through to the list or the video.
        return true;
    }

    private static boolean ok(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private void apply(boolean exit) {
        resolving = true;
        host.close(this);
        if (!exit) return;
        Activity activity = host.activity();
        // Exactly like the original app: its exit routine ends the process (fresh feed next time).
        if (activity != null && !activity.isFinishing() && !NativeActions.exitApp(activity)) activity.finish();
    }

    private void paint() {
        Context c = root.getContext();
        for (int i = 0; i < pills.length; i++) {
            TextView pill = pills[i];
            boolean focused = i == selected;
            pill.setBackground(TvStyle.pill(c, focused ? TvStyle.FOCUS_FILL : 0x1affffff));
            pill.setTextColor(focused ? TvStyle.FOCUS_INK : TvStyle.INK);
            pill.getPaint().setFakeBoldText(focused);
            pill.invalidate();
            pill.setElevation(focused ? TvStyle.px(c, 12) : 0);
            float s = focused ? 1.04f : 1f;
            if (pill.getScaleX() != s) {
                pill.animate().cancel();
                if (TvStyle.animationsEnabled()) pill.animate().scaleX(s).scaleY(s).setDuration(TvStyle.IN_MS).setInterpolator(TvStyle.EASE).start();
                else { pill.setScaleX(s); pill.setScaleY(s); }
            }
        }
    }
}
