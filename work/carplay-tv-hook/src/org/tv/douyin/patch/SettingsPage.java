package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * v5 "设置" full page (channel list bottom entry; docs/tv-redesign-v5.html "找回被隐藏的原生功能":
 * 原生设置页 → 频道列表底部“设置”). OUR TV settings, never the native car settings
 * (CarPlaySettingFragment f.b.a.a.a.a.v.b.s / CarplaySettingActivity stay unused).
 *
 * <p>Layout (1920×1080 design px via {@link TvStyle#px}): full-window colour wash
 * {@link TvStyle#page} over the paused video, and a centred floating sheet {@link TvStyle#sheet}
 * 880 wide, radius 40, padding 44/40, at most 972 tall (inside the 96×54 safe area). Title
 * "设置" 40px bold, then rows like the right panel: 68px, radius 22, 34px outlined icon, 28px
 * label, 24px muted value on the right; white focus via {@link TvStyle#row}. Rows:
 * <ul>
 * <li>播放完 — 自动下一条 / 循环当前 ({@link AutoAdvance}; row hidden when the native
 * AutoPlayManager entry is unavailable).</li>
 * <li>画面 — 完整显示 / 铺满裁切 ({@link PlaybackLayout#setCrop}).</li>
 * <li>清屏 — 开 / 关 (SharedPreferences "tv_playback" / "clean"; {@link Listener#onCleanChanged}).</li>
 * <li>清晰度 — current tier; OK/→ expands in place (spec 05) into 最高可用 / 2K / 1080P / 720P /
 * 自动 with a red dot on the current choice. This is the global preference, so all five tiers are
 * offered (the right panel hides tiers the playing video lacks). For 最高可用/2K the value adds
 * the actually decoded tier when it differs ("2K · 实际 1080P").</li>
 * <li>双播放器 — 开 / 关 ({@link InlineDualPlayer#isEnabled}/{@link InlineDualPlayer#setEnabled}).</li>
 * <li>推荐方向 — only when the persisted legacy FeedModes value is not MIXED at open (otherwise
 * that filter could never be reset from v5); cycles 全部 / 只看横屏 / 只看竖屏.</li>
 * <li>账号 — "已登录：昵称" (OK opens our 我的 page: host.openPage("profile")) or
 * "未登录 · 按确定扫码登录" (OK: {@link TvUi.Host#requireLogin()}). Hidden when
 * {@link NativeAccount#read} reports the account API unavailable.</li>
 * <li>关于 — "抖音tv版 for 决明 · &lt;versionName&gt;" from PackageManager (not focusable).</li>
 * </ul>
 *
 * <p>Keys (DOWN events; the host swallows the paired UP): UP/DOWN move (repeats allowed), OK cycles
 * a value or enters the 清晰度 sub-list, → enters the sub-list, ← / BACK leave the sub-list,
 * BACK at the top closes the page ({@link TvUi.Host#close}). Every other key except volume / mute /
 * power / home is consumed so nothing leaks to the paused feed. Values are re-read about once a
 * second ({@link #tick}) so a login finished elsewhere shows up. Main thread only.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Not run in a harness, the full application or on a television; geometry is from the spec.</li>
 * <li>AutoAdvance "disabled" is labelled 循环当前 on the assumption (from the native setting's
 * meaning) that the car player then repeats the item; not observed.</li>
 * <li>A quality change is applied to the current video with {@link QualityPolicy#applyCurrentQuality()}
 * only when {@link TvUi.Host#feedPager()} is non-null; otherwise the hint says it applies from the
 * next video.</li>
 * <li>No logout: the native account/safety page is car UI and no headless logout path was
 * verified, so the logged-in account row only opens 我的.</li>
 * </ul>
 */
public final class SettingsPage implements TvUi.Layer {
    /** Optional notifications so the host can propagate changes (e.g. clean mode to the HUD). */
    public interface Listener {
        default void onAutoAdvanceChanged(boolean enabled) {}
        default void onCropChanged(boolean crop) {}
        default void onCleanChanged(boolean clean) {}
        default void onQualityChanged(int quality) {}
        default void onDualPlayerChanged(boolean enabled) {}
        default void onFeedModeChanged(int mode) {}
    }

    public static final String PREFS = "tv_playback", KEY_CLEAN = "clean";
    public static final String ABOUT_PREFIX = "抖音tv版 for 决明";

    private static final int SHEET_W = 880, PAD_V = 44, PAD_H = 40, EDGE = 12, ROW_GAP = 6, SUB_H = 58;
    private static final int TITLE_GAP = 30, VIEWPORT_PAD = 8, SHEET_MAX = 1080 - 2 * TvStyle.SAFE_Y;
    private static final int[] QUALITY_VALUES = {QualityPolicy.MAX, QualityPolicy.QHD, QualityPolicy.FULL_HD, QualityPolicy.HD, QualityPolicy.AUTO};
    private static final String[] QUALITY_LABELS = {"最高可用", "2K", "1080P", "720P", "自动"};

    private static final int R_ROW = 0, R_SUB = 1, R_HEAD = 2, R_INFO = 3, R_SEP = 4;

    private static final class Row {
        final String key; final int kind; final String icon, label; String value; boolean dot; final Runnable action;
        View view; TextView valueView; View dotView; int painted = -1;
        Row(String key, int kind, String icon, String label, String value, Runnable action) {
            this.key = key; this.kind = kind; this.icon = icon; this.label = label; this.value = value; this.action = action;
        }
    }

    private final TvUi.Host host;
    private final Activity activity;
    private final FrameLayout root, sheet, viewport;
    private final View wash;
    private final LinearLayout column;
    private final ArrayList<Row> rows = new ArrayList<>();
    private String signature = "", focusKey = "", version;
    private Listener listener;
    private int focus = -1, ticks;
    private boolean expanded, feedRow, scrollPending, open;
    private float offset;

    public SettingsPage(TvUi.Host host) {
        this.host = host;
        this.activity = host.activity();
        Context c = activity;

        root = new FrameLayout(c);
        root.setClipChildren(false);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wash = new View(c);
        root.addView(wash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        sheet = new FrameLayout(c);
        sheet.setClipToOutline(true);
        TvStyle.shadow(sheet, TvStyle.SHADOW_HIGH);
        root.addView(sheet, TvStyle.frame(px(SHEET_W), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        LinearLayout content = TvStyle.column(c);
        content.setPadding(px(PAD_H - EDGE), px(PAD_V - VIEWPORT_PAD), px(PAD_H - EDGE), px(PAD_V - VIEWPORT_PAD));
        sheet.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = TvStyle.text(c, "设置", TvStyle.TEXT_HEAD, TvStyle.INK, true);
        title.setSingleLine(true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.leftMargin = px(EDGE + 22);
        titleParams.topMargin = px(VIEWPORT_PAD);
        titleParams.bottomMargin = px(TITLE_GAP - VIEWPORT_PAD);
        content.addView(title, titleParams);

        // Clipping viewport: wraps the rows up to the space left in the 972px sheet, then the row
        // column scrolls by translationY (transform only, no relayout while moving focus).
        viewport = new FrameLayout(c) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                int max = px(SHEET_MAX - 2 * PAD_V - TvStyle.TEXT_HEAD - TITLE_GAP - 12);
                if (getMeasuredHeight() > max) setMeasuredDimension(getMeasuredWidth(), max);
            }
        };
        viewport.setClipChildren(true);
        viewport.setClipToPadding(false); // the lifted focus row may overhang the 8px padding
        viewport.setPadding(0, px(VIEWPORT_PAD), 0, px(VIEWPORT_PAD));
        content.addView(viewport, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        column = TvStyle.column(c);
        viewport.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
    }

    /** Optional change listener (main thread). */
    public void setListener(Listener listener) { this.listener = listener; }

    /** Persisted 清屏 flag (SharedPreferences "tv_playback" / "clean"), shared with the panel and HUD. */
    public static boolean isClean(Context context) {
        try { return context.getApplicationContext().getSharedPreferences(PREFS, 0).getBoolean(KEY_CLEAN, false); }
        catch (Throwable unavailable) { return false; }
    }

    public static void setClean(Context context, boolean clean) {
        try { context.getApplicationContext().getSharedPreferences(PREFS, 0).edit().putBoolean(KEY_CLEAN, clean).apply(); }
        catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ TvUi.Layer

    @Override public View view() { return root; }

    @Override public boolean coversPlayback() { return true; }

    @Override public void onOpen() {
        open = true;
        int tint = host.tint();
        wash.setBackground(TvStyle.page(activity, tint));
        sheet.setBackground(TvStyle.sheet(activity, tint, TvStyle.SHEET_RADIUS));
        expanded = false;
        feedRow = feedMode() != FeedModes.MIXED;
        if (version == null) version = readVersion(activity);
        signature = "";
        offset = 0; column.animate().cancel(); column.setTranslationY(0);
        sync();
        TvStyle.enter(wash, 0);
        TvStyle.enter(sheet, 0);
    }

    @Override public void onClose() {
        open = false;
        if (expanded) { expanded = false; focusKey = "quality"; }
        TvStyle.exit(sheet, 0, null);
        TvStyle.exit(wash, 0, null);
    }

    @Override public void tick() {
        if (open && ++ticks % 4 == 0) sync();
    }

    @Override public boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        switch (code) {
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_MUTE: case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_HOME:
                return false;
            default: break;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean first = event.getRepeatCount() == 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (first && expanded) collapseQuality();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (first && !expanded && "quality".equals(focusedKey())) expandQuality();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A:
                if (first) activate();
                return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (first) { if (expanded) collapseQuality(); else host.close(this); }
                return true;
            default:
                return true; // full page: nothing reaches the paused feed underneath
        }
    }

    // ------------------------------------------------------------------ model

    private List<Row> specs() {
        ArrayList<Row> out = new ArrayList<>();
        Boolean auto = autoAdvance();
        if (auto != null) out.add(new Row("auto", R_ROW, "autorenew", "播放完", auto ? "自动下一条" : "循环当前", this::toggleAutoAdvance));
        out.add(new Row("crop", R_ROW, "aspect_ratio", "画面", crop() ? "铺满裁切" : "完整显示", this::toggleCrop));
        out.add(new Row("clean", R_ROW, "visibility_off", "清屏", isClean(activity) ? "开" : "关", this::toggleClean));
        if (expanded) {
            out.add(new Row("quality", R_HEAD, "arrow_back", "清晰度", null, null));
            int current = quality();
            for (int i = 0; i < QUALITY_VALUES.length; i++) {
                final int value = QUALITY_VALUES[i];
                Row option = new Row("q:" + value, R_SUB, null, QUALITY_LABELS[i], null, () -> chooseQuality(value));
                option.dot = value == current;
                out.add(option);
            }
        } else {
            out.add(new Row("quality", R_ROW, "high_quality", "清晰度", qualityValue(), this::expandQuality));
        }
        out.add(new Row("dual", R_ROW, "layers", "双播放器", dualPlayer() ? "开" : "关", this::toggleDualPlayer));
        if (feedRow) out.add(new Row("feed", R_ROW, "explore", "推荐方向", feedLabel(feedMode()), this::cycleFeedMode));
        out.add(new Row("sep", R_SEP, null, null, null, null));
        NativeAccount.State account = NativeAccount.read(activity);
        if (account.available) {
            String value = account.loggedIn ? (account.nickname.isEmpty() ? "已登录" : "已登录：" + account.nickname) : "未登录 · 按确定扫码登录";
            out.add(new Row("account", R_ROW, "person", "账号", value, this::accountAction));
        }
        String about = TextUtils.isEmpty(version) ? ABOUT_PREFIX : ABOUT_PREFIX + " · " + version;
        out.add(new Row("about", R_INFO, "info", "关于", about, null));
        return out;
    }

    /** Re-read every value; rebuild only when the row structure changed, else update text in place. */
    private void sync() {
        List<Row> next;
        try { next = specs(); } catch (Throwable unexpected) { return; }
        StringBuilder sig = new StringBuilder();
        for (Row r : next) sig.append(r.key).append('/').append(r.kind).append(';');
        String nextSignature = sig.toString();
        if (nextSignature.equals(signature) && next.size() == rows.size()) {
            for (int i = 0; i < next.size(); i++) {
                Row now = rows.get(i), fresh = next.get(i);
                if (now.valueView != null && fresh.value != null && !fresh.value.contentEquals(now.valueView.getText())) {
                    now.value = fresh.value; now.valueView.setText(fresh.value);
                }
                if (now.dotView != null && now.dot != fresh.dot) {
                    now.dot = fresh.dot; now.dotView.setVisibility(fresh.dot ? View.VISIBLE : View.INVISIBLE);
                }
            }
            return;
        }
        signature = nextSignature;
        rebuild(next);
    }

    private void rebuild(List<Row> next) {
        column.removeAllViews();
        rows.clear();
        rows.addAll(next);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            r.view = build(r);
            int height = r.kind == R_SEP ? px(2) : r.kind == R_SUB || r.kind == R_HEAD ? px(SUB_H) : px(TvStyle.ROW_H);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
            lp.leftMargin = lp.rightMargin = px(r.kind == R_SEP ? EDGE + 22 : EDGE);
            if (r.kind == R_SEP) lp.topMargin = lp.bottomMargin = px(12);
            else if (i > 0) lp.topMargin = px(ROW_GAP);
            column.addView(r.view, lp);
        }
        focus = indexOf(focusKey);
        if (focus < 0 || !focusable(rows.get(focus))) focus = firstFocusable();
        focusKey = focus >= 0 ? rows.get(focus).key : "";
        paint();
        scrollToFocus(false);
    }

    private View build(Row r) {
        Context c = activity;
        if (r.kind == R_SEP) {
            View line = new View(c);
            line.setBackgroundColor(0x14ffffff);
            return line;
        }
        LinearLayout line = TvStyle.line(c);
        line.setPadding(px(r.kind == R_SUB ? 76 : 22), 0, px(22), 0);
        if (r.icon != null) {
            TextView icon = TvStyle.icon(c, r.icon, r.kind == R_HEAD ? 30 : 34, TvStyle.INK);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(px(40), px(40));
            ip.rightMargin = px(r.kind == R_HEAD ? 14 : 18);
            line.addView(icon, ip);
        }
        int size = r.kind == R_SUB ? 26 : r.kind == R_HEAD ? 30 : TvStyle.TEXT_ROW;
        TextView label = TvStyle.text(c, r.label, size, TvStyle.INK, r.kind == R_HEAD);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View spacer = new View(c);
        line.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        if (r.value != null) {
            TextView value = TvStyle.muted(TvStyle.text(c, r.value, TvStyle.TEXT_BODY, TvStyle.MUTED, false));
            value.setSingleLine(true);
            value.setEllipsize(TextUtils.TruncateAt.END);
            value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.leftMargin = px(18);
            line.addView(value, vp);
            r.valueView = value;
        }
        if (r.kind == R_SUB) {
            TextView dot = TvStyle.keep(TvStyle.text(c, "●", 18, TvStyle.BRAND, false));
            dot.setVisibility(r.dot ? View.VISIBLE : View.INVISIBLE);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dp.leftMargin = px(18);
            line.addView(dot, dp);
            r.dotView = dot;
        }
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        line.setContentDescription(r.value == null ? r.label : r.label + "，" + r.value);
        return line;
    }

    private boolean focusable(Row r) { return expanded ? r.kind == R_SUB : r.kind == R_ROW; }

    private int firstFocusable() {
        for (int i = 0; i < rows.size(); i++) if (focusable(rows.get(i))) return i;
        return -1;
    }

    private int indexOf(String key) {
        if (key == null || key.isEmpty()) return -1;
        for (int i = 0; i < rows.size(); i++) if (key.equals(rows.get(i).key)) return i;
        return -1;
    }

    private String focusedKey() { return focus >= 0 && focus < rows.size() ? rows.get(focus).key : ""; }

    private void paint() {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.kind == R_SEP || r.view == null) continue;
            float alpha = expanded && r.kind != R_SUB && r.kind != R_HEAD ? .5f : 1f;
            if (r.view.getAlpha() != alpha) r.view.setAlpha(alpha);
            int state = i == focus ? 2 : 0;
            if (r.painted == state) continue;
            r.painted = state;
            TvStyle.row(r.view, state == 2, false);
        }
    }

    private void move(int direction) {
        if (focus < 0) return;
        int next = focus + direction;
        while (next >= 0 && next < rows.size() && !focusable(rows.get(next))) next += direction;
        if (next < 0 || next >= rows.size()) return;
        focus = next;
        focusKey = rows.get(focus).key;
        paint();
        scrollToFocus(true);
    }

    private void activate() {
        if (focus < 0 || focus >= rows.size()) return;
        Row r = rows.get(focus);
        if (r.action == null) return;
        try { r.action.run(); } catch (Throwable unexpected) { host.hint("这项设置暂时无法修改"); }
        if (open) sync();
    }

    private void scrollToFocus(boolean animate) {
        if (focus < 0 || focus >= rows.size()) return;
        View v = rows.get(focus).view;
        int visible = viewport.getHeight() - viewport.getPaddingTop() - viewport.getPaddingBottom();
        int total = column.getHeight();
        if (v == null || visible <= 0 || total <= 0 || v.getHeight() <= 0) {
            if (!scrollPending) { scrollPending = true; column.post(() -> { scrollPending = false; if (open) scrollToFocus(false); }); }
            return;
        }
        int margin = px(24);
        float target = offset;
        if (v.getTop() - margin < target) target = v.getTop() - margin;
        if (v.getBottom() + margin > target + visible) target = v.getBottom() + margin - visible;
        target = Math.max(0, Math.min(target, Math.max(0, total - visible)));
        if (target == offset && column.getTranslationY() == -offset) return;
        offset = target;
        if (animate) Spring.to(column, Spring.TY, -offset, Spring.SMOOTH);
        else Spring.set(column, Spring.TY, -offset);
    }

    // ------------------------------------------------------------------ actions

    private void toggleAutoAdvance() {
        Boolean now = autoAdvance();
        if (now == null) { host.hint("自动连播设置暂时不可用"); return; }
        try {
            AutoAdvance.setEnabled(activity, !now);
            emit(l -> l.onAutoAdvanceChanged(!now));
        } catch (Throwable failure) { host.hint(message(failure, "自动连播设置没有生效")); }
    }

    private void toggleCrop() {
        boolean next = !crop();
        try {
            PlaybackLayout.setCrop(activity, next);
            emit(l -> l.onCropChanged(next));
        } catch (Throwable failure) { host.hint("画面设置没有生效"); }
    }

    private void toggleClean() {
        boolean next = !isClean(activity);
        setClean(activity, next);
        emit(l -> l.onCleanChanged(next));
    }

    private void toggleDualPlayer() {
        boolean next = !dualPlayer();
        try {
            InlineDualPlayer.setEnabled(activity, next);
            host.hint(next ? "双播放器已开启" : "已切回原版单播放器");
            emit(l -> l.onDualPlayerChanged(next));
        } catch (Throwable failure) { host.hint("双播放器设置没有生效"); }
    }

    private void cycleFeedMode() {
        int current = feedMode();
        int next = current == FeedModes.MIXED ? FeedModes.LANDSCAPE : current == FeedModes.LANDSCAPE ? FeedModes.PORTRAIT : FeedModes.MIXED;
        try {
            FeedModes.setMode(activity, next);
            emit(l -> l.onFeedModeChanged(next));
        } catch (Throwable failure) { host.hint(message(failure, "推荐方向暂时无法切换")); }
    }

    private void expandQuality() {
        expanded = true;
        focusKey = "q:" + quality();
        sync();
    }

    private void collapseQuality() {
        expanded = false;
        focusKey = "quality";
        sync();
    }

    private void chooseQuality(int value) {
        focusKey = "q:" + value;
        if (value == quality()) return;
        try { QualityPolicy.setQuality(activity, value); }
        catch (Throwable failure) { host.hint("清晰度设置没有生效"); return; }
        boolean applied = false;
        try { applied = host.feedPager() != null && QualityPolicy.applyCurrentQuality(); } catch (Throwable ignored) {}
        if (!applied) host.hint("清晰度会从下一条视频开始生效");
        emit(l -> l.onQualityChanged(value));
    }

    /** Logged out: native QR login through the host. Logged in: our 我的 page. Decided at press time. */
    private void accountAction() {
        NativeAccount.State account = NativeAccount.read(activity);
        if (account.loggedIn) openProfile(); else login();
    }

    private void login() {
        boolean shown = false;
        try { shown = host.requireLogin(); } catch (Throwable ignored) {}
        if (!shown) host.hint("暂时无法打开登录");
    }

    private void openProfile() {
        try { host.openPage("profile"); } catch (Throwable unavailable) { host.hint("暂时无法打开我的"); }
    }

    private interface Call { void run(Listener l); }

    private void emit(Call call) {
        Listener l = listener;
        if (l == null) return;
        try { call.run(l); } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ native reads

    private Boolean autoAdvance() {
        try { return AutoAdvance.isEnabled(activity); } catch (Throwable unavailable) { return null; }
    }

    private boolean crop() {
        try { return PlaybackLayout.isCrop(activity); } catch (Throwable unavailable) { return false; }
    }

    private boolean dualPlayer() {
        try { return InlineDualPlayer.isEnabled(activity); } catch (Throwable unavailable) { return false; }
    }

    private int feedMode() {
        try { return FeedModes.getMode(activity); } catch (Throwable unavailable) { return FeedModes.MIXED; }
    }

    private static String feedLabel(int mode) {
        return mode == FeedModes.LANDSCAPE ? "只看横屏" : mode == FeedModes.PORTRAIT ? "只看竖屏" : "全部";
    }

    private int quality() {
        try { return QualityPolicy.getQuality(activity); } catch (Throwable unavailable) { return QualityPolicy.FULL_HD; }
    }

    /** Preference label; for 最高可用/2K also the decoded tier when known and different (spec 05). */
    private String qualityValue() {
        int q = quality();
        String label = QualityPolicy.qualityLabel();
        for (int i = 0; i < QUALITY_VALUES.length; i++) if (QUALITY_VALUES[i] == q) { label = QUALITY_LABELS[i]; break; }
        if (q == QualityPolicy.MAX || q == QualityPolicy.QHD) {
            int edge = 0;
            try { edge = Math.min(QualityPolicy.width(), QualityPolicy.height()); } catch (Throwable ignored) {}
            if (edge > 0) {
                String actual = tier(edge);
                if (!actual.equals(label)) return label + " · 实际 " + actual;
            }
        }
        return label;
    }

    private static String tier(int shortEdge) {
        if (shortEdge >= 2160) return "4K";
        if (shortEdge >= 1440) return "2K";
        if (shortEdge >= 1080) return "1080P";
        if (shortEdge >= 720) return "720P";
        return shortEdge + "P";
    }

    private static String message(Throwable failure, String fallback) {
        String text = failure instanceof IllegalStateException ? failure.getMessage() : null;
        return TextUtils.isEmpty(text) ? fallback : text;
    }

    private static String readVersion(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo info = Build.VERSION.SDK_INT >= 33 ? Api33.packageInfo(pm, context.getPackageName())
                    : pm.getPackageInfo(context.getPackageName(), 0);
            String name = info == null || info.versionName == null ? "" : info.versionName;
            String stamp = buildStamp();
            return stamp.isEmpty() ? name : name + " · 构建 " + stamp;
        } catch (Throwable unavailable) { return ""; }
    }

    /** "commit MM-dd HH:mm" written by build-offline.sh (every build shares one versionName); "" in tests. */
    public static String buildStamp() {
        try { Object id = Class.forName("org.tv.douyin.patch.BuildStamp").getField("ID").get(null); return id instanceof String ? (String) id : ""; }
        catch (Throwable notBuilt) { return ""; }
    }

    /** Kept apart so older runtimes never resolve the API 33 PackageInfoFlags class. */
    private static final class Api33 {
        static PackageInfo packageInfo(PackageManager pm, String name) throws PackageManager.NameNotFoundException {
            return pm.getPackageInfo(name, PackageManager.PackageInfoFlags.of(0));
        }
    }

    private int px(float value) { return TvStyle.px(activity, value); }
}
