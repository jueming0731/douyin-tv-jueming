package org.tv.douyin.patch;

import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v5 我的 (docs/tv-redesign-v5.html §11, §14): the host's {@code openPage("profile")} layer. When the
 * native account is logged in it shows {@link GridPage#profile}; otherwise a centred gate
 * “登录后查看你的作品和点赞” with a focused “扫码登录” pill that calls {@link TvUi.Host#requireLogin()}.
 * The login state and account are re-read about once a second while open, so finishing the
 * native QR login (or switching account) swaps in a fresh grid without reopening the page.
 * BACK closes the page from either state. Full-page layer ({@link #coversPlayback()}).
 *
 * <h3>Unverified</h3> Login completion is detected by polling UserManager.isLogin/getCurUserId in
 * {@link #tick()}; whether the host keeps this layer open while the native login Activity is in
 * front is the host's decision.
 */
public final class ProfilePage implements TvUi.Layer {
    private final TvUi.Host host;
    private final Context c;
    private final FrameLayout root;
    private final View gate;
    private GridPage grid;
    private String uid = "";
    private boolean open, entered;
    private long lastCheck;

    public ProfilePage(TvUi.Host host) {
        this.host = host;
        this.c = host.activity();
        root = new FrameLayout(c);
        root.setTag("carplay-tv-overlay");
        root.setClickable(true);
        root.setClipChildren(false);
        root.setBackground(TvStyle.page(c, host.tint()));
        gate = buildGate();
        root.addView(gate, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override public View view() { return root; }
    @Override public boolean coversPlayback() { return true; }

    @Override public void onOpen() {
        open = true;
        root.setBackground(TvStyle.page(c, host.tint()));
        if (!entered) { entered = true; TvStyle.enter(root, 0f); }
        sync(true);
    }

    @Override public void onClose() {
        open = false;
        if (grid != null) grid.onClose();
    }

    @Override public void tick() {
        if (!open) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastCheck >= 1000) { lastCheck = now; sync(false); }
        if (grid != null) grid.tick();
    }

    @Override public boolean key(KeyEvent event) {
        if (grid != null) return grid.key(event);
        int code = event.getKeyCode();
        switch (code) {
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE: case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_HOME:
                return false;
            default: break;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0) return true;
        switch (code) {
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                host.close(this);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (!host.requireLogin()) host.hint("暂时无法打开登录");
                return true;
            default:
                return true;
        }
    }

    /** Swap between gate and grid when login state or account changes. */
    private void sync(boolean opening) {
        String now = NativeLists.loggedIn() ? NativeLists.currentUid() : "";
        if (now.isEmpty()) {
            if (grid != null) { grid.onClose(); root.removeView(grid.view()); grid = null; }
            uid = "";
            gate.setVisibility(View.VISIBLE);
            return;
        }
        if (grid != null && now.equals(uid)) { if (opening) grid.onOpen(); return; }
        if (grid != null) { grid.onClose(); root.removeView(grid.view()); grid = null; }
        uid = now;
        gate.setVisibility(View.GONE);
        grid = GridPage.profile(host);
        grid.owner(this);
        // The wrapper already owns the page wash; the grid draws its own on top (same tint).
        root.addView(grid.view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        grid.onOpen();
    }

    private View buildGate() {
        LinearLayout box = TvStyle.column(c);
        box.setGravity(Gravity.CENTER);
        TextView icon = TvStyle.icon(c, "person", 72, TvStyle.MUTED);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(TvStyle.pill(c, 0x14ffffff));
        box.addView(icon, new LinearLayout.LayoutParams(TvStyle.px(c, 136), TvStyle.px(c, 136)));
        TextView message = TvStyle.text(c, "登录抖音账号", TvStyle.TEXT_TITLE, TvStyle.INK, true);
        message.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageLp.topMargin = TvStyle.px(c, 32);
        box.addView(message, messageLp);
        TextView hint = TvStyle.muted(TvStyle.text(c, "用手机抖音扫码，查看你的作品、点赞、收藏和观看历史", TvStyle.TEXT_BODY, TvStyle.MUTED, false));
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = TvStyle.px(c, 12);
        box.addView(hint, hintLp);
        LinearLayout pill = TvStyle.line(c);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(TvStyle.px(c, 40), 0, TvStyle.px(c, 44), 0);
        pill.setBackground(TvStyle.pill(c, TvStyle.FOCUS_FILL));
        TvStyle.shadow(pill, TvStyle.SHADOW_LOW);
        TextView qr = TvStyle.icon(c, "qr_code", 32, TvStyle.FOCUS_INK);
        pill.addView(qr, new LinearLayout.LayoutParams(TvStyle.px(c, 40), TvStyle.px(c, 40)));
        TextView label = TvStyle.text(c, "扫码登录", TvStyle.TEXT_ROW, TvStyle.FOCUS_INK, true);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.leftMargin = TvStyle.px(c, 12);
        pill.addView(label, labelLp);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, TvStyle.px(c, TvStyle.ROW_H));
        pillLp.topMargin = TvStyle.px(c, 40);
        box.addView(pill, pillLp);
        TextView back = TvStyle.keep(TvStyle.text(c, "按返回键关闭", 22, TvStyle.FAINT, false));
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.topMargin = TvStyle.px(c, 24);
        box.addView(back, backLp);
        return box;
    }
}
