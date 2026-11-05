package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v5 right panel "这条视频" (docs/tv-redesign-v5.html screens 03, 04, 05 and 07-right). A floating
 * 600 px sheet 40 px from the top/right/bottom edges, tinted by {@link TvUi.Host#tint()}, with an
 * author card and one 68 px row per action the current item really supports. Sub-views (评论,
 * 清晰度, 播放设置, 多个话题, 只看某人) replace the list in place inside the same sheet.
 *
 * <p>Keys (DOWN events; UP of handled keys is consumed): UP/DOWN move (no wrap, repeats allowed),
 * OK executes, LEFT/BACK go out one level (sub-view → list → close), MENU closes, RIGHT likes the
 * focused comment in the comment view. Like/favourite/follow keep the panel open; the row shows the
 * native state re-read every 250 ms and a host hint reports failure when the state did not change
 * within 2.5 s (or reverted within 6 s). No Toast/Dialog is ever created.
 *
 * <p>Applies to every short-video page whose native ViewPager2 the host returns from
 * {@link TvUi.Host#feedPager()} (CarPlayMainActivity feeds, DetailActivity). Without a current
 * item only 清晰度 and 播放设置 are listed.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>All native paths come from smali reading (see {@link VideoActions} and
 *   {@link CommentSession}); none has been observed in a harness, full online run or on a TV.</li>
 * <li>"循环当前" is what the car app does when its AutoPlayManager switch is off (the original
 *   player repeats the item); that repeat is inferred, not observed.</li>
 * <li>Quality availability uses {@link QualityPolicy#currentDiagnostics()} of the playing video;
 *   when it is missing (e.g. AUTO or before the first selection) every option is listed.</li>
 * <li>'正在直播' rows come from {@link FollowActions#items}, which only reads while the native follow
 *   page is foreground; the native rooms carry no avatar, so a ringed placeholder is drawn.</li>
 * </ul>
 */
public final class VideoPanel implements TvUi.Layer {

    /** Navigation the host performs for the panel. All calls on the main thread, panel already closed. */
    public interface Listener {
        /** Open our author-works grid (do not open the native profile activity). */
        void onOpenAuthor(String uid, String secUid, String nickname);
        /** Open our music grid; {@code musicId} is the native Music.getMid(). */
        void onOpenMusic(String musicId, String name);
        /** Open our topic grid; {@code cid} is TextExtraStruct.getHashTagId() / Challenge.getCid(). */
        void onOpenTopic(String cid, String name);
        /** 关注 channel: play only this person's works ("只看 @某某"). */
        void onOnlyPerson(Person p);
        /** 关注 channel: back to the full follow feed. */
        void onAllFeed();
        /** 清屏 changed (also persisted; read with {@link VideoPanel#isClean}). Panel stays open. */
        default void onCleanChanged(boolean clean) {}
        /** 播放完 / 画面 / 清晰度 changed. Panel stays open. */
        default void onPlaybackSettingChanged() {}
    }

    /** One followed person for the 只看某人 view (data comes from the host). */
    public static final class Person {
        public final String name, uid, secUid;
        /** Native UrlModel (or null); bound through the original image loader. */
        public final Object avatar;
        public final boolean live;
        /** Works count, -1 when unknown (then no value is shown). */
        public final long awemeCount;
        public Person(String name, Object avatar, String uid, String secUid, boolean live) { this(name, avatar, uid, secUid, live, -1); }
        public Person(String name, Object avatar, String uid, String secUid, boolean live, long awemeCount) {
            this.name = name == null ? "" : name; this.avatar = avatar; this.uid = uid == null ? "" : uid;
            this.secUid = secUid == null ? "" : secUid; this.live = live; this.awemeCount = awemeCount;
        }
    }

    /** Sub-view keys for {@link #startIn(String)}. */
    public static final String MAIN = "main", COMMENTS = "comments", QUALITY = "quality", PLAYBACK = "playback", TOPICS = "topics", ONLY_PERSON = "only", EPISODES = "episodes";

    private static final String PREFS = "tv_playback", CLEAN = "clean";
    private static final int[] QUALITY_VALUES = {QualityPolicy.MAX, QualityPolicy.QHD, QualityPolicy.FULL_HD, QualityPolicy.HD, QualityPolicy.AUTO};
    private static final String[] QUALITY_LABELS = {"最高可用", "2K", "1080P", "720P", "自动"};
    private static final int K_ROW = 0, K_SUB = 1, K_HEADER = 2, K_GROUP = 3, K_CARD = 4, K_COMMENT = 5, K_STATUS = 6;
    /** Rows moved from 40 to SHEET_INSET from the sheet edge; inner paddings grow by this so text stays put. */
    private static final int EDGE_SHIFT = 40 - TvStyle.SHEET_INSET;
    private static final long VERIFY_MS = 2500, WATCH_MS = 6000, TICK_MS = 250;

    private final TvUi.Host host;
    private final Activity activity;
    private Listener listener;
    private final FrameLayout root, sheet;
    private final ScrollView scroll;
    private final LinearLayout content, stats;
    private final TextView statsMain, statsMore;
    /** Height kept free at the bottom of the sheet for the playback numbers. */
    private static final int STATS_BAND = 112;
    private final CommentSession comments;
    private final ArrayList<Slot> slots = new ArrayList<>();
    private final Map<String, Pending> pendings = new HashMap<>();
    private VideoActions.Snapshot snap = VideoActions.Snapshot.EMPTY;
    private List<Person> people = Collections.emptyList();
    private boolean followChannel, open, hadItem;
    private String view = MAIN, focusKey = "", focusFallback = "", returnKey = "", startIn;
    private int focusIndex = -1, tint, commentVersion = -1;
    private long missingSince;

    public VideoPanel(TvUi.Host host) { this(host, null); }

    public VideoPanel(TvUi.Host host, Listener listener) {
        this.host = host;
        this.listener = listener;
        this.activity = host.activity();
        Context c = activity;
        root = new FrameLayout(c);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setClipChildren(false);
        root.setFocusable(false);
        sheet = new FrameLayout(c);
        sheet.setClipChildren(false);
        FrameLayout.LayoutParams sp = TvStyle.frame(px(TvStyle.RIGHT_PANEL_W), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.RIGHT | Gravity.TOP);
        sp.topMargin = sp.bottomMargin = sp.rightMargin = px(TvStyle.FLOAT_GAP);
        root.addView(sheet, sp);
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        // The list never draws outside its own band: long lists (comments) used to paint past the
        // sheet's top and over the footer. Rows keep their focus lift inside the content's side
        // padding, and the band's edges fade instead of cutting rows off.
        scroll.setClipToPadding(true);
        scroll.setClipChildren(true);
        scroll.setPadding(0, px(44), 0, px(28));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(px(40));
        FrameLayout.LayoutParams scrollParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        scrollParams.bottomMargin = px(STATS_BAND); // the playback numbers own the bottom of the sheet
        sheet.addView(scroll, scrollParams);
        // ---- footer: what is actually playing (decoded size · bitrate · frame rate, then codec · source)
        stats = TvStyle.column(c);
        stats.setPadding(px(62), px(16), px(62), px(28)); // aligned with the rows' icon column
        View rule = new View(c); rule.setBackgroundColor(0x1fffffff);
        stats.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
        statsMain = TvStyle.digits(TvStyle.text(c, "", 22, 0xd9ffffff, false));
        statsMain.setSingleLine(true); statsMain.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statsMain.setTag("panel-stats");
        LinearLayout.LayoutParams mainParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mainParams.topMargin = px(14);
        stats.addView(statsMain, mainParams);
        statsMore = TvStyle.digits(TvStyle.text(c, "", 18, TvStyle.MUTED, false));
        statsMore.setSingleLine(true); statsMore.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        moreParams.topMargin = px(4);
        stats.addView(statsMore, moreParams);
        sheet.addView(stats, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        content = TvStyle.column(c);
        // Rows sit SHEET_INSET from the sheet edge with concentric corners (ROW_RADIUS = sheet − inset);
        // everything keeps its text column at 40 + its own padding via EDGE_SHIFT.
        content.setPadding(px(TvStyle.SHEET_INSET), 0, px(TvStyle.SHEET_INSET), px(16));
        scroll.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        comments = new CommentSession(activity, host.ui(), event -> { if (open) key(event); return true; });
        tint = host.tint();
        sheet.setBackground(TvStyle.sheet(c, tint, TvStyle.SHEET_RADIUS));
        SmoothRect.clip(sheet, px(TvStyle.SHEET_RADIUS)); // nothing inside paints past the sheet's edge
        TvStyle.shadow(sheet, TvStyle.SHADOW_HIGH);
        sheet.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------ host-facing API

    public void setListener(Listener listener) { this.listener = listener; if (open) refreshView(); }

    /** True while the native 关注 feed is the current channel: adds the first row '只看某人'. */
    public void setFollowChannel(boolean follow) { if (followChannel == follow) return; followChannel = follow; if (open) refreshView(); }

    /** People for the '我关注的人' group (native following list read by the host). Empty hides the group. */
    public void setFollowPeople(List<Person> list) {
        people = list == null ? Collections.<Person>emptyList() : Collections.unmodifiableList(new ArrayList<>(list));
        if (open && ONLY_PERSON.equals(view)) refreshView();
    }

    /** Next {@link #onOpen()} starts in this sub-view (e.g. the channel list's shortcut); one-shot. */
    public void startIn(String sub) { startIn = sub; }

    /** Persisted 清屏 flag (SharedPreferences 'tv_playback' key 'clean'); the HUD reads it. */
    public static boolean isClean(Context context) {
        try { return context.getApplicationContext().getSharedPreferences(PREFS, 0).getBoolean(CLEAN, false); }
        catch (Throwable unavailable) { return false; }
    }

    public static void setClean(Context context, boolean clean) {
        try { context.getApplicationContext().getSharedPreferences(PREFS, 0).edit().putBoolean(CLEAN, clean).apply(); }
        catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ TvUi.Layer

    @Override public View view() { return root; }
    @Override public boolean shrinksVideo() { return true; }

    @Override public void onOpen() {
        open = true;
        updateTint();
        snap = VideoActions.snapshot(pager());
        hadItem = snap.available; missingSince = 0;
        String first = startIn; startIn = null;
        view = MAIN; focusKey = ""; focusFallback = ""; focusIndex = -1; returnKey = "";
        List<Spec> main = mainSpecs();
        focusKey = followChannel && has(main, "only") ? "only" : has(main, "like") ? "like" : firstRow(main); // spec 07: 菜单 → 确定 → 选人
        render(main, true);
        scroll.scrollTo(0, 0);
        if (first != null && !MAIN.equals(first)) {
            String from = TOPICS.equals(first) ? "topic" : first;
            if (has(main, from)) enterSub(first, from);
        }
        updateStats();
        TvStyle.enter(sheet, px(48));
    }

    /** Footer numbers of the playing video; "正在获取播放参数" until the decoder has reported. */
    private void updateStats() {
        QualityPolicy.LiveStats live = null;
        try { live = QualityPolicy.liveStats(); } catch (Throwable unavailable) { live = null; }
        String main = live == null ? "正在获取播放参数" : live.primary(), more = live == null ? "" : live.secondary();
        if (!main.contentEquals(statsMain.getText())) statsMain.setText(main);
        if (!more.contentEquals(statsMore.getText())) statsMore.setText(more);
        int shown = more.isEmpty() ? View.GONE : View.VISIBLE;
        if (statsMore.getVisibility() != shown) statsMore.setVisibility(shown);
    }

    @Override public void onClose() {
        open = false;
        comments.close();
        commentVersion = -1;
        TvStyle.exit(sheet, px(48), null);
    }

    @Override public void tick() {
        if (!open) return;
        updateTint();
        updateStats();
        VideoActions.Snapshot now = VideoActions.snapshot(pager());
        if (now.available) {
            missingSince = 0;
            if (snap.available && !snap.sameItem(now)) {
                // The item changed underneath (should not happen while a layer blocks advance).
                if (COMMENTS.equals(view)) comments.close();
                if (!QUALITY.equals(view) && !PLAYBACK.equals(view) && !ONLY_PERSON.equals(view)) {
                    view = MAIN; snap = now; hadItem = true;
                    List<Spec> main = mainSpecs();
                    focusKey = followChannel && has(main, "only") ? "only" : has(main, "like") ? "like" : firstRow(main); // spec 07: 菜单 → 确定 → 选人 focusIndex = -1;
                    render(main, true); scroll.scrollTo(0, 0);
                    return;
                }
            }
            snap = now; hadItem = true;
        } else if (hadItem) {
            long t = SystemClock.uptimeMillis();
            if (missingSince == 0) missingSince = t;
            else if (t - missingSince > 1500) { host.close(this); return; }
        }
        if (COMMENTS.equals(view)) {
            comments.refresh();
            commentVersion = comments.version();
            refreshView();
            maybeLoadMore();
        } else refreshView();
    }

    @Override public boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        if (!handled(code)) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean first = event.getRepeatCount() == 0;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: move(-1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(1); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (first) activate(); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (first) back(); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (first && COMMENTS.equals(view)) likeFocusedComment(); break;
            default: // MENU family
                if (first) host.close(this); break;
        }
        return true;
    }

    private static boolean handled(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_TV_CONTENTS_MENU: case KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU:
                return true;
            default: return false;
        }
    }

    // ------------------------------------------------------------------ navigation

    private void back() {
        if (MAIN.equals(view)) { host.close(this); return; }
        if (COMMENTS.equals(view)) comments.close();
        String target = returnKey;
        view = MAIN; focusKey = target; focusFallback = ""; focusIndex = -1;
        render(mainSpecs(), true);
        scroll.scrollTo(0, 0);
        reveal(false);
        TvStyle.enter(content, -px(24));
    }

    private void enterSub(String sub, String fromKey) {
        returnKey = fromKey;
        view = sub; focusKey = ""; focusFallback = ""; focusIndex = -1;
        if (COMMENTS.equals(sub)) {
            commentVersion = -1;
            comments.open(pager());
            commentVersion = comments.version();
        } else if (QUALITY.equals(sub)) {
            focusKey = "q:" + QualityPolicy.getQuality(activity);
        } else if (EPISODES.equals(sub)) {
            for (TheaterEpisodes.Episode e : TheaterEpisodes.episodes(activity)) if (e.current) { focusKey = "e:" + e.seq; break; }
        }
        render(specsFor(sub), true);
        scroll.scrollTo(0, 0);
        TvStyle.enter(content, px(24));
    }

    private void move(int delta) {
        if (slots.isEmpty()) return;
        int i = focusIndex;
        while (true) {
            i += delta;
            if (i < 0 || i >= slots.size()) return;          // no wrap
            if (slots.get(i).spec.focusable) break;
        }
        setFocus(i);
        applyFocus();
        reveal(true);
        if (COMMENTS.equals(view)) maybeLoadMore();
    }

    private void activate() {
        if (focusIndex < 0 || focusIndex >= slots.size()) return;
        Spec s = slots.get(focusIndex).spec;
        if (s.focusable && s.action != null) s.action.run();
    }

    // ------------------------------------------------------------------ specs

    private void refreshView() { if (open) render(specsFor(view), false); }

    private List<Spec> specsFor(String v) {
        if (COMMENTS.equals(v)) return commentSpecs();
        if (QUALITY.equals(v)) return qualitySpecs();
        if (PLAYBACK.equals(v)) return playbackSpecs();
        if (TOPICS.equals(v)) return topicSpecs();
        if (ONLY_PERSON.equals(v)) return onlySpecs();
        if (EPISODES.equals(v)) return episodeSpecs();
        return mainSpecs();
    }

    private List<Spec> mainSpecs() {
        final VideoActions.Snapshot s = snap;
        ArrayList<Spec> out = new ArrayList<>();
        if (s.available && (!s.nickname.isEmpty() || !s.authorUid.isEmpty())) {
            Spec card = new Spec("card", K_CARD);
            card.label = "@" + (s.nickname.isEmpty() ? "抖音用户" : s.nickname);
            StringBuilder stats = new StringBuilder();
            // Feed User objects often carry no counts (0): show only real, positive numbers.
            if (s.followerCount > 0) stats.append("粉丝 ").append(TvStyle.count(s.followerCount));
            if (s.awemeCount > 0) stats.append(stats.length() > 0 ? " · " : "").append("作品 ").append(TvStyle.count(s.awemeCount));
            card.sub = stats.toString();
            card.avatar = s.avatar; card.ring = s.live;
            if (s.canFollow) { card.pillText = "关注"; card.pillFollowing = false; card.focusable = true; card.action = this::follow; }
            else if (s.following()) {
                card.pillText = "已关注"; card.pillFollowing = true;
                card.focusable = s.canUnfollow; card.action = s.canUnfollow ? (Runnable) this::unfollow : null;
            }
            out.add(card);
        }
        if (followChannel && listener != null) out.add(row("only", "person", "只看某人", "", () -> enterSub(ONLY_PERSON, "only")));
        if (s.canEnterLive) out.add(row("live", "live_tv", "进入直播间", "", this::enterLive));
        if (s.canLike) {
            Spec like = row("like", s.liked ? "favorite" : "favorite_border", s.liked ? "已点赞" : "点赞", count(s.diggCount), this::toggleLike);
            if (s.liked) like.iconColor = TvStyle.BRAND;
            out.add(like);
        }
        if (s.canComment) out.add(row("comments", "chat_bubble_outline", "评论", count(s.commentCount), () -> enterSub(COMMENTS, "comments")));
        if (s.canFavorite) out.add(row("favorite", s.favorited ? "star" : "star_border", s.favorited ? "已收藏" : "收藏", count(s.collectCount), this::toggleFavorite));
        if (listener != null && s.available && !s.authorUid.isEmpty()) {
            out.add(row("works", "grid_view", "作者作品", count(s.awemeCount), () -> leave(() -> listener.onOpenAuthor(s.authorUid, s.authorSecUid, s.nickname))));
        }
        if (listener != null && s.hasMusic) {
            out.add(row("music", "music_note", "音乐 · " + s.musicName, "", () -> {
                if (!s.musicOffline.isEmpty()) { host.hint(s.musicOffline); return; }   // native shows getOfflineDesc instead of opening
                leave(() -> listener.onOpenMusic(s.musicId, s.musicName));
            }));
        }
        if (listener != null && !s.topics.isEmpty()) {
            final VideoActions.Topic t = s.topics.get(0);
            if (s.topics.size() == 1) out.add(row("topic", "tag", "话题 · " + t.name, "", () -> leave(() -> listener.onOpenTopic(t.id, t.name))));
            else out.add(row("topic", "tag", "话题 · " + t.name, "共 " + s.topics.size() + " 个", () -> enterSub(TOPICS, "topic")));
        }
        // 短剧: the album's episodes (native list), the playing one marked.
        List<TheaterEpisodes.Episode> episodes = TheaterEpisodes.episodes(activity);
        if (!episodes.isEmpty()) {
            String at = "共 " + episodes.size() + " 集";
            for (TheaterEpisodes.Episode e : episodes) if (e.current) { at = "第 " + e.seq + " 集 / 共 " + episodes.size() + " 集"; break; }
            out.add(row("episodes", "video_library", "选集", at, () -> enterSub(EPISODES, "episodes")));
        }
        out.add(row("quality", "high_quality", "清晰度", qualityValue(), () -> enterSub(QUALITY, "quality")));
        out.add(row("playback", "tune", "播放设置", "", () -> enterSub(PLAYBACK, "playback")));
        return out;
    }

    private List<Spec> commentSpecs() {
        ArrayList<Spec> out = new ArrayList<>();
        Spec head = new Spec("head", K_HEADER);
        head.label = "评论";
        head.sub = snap.commentCount >= 0 ? snap.commentCount + " 条" : "";
        out.add(head);
        CommentSession.Phase phase = comments.phase();
        if (phase == CommentSession.Phase.OPENING) { out.add(status("status", "正在打开评论…", null)); return out; }
        if (phase != CommentSession.Phase.OPEN) {
            String reason = comments.failure().isEmpty() ? "评论没有打开" : comments.failure();
            out.add(status("status", reason + "，按确定重试", this::reopenComments));
            return out;
        }
        for (final CommentSession.Row r : comments.rows()) {
            Spec c = new Spec(r.key, K_COMMENT);
            c.row = r; c.focusable = true;
            c.fallback = r.type == CommentSession.Row.REPLY ? "t:" + r.parentId + ":0" : "";
            c.action = () -> toggleReplies(r);
            out.add(c);
        }
        boolean empty = comments.rows().isEmpty();
        if (comments.error()) out.add(status("status", "加载失败，按确定重试", this::retryComments));
        else if (comments.loading()) out.add(status("status", "加载中…", null));
        else if (empty) out.add(status("status", comments.hasMore() ? "加载中…" : "还没有评论", null));
        else if (!comments.hasMore()) out.add(status("status", "没有更多了", null));
        return out;
    }

    /** 选集: every episode of the playing album; OK plays it through the native view model. */
    private List<Spec> episodeSpecs() {
        ArrayList<Spec> out = new ArrayList<>();
        Spec head = new Spec("head", K_HEADER); head.label = "选集"; out.add(head);
        for (final TheaterEpisodes.Episode e : TheaterEpisodes.episodes(activity)) {
            Spec o = new Spec("e:" + e.seq, K_SUB);
            o.label = e.label(); o.dot = e.current; o.focusable = true;
            o.action = () -> { if (e.current) { host.close(this); return; } if (TheaterEpisodes.play(activity, e)) host.close(this); else host.hint("暂时无法播放这一集"); };
            out.add(o);
        }
        if (out.size() == 1) out.add(status("status", "暂时读不到剧集列表", null));
        return out;
    }

    private List<Spec> qualitySpecs() {
        ArrayList<Spec> out = new ArrayList<>();
        Spec head = new Spec("head", K_HEADER); head.label = "清晰度"; out.add(head);
        int current = QualityPolicy.getQuality(activity);
        int max = maxAvailableShortEdge();
        for (int i = 0; i < QUALITY_VALUES.length; i++) {
            final int value = QUALITY_VALUES[i];
            if (max > 0 && value != current) {
                if (value == QualityPolicy.MAX && max <= QualityPolicy.FULL_HD) continue;
                if (value == QualityPolicy.QHD && max < QualityPolicy.QHD) continue;
            }
            Spec o = new Spec("q:" + value, K_SUB);
            o.label = QUALITY_LABELS[i]; o.dot = value == current; o.focusable = true;
            o.action = () -> chooseQuality(value);
            out.add(o);
        }
        return out;
    }

    private List<Spec> playbackSpecs() {
        ArrayList<Spec> out = new ArrayList<>();
        Spec head = new Spec("head", K_HEADER); head.label = "播放设置"; out.add(head);
        Boolean auto = null;
        try { auto = AutoAdvance.isEnabled(activity); } catch (Throwable unavailable) { auto = null; }
        if (auto != null) {
            final boolean enabled = auto;
            out.add(row("auto", "autorenew", "播放完", enabled ? "自动下一条" : "循环当前", () -> {
                try { AutoAdvance.setEnabled(activity, !enabled); settingChanged(); }
                catch (RuntimeException failure) { host.hint(failure.getMessage() == null ? "无法更新自动连播设置" : failure.getMessage()); }
                refreshView();
            }));
        }
        boolean crop = false; boolean cropKnown = true;
        try { crop = PlaybackLayout.isCrop(activity); } catch (Throwable unavailable) { cropKnown = false; }
        if (cropKnown) {
            final boolean now = crop;
            out.add(row("crop", "aspect_ratio", "画面", now ? "铺满裁切" : "完整显示", () -> {
                try { PlaybackLayout.setCrop(activity, !now); settingChanged(); }
                catch (Throwable failure) { host.hint("画面设置没有生效"); }
                refreshView();
            }));
        }
        final boolean clean = isClean(activity);
        out.add(row("clean", "visibility_off", "清屏", clean ? "开" : "关", () -> {
            setClean(activity, !clean);
            if (listener != null) { try { listener.onCleanChanged(!clean); } catch (Throwable ignored) {} }
            refreshView();
        }));
        return out;
    }

    private List<Spec> topicSpecs() {
        ArrayList<Spec> out = new ArrayList<>();
        Spec head = new Spec("head", K_HEADER); head.label = "话题"; out.add(head);
        if (listener == null) return out;
        for (final VideoActions.Topic t : snap.topics)
            out.add(row("t:" + t.id, "tag", t.name, "", () -> leave(() -> listener.onOpenTopic(t.id, t.name))));
        return out;
    }

    private List<Spec> onlySpecs() {
        ArrayList<Spec> out = new ArrayList<>();
        Spec head = new Spec("head", K_HEADER); head.label = "只看某人"; out.add(head);
        if (listener != null) out.add(row("all", "dynamic_feed", "全部动态", "", () -> leave(() -> listener.onAllFeed())));
        List<FollowActions.Item> rooms;
        try { rooms = FollowActions.items(activity); } catch (Throwable unavailable) { rooms = Collections.emptyList(); }
        if (!rooms.isEmpty()) {
            Spec g = new Spec("g:live", K_GROUP); g.label = "正在直播"; out.add(g);
            for (final FollowActions.Item item : rooms) {
                Spec r = row("l:" + item.key, "", item.title, "直播", () -> {
                    boolean accepted;
                    try { LiveEntry.noteEntry(LiveEntry.ORIGIN_FOLLOW, "我关注的直播"); LiveEntry.noteFollowRooms(activity, item.roomId); accepted = FollowActions.click(activity, item.key); } catch (Throwable e) { accepted = false; }
                    if (accepted) host.close(this); else host.hint("暂时无法进入直播间");
                });
                r.person = true; r.ring = true; r.liveBadge = true;
                out.add(r);
            }
        }
        if (listener != null && !people.isEmpty()) {
            Spec g = new Spec("g:people", K_GROUP); g.label = "我关注的人"; out.add(g);
            for (int index = 0; index < people.size(); index++) {
                final Person p = people.get(index);
                if (p.name.isEmpty() && p.uid.isEmpty()) continue;
                Spec r = row("p:" + index + ":" + p.uid, "", p.name.isEmpty() ? "抖音用户" : p.name,
                        p.awemeCount > 0 ? TvStyle.count(p.awemeCount) + " 个作品" : "", () -> leave(() -> listener.onOnlyPerson(p)));
                r.person = true; r.avatar = p.avatar; r.ring = p.live;
                out.add(r);
            }
        }
        return out;
    }

    private Spec row(String key, String icon, String label, String value, Runnable action) {
        Spec s = new Spec(key, K_ROW);
        s.icon = icon; s.label = label; s.value = value == null ? "" : value; s.action = action; s.focusable = true;
        return s;
    }

    private Spec status(String key, String text, Runnable action) {
        Spec s = new Spec(key, K_STATUS);
        s.label = text; s.action = action; s.focusable = action != null;
        return s;
    }

    private static String firstRow(List<Spec> specs) { for (Spec s : specs) if (s.kind == K_ROW && s.focusable) return s.key; return ""; }
    private static boolean has(List<Spec> specs, String key) { for (Spec s : specs) if (s.key.equals(key) && s.focusable) return true; return false; }
    private static String count(long n) { return n > 0 ? TvStyle.count(n) : ""; }

    // ------------------------------------------------------------------ actions

    private View pager() { View p = host.feedPager(); return p != null ? p : host.root(); }

    /** Leaves the panel, then lets the host navigate. */
    private void leave(Runnable then) {
        host.close(this);
        try { then.run(); } catch (Throwable failure) { host.hint("暂时无法打开"); }
    }

    private boolean redirectedToLogin() {
        try {
            NativeAccount.State account = NativeAccount.read(activity);
            if (account.available && !account.loggedIn) return host.requireLogin();
        } catch (Throwable ignored) {}
        return false;
    }

    private void toggleLike() {
        final VideoActions.Snapshot before = snap;
        if (redirectedToLogin()) return;
        SocialActions.Result r = VideoActions.toggleLike(pager(), before);
        if (r != SocialActions.Result.DISPATCHED) { report(r); return; }
        if (before.likeKnown) {
            final boolean want = !before.liked;
            verify("like", want ? 1 : 0, want ? "点赞没有成功，请稍后重试" : "取消点赞没有成功，请稍后重试", () -> {
                VideoActions.Snapshot n = VideoActions.snapshot(pager());
                return n.sameItem(before) && n.likeKnown ? (n.liked ? 1 : 0) : -1;
            });
        }
        afterAction();
    }

    private void toggleFavorite() {
        final VideoActions.Snapshot before = snap;
        if (redirectedToLogin()) return;
        SocialActions.Result r = VideoActions.toggleFavorite(pager(), before);
        if (r != SocialActions.Result.DISPATCHED) { report(r); return; }
        if (before.favoriteKnown) {
            final boolean want = !before.favorited;
            verify("favorite", want ? 1 : 0, want ? "收藏没有成功，请稍后重试" : "取消收藏没有成功，请稍后重试", () -> {
                VideoActions.Snapshot n = VideoActions.snapshot(pager());
                return n.sameItem(before) && n.favoriteKnown ? (n.favorited ? 1 : 0) : -1;
            });
        }
        afterAction();
    }

    private void follow() {
        final VideoActions.Snapshot before = snap;
        if (redirectedToLogin()) return;
        SocialActions.Result r = VideoActions.follow(pager(), before);
        if (r != SocialActions.Result.DISPATCHED) { report(r); return; }
        verify("follow", 1, "关注没有成功，请稍后重试", followProbe(before));
        afterAction();
    }

    private void unfollow() {
        final VideoActions.Snapshot before = snap;
        if (redirectedToLogin()) return;
        SocialActions.Result r = VideoActions.unfollow(pager(), before);
        if (r != SocialActions.Result.DISPATCHED) { report(r); return; }
        verify("follow", 0, "取消关注没有成功，请稍后重试", followProbe(before));
        afterAction();
    }

    private Probe followProbe(final VideoActions.Snapshot before) {
        return () -> {
            VideoActions.Snapshot n = VideoActions.snapshot(pager());
            if (!n.sameItem(before) || n.followStatus < 0) return -1;
            return n.following() ? 1 : 0;
        };
    }

    private void enterLive() {
        SocialActions.Result r = VideoActions.enterLive(pager(), snap);
        if (r == SocialActions.Result.DISPATCHED) host.close(this);
        else if (r == SocialActions.Result.UNAVAILABLE) host.hint("暂时无法进入直播间");
        else report(r);
    }

    private void chooseQuality(int value) {
        if (value == QualityPolicy.getQuality(activity)) return;
        QualityPolicy.setQuality(activity, value);
        boolean applied = false;
        try { applied = host.feedPager() != null && QualityPolicy.applyCurrentQuality(); } catch (Throwable ignored) {}
        if (!applied) host.hint("清晰度会从下一条视频开始生效");
        settingChanged();
        focusKey = "q:" + value;
        refreshView();
    }

    private void settingChanged() { if (listener != null) { try { listener.onPlaybackSettingChanged(); } catch (Throwable ignored) {} } }

    private void reopenComments() {
        comments.close();
        comments.open(pager());
        commentVersion = comments.version();
        focusKey = ""; focusIndex = -1;
        refreshView();
    }

    private void retryComments() {
        CommentActions.Result r = comments.retry();
        if (r != CommentActions.Result.DISPATCHED && r != CommentActions.Result.UNAVAILABLE) host.hint("评论加载没有成功，请稍后重试");
        refreshView();
    }

    private void toggleReplies(CommentSession.Row row) {
        if (!row.canToggle) {
            if (row.type == CommentSession.Row.TOP && row.replies > 0) host.hint("暂时无法展开回复");
            return;
        }
        CommentActions.Result r = comments.toggleReplies(row);
        if (r != CommentActions.Result.DISPATCHED) host.hint("暂时无法展开回复");
        refreshView();
    }

    private void likeFocusedComment() {
        if (focusIndex < 0 || focusIndex >= slots.size()) return;
        final CommentSession.Row row = slots.get(focusIndex).spec.row;
        if (row == null || !row.canLike()) return;
        if (redirectedToLogin()) return;
        CommentActions.Result r = comments.like(row);
        if (r == CommentActions.Result.DISPATCHED) {
            final boolean want = !row.liked;
            final String key = row.key;
            verify("comment:" + key, want ? 1 : 0, want ? "评论点赞没有成功，请稍后重试" : "取消评论点赞没有成功，请稍后重试", () -> {
                if (comments.phase() != CommentSession.Phase.OPEN) return -1;
                comments.refresh();
                for (CommentSession.Row now : comments.rows()) if (now.key.equals(key)) return now.liked ? 1 : 0;
                return -1;
            });
            refreshView();
        } else if (r == CommentActions.Result.UNAVAILABLE) host.hint("这条评论暂时不能点赞");
        else if (r == CommentActions.Result.ITEM_CHANGED) host.hint("评论已刷新，请再试一次");
        else host.hint("评论点赞没有成功，请稍后重试");
    }

    private void maybeLoadMore() {
        if (comments.phase() != CommentSession.Phase.OPEN || comments.loading() || comments.error() || !comments.hasMore()) return;
        int focusables = 0, at = -1;
        for (int i = 0; i < slots.size(); i++) if (slots.get(i).spec.kind == K_COMMENT) { if (i == focusIndex) at = focusables; focusables++; }
        if (focusables == 0 || at >= focusables - 3) comments.loadMore();
    }

    private void afterAction() {
        VideoActions.Snapshot now = VideoActions.snapshot(pager());
        if (now.available) snap = now;
        refreshView();
    }

    private void report(SocialActions.Result r) {
        if (r == SocialActions.Result.NO_CURRENT_ITEM || r == SocialActions.Result.ITEM_CHANGED) host.hint("视频已切换，请再试一次");
        else if (r == SocialActions.Result.UNAVAILABLE) host.hint("这条视频暂不支持这个操作");
        else host.hint("操作没有成功，请稍后重试");
    }

    // ------------------------------------------------------------------ result verification

    private interface Probe { /** 1 / 0 for the watched boolean, -1 when the item changed or is unreadable. */ int read(); }

    private void verify(String id, int expected, String failText, Probe probe) {
        Pending old = pendings.remove(id);
        if (old != null) old.done = true;
        Pending p = new Pending(id, expected, failText, probe);
        pendings.put(id, p);
        host.ui().postDelayed(p, TICK_MS);
    }

    private final class Pending implements Runnable {
        final String id, failText; final int expected; final Probe probe;
        final long start = SystemClock.uptimeMillis();
        boolean reached, done;
        Pending(String id, int expected, String failText, Probe probe) { this.id = id; this.expected = expected; this.failText = failText; this.probe = probe; }
        @Override public void run() {
            if (done) return;
            int value;
            try { value = probe.read(); } catch (Throwable unreadable) { value = -1; }
            long age = SystemClock.uptimeMillis() - start;
            if (value < 0) { finish(); return; }
            if (!reached) {
                if (value == expected) reached = true;
                else if (age >= VERIFY_MS) { host.hint(failText); finish(); return; }
            } else if (value != expected) { host.hint(failText); finish(); return; }   // native reverted after failure
            if (open) {
                if (!COMMENTS.equals(view)) { VideoActions.Snapshot now = VideoActions.snapshot(pager()); if (now.available && now.sameItem(snap)) snap = now; }
                refreshView();
            }
            if (age >= WATCH_MS) { finish(); return; }
            host.ui().postDelayed(this, TICK_MS);
        }
        private void finish() { done = true; if (pendings.get(id) == this) pendings.remove(id); }
    }

    // ------------------------------------------------------------------ rendering

    private static final class Spec {
        final String key; final int kind;
        String icon = "", label = "", value = "", sub = "", pillText = "", fallback = "";
        int iconColor;
        boolean focusable, dot, ring, person, liveBadge, pillFollowing;
        Object avatar;
        CommentSession.Row row;
        Runnable action;
        Spec(String key, int kind) { this.key = key; this.kind = kind; }
        String sig() {
            return kind + "|" + icon + "|" + iconColor + "|" + label + "|" + value + "|" + sub + "|" + pillText + "|" + pillFollowing + "|" + focusable
                    + "|" + dot + "|" + ring + "|" + person + "|" + (avatar == null ? 0 : System.identityHashCode(avatar)) + "|" + (row == null ? "" : row.signature());
        }
    }

    private static final class Slot {
        Spec spec; String sig; View view, target; TextView label, pill;
    }

    private void render(List<Spec> specs, boolean rebuild) {
        boolean same = !rebuild && specs.size() >= slots.size();
        if (same) for (int i = 0; i < slots.size(); i++) if (!slots.get(i).spec.key.equals(specs.get(i).key)) { same = false; break; }
        if (!same) { content.removeAllViews(); slots.clear(); }
        for (int i = 0; i < specs.size(); i++) {
            Spec s = specs.get(i);
            String sig = s.sig();
            if (i < slots.size()) {
                Slot old = slots.get(i);
                if (sig.equals(old.sig)) { old.spec = s; continue; }
                Slot fresh = build(s);
                content.removeViewAt(i);
                content.addView(fresh.view, i, params(specs, i));
                slots.set(i, fresh);
            } else {
                Slot fresh = build(s);
                content.addView(fresh.view, params(specs, i));
                slots.add(fresh);
            }
        }
        resolveFocus();
        applyFocus();
        reveal(!rebuild);
    }

    private LinearLayout.LayoutParams params(List<Spec> specs, int i) {
        Spec s = specs.get(i);
        int height = s.kind == K_ROW ? px(TvStyle.ROW_H) : s.kind == K_SUB ? px(58) : ViewGroup.LayoutParams.WRAP_CONTENT;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        int gap = COMMENTS.equals(view) || ONLY_PERSON.equals(view) ? 6 : 14;
        if (i > 0) {
            int top = gap;
            Spec prev = specs.get(i - 1);
            if (prev.kind == K_CARD) top += 10;
            if (s.kind == K_GROUP) top += 14;
            if (prev.kind == K_GROUP) top = 4;
            if (prev.kind == K_HEADER) top = Math.max(top, 10);
            lp.topMargin = px(top);
        }
        if (s.kind == K_GROUP) lp.leftMargin = px(22 + EDGE_SHIFT);
        if (s.kind == K_COMMENT && s.row != null && s.row.type == CommentSession.Row.REPLY) lp.leftMargin = px(68);
        return lp;
    }

    private Slot build(Spec s) {
        Slot slot = new Slot();
        slot.spec = s; slot.sig = s.sig();
        Context c = activity;
        switch (s.kind) {
            case K_CARD: {
                LinearLayout card = TvStyle.line(c);
                card.setBackground(TvStyle.round(c, 0x14ffffff, TvStyle.ROW_RADIUS));
                card.setPadding(px(20 + EDGE_SHIFT), px(18), px(20 + EDGE_SHIFT), px(18));
                card.addView(avatar(72, s.ring, s.avatar, false), new LinearLayout.LayoutParams(px(72), px(72)));
                LinearLayout col = TvStyle.column(c);
                TextView name = single(TvStyle.text(c, s.label, 32, TvStyle.INK, true));
                col.addView(name);
                if (!s.sub.isEmpty()) {
                    TextView stats = single(TvStyle.muted(TvStyle.text(c, s.sub, 22, TvStyle.MUTED, false)));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = px(6);
                    col.addView(stats, lp);
                }
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cp.leftMargin = px(18);
                card.addView(col, cp);
                if (!s.pillText.isEmpty()) {
                    TextView pill = TvStyle.text(c, s.pillText, 24, TvStyle.INK, true);
                    pill.setGravity(Gravity.CENTER);
                    pill.setSingleLine(true);
                    pill.setPadding(px(24), 0, px(24), 0);
                    LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(52));
                    pp.leftMargin = px(12);
                    card.addView(pill, pp);
                    slot.pill = pill; slot.target = pill;
                }
                slot.view = card;
                break;
            }
            case K_HEADER: {
                LinearLayout line = TvStyle.line(c);
                line.setPadding(px(EDGE_SHIFT), 0, px(EDGE_SHIFT), px(10));
                line.addView(TvStyle.icon(c, "arrow_back", 30, TvStyle.INK), new LinearLayout.LayoutParams(px(36), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView title = TvStyle.text(c, s.label, 30, TvStyle.INK, true);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tp.leftMargin = px(10);
                line.addView(title, tp);
                if (!s.sub.isEmpty()) {
                    TextView sub = TvStyle.text(c, s.sub, 24, TvStyle.MUTED, false);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = px(14);
                    line.addView(sub, lp);
                }
                slot.view = line;
                break;
            }
            case K_GROUP: {
                TextView g = TvStyle.text(c, s.label, 20, TvStyle.FAINT, false);
                g.setLetterSpacing(.08f);
                g.getPaint().setFakeBoldText(true);
                slot.view = g;
                break;
            }
            case K_SUB: {
                LinearLayout line = TvStyle.line(c);
                line.setPadding(px(76 + EDGE_SHIFT), 0, px(22 + EDGE_SHIFT), 0);
                TextView label = single(TvStyle.text(c, s.label, 26, TvStyle.INK, false));
                line.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (s.dot) line.addView(TvStyle.keep(TvStyle.text(c, "●", 18, TvStyle.BRAND, false)));
                slot.view = line; slot.target = line; slot.label = label;
                break;
            }
            case K_COMMENT: {
                slot.view = commentView(s.row);
                slot.target = slot.view;
                break;
            }
            case K_STATUS: {
                TextView t = TvStyle.text(c, s.label, 24, TvStyle.MUTED, false);
                t.setPadding(px(18 + EDGE_SHIFT), px(16), px(18 + EDGE_SHIFT), px(16));
                t.setGravity(Gravity.CENTER_VERTICAL);
                slot.view = t; slot.target = t; slot.label = t;
                break;
            }
            default: {
                LinearLayout line = TvStyle.line(c);
                line.setPadding(px(22 + EDGE_SHIFT), 0, px(22 + EDGE_SHIFT), 0);
                if (s.person) {
                    line.addView(avatar(48, s.ring, s.avatar, s.liveBadge), new LinearLayout.LayoutParams(px(48), px(48)));
                } else {
                    TextView icon = TvStyle.icon(c, s.icon, 34, TvStyle.INK);
                    if (s.iconColor != 0) { icon.setTextColor(s.iconColor); TvStyle.keep(icon); }
                    line.addView(icon, new LinearLayout.LayoutParams(px(40), ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                TextView label = single(TvStyle.text(c, s.label, TvStyle.TEXT_ROW, TvStyle.INK, false));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = px(18);
                line.addView(label, lp);
                if (!s.value.isEmpty()) {
                    TextView value = TvStyle.digits(single(TvStyle.muted(TvStyle.text(c, s.value, 24, TvStyle.MUTED, false))));
                    LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    vp.leftMargin = px(12);
                    line.addView(value, vp);
                }
                slot.view = line; slot.target = line; slot.label = label;
                break;
            }
        }
        slot.view.setFocusable(false);
        return slot;
    }

    private View commentView(CommentSession.Row r) {
        Context c = activity;
        LinearLayout line = TvStyle.line(c);
        line.setGravity(Gravity.TOP);
        boolean reply = r.type == CommentSession.Row.REPLY;
        line.setPadding(px(18 + EDGE_SHIFT), px(reply ? 8 : 16), px(18 + EDGE_SHIFT), px(16));
        if (r.type == CommentSession.Row.CONTROL) {
            TextView t = TvStyle.text(c, r.controlText, 22, TvStyle.MUTED, false);
            line.setPadding(px(18 + EDGE_SHIFT + 68), px(10), px(18 + EDGE_SHIFT), px(10));
            line.addView(t);
            return line;
        }
        int size = reply ? 40 : 52;
        line.addView(avatar(size, false, r.avatar, false), new LinearLayout.LayoutParams(px(size), px(size)));
        LinearLayout col = TvStyle.column(c);
        String who = r.author.isEmpty() ? "抖音用户" : r.author;
        if (!r.label.isEmpty()) who += " · " + r.label;
        col.addView(single(TvStyle.text(c, who, 22, TvStyle.MUTED, false)));
        TextView text = TvStyle.text(c, r.text, 27, TvStyle.INK, false);
        text.setMaxLines(4);
        text.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = px(4);
        col.addView(text, tp);
        CharSequence meta = meta(r);
        if (meta.length() > 0) {
            TextView m = TvStyle.text(c, meta, 21, 0xff8891a3, false);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = px(4);
            col.addView(m, mp);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.leftMargin = px(16);
        line.addView(col, cp);
        return line;
    }

    private static CharSequence meta(CommentSession.Row r) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        String ago = ago(r.createTime);
        if (!ago.isEmpty()) b.append(ago);
        if (r.likes >= 0) {
            if (b.length() > 0) b.append(" · ");
            int at = b.length();
            b.append(r.liked ? "♥" : "♡");
            if (r.liked) b.setSpan(new ForegroundColorSpan(TvStyle.BRAND), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.append(' ').append(TvStyle.count(r.likes));
        }
        if (r.type == CommentSession.Row.TOP && !r.controlText.isEmpty()) {
            if (b.length() > 0) b.append(" · ");
            b.append(r.controlText);
        }
        return b;
    }

    /** "刚刚 / N 分钟前 / N 小时前 / N 天前 / N 周前 / M 月 d 日". */
    static String ago(long seconds) {
        if (seconds <= 0) return "";
        long now = System.currentTimeMillis() / 1000, d = Math.max(0, now - seconds);
        if (d < 60) return "刚刚";
        if (d < 3600) return d / 60 + " 分钟前";
        if (d < 86400) return d / 3600 + " 小时前";
        if (d < 7 * 86400L) return d / 86400 + " 天前";
        if (d < 28 * 86400L) return d / (7 * 86400L) + " 周前";
        Calendar then = Calendar.getInstance(), today = Calendar.getInstance();
        then.setTimeInMillis(seconds * 1000);
        if (then.get(Calendar.YEAR) == today.get(Calendar.YEAR))
            return String.format(Locale.ROOT, "%d 月 %d 日", then.get(Calendar.MONTH) + 1, then.get(Calendar.DAY_OF_MONTH));
        return String.format(Locale.ROOT, "%d 年 %d 月 %d 日", then.get(Calendar.YEAR), then.get(Calendar.MONTH) + 1, then.get(Calendar.DAY_OF_MONTH));
    }

    private View avatar(int size, boolean ring, Object model, boolean liveBadge) {
        Context c = activity;
        View image = VideoActions.avatarView(c);
        VideoActions.bindImage(image, model, px(size));
        if (!ring && !liveBadge) return image;
        FrameLayout frame = new FrameLayout(c);
        GradientDrawable halo = new GradientDrawable();
        halo.setShape(GradientDrawable.OVAL);
        halo.setColor(0x00000000);
        halo.setStroke(px(4), TvStyle.BRAND);
        frame.setForeground(halo);
        int inset = ring ? px(6) : 0;
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ip.setMargins(inset, inset, inset, inset);
        frame.addView(image, ip);
        if (liveBadge && model == null) frame.addView(TvStyle.keep(TvStyle.icon(c, "live_tv", Math.max(18, size / 2 - 4), TvStyle.INK)),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        return frame;
    }

    private static TextView single(TextView v) { v.setSingleLine(true); v.setEllipsize(TextUtils.TruncateAt.END); return v; }

    // ------------------------------------------------------------------ focus

    private void resolveFocus() {
        int found = -1;
        for (int i = 0; i < slots.size(); i++) if (slots.get(i).spec.focusable && slots.get(i).spec.key.equals(focusKey)) { found = i; break; }
        if (found < 0 && !focusFallback.isEmpty())
            for (int i = 0; i < slots.size(); i++) if (slots.get(i).spec.focusable && slots.get(i).spec.key.equals(focusFallback)) { found = i; break; }
        if (found < 0 && focusIndex >= 0) {
            // Nearest focusable to the previous position (e.g. a collapsed reply).
            for (int d = 0; d < slots.size() && found < 0; d++) {
                int a = focusIndex - d, b = focusIndex + d;
                if (a >= 0 && a < slots.size() && slots.get(a).spec.focusable) found = a;
                else if (b >= 0 && b < slots.size() && slots.get(b).spec.focusable) found = b;
            }
        }
        if (found < 0) for (int i = 0; i < slots.size(); i++) if (slots.get(i).spec.focusable) { found = i; break; }
        setFocus(found);
    }

    private void setFocus(int index) {
        focusIndex = index;
        if (index >= 0 && index < slots.size()) { focusKey = slots.get(index).spec.key; focusFallback = slots.get(index).spec.fallback; }
        else { focusKey = ""; focusFallback = ""; }
    }

    private void applyFocus() {
        Context c = activity;
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            boolean f = i == focusIndex;
            switch (s.spec.kind) {
                case K_ROW: case K_SUB:
                    TvStyle.row(s.view, f, false);
                    if (s.label != null) s.label.getPaint().setFakeBoldText(f);
                    if (s.label != null) s.label.invalidate();
                    break;
                case K_CARD:
                    if (s.pill != null) {
                        int fill = f ? TvStyle.FOCUS_FILL : s.spec.pillFollowing ? TvStyle.ROW_SELECTED : TvStyle.BRAND;
                        s.pill.setBackground(TvStyle.pill(c, fill));
                        s.pill.setTextColor(f ? TvStyle.FOCUS_INK : s.spec.pillFollowing ? TvStyle.MUTED : TvStyle.INK);
                        float scale = f ? 1.04f : 1f;
                        Spring.to(s.pill, Spring.SCALE, scale, Spring.FOCUS);
                        TvStyle.shadow(s.pill, f ? TvStyle.SHADOW_LOW : 0);
                    }
                    break;
                case K_COMMENT: case K_STATUS:
                    if (f && s.spec.focusable) {
                        SmoothRect ring = TvStyle.round(c, 0x1fffffff, TvStyle.ROW_RADIUS);
                        ring.setStroke(px(3), 0xe6ffffff);
                        s.view.setBackground(ring);
                        TvStyle.shadow(s.view, TvStyle.SHADOW_LOW);
                    } else { s.view.setBackground(null); s.view.setElevation(0); }
                    break;
                default: break;
            }
        }
    }

    private void reveal(final boolean smooth) {
        final int index = focusIndex;
        if (index < 0) return;
        content.post(() -> {
            if (index >= slots.size() || index != focusIndex) return;
            View v = slots.get(index).view;
            int h = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
            if (h <= 0) return;
            int y = scroll.getScrollY(), margin = px(84), target = y;
            int firstFocusable = -1;
            for (int i = 0; i < slots.size(); i++) if (slots.get(i).spec.focusable) { firstFocusable = i; break; }
            if (index == firstFocusable) target = 0;
            else if (v.getTop() - margin < y) target = Math.max(0, v.getTop() - margin);
            else if (v.getBottom() + margin > y + h) target = v.getBottom() + margin - h;
            if (target != y) { if (smooth) scroll.smoothScrollTo(0, target); else scroll.scrollTo(0, target); }
        });
    }

    // ------------------------------------------------------------------ helpers

    private void updateTint() {
        int now = host.tint();
        if (now != tint || sheet.getBackground() == null) { tint = now; sheet.setBackground(TvStyle.sheet(activity, tint, TvStyle.SHEET_RADIUS)); }
    }

    /** "1080P" etc.; for 最高可用/2K the actually decoded tier when it is known (spec 05: 缺档时显示实际播放的档位). */
    /** The option the user chose (最高可用 / 2K / 1080P / 720P / 自动); the real numbers are in the footer. */
    private String qualityValue() {
        int q = QualityPolicy.getQuality(activity);
        for (int i = 0; i < QUALITY_VALUES.length; i++) if (QUALITY_VALUES[i] == q) return QUALITY_LABELS[i];
        return QualityPolicy.qualityLabel();
    }


    /** Largest decodable short edge among the playing video's sources, 0 when unknown. */
    private static int maxAvailableShortEdge() {
        try {
            QualityPolicy.SelectionDiagnostics d = QualityPolicy.currentDiagnostics();
            if (d == null || d.supportedCount <= 0) return 0;
            return Math.max(d.maxSupportedAvc, d.maxSupportedHevc);
        } catch (Throwable unknown) { return 0; }
    }

    private int px(float v) { return TvStyle.px(activity, v); }
}
