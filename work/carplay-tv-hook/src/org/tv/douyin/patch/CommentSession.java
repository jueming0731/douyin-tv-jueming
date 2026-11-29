package org.tv.douyin.patch;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Native comment binding for the v5 panel (spec 04). Opens the ORIGINAL permission-gated comment
 * dialog through {@link CommentActions#open}, keeps it alive but invisible (window alpha 0, no dim,
 * FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE, no window animation) so the remote keys stay with our
 * activity, and exposes the loaded native rows as immutable {@link Row}s for our own rendering.
 * Pagination (Ic), retry (Dc), reply expansion (reply-button holder click) and close (hide) all go
 * through CommentActions; comment like clicks the row's native digg view 0x7f0a0bf2.
 *
 * <p>Lifecycle: {@link #open(View)} → poll (50 ms, 2.5 s deadline) → OPEN; call {@link #refresh()}
 * from the layer tick; call {@link #close()} when leaving the comment view and {@link #release()}
 * when the owner is discarded. All calls on the main thread. The {@code KeySink} receives keys that
 * reach the native dialog before (or if) FLAG_NOT_FOCUSABLE takes effect; UP events are swallowed.
 *
 * <h3>Verified against smali (source inspection only)</h3>
 * CommentListFragment f.b.a.a.a.a.k.c (tag comment_fragment_tag): public fields K Dialog, S
 * RecyclerView, b0 CarPlayCommentAdapter f.b.a.a.a.a.k.e.a (items in inherited public L List), c0
 * header wrapper; adapter public getBasicItemViewType(I)I, onCreateBasicViewHolder(ViewGroup,I),
 * onBindBasicViewHolder(ViewHolder,I). Comment f.b.a.a.a.r.e.a public fields a cid, b text, d
 * create_time(I, seconds), e digg_count(I), g User, h reply_id, i user_digged(I), l label_text,
 * o reply_comment_total(J), v view kind (0/1 comment, 2 reply, 11 reply button). Reply button
 * f.b.a.a.a.r.e.c adds y parent id, z state (0 "展开%s条回复" with count o-D, 1 "展开更多回复",
 * 2 "收起", 3 loading, 4 hidden), D shown count. Comment like: NewCommentViewHolder (public field a =
 * comment) onClick(0x7f0a0bf2) → m9(r.b.a(2,[cid,aid,1|2,uid,label])) → CommentListFragment.m9 →
 * login gate → Mc → CommentDiggPresenter; success ub(cid) updates the adapter item.
 * CommentReplyViewHolder (public field c = comment) binds the same id through a butterknife
 * DebouncingOnClickListener (main-handler re-enable, safe for detached holders).
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Window invisibility vs. pagination: Ic()/Dc() are fragment calls that do not depend on the
 *   list being visible, but no run has confirmed that new pages keep arriving in b0.L while the
 *   window has alpha 0 and is not focusable. If the native fragment ever relies on its own scroll
 *   listener, auto load-more still works because we call Ic() explicitly.</li>
 * <li>Focus return: FLAG_NOT_FOCUSABLE is applied right after the dialog is shown; Android should
 *   hand window focus back to the activity, but this is not observed on the TV. Until it does, the
 *   installed dialog key listener forwards every key to the KeySink.</li>
 * <li>Whether showing the native dialog pauses playback or triggers native "comment open" side
 *   effects beyond the autoplay comment bit (cleared again by hide) is not observed.</li>
 * <li>Comment like for a holder bound outside the RecyclerView (we bind one when the row is not
 *   laid out) relies on the same detached-holder technique as CommentActions.expandReplies; the
 *   reply holder path dispatches through its f.b.a.a.a.r.d.a listener, whose network call was not
 *   traced. The panel verifies by re-reading user_digged/digg_count and reports failure.</li>
 * </ul>
 */
public final class CommentSession {
    public interface KeySink { boolean key(KeyEvent event); }
    public enum Phase { IDLE, OPENING, OPEN, FAILED }

    public static final int DIGG_VIEW = 0x7f0a0bf2;
    private static final String FRAGMENT = "f.b.a.a.a.a.k.c";
    private static final String COMMENT_HOLDER = "com.ss.android.ugc.aweme.comment.adapter.NewCommentViewHolder";
    private static final String REPLY_HOLDER = "com.ss.android.ugc.aweme.comment.adapter.CommentReplyViewHolder";
    private static final long OPEN_TIMEOUT_MS = 2500, ORPHAN_GUARD_MS = 3000, POLL_MS = 50;

    /** One rendered comment line. TOP rows carry their folded reply control (if any). */
    public static final class Row {
        public static final int TOP = 0, REPLY = 1, CONTROL = 2;
        public final String key, id, parentId, author, label, text;
        public final int type;
        public final long likes, replies, createTime;
        public final boolean liked;
        /** Native UrlModel avatar of the author, or null. */
        public final Object avatar;
        /** For TOP rows: the reply-button state text folded into the meta line ("12 条回复", "收起回复", ...). */
        public final String controlText;
        /** True when OK can expand/collapse/load replies through the native reply button. */
        public final boolean canToggle;
        final CommentActions.Entry entry, controlEntry;
        final Object nativeComment;
        final int inner, controlState;
        private Row(String key, int type, CommentActions.Entry entry, Object nativeComment, int inner, String id, String parentId,
                    String author, String label, String text, long likes, long replies, long createTime, boolean liked,
                    Object avatar, CommentActions.Entry controlEntry, int controlState, String controlText, boolean canToggle) {
            this.key = key; this.type = type; this.entry = entry; this.nativeComment = nativeComment; this.inner = inner;
            this.id = id; this.parentId = parentId; this.author = author; this.label = label; this.text = text;
            this.likes = likes; this.replies = replies; this.createTime = createTime; this.liked = liked; this.avatar = avatar;
            this.controlEntry = controlEntry; this.controlState = controlState; this.controlText = controlText; this.canToggle = canToggle;
        }
        public boolean canLike() { return type != CONTROL && !id.isEmpty(); }
        String signature() { return key + "|" + likes + "|" + liked + "|" + controlText + "|" + canToggle + "|" + text.length(); }
    }

    private final Activity activity;
    private final Handler ui;
    private final KeySink sink;
    private Phase phase = Phase.IDLE;
    private View root, nativeRoot;
    private String section = "", videoKey = "", failure = "";
    private CommentActions.Session session;
    private Window window;
    private Dialog boundDialog;
    private DialogInterface.OnKeyListener previousListener, installedListener;
    private List<Row> rows = Collections.emptyList();
    private boolean loading, hasMore, error;
    private int version, generation;
    private String signature = "";
    private long deadline, orphanUntil;
    private String orphanKey = "";
    private final Runnable poll = new Runnable() { @Override public void run() { pollTick(); } };

    public CommentSession(Activity activity, Handler ui, KeySink sink) {
        this.activity = activity;
        this.ui = ui != null ? ui : new Handler(Looper.getMainLooper());
        this.sink = sink;
    }

    public Phase phase() { return phase; }
    public boolean isOpen() { return phase == Phase.OPENING || phase == Phase.OPEN; }
    /** Increments whenever rows or loading/hasMore/error/phase change; re-render when it moves. */
    public int version() { return version; }
    public List<Row> rows() { return rows; }
    public boolean loading() { return loading; }
    public boolean hasMore() { return hasMore; }
    public boolean error() { return error; }
    /** Human-readable reason when phase is FAILED. */
    public String failure() { return failure; }

    /**
     * Opens the native comment list for the current item of {@code root} (pager or content root).
     * Returns false (phase FAILED with {@link #failure()}) when the native control is unavailable.
     */
    public boolean open(View root) {
        if (!main() || activity == null || activity.isFinishing() || root == null) return fail("评论暂时打不开");
        if (isOpen()) return true;
        CommentActions.State state;
        try { state = CommentActions.read(root); } catch (Throwable e) { return fail("评论暂时打不开"); }
        if (!state.available || !state.canOpen || state.key.isEmpty()) return fail("这条视频暂不支持评论");
        this.root = root;
        try { nativeRoot = NativeActions.currentContentRoot(activity); section = NativeActions.selectedSection(activity); }
        catch (Throwable e) { nativeRoot = null; section = ""; }
        videoKey = state.key;
        failure = "";
        CommentActions.Result result;
        try { result = CommentActions.open(root, state); } catch (Throwable e) { result = CommentActions.Result.ERROR; }
        if (result != CommentActions.Result.DISPATCHED) return fail("评论暂时打不开");
        phase = Phase.OPENING; deadline = SystemClock.uptimeMillis() + OPEN_TIMEOUT_MS; ++generation; bump();
        refresh();
        if (phase == Phase.OPENING) schedulePoll();
        return isOpen();
    }

    /** Re-reads the native session; call from the layer tick and after every action. */
    public void refresh() {
        if (!main()) return;
        guardOrphan();
        if (!isOpen()) return;
        if (activity.isFinishing() || root == null || !root.isAttachedToWindow() || !sameVideo()) { closeInternal("视频已切换"); return; }
        CommentActions.Session now;
        try { now = CommentActions.session(activity); } catch (Throwable e) { now = null; }
        if (phase == Phase.OPENING) {
            if (now != null && videoKey.equals(now.videoKey)) {
                if (!bind(now)) { closeNative(now); finishWith(Phase.FAILED, "评论暂时打不开"); return; }
            } else if (SystemClock.uptimeMillis() >= deadline) {
                orphanKey = videoKey; orphanUntil = SystemClock.uptimeMillis() + ORPHAN_GUARD_MS;
                finishWith(Phase.FAILED, "评论没有打开"); schedulePoll(); return;
            } else return;
        } else if (now == null || session == null || now.dialog != session.dialog || !videoKey.equals(now.videoKey)) {
            finishWith(Phase.FAILED, "评论已关闭"); return;
        }
        session = now;
        hideWindow();
        rebuild(now);
    }

    /** Requests the next native page (Ic). UNAVAILABLE while loading or without more. */
    public CommentActions.Result loadMore() {
        CommentActions.Session s = fresh();
        if (s == null) return CommentActions.Result.ITEM_CHANGED;
        CommentActions.Result r;
        try { r = CommentActions.requestMore(s); } catch (Throwable e) { r = CommentActions.Result.ERROR; }
        refreshSoon();
        return r;
    }

    /** Native retry (Dc) after a load error. */
    public CommentActions.Result retry() {
        CommentActions.Session s = fresh();
        if (s == null) return CommentActions.Result.ITEM_CHANGED;
        CommentActions.Result r;
        try { r = CommentActions.retry(s); } catch (Throwable e) { r = CommentActions.Result.ERROR; }
        refreshSoon();
        return r;
    }

    /**
     * Expands, loads more or collapses the replies of the thread {@code row} belongs to (a TOP row,
     * one of its replies, or an orphan CONTROL row) through the native reply button.
     */
    public CommentActions.Result toggleReplies(Row row) {
        CommentActions.Session s = fresh();
        if (s == null) return CommentActions.Result.ITEM_CHANGED;
        if (row == null) return CommentActions.Result.UNAVAILABLE;
        CommentActions.Entry target = row.type == Row.CONTROL ? row.entry : row.controlEntry != null ? row.controlEntry : row.entry;
        if (row.type == Row.REPLY) {
            target = null;
            for (Row r : rows) if (r.type == Row.TOP && r.id.equals(row.parentId)) { target = r.controlEntry != null ? r.controlEntry : r.entry; break; }
            if (target == null) for (Row r : rows) if (r.type == Row.CONTROL && r.parentId.equals(row.parentId)) { target = r.entry; break; }
        }
        if (target == null) return CommentActions.Result.UNAVAILABLE;
        CommentActions.Result r;
        try { r = CommentActions.expandReplies(s, target); } catch (Throwable e) { r = CommentActions.Result.ERROR; }
        refreshSoon();
        return r;
    }

    /** Clicks the native digg view of this comment's holder (laid out or freshly bound). */
    public CommentActions.Result like(Row row) {
        if (!main()) return CommentActions.Result.WRONG_THREAD;
        CommentActions.Session s = fresh();
        if (s == null) return CommentActions.Result.ITEM_CHANGED;
        if (row == null || !row.canLike()) return CommentActions.Result.UNAVAILABLE;
        try {
            Object fragment = fragment();
            if (fragment == null || field(fragment, "K") != s.dialog) return CommentActions.Result.ITEM_CHANGED;
            Object adapter = field(fragment, "b0");
            List<?> items = items(adapter);
            if (items == null || row.inner < 0 || row.inner >= items.size() || items.get(row.inner) != row.nativeComment) return CommentActions.Result.ITEM_CHANGED;
            Object holder = null;
            try { holder = s.list.getClass().getMethod("findViewHolderForAdapterPosition", int.class).invoke(s.list, row.inner + s.headerCount); }
            catch (Throwable ignored) {}
            if (!holds(holder, row.nativeComment)) {
                if (!(s.list instanceof ViewGroup)) return CommentActions.Result.UNAVAILABLE;
                int type = ((Number) adapter.getClass().getMethod("getBasicItemViewType", int.class).invoke(adapter, row.inner)).intValue();
                holder = adapter.getClass().getMethod("onCreateBasicViewHolder", ViewGroup.class, int.class).invoke(adapter, s.list, type);
                Method binder = null;
                for (Method m : adapter.getClass().getMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (m.getName().equals("onBindBasicViewHolder") && p.length == 2 && p[0].isInstance(holder) && p[1] == int.class) { binder = m; break; }
                }
                if (binder == null) return CommentActions.Result.UNAVAILABLE;
                binder.invoke(adapter, holder, row.inner);
                if (!holds(holder, row.nativeComment)) return CommentActions.Result.UNAVAILABLE;
            }
            Object raw = field(holder, "itemView");
            if (!(raw instanceof View)) return CommentActions.Result.UNAVAILABLE;
            View digg = ((View) raw).findViewById(DIGG_VIEW);
            if (!VideoActions.actionable(digg)) return CommentActions.Result.UNAVAILABLE;
            boolean clicked = digg.performClick();
            refreshSoon();
            return clicked ? CommentActions.Result.DISPATCHED : CommentActions.Result.UNAVAILABLE;
        } catch (Throwable failure) { return CommentActions.Result.ERROR; }
    }

    /** Closes the native dialog through its own hide(); safe to call repeatedly. */
    public void close() {
        if (!main()) return;
        if (phase == Phase.OPENING) { orphanKey = videoKey; orphanUntil = SystemClock.uptimeMillis() + ORPHAN_GUARD_MS; }
        CommentActions.Session current = session;
        if (current == null && isOpen()) { try { current = CommentActions.session(activity); } catch (Throwable ignored) {} }
        String key = videoKey;
        restoreListener();
        if (current != null && key.equals(current.videoKey)) closeNative(current);
        finishWith(Phase.IDLE, "");
        if (orphanUntil > SystemClock.uptimeMillis()) schedulePoll();
    }

    /** Owner teardown: closes the native dialog and stops polling. */
    public void release() { close(); orphanUntil = 0; ui.removeCallbacks(poll); }

    // ---------------------------------------------------------------- internals

    private boolean fail(String reason) { finishWith(Phase.FAILED, reason); return false; }

    private void closeInternal(String reason) {
        CommentActions.Session current = session;
        if (current == null) { try { current = CommentActions.session(activity); } catch (Throwable ignored) {} }
        restoreListener();
        if (current != null && videoKey.equals(current.videoKey)) closeNative(current);
        else if (phase == Phase.OPENING) { orphanKey = videoKey; orphanUntil = SystemClock.uptimeMillis() + ORPHAN_GUARD_MS; schedulePoll(); }
        finishWith(Phase.FAILED, reason);
    }

    private void finishWith(Phase next, String reason) {
        if (next != Phase.OPENING && next != Phase.OPEN) restoreListener();
        phase = next; failure = reason == null ? "" : reason; session = null; window = null; boundDialog = null;
        rows = Collections.emptyList(); loading = false; hasMore = false; error = false; signature = "";
        ++generation; bump();
    }

    private static void closeNative(CommentActions.Session current) {
        CommentActions.Result r;
        try { r = CommentActions.close(current); } catch (Throwable e) { r = CommentActions.Result.ERROR; }
        if (r == CommentActions.Result.DISPATCHED) return;
        // Fallback only when the native hide() is unreachable: dismissing the fragment's dialog runs
        // DialogFragment.onDismiss, so an invisible window can never stay behind.
        try { if (current.dialog != null && current.dialog.isShowing()) current.dialog.dismiss(); } catch (Throwable ignored) {}
    }

    /** A dialog that shows up after we gave up (timeout/close during OPENING) is closed natively. */
    private void guardOrphan() {
        if (orphanUntil == 0) return;
        if (SystemClock.uptimeMillis() > orphanUntil) { orphanUntil = 0; orphanKey = ""; return; }
        if (isOpen() && orphanKey.equals(videoKey)) return;
        try {
            CommentActions.Session late = CommentActions.session(activity);
            if (late != null && orphanKey.equals(late.videoKey)) { closeNative(late); orphanUntil = 0; orphanKey = ""; }
        } catch (Throwable ignored) {}
    }

    private void schedulePoll() { ui.removeCallbacks(poll); ui.postDelayed(poll, POLL_MS); }

    private void pollTick() {
        if (activity == null || activity.isFinishing()) return;
        refresh();
        if (phase == Phase.OPENING || orphanUntil > SystemClock.uptimeMillis()) schedulePoll();
    }

    private void refreshSoon() {
        final int token = generation;
        ui.postDelayed(new Runnable() { @Override public void run() { if (token == generation) refresh(); } }, 120);
    }

    private CommentActions.Session fresh() {
        if (!main() || phase != Phase.OPEN) return null;
        refresh();
        return phase == Phase.OPEN ? session : null;
    }

    private boolean sameVideo() {
        try {
            if (!section.equals(NativeActions.selectedSection(activity))) return false;
            if (nativeRoot != null && nativeRoot != NativeActions.currentContentRoot(activity)) return false;
            CommentActions.State now = CommentActions.read(root);
            return now.available && videoKey.equals(now.key);
        } catch (Throwable e) { return false; }
    }

    private boolean bind(CommentActions.Session nativeSession) {
        Window candidate = nativeSession.dialog.getWindow();
        if (candidate == null) return false;
        try { previousListener = readListener(nativeSession.dialog); } catch (Throwable unreadable) { previousListener = null; }
        installedListener = new DialogInterface.OnKeyListener() {
            @Override public boolean onKey(DialogInterface dialog, int code, KeyEvent event) {
                // Keys only reach the dialog until FLAG_NOT_FOCUSABLE hands focus back; never let the
                // invisible native list or its BACK handling act on them.
                if (sink != null && event != null) { try { sink.key(event); } catch (Throwable ignored) {} }
                return true;
            }
        };
        try { nativeSession.dialog.setOnKeyListener(installedListener); } catch (Throwable e) { installedListener = null; }
        session = nativeSession; window = candidate; boundDialog = nativeSession.dialog;
        try { candidate.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); } catch (Throwable ignored) {}
        try { candidate.setWindowAnimations(0); } catch (Throwable ignored) {}
        phase = Phase.OPEN; ui.removeCallbacks(poll); bump();
        hideWindow();
        // Native onResume may assign its own car-sized window after show(); re-apply once more.
        final int token = generation;
        try { candidate.getDecorView().post(new Runnable() { @Override public void run() { if (token == generation && phase == Phase.OPEN) hideWindow(); } }); }
        catch (Throwable ignored) {}
        return true;
    }

    private void hideWindow() {
        Window w = window;
        if (w == null) return;
        try {
            WindowManager.LayoutParams a = w.getAttributes();
            int flags = (a.flags | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                    & ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            if (a.alpha != 0f || a.dimAmount != 0f || a.flags != flags || a.windowAnimations != 0) {
                a.alpha = 0f; a.dimAmount = 0f; a.flags = flags; a.windowAnimations = 0;
                w.setAttributes(a);
            }
        } catch (Throwable ignored) {}
    }

    private void restoreListener() {
        Dialog dialog = boundDialog;
        if (dialog != null && installedListener != null) {
            try { if (readListener(dialog) == installedListener) dialog.setOnKeyListener(previousListener); }
            catch (Throwable unreadable) { try { dialog.setOnKeyListener(previousListener); } catch (Throwable ignored) {} }
        }
        installedListener = null; previousListener = null;
    }

    private void rebuild(CommentActions.Session s) {
        List<?> items = null;
        try { Object fragment = fragment(); if (fragment != null && field(fragment, "K") == s.dialog) items = items(field(fragment, "b0")); }
        catch (Throwable ignored) {}
        // Native rows indexed by inner adapter position.
        ArrayList<Object[]> raw = new ArrayList<>();          // {Entry, nativeComment}
        for (CommentActions.Entry e : s.entries) {
            int inner = e.index - s.headerCount;
            Object nat = items != null && inner >= 0 && inner < items.size() ? items.get(inner) : null;
            if (nat != null && !e.id.equals(VideoActions.string(VideoActions.safeField(nat, "a")))) nat = null;
            raw.add(new Object[]{e, nat});
        }
        // Reply buttons by parent id.
        Map<String, Object[]> controls = new HashMap<>();
        for (Object[] r : raw) { CommentActions.Entry e = (CommentActions.Entry) r[0]; if (e.kind == 11 && !e.parentId.isEmpty() && !controls.containsKey(e.parentId)) controls.put(e.parentId, r); }
        ArrayList<Row> next = new ArrayList<>();
        java.util.HashSet<String> folded = new java.util.HashSet<>();
        for (Object[] r : raw) {
            CommentActions.Entry e = (CommentActions.Entry) r[0];
            if (e.kind == 2 || e.kind == 11) continue;
            if (!e.id.isEmpty() && controls.containsKey(e.id)) folded.add(e.id);
        }
        for (Object[] r : raw) {
            CommentActions.Entry e = (CommentActions.Entry) r[0];
            Object nat = r[1];
            int inner = e.index - s.headerCount;
            if (e.kind == 11) {
                if (folded.contains(e.parentId)) continue;
                int state = e.replyState;
                if (state == 4) continue;
                String text = controlText(e, nat, false);
                next.add(new Row("c:" + e.parentId + ":" + inner, Row.CONTROL, e, nat, inner, e.id, e.parentId, "", "", text,
                        0, 0, 0, false, null, e, state, text, e.canExpand()));
                continue;
            }
            Object user = VideoActions.safeField(nat, "g");
            Object avatar = VideoActions.avatarOf(user);
            String label = VideoActions.string(VideoActions.safeField(nat, "l")).trim();
            long created = VideoActions.number(VideoActions.safeField(nat, "d"), 0);
            boolean liked = VideoActions.number(VideoActions.safeField(nat, "i"), 0) == 1;
            long likes = nat != null ? VideoActions.number(VideoActions.safeField(nat, "e"), e.likes) : e.likes;
            String author = e.author.trim();
            if (e.kind == 2) {
                next.add(new Row("r:" + e.id + ":" + (e.id.isEmpty() ? inner : 0), Row.REPLY, e, nat, inner, e.id, e.parentId, author, label, e.text,
                        likes, 0, created, liked, avatar, null, -1, "", controls.containsKey(e.parentId)));
                continue;
            }
            Object[] control = e.id.isEmpty() ? null : controls.get(e.id);
            CommentActions.Entry ce = control == null ? null : (CommentActions.Entry) control[0];
            String ctext = "";
            boolean toggle = false;
            int cstate = -1;
            if (ce != null && ce.replyState != 4) { ctext = controlText(ce, control[1], true); toggle = ce.canExpand(); cstate = ce.replyState; }
            else if (ce == null && e.replies > 0) { ctext = e.replies + " 条回复"; toggle = false; }
            next.add(new Row("t:" + e.id + ":" + (e.id.isEmpty() ? inner : 0), Row.TOP, e, nat, inner, e.id, e.parentId, author, label, e.text,
                    likes, e.replies, created, liked, avatar, ce, cstate, ctext, toggle));
        }
        StringBuilder sig = new StringBuilder();
        sig.append(s.loading).append(s.hasMore).append(s.error).append('#');
        for (Row r : next) sig.append(r.signature()).append('\n');
        loading = s.loading; hasMore = s.hasMore; error = s.error;
        String now = sig.toString();
        if (!now.equals(signature)) { signature = now; rows = Collections.unmodifiableList(next); bump(); }
    }

    /** Native reply-button texts (strings 0x7f11044d/e/f), shortened for the folded meta line. */
    private static String controlText(CommentActions.Entry control, Object nat, boolean folded) {
        switch (control.replyState) {
            case 0: {
                long shown = VideoActions.number(VideoActions.safeField(nat, "D"), 0);
                long rest = Math.max(0, control.replies - shown);
                if (rest <= 0) return "展开回复";
                return folded ? rest + " 条回复" : "展开 " + rest + " 条回复";
            }
            case 1: return "展开更多回复";
            case 2: return "收起回复";
            case 3: return "加载中…";
            default: return "";
        }
    }

    private Object fragment() throws ReflectiveOperationException {
        Object manager = activity.getClass().getMethod("getSupportFragmentManager").invoke(activity);
        Object fragment = manager.getClass().getMethod("K", String.class).invoke(manager, "comment_fragment_tag");
        return VideoActions.isClass(fragment, FRAGMENT) ? fragment : null;
    }

    private static List<?> items(Object adapter) {
        Object list = VideoActions.safeField(adapter, "L");
        return list instanceof List ? (List<?>) list : null;
    }

    private static boolean holds(Object holder, Object comment) {
        if (holder == null || comment == null) return false;
        if (VideoActions.isClass(holder, COMMENT_HOLDER)) return VideoActions.safeField(holder, "a") == comment;
        if (VideoActions.isClass(holder, REPLY_HOLDER)) return VideoActions.safeField(holder, "c") == comment;
        return false;
    }

    private static Object field(Object value, String name) throws ReflectiveOperationException { return value.getClass().getField(name).get(value); }

    private static DialogInterface.OnKeyListener readListener(Dialog dialog) throws ReflectiveOperationException {
        Field f = Dialog.class.getDeclaredField("mOnKeyListener");
        f.setAccessible(true);
        Object raw = f.get(dialog);
        return raw instanceof DialogInterface.OnKeyListener ? (DialogInterface.OnKeyListener) raw : null;
    }

    private void bump() { version++; }
    private static boolean main() { return Looper.myLooper() == Looper.getMainLooper(); }
}
