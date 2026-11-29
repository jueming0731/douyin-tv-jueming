package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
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
 * v5 screen 06 left channel list for CarPlayMainActivity ({@link #appliesTo}). A floating tinted
 * sheet (500px wide, 40px from the left/top/bottom edges, radius 40) over a 22% dim: account
 * header, then the flat grouped inventory from {@link ChannelDirectory}. The red dot marks the
 * channel the native models report as current, and focus starts there on every open.
 *
 * <p>Keys (DOWN events; the host swallows the paired UP): UP/DOWN move (repeats accelerate),
 * OK/RIGHT select and close, BACK opens {@link ExitDialog} above the list, MENU closes the list and
 * opens the right panel, LEFT is consumed. Selecting the logged-out header (登录) asks
 * {@link TvUi.Host#requireLogin()}.
 */
public final class ChannelList implements TvUi.Layer {
    private static final int ROW_H = 60, ROW_GAP = 4, EDGE = 10, AVATAR = 56, FADE = 56;
    /** Rows moved to SHEET_INSET from the sheet edges (were 56 left / 32 right): inner padding grows by this. */
    private static final int LEFT_SHIFT = 56 - TvStyle.SHEET_INSET, RIGHT_SHIFT = 32 - TvStyle.SHEET_INSET;

    private final TvUi.Host host;
    private final ChannelDirectory directory;
    private final ExitDialog exitDialog;
    private final FrameLayout root, sheet, viewport;
    private final View dim;
    private final LinearLayout header, list, footer;
    private final FrameLayout avatarBox;
    private final View avatar;
    private final TextView avatarIcon, name;
    private final ArrayList<Row> rows = new ArrayList<>();
    private String builtSignature = "";
    private int focus, current = -1, ticks;
    private boolean loginRow, scrollPending;
    private NativeAccount.State account;
    private float offset;

    private static final class Row {
        final ChannelDirectory.Entry entry; final LinearLayout view; final TextView title; final View dot;
        Row(ChannelDirectory.Entry entry, LinearLayout view, TextView title, View dot) { this.entry = entry; this.view = view; this.title = title; this.dot = dot; }
    }

    public ChannelList(TvUi.Host host) {
        this.host = host;
        this.directory = new ChannelDirectory(host);
        this.exitDialog = new ExitDialog(host);
        directory.setExitAction(() -> host.open(exitDialog));
        Context c = host.activity();

        root = new FrameLayout(c);
        root.setClipChildren(false);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dim = new View(c);
        dim.setBackgroundColor(TvStyle.SCRIM);
        root.addView(dim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        sheet = new FrameLayout(c);
        sheet.setClipToOutline(true);
        TvStyle.shadow(sheet, TvStyle.SHADOW_HIGH);
        FrameLayout.LayoutParams sheetParams = TvStyle.frame(TvStyle.px(c, TvStyle.LEFT_LIST_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START | Gravity.TOP);
        sheetParams.leftMargin = sheetParams.topMargin = sheetParams.bottomMargin = TvStyle.px(c, TvStyle.FLOAT_GAP);
        root.addView(sheet, sheetParams);

        LinearLayout column = TvStyle.column(c);
        column.setClipChildren(true);
        // Rows sit SHEET_INSET from both sheet edges (concentric ROW_RADIUS); their inner padding
        // keeps the labels where they were (56 from the left edge).
        column.setPadding(TvStyle.px(c, TvStyle.SHEET_INSET - EDGE), TvStyle.px(c, 44), TvStyle.px(c, TvStyle.SHEET_INSET - EDGE), TvStyle.px(c, 44));
        sheet.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        header = TvStyle.line(c);
        header.setPadding(TvStyle.px(c, 12 + LEFT_SHIFT), 0, TvStyle.px(c, 12 + RIGHT_SHIFT), 0);
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TvStyle.px(c, 72));
        headerParams.leftMargin = headerParams.rightMargin = TvStyle.px(c, EDGE);
        headerParams.bottomMargin = TvStyle.px(c, 16);
        column.addView(header, headerParams);
        avatarBox = new FrameLayout(c);
        avatarBox.setClipToOutline(true);
        avatarBox.setBackground(TvStyle.round(c, TvStyle.ROW_SOFT, AVATAR / 2));
        header.addView(avatarBox, new LinearLayout.LayoutParams(TvStyle.px(c, AVATAR), TvStyle.px(c, AVATAR)));
        avatarIcon = TvStyle.icon(c, "person", 34, TvStyle.INK);
        avatarBox.addView(avatarIcon, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View nativeAvatar = null;
        try { nativeAvatar = NativeAccount.createAvatarView(c); } catch (Throwable ignored) {}
        avatar = nativeAvatar;
        if (avatar != null) { avatar.setVisibility(View.GONE); avatarBox.addView(avatar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); }
        name = TvStyle.text(c, "", 28, TvStyle.INK, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        nameParams.leftMargin = TvStyle.px(c, 16);
        header.addView(name, nameParams);

        // The list is measured with its full content height (a plain FrameLayout would cap a
        // wrap_content child at the viewport height, so rows below the fold could never scroll in).
        // Rows that continue past an edge fade out with an alpha mask (not a colour block), so the
        // cut never shows a hard line or an orphaned group label against the tinted sheet.
        viewport = new FrameLayout(c) {
            private final Paint mask = new Paint();
            { mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT)); }
            @Override protected void dispatchDraw(Canvas canvas) {
                View content = getChildCount() > 0 ? getChildAt(0) : null;
                int w = getWidth(), h = getHeight(), f = TvStyle.px(getContext(), FADE);
                float ty = content == null ? 0 : content.getTranslationY();
                boolean above = content != null && ty < -1, below = content != null && content.getHeight() + ty > h + 1;
                if ((!above && !below) || h <= 3 * f) { super.dispatchDraw(canvas); return; }
                int save = canvas.saveLayer(0, 0, w, h, null);
                super.dispatchDraw(canvas);
                if (below) { mask.setShader(new LinearGradient(0, h - f, 0, h, 0x00000000, 0xff000000, Shader.TileMode.CLAMP)); canvas.drawRect(0, h - f, w, h, mask); }
                if (above) { mask.setShader(new LinearGradient(0, 0, 0, f, 0xff000000, 0x00000000, Shader.TileMode.CLAMP)); canvas.drawRect(0, 0, w, f, mask); }
                canvas.restoreToCount(save);
            }
            @Override protected void measureChildWithMargins(View child, int wSpec, int wUsed, int hSpec, int hUsed) {
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                int w = getChildMeasureSpec(wSpec, getPaddingLeft() + getPaddingRight() + wUsed, lp.width);
                int h = lp.height >= 0 ? MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                child.measure(w, h);
            }
        };
        viewport.setClipChildren(true);
        viewport.setClipToPadding(true);
        column.addView(viewport, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        list = TvStyle.column(c);
        list.setPadding(TvStyle.px(c, EDGE), TvStyle.px(c, EDGE), TvStyle.px(c, EDGE), TvStyle.px(c, EDGE));
        viewport.addView(list, TvStyle.frame(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        // First layout after open (or after a rebuild) places the focused row without animation.
        View.OnLayoutChangeListener settle = (v, l, t, r, b, ol, ot, or, ob) -> { if (scrollPending && viewport.getHeight() > 0 && list.getHeight() > 0) { scrollPending = false; scrollToFocus(false); } };
        viewport.addOnLayoutChangeListener(settle);
        list.addOnLayoutChangeListener(settle);

        // 搜索 / 我的 / 设置 / 退出 stay pinned below the scrolling channels, always visible.
        footer = TvStyle.column(c);
        footer.setPadding(TvStyle.px(c, EDGE), 0, TvStyle.px(c, EDGE), TvStyle.px(c, EDGE));
        column.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** The list exists only in the original main activity (sections and tabs live there). */
    public static boolean appliesTo(Activity activity) { return NativeActions.isMainActivity(activity); }
    public ChannelDirectory directory() { return directory; }
    public ExitDialog exitDialog() { return exitDialog; }

    @Override public View view() { return root; }

    @Override public void onOpen() {
        Context c = root.getContext();
        sheet.setBackground(TvStyle.sheet(c, host.tint(), TvStyle.SHEET_RADIUS));
        readAccount();
        List<ChannelDirectory.Entry> entries;
        try { entries = directory.refresh(); } catch (Throwable error) { entries = directory.entries(); }
        rebuild(entries);
        current = directory.indexOfCurrent(entries);
        focus = current >= 0 ? current : rows.isEmpty() && loginRow ? -1 : 0;
        ticks = 0;
        paint();
        root.setVisibility(View.VISIBLE);
        offset = 0;
        list.setTranslationY(0);
        scrollPending = viewport.getHeight() <= 0 || list.getHeight() <= 0 || list.isLayoutRequested();
        scrollToFocus(false);
        TvStyle.enter(dim, 0);
        TvStyle.enter(sheet, -TvStyle.px(c, TvStyle.FLOAT_GAP));
    }

    @Override public void onClose() {
        TvStyle.exit(sheet, -TvStyle.px(root.getContext(), TvStyle.FLOAT_GAP), null);
        TvStyle.exit(dim, 0, null);
    }

    @Override public void tick() {
        int now = directory.indexOfCurrent(directory.entries());
        if (now != current) { current = now; paint(); }
        if (++ticks % 8 == 0) {
            NativeAccount.State before = account;
            readAccount();
            if (before == null || !before.sameAs(account)) { if (!loginRow && focus < 0) focus = 0; paint(); }
        }
    }

    @Override public boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        boolean vertical = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean owned = vertical || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || ok(code)
                || code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_MENU;
        if (!owned) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (vertical) { move(code == KeyEvent.KEYCODE_DPAD_DOWN, event.getRepeatCount()); return true; }
        if (event.getRepeatCount() != 0) return true;
        if (ok(code) || code == KeyEvent.KEYCODE_DPAD_RIGHT) activate();
        else if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) host.open(exitDialog);
        else if (code == KeyEvent.KEYCODE_MENU) { host.close(this); host.openVideoPanel(); }
        return true;
    }

    private static boolean ok(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private void move(boolean down, int repeat) {
        int first = loginRow ? -1 : 0, last = rows.size() - 1;
        if (last < 0 && !loginRow) return;
        int step = repeat >= 24 ? 3 : repeat >= 10 ? 2 : 1;
        int next = down ? Math.min(last, focus + step) : Math.max(first, focus - step);
        // Accelerated steps stop on the first row before entering the header.
        if (!down && focus > 0 && next < 0) next = 0;
        if (next == focus) return;
        focus = next;
        paint();
        scrollToFocus(repeat == 0);
    }

    private void activate() {
        Activity activity = host.activity();
        if (focus < 0) {
            if (!loginRow) return;
            host.close(this);
            boolean shown = false;
            try { shown = host.requireLogin(); } catch (Throwable ignored) {}
            if (!shown) host.openPage("profile"); // already logged in: our 我的, never the native car page
            return;
        }
        if (focus >= rows.size()) return;
        ChannelDirectory.Entry entry = rows.get(focus).entry;
        if (entry.kind == ChannelDirectory.KIND_EXIT) { host.open(exitDialog); return; }
        host.close(this);
        directory.select(entry);
    }

    // ------------------------------------------------------------------ content

    private void readAccount() {
        Activity activity = host.activity();
        NativeAccount.State state;
        try { state = NativeAccount.read(activity); } catch (Throwable unavailable) { state = null; }
        account = state;
        if (state == null || !state.available) {
            header.setVisibility(View.GONE);
            loginRow = false;
            return;
        }
        header.setVisibility(View.VISIBLE);
        loginRow = !state.loggedIn;
        name.setText(state.loggedIn ? state.label : "登录");
        boolean bound = false;
        if (avatar != null && state.loggedIn && state.hasAvatar) {
            try { bound = NativeAccount.bindAvatar(avatar, state, TvStyle.px(root.getContext(), AVATAR)); } catch (Throwable ignored) {}
        }
        if (avatar != null) avatar.setVisibility(bound ? View.VISIBLE : View.GONE);
        avatarIcon.setVisibility(bound ? View.GONE : View.VISIBLE);
    }

    private void rebuild(List<ChannelDirectory.Entry> entries) {
        StringBuilder sig = new StringBuilder();
        for (ChannelDirectory.Entry e : entries) sig.append(e.key).append('\u0001').append(e.title).append('\u0002');
        String signature = sig.toString();
        if (signature.equals(builtSignature) && rows.size() == entries.size()) return;
        builtSignature = signature;
        Context c = root.getContext();
        list.removeAllViews();
        footer.removeAllViews();
        rows.clear();
        String group = null;
        for (ChannelDirectory.Entry e : entries) {
            if (!e.group.equals(group)) {
                if (ChannelDirectory.GROUP_TAIL.equals(e.group)) {
                    View sep = new View(c);
                    sep.setBackgroundColor(0x14ffffff);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TvStyle.px(c, 2));
                    p.topMargin = p.bottomMargin = TvStyle.px(c, 12);
                    footer.addView(sep, p);
                } else if (!e.group.isEmpty()) {
                    TextView label = TvStyle.keep(TvStyle.text(c, e.group, 20, TvStyle.FAINT, false));
                    label.setSingleLine(true);
                    label.setLetterSpacing(.08f);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    p.topMargin = TvStyle.px(c, 14);
                    p.bottomMargin = TvStyle.px(c, 4);
                    p.leftMargin = TvStyle.px(c, 76 + LEFT_SHIFT); // aligned with row labels
                    list.addView(label, p);
                }
                group = e.group;
            }
            rows.add(row(c, e));
        }
    }

    private Row row(Context c, ChannelDirectory.Entry e) {
        LinearLayout view = TvStyle.line(c);
        view.setPadding(TvStyle.px(c, 22 + LEFT_SHIFT), 0, TvStyle.px(c, 22 + RIGHT_SHIFT), 0);
        TextView icon = TvStyle.icon(c, e.icon == null ? "" : e.icon, 32, TvStyle.INK);
        icon.setAlpha(.9f);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(TvStyle.px(c, 40), ViewGroup.LayoutParams.MATCH_PARENT);
        ip.rightMargin = TvStyle.px(c, 14);
        view.addView(icon, ip);
        // Inside its own group "直播 · 体育" reads as "体育": the group header already says 直播.
        String shown = e.title;
        if (!e.group.isEmpty() && shown.startsWith(e.group + " · ")) shown = shown.substring(e.group.length() + 3);
        TextView title = TvStyle.text(c, shown, TvStyle.TEXT_ROW, TvStyle.INK, false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        view.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        View dot = new View(c);
        GradientDrawable red = new GradientDrawable();
        red.setShape(GradientDrawable.OVAL);
        red.setColor(TvStyle.BRAND);
        dot.setBackground(red);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(TvStyle.px(c, 12), TvStyle.px(c, 12));
        dp.leftMargin = TvStyle.px(c, 14);
        view.addView(dot, dp);
        LinearLayout target = ChannelDirectory.GROUP_TAIL.equals(e.group) ? footer : list;
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, TvStyle.px(c, ROW_H));
        if (target.getChildCount() > 0) rp.topMargin = TvStyle.px(c, ROW_GAP);
        target.addView(view, rp);
        return new Row(e, view, title, dot);
    }

    private void paint() {
        if (loginRow) TvStyle.row(header, focus < 0, false);
        else { header.setBackground(null); header.setScaleX(1f); header.setScaleY(1f); header.setElevation(0); name.setTextColor(TvStyle.INK); avatarIcon.setTextColor(TvStyle.INK); }
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            boolean focused = i == focus;
            TvStyle.row(r.view, focused, false);
            r.title.getPaint().setFakeBoldText(focused);
            r.title.invalidate();
            // 当前视频 is a soft (muted) row; idle rows use the spec's #dfe3ea ink.
            if (!focused) r.title.setTextColor(r.entry.kind == ChannelDirectory.KIND_VIDEO ? TvStyle.MUTED : 0xffdfe3ea);
            r.dot.setVisibility(i == current ? View.VISIBLE : View.INVISIBLE);
        }
    }

    /** Keeps the focused row inside the viewport with one row of look-ahead; transform-only. */
    private void scrollToFocus(boolean animate) {
        int viewportH = viewport.getHeight(), contentH = list.getHeight();
        if (viewportH <= 0 || contentH <= 0) { updateFade(); return; }
        float target = offset;
        if (focus <= 0) target = 0;
        else if (focus < rows.size() && rows.get(focus).view.getParent() == list) {
            View v = rows.get(focus).view;
            Context c = root.getContext();
            int ahead = TvStyle.px(c, ROW_H + ROW_GAP);
            int top = v.getTop() - ahead, bottom = v.getBottom() + ahead + TvStyle.px(c, 40);
            if (top < target) target = top;
            else if (bottom > target + viewportH) target = bottom - viewportH;
        }
        target = Math.max(0, Math.min(target, Math.max(0, contentH - viewportH)));
        offset = target;
        if (animate) Spring.to(list, Spring.TY, -target, Spring.SMOOTH);
        else Spring.set(list, Spring.TY, -target);
        updateFade();
    }

    private void updateFade() { viewport.invalidate(); }
}
