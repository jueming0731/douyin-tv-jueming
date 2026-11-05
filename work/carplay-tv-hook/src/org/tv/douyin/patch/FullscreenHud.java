package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * v5 fullscreen overlay for short-video feed pages (docs/tv-redesign-v5.html screens 01, 02, the
 * follow avatar strip and "只看 @某某" pill of 07, and the author-live ring of 09 right image).
 *
 * <p>It is NOT a {@link TvUi.Layer}: the host creates one per Activity, adds {@link #view()} to the
 * overlay BELOW every layer, and calls {@link #refresh(View)} about 4 Hz and on layout. Everything
 * here is display-only, never focusable and never consumes keys; actions stay with the host
 * (SocialActions etc.). All public methods must be called on the main thread; calls from another
 * thread are re-posted to {@link TvUi.Host#ui()}.
 *
 * <p>What it draws, all inside the 96×54 safe area at 1920×1080 design pixels:
 * <ul>
 * <li>right rail, the native item's own column (layout 0x7f0d0067 b-c) scaled for the TV and moved
 * inside the safe area: right 96, its foot on the native item's own disc/column (bottom 72 until a
 * native item is laid out; lifted above the progress bar while that shows), 84px author avatar with a 4px white ring and a red "+" badge (not followed) or a white
 * check badge (followed), or a red ring and "直播中" when live; then like / comment / favourite drawn
 * with the native drawables (heart 0x7f0801a3, red 0x7f0801a2 when liked; bubble 0x7f0801a0; star
 * 0x7f0801a8, gold 0x7f08019f when favourited; FeedRightLikePresenter etc.), counts below, and the
 * native music disc (vinyl 0x7f0801b5 with the music cover, FeedRightMusicCoverPresenter) turning
 * while playing. The native "更多" (share 0x7f0d0071) is deliberately not drawn. Without the native
 * drawables (previews, tests) the icon font stands in.</li>
 * <li>bottom-left caption (760 wide, left edge and foot on the native caption block's; left 96 /
 * bottom 72 until one is laid out): "@nickname" 34 bold, description 28 (max 2
 * lines; fades to one line 3 s after playback of a new item starts, back to 2 lines while paused or
 * {@link #setExpanded(boolean) expanded}), music note icon + music 24; plus a 380px bottom gradient.</li>
 * <li>pause badge top-left and the thick progress bar with big mm:ss times at the bottom (02).</li>
 * <li>central like burst + top chip, the bottom-right key hint, the one-time long-press hint, the
 * follow avatar strip and the "只看 @某某" pill.</li>
 * </ul>
 *
 * <p>Native views of every attached feed item that carries an Aweme are suppressed while this HUD
 * lives: the item info overlay dor 0x7f0a1b47 (VideoViewHolder.mWidgetContainer) and the bottom
 * gradient amu 0x7f0a083f get alpha 0 but stay VISIBLE (so performClick paths of SocialActions keep
 * working), and the native pause UI byv 0x7f0a105f (VideoViewHolder.pauseContainer, holding mIvPlay
 * 0x7f0a0ac6 and the car voice-guide list 0x7f0a1068) is forced GONE. This is enforced in a window
 * pre-draw listener as well as on every refresh, because the native holder animates
 * mWidgetContainer's alpha (VideoViewHolder a0()/b0()) and InlineDualPlayer.nativeUi sets the pause
 * container VISIBLE on pause. {@link #release()} restores what was changed. Raw ads keep their native
 * info overlay (ad disclosure) and get no rail/caption from us.
 *
 * <p>Native facts used (verified in work/carplay-tv-patch smali / res):
 * <ul>
 * <li>Aweme (smali_classes4/com/ss/android/ugc/aweme/feed/model/Aweme.smali): public getAid,
 * getAuthor, getDesc, getMusic, getStatistics, getUserDigg()I, isRawAd()Z.</li>
 * <li>User: public getNickname, getUid, getAvatarThumb()UrlModel, getFollowStatus()I, public field
 * liveStatus:I. UrlModel: public getUrlList()List.</li>
 * <li>Statistics f.b.a.a.a.d.m.e: getDiggCount()I, getComemntCount()I (native typo),
 * getCollectCount()J. Music f.b.a.a.a.m0.a.a: getMusicName().</li>
 * <li>Music line = native FeedBottomMusicDetailPresenter (f/b/a/a/a/d/a/a/h.smali): getMusicName()
 * when music exists, otherwise string 0x7f11038c "%1$s－@%2$s" with 0x7f110389 "视频原声" and the
 * author nickname.</li>
 * <li>Favourite state = static AwemeKtx f.b.a.a.a.b.e0.a.b(Aweme)Z (same as SocialActions).</li>
 * <li>Author live = LiveUtils f.a.a.b.x0.b (singleton in public static field b) public final
 * e(Integer)Z on User.liveStatus — the same test that drives the native live ring and the avatar
 * click into the live room (FeedRightAvatarPresenter). Self = UserManager.inst().getCurUserId()
 * equal to author getUid (native hides the follow "+" for self).</li>
 * <li>Holder lookup: ViewPager2.getCurrentItem(), child 0 RecyclerView.getChildViewHolder(View),
 * ViewHolder.getAdapterPosition() == currentItem, VideoViewHolder.v() returns the Aweme.</li>
 * <li>Item layout res/layout/APKTOOL_RENAMED_0x7f0d0067.xml (the one the feed adapter inflates).</li>
 * </ul>
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Nothing here has been run in a harness, the full application or on a television; geometry is
 * from the spec, data paths from smali reading.</li>
 * <li>Follow status 2 is assumed to mean mutual follow and is drawn as "followed" (check).</li>
 * <li>Counts are whatever the native Aweme currently holds; whether the native digg/collect paths
 * update Statistics in place after a like (rather than only userDigg) is not verified, so the count
 * may lag until the item is re-fetched. No optimistic number is ever painted here.</li>
 * <li>Avatars are bound through {@link HistoryImages#bind} with the first http(s) URL of the native
 * UrlModel (the native multi-URL fallback list is not kept). Strip persons from live rooms (live SDK
 * owner objects) use any object exposing getUrlList(); which getter returns it on the live owner class
 * is not verified, so the integrator should pass a String URL or UrlModel it has verified.</li>
 * <li>Caption collapse timing detects "playing" from {@link QualityPolicy#playbackSnapshot()} position
 * advancing while {@link QualityPolicy#isPaused()} is false; with an unavailable snapshot the caption
 * simply stays at two lines.</li>
 * <li>When released, the pause container is restored VISIBLE only if native had shown it and playback
 * is still paused; the info overlay is restored to the last native alpha we overrode (1 after a
 * native show animation).</li>
 * </ul>
 */
public final class FullscreenHud {
    /** Native ids in feed item layout 0x7f0d0067 (verified in res/values/public.xml). */
    public static final int ITEM_INFO = 0x7f0a1b47, ITEM_GRADIENT = 0x7f0a083f, ITEM_PAUSE = 0x7f0a105f;
    private static final int STR_ORIGINAL_SOUND = 0x7f110389, STR_MUSIC_FORMAT = 0x7f11038c;
    private static final String AWEME_KTX = "f.b.a.a.a.b.e0.a", LIVE_UTILS = "f.a.a.b.x0.b";
    private static final String USER_MANAGER = "com.ss.android.ugc.aweme.profile.api.UserManager";
    public static final String PREFS = "tv_playback", KEY_LONG_PRESS_HINT = "hint_long_press_v5";

    private static final long CAPTION_COLLAPSE_MS = 3000, PROGRESS_LINGER_MS = 2000, KEY_HINT_MS = 3000;
    private static final long LONG_PRESS_HINT_MS = 4000, STRIP_MS = 6000, CHIP_MS = 1500;
    private static final int PROGRESS_HIDDEN = 0, PROGRESS_TRANSIENT = 1, PROGRESS_PAUSED = 2;
    private static final int RING_NONE = 0, RING_WHITE = 1, RING_LIVE = 2;
    private static final int STRIP_MAX = 11;
    private static final int TEXT_SHADOW = 0x99000000;
    /** Native drawables of the item's right column, by their resource-table names in the rebuilt APK. */
    static final String NATIVE_LIKE = "APKTOOL_RENAMED_0x7f0801a3", NATIVE_LIKED = "APKTOOL_RENAMED_0x7f0801a2",
            NATIVE_COMMENT = "APKTOOL_RENAMED_0x7f0801a0", NATIVE_FAVORITE = "APKTOOL_RENAMED_0x7f0801a8",
            NATIVE_FAVORITED = "APKTOOL_RENAMED_0x7f08019f", NATIVE_DISC = "APKTOOL_RENAMED_0x7f0801b5";
    private static final int RAIL_ICON = 68, DISC = 84, DISC_COVER = 46;
    /** The disc turns at 20 steps a second (one turn in 8 s): enough for a slow disc, and it never
     * asks the window for a full 60 Hz redraw on top of the video. */
    private static final long SPIN_FRAME_MS = 50; private static final float SPIN_STEP = 2.25f;

    /** Where the native drawables come from; a seam so previews can supply them off-device. */
    interface IconSource { Drawable get(Context c, String name); }
    static IconSource icons = new IconSource() {
        @Override public Drawable get(Context c, String name) { return loadNative(c, name); }
    };

    private static final Map<String, android.graphics.Bitmap> APK_ICONS = new HashMap<>();

    /**
     * A native drawable by its resource name, through three routes so a device that refuses one
     * still gets the original icons: (1) the resource table by name, (2) the id the name carries,
     * only when the table agrees that id has this name, (3) the image file itself inside the
     * installed APK (res/drawable-xxhdpi/&lt;name&gt;.webp). Null only when all three fail.
     */
    static Drawable loadNative(Context c, String name) {
        android.content.res.Resources res = c.getResources();
        try {
            int id = res.getIdentifier(name, "drawable", c.getPackageName());
            if (id != 0) { Drawable d = res.getDrawable(id, c.getTheme()); if (d != null) return d; }
        } catch (Throwable byName) { android.util.Log.w("CarplayTV", "native icon by name failed " + name + " " + byName); }
        try {
            int at = name.lastIndexOf("0x");
            int id = at < 0 ? 0 : (int) Long.parseLong(name.substring(at + 2), 16);
            if (id != 0 && name.equals(res.getResourceEntryName(id))) { Drawable d = res.getDrawable(id, c.getTheme()); if (d != null) return d; }
        } catch (Throwable byId) { /* not this app's table (tests) or unreadable */ }
        android.graphics.Bitmap bitmap;
        synchronized (APK_ICONS) {
            bitmap = APK_ICONS.get(name);
            if (bitmap == null && !APK_ICONS.containsKey(name)) {
                try (java.util.zip.ZipFile apk = new java.util.zip.ZipFile(c.getPackageCodePath())) {
                    java.util.zip.ZipEntry entry = apk.getEntry("res/drawable-xxhdpi/" + name + ".webp");
                    if (entry != null) try (java.io.InputStream in = apk.getInputStream(entry)) { bitmap = android.graphics.BitmapFactory.decodeStream(in); }
                } catch (Throwable fromApk) { bitmap = null; }
                APK_ICONS.put(name, bitmap);
                android.util.Log.i("CarplayTV", "native icon " + name + (bitmap != null ? " read from the APK" : " unavailable"));
            }
        }
        return bitmap == null ? null : new android.graphics.drawable.BitmapDrawable(res, bitmap);
    }
    private Drawable nativeIcon(String name) {
        try { return icons.get(activity, name); } catch (Throwable missing) { return null; }
    }

    /** One avatar of the follow strip (spec 07). Live people are drawn first with a red ring. */
    public static final class StripPerson {
        public final String name;
        /** UrlModel (or any object with public getUrlList()), a String URL, or null. */
        public final Object avatar;
        public final boolean live;
        /** Host data for picking this person (a followed live room or a followed user); not drawn. */
        public final Object tag;
        public StripPerson(String name, Object avatar, boolean live) { this(name, avatar, live, null); }
        public StripPerson(String name, Object avatar, boolean live, Object tag) {
            this.name = name == null ? "" : name.trim(); this.avatar = avatar; this.live = live; this.tag = tag;
        }
        /** From a native com.ss.android.ugc.aweme.profile.model.User: nickname, avatar thumb, live via LiveUtils. */
        public static StripPerson fromUser(Object user) {
            if (user == null) return null;
            String name = text(call(user, "getNickname"));
            if (name.isEmpty()) name = text(call(user, "getNickName"));
            return new StripPerson(name, call(user, "getAvatarThumb"), authorLive(user), null);
        }
    }

    private final TvUi.Host host;
    private final Activity activity;
    private final Handler ui;
    private final FrameLayout root;
    private final View gradient;
    private final LinearLayout caption, musicRow, rail, topLeft, progressBox, strip, keyHint;
    private final TextView name, desc, music, badge, liveLabel, likeCount, commentCount, favCount;
    private final RailGlyph likeIcon, commentIcon, favIcon;
    private final FrameLayout disc;
    private final View discCover;
    private final TextView onlyBadge, posText, durText, tip, burst, chip;
    private final FrameLayout avatarBox, ringFrame;
    private final View avatar;
    private final LinearLayout pauseBadge;
    private final Bar bar;
    private final Map<String, String> glyphs = new HashMap<>();

    private boolean released, visible = true, clean, expandedForced, hasFeed, stripShown, descCollapsed, paused, spinning, panelOpen;
    private float railLift;
    private Info shown;
    private String lastKey, onlyPerson;
    private long playedMs, lastTickMs, lastSession = Long.MIN_VALUE;
    private int lastPos = -1, ringMode = -1, progressMode = PROGRESS_HIDDEN;
    private long progressHideAt;
    private String selfKey; private boolean selfValue;

    private final Map<View, Suppressed> suppressed = new WeakHashMap<>();
    private ViewTreeObserver observer;
    private final ViewTreeObserver.OnPreDrawListener preDraw = new ViewTreeObserver.OnPreDrawListener() {
        @Override public boolean onPreDraw() { enforceAll(); return true; }
    };
    private final Runnable progressTimeout = new Runnable() { @Override public void run() { if (progressMode == PROGRESS_TRANSIENT && SystemClock.uptimeMillis() >= progressHideAt) { progressMode = PROGRESS_HIDDEN; applyVisibility(); } } };
    private final Runnable keyHintTimeout = new Runnable() { @Override public void run() { TvStyle.exit(keyHint, 0, null); } };
    private final Runnable tipTimeout = new Runnable() { @Override public void run() { TvStyle.exit(tip, 0, null); } };
    private final Runnable chipTimeout = new Runnable() { @Override public void run() { TvStyle.exit(chip, 0, null); } };
    private final Runnable stripTimeout = new Runnable() { @Override public void run() { hideStrip(true); } };
    /** Picker state of the 关注 strip: its items (index 0 = 全部) and the focused one. */
    private final ArrayList<View> stripItems = new ArrayList<>();
    private final ArrayList<StripPerson> stripPeople = new ArrayList<>();
    private int stripFocus;
    private boolean stripLeaving;
    private final Runnable spin = new Runnable() {
        @Override public void run() {
            if (!spinning) return;
            if (released || !disc.isShown()) { spinning = false; return; } // the next refresh restarts it
            disc.setRotation((disc.getRotation() + SPIN_STEP) % 360f);
            ui.postDelayed(this, SPIN_FRAME_MS);
        }
    };

    /** Builds the (still detached) view tree. The host adds {@link #view()} to its overlay itself. */
    public FullscreenHud(TvUi.Host host) {
        this.host = host;
        this.activity = host.activity();
        this.ui = host.ui() != null ? host.ui() : new Handler(Looper.getMainLooper());
        Context c = activity;

        root = new FrameLayout(c);
        root.setTag("carplay-tv-overlay");
        root.setClipChildren(false); root.setClipToPadding(false);
        root.setFocusable(false); root.setClickable(false);
        root.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        root.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));

        // ---- bottom gradient (spec .vgrad: 380px, transparent → rgba(0,0,0,.72))
        gradient = new View(c);
        gradient.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xb8000000}));
        root.addView(gradient, TvStyle.frame(-1, px(380), Gravity.BOTTOM));

        // ---- caption (spec .ninfo)
        caption = TvStyle.column(c);
        name = shadow(TvStyle.text(c, "", 34, TvStyle.INK, true));
        name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END);
        desc = shadow(TvStyle.text(c, "", 28, 0xebffffff, false));
        desc.setMaxLines(2); desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setLineSpacing(px(6), 1f);
        music = shadow(TvStyle.text(c, "", 24, 0xb3ffffff, false));
        music.setSingleLine(true); music.setEllipsize(TextUtils.TruncateAt.END);
        musicRow = TvStyle.line(c);
        TextView note = shadow(TvStyle.icon(c, "music_note", 26, 0xb3ffffff));
        musicRow.addView(note, new LinearLayout.LayoutParams(-2, -2));
        musicRow.addView(music, margins(new LinearLayout.LayoutParams(0, -2, 1f), 6, 0, 0, 0));
        caption.addView(name, new LinearLayout.LayoutParams(-1, -2));
        caption.addView(desc, margins(new LinearLayout.LayoutParams(-1, -2), 0, 10, 0, 0));
        caption.addView(musicRow, margins(new LinearLayout.LayoutParams(-1, -2), 0, 12, 0, 0));
        FrameLayout.LayoutParams cap = TvStyle.frame(px(760), -2, Gravity.BOTTOM | Gravity.START);
        cap.leftMargin = px(TvStyle.SAFE_X); cap.bottomMargin = px(72);
        root.addView(caption, cap);

        // ---- right rail (spec .ncol / .au)
        rail = TvStyle.column(c);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        avatarBox = new FrameLayout(c); avatarBox.setClipChildren(false);
        ringFrame = new FrameLayout(c);
        avatar = roundImage(c);
        ringFrame.addView(avatar, TvStyle.frame(px(84), px(84), Gravity.CENTER));
        avatarBox.addView(ringFrame, TvStyle.frame(px(102), px(102), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        badge = TvStyle.icon(c, "add", 28, TvStyle.INK);
        badge.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams bp = TvStyle.frame(px(36), px(36), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bp.topMargin = px(73);
        avatarBox.addView(badge, bp);
        liveLabel = TvStyle.text(c, "直播中", 18, TvStyle.INK, true);
        liveLabel.setSingleLine(true);
        liveLabel.setBackground(TvStyle.round(c, TvStyle.BRAND, 8));
        liveLabel.setPadding(px(8), px(2), px(8), px(2));
        avatarBox.addView(liveLabel, TvStyle.frame(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        rail.addView(avatarBox, margins(new LinearLayout.LayoutParams(px(102), px(112)), 0, 0, 0, 18));
        likeIcon = new RailGlyph(NATIVE_LIKE, NATIVE_LIKED, "favorite", "favorite", TvStyle.BRAND); likeCount = railCount();
        commentIcon = new RailGlyph(NATIVE_COMMENT, null, "chat_bubble_outline", null, TvStyle.INK); commentCount = railCount();
        favIcon = new RailGlyph(NATIVE_FAVORITE, NATIVE_FAVORITED, "star", "star", 0xffffc300); favCount = railCount();
        rail.addView(railItem(likeIcon, likeCount), new LinearLayout.LayoutParams(-2, -2));
        rail.addView(railItem(commentIcon, commentCount), margins(new LinearLayout.LayoutParams(-2, -2), 0, 20, 0, 0));
        rail.addView(railItem(favIcon, favCount), margins(new LinearLayout.LayoutParams(-2, -2), 0, 20, 0, 0));
        // Native music disc (FeedRightMusicCoverPresenter): vinyl with the music cover in the middle.
        disc = new FrameLayout(c);
        Drawable vinyl = nativeIcon(NATIVE_DISC);
        if (vinyl == null) {
            GradientDrawable plain = new GradientDrawable(); plain.setShape(GradientDrawable.OVAL);
            plain.setGradientType(GradientDrawable.RADIAL_GRADIENT); plain.setGradientRadius(px(DISC) / 2f);
            plain.setColors(new int[]{0xff3a3a40, 0xff111114}); vinyl = plain;
        }
        disc.setBackground(vinyl);
        discCover = roundImage(c);
        disc.addView(discCover, TvStyle.frame(px(DISC_COVER), px(DISC_COVER), Gravity.CENTER));
        rail.addView(disc, margins(new LinearLayout.LayoutParams(px(DISC), px(DISC)), 0, 26, 0, 0));
        // Bottom-anchored where the native item puts its own column (alignToNative moves it onto the
        // native disc's bottom each refresh); this default is used until a native item is laid out.
        FrameLayout.LayoutParams rp = TvStyle.frame(-2, -2, Gravity.END | Gravity.BOTTOM);
        rp.rightMargin = px(TvStyle.SAFE_X) - px(9); // ring halo is outside the 84px avatar, like CSS box-shadow
        rp.bottomMargin = px(72);
        root.addView(rail, rp);

        // ---- progress (spec .pausebar)
        progressBox = TvStyle.column(c);
        LinearLayout times = TvStyle.line(c);
        // Tabular figures instead of a monospace face: the time keeps its width, the type stays the UI's.
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        posText = TvStyle.digits(shadow(TvStyle.text(c, "--:--", 30, TvStyle.INK, false))); posText.setTypeface(medium);
        durText = TvStyle.digits(shadow(TvStyle.text(c, "--:--", 30, TvStyle.INK, false))); durText.setTypeface(medium);
        times.addView(posText, new LinearLayout.LayoutParams(-2, -2));
        times.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        times.addView(durText, new LinearLayout.LayoutParams(-2, -2));
        bar = new Bar(c);
        progressBox.addView(times, new LinearLayout.LayoutParams(-1, -2));
        progressBox.addView(bar, margins(new LinearLayout.LayoutParams(-1, px(38)), 0, 16 - 14, 0, -14));
        FrameLayout.LayoutParams pp = TvStyle.frame(-1, -2, Gravity.BOTTOM);
        pp.leftMargin = px(TvStyle.SAFE_X); pp.rightMargin = px(TvStyle.SAFE_X); pp.bottomMargin = px(64);
        root.addView(progressBox, pp);

        // ---- top-left column: "只看 @某某" pill, then the pause badge
        topLeft = TvStyle.column(c);
        onlyBadge = TvStyle.text(c, "", 24, TvStyle.INK, false);
        onlyBadge.setSingleLine(true); onlyBadge.setEllipsize(TextUtils.TruncateAt.END);
        onlyBadge.setMaxWidth(px(760));
        onlyBadge.setBackground(glass(c, 0x8c0e1018, 999));
        onlyBadge.setPadding(px(24), px(12), px(24), px(12));
        topLeft.addView(onlyBadge, new LinearLayout.LayoutParams(-2, -2));
        pauseBadge = TvStyle.line(c);
        FrameLayout circle = new FrameLayout(c);
        GradientDrawable disc = new GradientDrawable(); disc.setShape(GradientDrawable.OVAL); disc.setColor(0x29ffffff);
        disc.setStroke(Math.max(1, px(1.5f)), 0x29ffffff);
        circle.setBackground(disc);
        circle.addView(TvStyle.icon(c, "pause", 34, TvStyle.INK), TvStyle.frame(-1, -1, Gravity.CENTER));
        pauseBadge.addView(circle, new LinearLayout.LayoutParams(px(56), px(56)));
        pauseBadge.addView(shadow(TvStyle.text(c, "已暂停", 30, TvStyle.INK, true)), margins(new LinearLayout.LayoutParams(-2, -2), 14, 0, 0, 0));
        topLeft.addView(pauseBadge, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams tl = TvStyle.frame(-2, -2, Gravity.TOP | Gravity.START);
        tl.leftMargin = px(TvStyle.SAFE_X); tl.topMargin = px(TvStyle.SAFE_Y);
        root.addView(topLeft, tl);

        // ---- follow strip (spec .fstrip)
        strip = TvStyle.line(c);
        strip.setBackground(glass(c, 0x800e1018, 36));
        strip.setPadding(px(26), px(16), px(26), px(16));
        FrameLayout.LayoutParams sp = TvStyle.frame(-1, -2, Gravity.TOP);
        sp.leftMargin = px(TvStyle.SAFE_X); sp.rightMargin = px(TvStyle.SAFE_X); sp.topMargin = px(TvStyle.SAFE_Y);
        root.addView(strip, sp);

        // ---- key hint (spec .toast, bottom-right)
        // Light hint, no box: icon + words with a soft shadow straight on the picture.
        keyHint = TvStyle.line(c);
        keyHint.addView(hintIcon(c, "menu"));
        keyHint.addView(hintText(c, "点赞 · 评论"), margins(new LinearLayout.LayoutParams(-2, -2), 8, 0, 0, 0));
        keyHint.addView(hintIcon(c, "keyboard_return"), margins(new LinearLayout.LayoutParams(-2, -2), 32, 0, 0, 0));
        keyHint.addView(hintText(c, "换频道"), margins(new LinearLayout.LayoutParams(-2, -2), 8, 0, 0, 0));
        FrameLayout.LayoutParams kp = TvStyle.frame(-2, -2, Gravity.BOTTOM | Gravity.END);
        kp.rightMargin = px(TvStyle.SAFE_X) - px(9) + px(102) + px(36); kp.bottomMargin = px(72); // left of the rail
        root.addView(keyHint, kp);

        // ---- long-press hint (spec .tip)
        tip = TvStyle.text(c, "长按确定可以点赞", 26, TvStyle.INK, false);
        tip.setSingleLine(true);
        tip.setBackground(glass(c, 0x9e141720, 999));
        tip.setPadding(px(26), px(12), px(26), px(12));
        FrameLayout.LayoutParams tp = TvStyle.frame(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tp.bottomMargin = px(190);
        root.addView(tip, tp);

        // ---- like burst (spec .burst) and chip (spec .chipmsg)
        burst = TvStyle.icon(c, "favorite", 240, TvStyle.BRAND);
        root.addView(burst, TvStyle.frame(-2, -2, Gravity.CENTER));
        chip = TvStyle.text(c, "", 26, TvStyle.INK, false);
        chip.setSingleLine(true);
        chip.setBackground(glass(c, 0x9e141720, 999));
        chip.setPadding(px(30), px(14), px(30), px(14));
        FrameLayout.LayoutParams chp = TvStyle.frame(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        chp.topMargin = px(72);
        root.addView(chip, chp);

        for (View v : new View[]{gradient, caption, rail, progressBox, topLeft, strip, keyHint, tip, burst, chip}) v.setVisibility(View.GONE);
        onlyBadge.setVisibility(View.GONE); pauseBadge.setVisibility(View.GONE);
    }

    /** Root view (full-window FrameLayout, match_parent). Add it to the overlay below all layers. */
    public View view() { return root; }

    // ================================================================== public API

    /**
     * Re-read the current feed item and native playback state; call ~4 Hz and on layout, on the main
     * thread. {@code pager} is the visible short-video ViewPager2 ({@link TvUi.Host#feedPager()}), or
     * null on non-feed pages (rail, caption and progress then hide). Never fetches anything.
     */
    public void refresh(final View pager) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { refresh(pager); } }); return; }
        if (released) return;
        long now = SystemClock.uptimeMillis();
        hasFeed = pager != null && pager.isShown();
        if (pager != null) suppressNative(pager);
        Object aweme = hasFeed ? currentAweme(pager) : null;
        Info info = aweme == null ? null : read(aweme);
        boolean paused = false; QualityPolicy.PlaybackSnapshot snap = null;
        if (hasFeed) {
            try { paused = QualityPolicy.isPaused(); } catch (Throwable ignored) { paused = false; }
            try { snap = QualityPolicy.playbackSnapshot(); } catch (Throwable ignored) { snap = null; }
        }
        this.paused = paused;
        bind(info);
        if (pager != null && info != null) alignToNative(pager);
        updateCaption(info, paused, snap, now);
        updateProgress(paused, snap, now);
        applyVisibility();
    }

    /** The Aweme of the current page of {@code pager} (null when none / not a video page). Main thread. */
    public Object currentAweme(View pager) {
        Object holder = currentHolder(pager);
        return holder == null ? null : call(holder, "v");
    }

    /**
     * The RecyclerView.ViewHolder of the current page of a ViewPager2: child 0 RecyclerView,
     * getChildViewHolder(child) with getAdapterPosition() == getCurrentItem() and a non-null holder.v()
     * (VideoViewHolder → Aweme). Falls back to findViewHolderForAdapterPosition. Null when unavailable.
     * Does not require the pager to be idle (display use); actions should keep SocialActions' checks.
     */
    public static Object currentHolder(View pager) {
        if (!(pager instanceof ViewGroup)) return null;
        try {
            Object item = call(pager, "getCurrentItem");
            if (!(item instanceof Number)) return null;
            int current = ((Number) item).intValue();
            View recycler = ((ViewGroup) pager).getChildAt(0);
            if (!(recycler instanceof ViewGroup)) return null;
            ViewGroup pages = (ViewGroup) recycler;
            Method lookup = method(recycler.getClass(), "getChildViewHolder", View.class);
            if (lookup != null) {
                for (int i = 0; i < pages.getChildCount(); i++) {
                    Object holder = lookup.invoke(recycler, pages.getChildAt(i));
                    if (holder == null) continue;
                    Object position = call(holder, "getAdapterPosition");
                    if (position instanceof Number && ((Number) position).intValue() == current && call(holder, "v") != null) return holder;
                }
            }
            Method byPosition = method(recycler.getClass(), "findViewHolderForAdapterPosition", int.class);
            if (byPosition != null) {
                Object holder = byPosition.invoke(recycler, current);
                if (holder != null && call(holder, "v") != null) return holder;
            }
        } catch (Throwable unavailable) { /* not a supported pager */ }
        return null;
    }

    /** Glues every "#话题" token with WORD JOINERs so a line break never splits "#" from its name. */
    static String keepTags(String text) {
        if (text == null || text.indexOf('#') < 0) return text;
        StringBuilder out = new StringBuilder(text.length() + 16);
        boolean inTag = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '#') inTag = true;
            else if (Character.isWhitespace(ch)) inTag = false;
            else if (inTag && !Character.isLowSurrogate(ch)) out.append('\u2060');
            out.append(ch);
        }
        return out.toString();
    }

    /** true: keep the description at 2 lines (panel open etc.). false: back to the automatic 3 s fade. */
    public void setExpanded(final boolean expanded) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { setExpanded(expanded); } }); return; }
        if (released || expandedForced == expanded) return;
        expandedForced = expanded;
        playedMs = 0;
        if (expanded) setDescCollapsed(false, true);
    }

    /**
     * Show the spec-02 progress bar (thick track, big mm:ss times). {@code paused} true: also the
     * top-left "已暂停" badge, and the bar stays until playback resumes (then lingers 2 s). false
     * (seek while playing): bar hides 2 s after the LAST call. Pass {@link QualityPolicy#isPaused()}.
     */
    public void showProgress(final boolean paused) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { showProgress(paused); } }); return; }
        if (released) return;
        long now = SystemClock.uptimeMillis();
        if (paused) {
            progressMode = PROGRESS_PAUSED;
            ui.removeCallbacks(progressTimeout);
            playedMs = 0;
            setDescCollapsed(false, true);
            hideStrip(false);
        } else {
            progressMode = PROGRESS_TRANSIENT;
            progressHideAt = now + PROGRESS_LINGER_MS;
            ui.removeCallbacks(progressTimeout);
            ui.postDelayed(progressTimeout, PROGRESS_LINGER_MS + 20);
        }
        ui.removeCallbacks(keyHintTimeout);
        keyHint.animate().cancel(); keyHint.setVisibility(View.GONE); keyHint.setAlpha(1f);
        try { renderProgress(QualityPolicy.playbackSnapshot()); } catch (Throwable ignored) { renderProgress(null); }
        applyVisibility();
    }

    /** Central 240px heart (scale+fade) and the top chip "已点赞" / "已取消点赞". Call after the host
     * dispatched the native like toggle; counts and icon state follow the native Aweme on refresh. */
    public void likeBurst(final boolean nowLiked) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { likeBurst(nowLiked); } }); return; }
        if (released || !visible) return;
        burst.setText(glyph(nowLiked ? "favorite" : "favorite_border"));
        burst.setTextColor(nowLiked ? TvStyle.BRAND : TvStyle.INK);
        if (nowLiked) burst.setShadowLayer(px(50), 0, 0, 0xb3fe2c55); else burst.setShadowLayer(px(12), 0, px(3), TEXT_SHADOW);
        int h = root.getHeight() > 0 ? root.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        burst.setTranslationY(-0.06f * h); // spec: centre at 44% of the height
        burst.animate().cancel();
        burst.animate().setStartDelay(0);
        burst.setVisibility(View.VISIBLE);
        if (!TvStyle.animationsEnabled()) {
            burst.setAlpha(1f); burst.setScaleX(1f); burst.setScaleY(1f);
            ui.postDelayed(new Runnable() { @Override public void run() { burst.setVisibility(View.GONE); } }, 700);
        } else {
            burst.setAlpha(0f); burst.setScaleX(.5f); burst.setScaleY(.5f);
            burst.animate().alpha(1f).scaleX(1.12f).scaleY(1.12f).setDuration(TvStyle.IN_MS).setInterpolator(TvStyle.EASE).withEndAction(new Runnable() {
                @Override public void run() {
                    burst.animate().scaleX(1f).scaleY(1f).setDuration(120).withEndAction(new Runnable() {
                        @Override public void run() {
                            burst.animate().alpha(0f).scaleX(1.25f).scaleY(1.25f).setStartDelay(360).setDuration(300).withEndAction(new Runnable() {
                                @Override public void run() { burst.setVisibility(View.GONE); burst.setAlpha(1f); burst.setScaleX(1f); burst.setScaleY(1f); burst.animate().setStartDelay(0); }
                            }).start();
                        }
                    }).start();
                }
            }).start();
        }
        chip.setText(nowLiked ? "已点赞" : "已取消点赞");
        ui.removeCallbacks(chipTimeout);
        TvStyle.enter(chip, 0);
        ui.postDelayed(chipTimeout, CHIP_MS);
    }

    private TextView hintIcon(Context c, String name) {
        TextView v = TvStyle.icon(c, name, 26, 0xe6ffffff);
        v.setShadowLayer(px(6), 0, px(1), 0xb3000000);
        return v;
    }
    private TextView hintText(Context c, String value) {
        TextView v = TvStyle.text(c, value, 22, 0xe6ffffff, false);
        v.setSingleLine(true);
        v.setShadowLayer(px(6), 0, px(1), 0xb3000000);
        return v;
    }

    /** Bottom-right light key hint for 3 s; host calls it on the first video of the first 3 launches. */
    public void showKeyHint() {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { showKeyHint(); } }); return; }
        if (released || !visible || progressMode != PROGRESS_HIDDEN) return;
        ui.removeCallbacks(keyHintTimeout);
        TvStyle.enter(keyHint, 0);
        ui.postDelayed(keyHintTimeout, KEY_HINT_MS);
    }

    /**
     * One-time "长按确定可以点赞" above the progress bar for 4 s. Host calls on a pause; only the first
     * call ever shows it (SharedPreferences "tv_playback" / "hint_long_press_v5", written on show).
     * Returns true when it was shown now.
     */
    public boolean showLongPressHint() {
        if (!main() || released || !visible) return false;
        SharedPreferences prefs;
        try { prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE); } catch (Throwable unavailable) { return false; }
        if (prefs.getBoolean(KEY_LONG_PRESS_HINT, false)) return false;
        prefs.edit().putBoolean(KEY_LONG_PRESS_HINT, true).apply();
        ui.removeCallbacks(tipTimeout);
        TvStyle.enter(tip, 0);
        ui.postDelayed(tipTimeout, LONG_PRESS_HINT_MS);
        return true;
    }

    /**
     * Spec 07 top strip: "全部", then avatars (live people first, red ring + "直播" tag), then
     * "菜单 选人" on the right. Display-only, never focusable; fades out after 4 s. Empty/null hides it.
     * At most 11 people fit at 1080p; extra entries are dropped (live ones are kept first).
     */
    public void showFollowStrip(final List<StripPerson> people) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { showFollowStrip(people); } }); return; }
        if (released) return;
        ui.removeCallbacks(stripTimeout);
        ArrayList<StripPerson> ordered = new ArrayList<>();
        if (people != null) {
            for (StripPerson p : people) if (p != null && p.live) ordered.add(p);
            for (StripPerson p : people) if (p != null && !p.live) ordered.add(p);
        }
        if (ordered.isEmpty() || !visible) { hideStrip(false); return; }
        Context c = activity;
        strip.removeAllViews(); stripItems.clear(); stripPeople.clear();
        TextView all = TvStyle.text(c, "全部", 26, TvStyle.INK, true);
        all.setGravity(Gravity.CENTER);
        all.setPadding(px(22), px(10), px(22), px(10));
        strip.addView(all, new LinearLayout.LayoutParams(-2, -2));
        stripItems.add(all);
        int n = Math.min(STRIP_MAX, ordered.size());
        for (int i = 0; i < n; i++) {
            View item = stripPerson(c, ordered.get(i));
            item.setPadding(px(4), px(4), px(4), px(6));
            strip.addView(item, margins(new LinearLayout.LayoutParams(px(112), -2), 18, 0, 0, 0));
            stripItems.add(item); stripPeople.add(ordered.get(i));
        }
        strip.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout hint = TvStyle.line(c);
        hint.addView(TvStyle.text(c, "← → 选人 · 确定 只看TA · ↓ 回到视频", 22, 0xffc3c9d6, false));
        strip.addView(hint, margins(new LinearLayout.LayoutParams(-2, -2), 26, 0, 0, 0));
        stripFocus = 0;
        paintStripFocus();
        stripShown = true; stripLeaving = false;
        TvStyle.enter(strip, 0);
        applyVisibility();
        ui.postDelayed(stripTimeout, STRIP_MS);
    }

    /** True while the 关注 strip is on screen: ← → / 确定 / 返回 belong to it (host routes them here). */
    public boolean stripActive() { return !released && stripShown && !stripLeaving && strip.getVisibility() == View.VISIBLE && !stripItems.isEmpty(); }

    /** Moves the strip focus (no wrap) and keeps the strip up while the user is choosing. */
    public void stripMove(int delta) {
        if (!stripActive()) return;
        int next = Math.max(0, Math.min(stripItems.size() - 1, stripFocus + delta));
        ui.removeCallbacks(stripTimeout); ui.postDelayed(stripTimeout, STRIP_MS);
        if (next == stripFocus) return;
        stripFocus = next;
        paintStripFocus();
    }

    /** The focused strip person, or null for 全部. The strip closes. */
    public StripPerson stripPick() {
        StripPerson picked = stripFocus <= 0 || stripFocus > stripPeople.size() ? null : stripPeople.get(stripFocus - 1);
        hideStrip(true);
        return picked;
    }

    /** Closes the strip (返回 / ↑↓). */
    public void dismissStrip() { hideStrip(true); }

    private void paintStripFocus() {
        for (int i = 0; i < stripItems.size(); i++) {
            View v = stripItems.get(i);
            boolean on = i == stripFocus;
            v.setBackground(on ? TvStyle.round(activity, 0x40ffffff, 20) : null);
            Spring.to(v, Spring.SCALE, on ? 1.08f : 1f, Spring.FOCUS);
            if (v instanceof TextView) ((TextView) v).setTextColor(on ? TvStyle.INK : 0xccffffff);
        }
    }

    /** Spec 07 right: top-left pill "只看 @某某" while the person mode plays; null clears it. */
    public void setOnlyPerson(final String nickname) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { setOnlyPerson(nickname); } }); return; }
        if (released) return;
        String value = nickname == null ? "" : nickname.trim();
        while (value.startsWith("@")) value = value.substring(1).trim();
        onlyPerson = value.isEmpty() ? null : value;
        if (onlyPerson != null) onlyBadge.setText("只看 @" + onlyPerson);
        applyVisibility();
    }

    /** false hides the whole HUD (a full page covers playback). Native suppression stays in force. */
    public void setVisible(final boolean value) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { setVisible(value); } }); return; }
        if (released || visible == value) return;
        visible = value;
        if (!value) {
            ui.removeCallbacks(keyHintTimeout); ui.removeCallbacks(tipTimeout); ui.removeCallbacks(chipTimeout);
            for (View v : new View[]{keyHint, tip, chip, burst}) { v.animate().cancel(); Spring.stop(v); v.setVisibility(View.GONE); v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f); }
            hideStrip(false);
        }
        applyVisibility();
    }

    /** Clean-screen preference (also usable while a right panel covers the rail): hides rail, caption
     * and the gradient; pause badge, progress bar and transient hints keep working. */
    public void setClean(final boolean value) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { setClean(value); } }); return; }
        if (released || clean == value) return;
        clean = value;
        // A right panel (or clean screen) owns the bottom-right corner: the key hint never shows through.
        if (value) { ui.removeCallbacks(keyHintTimeout); keyHint.animate().cancel(); keyHint.setVisibility(View.GONE); keyHint.setAlpha(1f); }
        applyVisibility();
    }

    /** A right panel shrinks the video: the full-width progress bar would run under the sheet (and its
     * playback numbers), so it stays hidden; the pause badge still shows. */
    public void setPanelOpen(final boolean value) {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { setPanelOpen(value); } }); return; }
        if (released || panelOpen == value) return;
        panelOpen = value;
        applyVisibility();
    }

    /** Restore every native view this HUD changed, stop listeners/timers and detach the view. Idempotent. */
    public void release() {
        if (!main()) { ui.post(new Runnable() { @Override public void run() { release(); } }); return; }
        if (released) return;
        released = true;
        spinning = false;
        for (Runnable r : new Runnable[]{progressTimeout, keyHintTimeout, tipTimeout, chipTimeout, stripTimeout, spin}) ui.removeCallbacks(r);
        try { if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(preDraw); } catch (Throwable ignored) {}
        observer = null;
        boolean paused = false;
        try { paused = QualityPolicy.isPaused(); } catch (Throwable ignored) {}
        for (Suppressed s : new ArrayList<>(suppressed.values())) s.restore(paused);
        suppressed.clear();
        for (View v : new View[]{burst, chip, tip, keyHint, strip, desc, rail}) v.animate().cancel();
        try { HistoryImages.bind(avatar, "", 1, 1); HistoryImages.bind(discCover, "", 1, 1); } catch (Throwable ignored) {}
        ViewParent parent = root.getParent();
        if (parent instanceof ViewGroup) { try { ((ViewGroup) parent).removeView(root); } catch (Throwable ignored) {} }
    }

    // ================================================================== native suppression

    private static final class Suppressed {
        final View info, shade, pause;
        boolean hideInfo, infoTouched, shadeTouched, pauseTouched;
        float infoRestore = 1f, shadeRestore = 1f; int pauseRestore = View.VISIBLE;
        Suppressed(View item) {
            info = item.findViewById(ITEM_INFO); shade = item.findViewById(ITEM_GRADIENT); pause = item.findViewById(ITEM_PAUSE);
        }
        void enforce() {
            if (hideInfo) {
                if (info != null && info.getAlpha() != 0f) {
                    // Native shows the widget container with an alpha animation (VideoViewHolder.a0):
                    // its resting target is 1, so that is what release restores.
                    infoRestore = 1f; infoTouched = true;
                    info.animate().cancel(); info.setAlpha(0f);
                }
                if (shade != null && shade.getAlpha() != 0f) {
                    shadeRestore = shade.getAlpha(); shadeTouched = true;
                    shade.animate().cancel(); shade.setAlpha(0f);
                }
            }
            if (pause != null && pause.getVisibility() != View.GONE) {
                pauseRestore = pause.getVisibility(); pauseTouched = true;
                pause.setVisibility(View.GONE);
            }
        }
        void restoreInfo() {
            if (infoTouched && info != null && info.getAlpha() == 0f) info.setAlpha(infoRestore);
            if (shadeTouched && shade != null && shade.getAlpha() == 0f) shade.setAlpha(shadeRestore);
            infoTouched = false; shadeTouched = false;
        }
        void restore(boolean paused) {
            restoreInfo();
            if (pauseTouched && pause != null && pause.getVisibility() == View.GONE && paused) pause.setVisibility(pauseRestore);
            pauseTouched = false;
        }
    }

    /** Native suppression only (no rebinding): safe to run on every layout pass before the frame draws. */
    void suppress(View pager) { if (!released && pager != null && main()) { try { suppressNative(pager); } catch (Throwable ignored) {} } }

    private void suppressNative(View pager) {
        ensurePreDraw(pager);
        if (!(pager instanceof ViewGroup)) return;
        View recycler = ((ViewGroup) pager).getChildAt(0);
        if (!(recycler instanceof ViewGroup)) return;
        Method lookup = method(recycler.getClass(), "getChildViewHolder", View.class);
        if (lookup == null) return;
        ViewGroup pages = (ViewGroup) recycler;
        for (int i = 0; i < pages.getChildCount(); i++) {
            View item = pages.getChildAt(i);
            Object aweme = null;
            try { Object holder = lookup.invoke(recycler, item); aweme = holder == null ? null : call(holder, "v"); }
            catch (Throwable unsupported) { aweme = null; }
            Suppressed s = suppressed.get(item);
            if (aweme == null) {
                if (s != null) { s.restore(false); suppressed.remove(item); }
                continue;
            }
            if (s == null) { s = new Suppressed(item); suppressed.put(item, s); }
            boolean hideInfo = !Boolean.TRUE.equals(call(aweme, "isRawAd"));
            if (s.hideInfo && !hideInfo) s.restoreInfo();
            s.hideInfo = hideInfo;
            s.enforce();
        }
        if (suppressed.size() > pages.getChildCount() + 4) {
            for (java.util.Iterator<Map.Entry<View, Suppressed>> it = suppressed.entrySet().iterator(); it.hasNext();) {
                Map.Entry<View, Suppressed> e = it.next();
                View item = e.getKey();
                if (item == null || item.getParent() != recycler) { try { e.getValue().restore(false); } catch (Throwable ignored) {} it.remove(); }
            }
        }
    }

    private void ensurePreDraw(View pager) {
        if (!pager.isAttachedToWindow()) return;
        ViewTreeObserver vto = pager.getViewTreeObserver();
        if (vto == observer && observer != null && observer.isAlive()) return;
        try { if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(preDraw); } catch (Throwable ignored) {}
        observer = null;
        try { if (vto.isAlive()) { vto.addOnPreDrawListener(preDraw); observer = vto; } } catch (Throwable ignored) {}
    }

    private void enforceAll() {
        if (released || suppressed.isEmpty()) return;
        try { for (Suppressed s : suppressed.values()) if (s != null) s.enforce(); }
        catch (Throwable ignored) { /* never break the native draw pass */ }
    }

    // ================================================================== native data

    private static final class Info {
        String key = "", nick = "", avatarUrl = "", desc = "", music = "", discUrl = "";
        int follow = -1; boolean hasAuthor, self, live, ad;
        long digg = -1, comment = -1, collect = -1;
        Boolean liked, favorited;
    }

    private Info read(Object aweme) {
        Info info = new Info();
        info.key = text(call(aweme, "getAid"));
        if (info.key.isEmpty()) info.key = "@" + System.identityHashCode(aweme);
        info.ad = Boolean.TRUE.equals(call(aweme, "isRawAd"));
        Object author = call(aweme, "getAuthor");
        if (author != null) {
            info.hasAuthor = true;
            info.nick = text(call(author, "getNickname")).trim();
            info.avatarUrl = firstUrl(call(author, "getAvatarThumb"));
            Object follow = call(author, "getFollowStatus");
            info.follow = follow instanceof Number ? ((Number) follow).intValue() : -1;
            info.live = authorLive(author);
            info.self = isSelf(info.key, author);
        }
        info.desc = text(call(aweme, "getDesc")).trim();
        Object m = call(aweme, "getMusic");
        String musicName = m == null ? "" : text(call(m, "getMusicName")).trim();
        info.music = !musicName.isEmpty() ? musicName : originalSound(info.nick);
        // Disc centre = the music cover (native getCoverThumb), else the author's avatar.
        info.discUrl = m == null ? "" : firstUrl(call(m, "getCoverThumb"));
        if (info.discUrl.isEmpty()) info.discUrl = info.avatarUrl;
        Object stats = call(aweme, "getStatistics");
        if (stats != null) {
            info.digg = number(call(stats, "getDiggCount"));
            Object comments = call(stats, "getComemntCount");
            if (comments == null) comments = call(stats, "getCommentCount");
            info.comment = number(comments);
            info.collect = number(call(stats, "getCollectCount"));
        }
        Object digg = call(aweme, "getUserDigg");
        info.liked = digg instanceof Number ? ((Number) digg).intValue() == 1 : null;
        info.favorited = collected(aweme);
        return info;
    }

    /** Native "%1$s－@%2$s" (0x7f11038c) with "视频原声" (0x7f110389), exactly like the bottom music module. */
    private String originalSound(String nickname) {
        try { return activity.getResources().getString(STR_MUSIC_FORMAT, activity.getResources().getString(STR_ORIGINAL_SOUND), nickname); }
        catch (Throwable missing) { return "视频原声－@" + nickname; }
    }

    private boolean isSelf(String key, Object author) {
        if (key.equals(selfKey)) return selfValue;
        boolean self = false;
        try {
            String uid = text(call(author, "getUid"));
            Object manager = Class.forName(USER_MANAGER).getMethod("inst").invoke(null);
            String current = manager == null ? "" : text(call(manager, "getCurUserId"));
            self = !uid.isEmpty() && uid.equals(current);
        } catch (Throwable unavailable) { self = false; }
        selfKey = key; selfValue = self;
        return self;
    }

    private static Object liveUtils; private static Method liveTest; private static boolean liveChecked;
    /** True when a native User is live per LiveUtils.e(User.liveStatus), the test behind the native
     * live ring and the avatar click into the live room. Falls back to liveStatus == 1. Main thread. */
    public static boolean authorLive(Object user) {
        Object status = field(user, "liveStatus");
        if (!(status instanceof Integer)) return false;
        if (!liveChecked) {
            liveChecked = true;
            try {
                Class<?> type = Class.forName(LIVE_UTILS);
                liveUtils = type.getField("b").get(null);
                liveTest = type.getMethod("e", Integer.class);
            } catch (Throwable unavailable) { liveUtils = null; liveTest = null; }
        }
        if (liveUtils != null && liveTest != null) {
            try { return Boolean.TRUE.equals(liveTest.invoke(liveUtils, status)); } catch (Throwable ignored) { /* fall through */ }
        }
        return ((Integer) status) == 1;
    }

    private static Method collectedTest; private static boolean collectedChecked;
    private static Boolean collected(Object aweme) {
        if (!collectedChecked) {
            collectedChecked = true;
            try {
                for (Method m : Class.forName(AWEME_KTX).getMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (m.getName().equals("b") && Modifier.isStatic(m.getModifiers()) && t.length == 1 && t[0].isInstance(aweme) && m.getReturnType() == boolean.class) { collectedTest = m; break; }
                }
            } catch (Throwable unavailable) { collectedTest = null; }
        }
        if (collectedTest == null || !collectedTest.getParameterTypes()[0].isInstance(aweme)) return null;
        try { return (Boolean) collectedTest.invoke(null, aweme); } catch (Throwable unavailable) { return null; }
    }

    private static String firstUrl(Object model) {
        if (model == null) return "";
        if (model instanceof CharSequence) return model.toString();
        Object list = call(model, "getUrlList");
        if (list instanceof List) for (Object value : (List<?>) list) {
            String url = text(value);
            if (url.startsWith("https://") || url.startsWith("http://")) return url;
        }
        return "";
    }

    // ================================================================== rendering

    private void bind(Info info) {
        Info previous = shown;
        shown = info;
        if (info == null) return;
        setText(name, info.nick.isEmpty() ? "" : "@" + info.nick);
        name.setVisibility(info.nick.isEmpty() ? View.GONE : View.VISIBLE);
        setText(desc, keepTags(info.desc));
        desc.setVisibility(info.desc.isEmpty() ? View.GONE : View.VISIBLE);
        setText(music, info.music);
        musicRow.setVisibility(info.music.isEmpty() ? View.GONE : View.VISIBLE);

        avatarBox.setVisibility(info.hasAuthor ? View.VISIBLE : View.GONE);
        if (previous == null || !info.avatarUrl.equals(previous.avatarUrl)) HistoryImages.bind(avatar, info.avatarUrl, px(84), px(84));
        int ring = info.live ? RING_LIVE : RING_WHITE;
        if (ring != ringMode) { ringMode = ring; ringFrame.setBackground(ring(activity, 102, 84, ring)); }
        liveLabel.setVisibility(info.live ? View.VISIBLE : View.GONE);
        boolean showBadge = !info.live && !info.self && info.follow >= 0;
        badge.setVisibility(showBadge ? View.VISIBLE : View.GONE);
        if (showBadge) {
            boolean followed = info.follow != 0;
            String g = glyph(followed ? "check" : "add");
            if (!g.contentEquals(badge.getText())) badge.setText(g);
            int fill = followed ? TvStyle.INK : TvStyle.BRAND, ink = followed ? TvStyle.BRAND : TvStyle.INK;
            if (badge.getCurrentTextColor() != ink || badge.getTag() != (Object) Boolean.valueOf(followed)) {
                GradientDrawable dot = new GradientDrawable(); dot.setShape(GradientDrawable.OVAL); dot.setColor(fill);
                badge.setBackground(dot); badge.setTextColor(ink); badge.setTag(Boolean.valueOf(followed));
            }
        }

        likeIcon.set(Boolean.TRUE.equals(info.liked));
        setText(likeCount, info.digg < 0 ? "" : TvStyle.count(info.digg));
        commentIcon.set(false);
        setText(commentCount, info.comment < 0 ? "" : TvStyle.count(info.comment));
        favIcon.set(Boolean.TRUE.equals(info.favorited));
        setText(favCount, info.collect < 0 ? "" : TvStyle.count(info.collect));
        if (previous == null || !info.discUrl.equals(previous.discUrl)) HistoryImages.bind(discCover, info.discUrl, px(DISC_COVER), px(DISC_COVER));
        discCover.setVisibility(info.discUrl.isEmpty() ? View.INVISIBLE : View.VISIBLE);
    }

    private void updateCaption(Info info, boolean paused, QualityPolicy.PlaybackSnapshot snap, long now) {
        String key = info == null ? null : info.key;
        if (key == null ? lastKey != null : !key.equals(lastKey)) {
            lastKey = key; playedMs = 0; lastPos = -1; lastTickMs = now;
            setDescCollapsed(false, false);
        }
        long elapsed = Math.max(0, Math.min(600, now - lastTickMs));
        lastTickMs = now;
        if (info == null) return;
        if (snap != null && snap.session != lastSession) { lastSession = snap.session; lastPos = -1; }
        if (paused) { playedMs = 0; lastPos = snap != null && snap.available ? snap.positionMs : -1; }
        else if (snap != null && snap.available) {
            if (lastPos >= 0 && snap.positionMs != lastPos) playedMs += elapsed;
            lastPos = snap.positionMs;
        }
        boolean collapse = !expandedForced && !paused && playedMs >= CAPTION_COLLAPSE_MS && !info.desc.isEmpty();
        setDescCollapsed(collapse, true);
    }

    private void setDescCollapsed(final boolean collapsed, boolean animate) {
        if (descCollapsed == collapsed) return;
        descCollapsed = collapsed;
        desc.animate().cancel();
        if (!animate || !TvStyle.animationsEnabled() || desc.getVisibility() != View.VISIBLE || !root.isShown()) {
            desc.setMaxLines(collapsed ? 1 : 2); desc.setAlpha(1f); return;
        }
        // Alpha only; the line count changes while the text is invisible (no relayout mid-animation).
        desc.animate().alpha(0f).setDuration(TvStyle.OUT_MS).setInterpolator(TvStyle.EASE).withEndAction(new Runnable() {
            @Override public void run() {
                desc.setMaxLines(descCollapsed ? 1 : 2);
                desc.animate().alpha(1f).setDuration(TvStyle.IN_MS).setInterpolator(TvStyle.EASE).withEndAction(null).start();
            }
        }).start();
    }

    private void updateProgress(boolean paused, QualityPolicy.PlaybackSnapshot snap, long now) {
        if (!hasFeed) { progressMode = PROGRESS_HIDDEN; ui.removeCallbacks(progressTimeout); return; }
        if (progressMode == PROGRESS_PAUSED && !paused) {
            progressMode = PROGRESS_TRANSIENT; progressHideAt = now + PROGRESS_LINGER_MS;
            ui.removeCallbacks(progressTimeout); ui.postDelayed(progressTimeout, PROGRESS_LINGER_MS + 20);
        } else if (progressMode == PROGRESS_TRANSIENT && paused && snap != null && snap.available) {
            progressMode = PROGRESS_PAUSED; ui.removeCallbacks(progressTimeout);
        } else if (progressMode == PROGRESS_TRANSIENT && now >= progressHideAt) {
            progressMode = PROGRESS_HIDDEN;
        }
        if (progressMode != PROGRESS_HIDDEN) renderProgress(snap);
    }

    private void renderProgress(QualityPolicy.PlaybackSnapshot snap) {
        boolean known = snap != null && snap.available && snap.durationMs > 0;
        setText(posText, known ? TvStyle.time(snap.positionMs) : "--:--");
        setText(durText, known ? TvStyle.time(snap.durationMs) : "--:--");
        bar.set(known ? Math.min(1f, Math.max(0f, snap.positionMs / (float) snap.durationMs)) : 0f);
    }

    private void applyVisibility() {
        if (released) return;
        setVis(root, visible);
        boolean content = visible && hasFeed && shown != null && !shown.ad;
        boolean chrome = content && !clean;
        boolean progress = visible && hasFeed && progressMode != PROGRESS_HIDDEN;
        setVis(rail, chrome);
        liftRail(progress);
        updateSpin(chrome);
        setVis(caption, chrome && !progress); // the bottom progress bar takes the caption's band
        setVis(gradient, chrome || progress && !panelOpen);
        setVis(progressBox, progress && !panelOpen);
        boolean pausedBadge = progress && progressMode == PROGRESS_PAUSED;
        boolean only = visible && onlyPerson != null && !stripShown;
        setVis(pauseBadge, pausedBadge);
        setVis(onlyBadge, only);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) pauseBadge.getLayoutParams();
        int top = only ? px(16) : px(72 - TvStyle.SAFE_Y);
        if (lp.topMargin != top) { lp.topMargin = top; pauseBadge.setLayoutParams(lp); }
        setVis(topLeft, pausedBadge || only);
        if (progress && keyHint.getVisibility() == View.VISIBLE) { ui.removeCallbacks(keyHintTimeout); keyHint.animate().cancel(); keyHint.setVisibility(View.GONE); keyHint.setAlpha(1f); }
    }

    /** Native item views our column and caption stand in for (layout 0x7f0d0067, still laid out under alpha 0). */
    static final int NATIVE_COLUMN = 0x7f0a127c, NATIVE_DISC_VIEW = 0x7f0a0f0f, NATIVE_CAPTION = 0x7f0a0189, NATIVE_CAPTION_EXTRA = 0x7f0a0239, NATIVE_MUSIC = 0x7f0a023e;

    /**
     * Puts our right column and caption where the native item has its own: the column's foot on the
     * native disc's bottom (or the native column's when there is no disc), the caption's left edge and
     * foot on the native caption block's. Read from the current item's own layout (relative to the
     * item, not its slide offset) so a page that is moving never makes them jump. No native layout yet:
     * the bottom-anchored defaults stay.
     */
    private void alignToNative(View pager) {
        Object holder = currentHolder(pager);
        Object item = holder == null ? null : field(holder, "itemView");
        if (!(item instanceof ViewGroup) || root.getHeight() <= 0) return;
        ViewGroup page = (ViewGroup) item;
        if (page.getHeight() <= 0) return;
        int[] at = new int[2], self = new int[2];
        pager.getLocationInWindow(at); root.getLocationInWindow(self);
        int top = at[1] - self[1], left = at[0] - self[0];
        Rect disc = nativeRect(page, NATIVE_DISC_VIEW), column = disc != null ? disc : nativeRect(page, NATIVE_COLUMN);
        if (column != null) {
            int bottom = Math.max(0, root.getHeight() - (top + column.bottom));
            FrameLayout.LayoutParams rp = (FrameLayout.LayoutParams) rail.getLayoutParams();
            if (Math.abs(rp.bottomMargin - bottom) > 2) { rp.bottomMargin = bottom; rail.setLayoutParams(rp); }
        }
        Rect text = nativeRect(page, NATIVE_CAPTION);
        if (text != null) {
            int foot = text.bottom;
            for (int id : new int[]{NATIVE_CAPTION_EXTRA, NATIVE_MUSIC}) { Rect r = nativeRect(page, id); if (r != null) foot = Math.max(foot, r.bottom); }
            int bottom = Math.max(0, root.getHeight() - (top + foot)), start = Math.max(0, left + text.left);
            FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) caption.getLayoutParams();
            if (Math.abs(cp.bottomMargin - bottom) > 2 || Math.abs(cp.leftMargin - start) > 2) { cp.bottomMargin = bottom; cp.leftMargin = start; caption.setLayoutParams(cp); }
        }
    }

    /** Bounds of a laid-out, visible native view inside {@code page} (page coordinates), or null. */
    private static Rect nativeRect(ViewGroup page, int id) {
        View v = page.findViewById(id);
        if (v == null || v.getVisibility() != View.VISIBLE || v.getWidth() <= 0 || v.getHeight() <= 0) return null;
        Rect r = new Rect(0, 0, v.getWidth(), v.getHeight());
        try { page.offsetDescendantRectToMyCoords(v, r); } catch (IllegalArgumentException notInPage) { return null; }
        return r;
    }

    /** While the bottom progress bar shows, the centred column moves up only if its foot would touch it. */
    private void liftRail(boolean progress) {
        float target = 0f;
        if (progress && rail.getHeight() > 0 && root.getHeight() > 0) {
            int band = progressBox.getHeight() > 0 ? progressBox.getHeight() : px(70);
            int barTop = root.getHeight() - px(64) - band;
            target = -Math.max(0, rail.getBottom() + px(22) - barTop);
        }
        if (target == railLift) return;
        railLift = target;
        if (rail.getVisibility() == View.VISIBLE && root.isShown()) Spring.to(rail, Spring.TY, target, Spring.SMOOTH);
        else Spring.set(rail, Spring.TY, target);
    }

    /** The disc turns only while the column is on screen and the video plays (native behaviour). */
    private void updateSpin(boolean chrome) {
        boolean want = chrome && !paused && !released && TvStyle.animationsEnabled();
        if (want == spinning) return;
        spinning = want;
        ui.removeCallbacks(spin);
        if (want) ui.postDelayed(spin, SPIN_FRAME_MS);
    }

    private void hideStrip(boolean animate) {
        ui.removeCallbacks(stripTimeout);
        stripLeaving = true;
        if (!stripShown && strip.getVisibility() != View.VISIBLE) return;
        Runnable done = new Runnable() { @Override public void run() { stripShown = false; strip.removeAllViews(); stripItems.clear(); stripPeople.clear(); applyVisibility(); } };
        if (animate) TvStyle.exit(strip, 0, done);
        else { strip.animate().cancel(); Spring.stop(strip); strip.setVisibility(View.GONE); strip.setAlpha(1f); strip.setTranslationX(0f); done.run(); }
    }

    // ================================================================== view builders

    private View stripPerson(Context c, StripPerson person) {
        LinearLayout item = TvStyle.column(c);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout frame = new FrameLayout(c); frame.setClipChildren(false);
        if (person.live) frame.setBackground(ring(c, 98, 80, RING_LIVE));
        View image = roundImage(c);
        HistoryImages.bind(image, firstUrl(person.avatar), px(80), px(80));
        frame.addView(image, TvStyle.frame(px(80), px(80), Gravity.CENTER));
        if (person.live) {
            TextView tag = TvStyle.text(c, "直播", 20, TvStyle.INK, true);
            tag.setSingleLine(true);
            tag.setBackground(TvStyle.round(c, TvStyle.BRAND, 8));
            tag.setPadding(px(10), px(2), px(10), px(2));
            GradientDrawable dot = new GradientDrawable(); dot.setShape(GradientDrawable.OVAL); dot.setColor(TvStyle.INK);
            dot.setSize(px(8), px(8));
            tag.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
            tag.setCompoundDrawablePadding(px(6));
            tag.setGravity(Gravity.CENTER_VERTICAL);
            frame.addView(tag, TvStyle.frame(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        }
        item.addView(frame, new LinearLayout.LayoutParams(px(98), px(98)));
        TextView label = TvStyle.text(c, person.name, 20, TvStyle.INK, false);
        label.setSingleLine(true); label.setEllipsize(TextUtils.TruncateAt.END); label.setGravity(Gravity.CENTER_HORIZONTAL);
        item.addView(label, margins(new LinearLayout.LayoutParams(-1, -2), 0, 6, 0, 0));
        return item;
    }

    private View roundImage(Context c) {
        View image = HistoryImages.create(c);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) { outline.setOval(0, 0, view.getWidth(), view.getHeight()); }
        });
        image.setClipToOutline(true);
        image.setFocusable(false);
        return image;
    }

    /** Ring halo drawn as the frame background: white 4px ring, or brand 4px + translucent 9px halo. */
    private Drawable ring(Context c, int frame, int avatarSize, int mode) {
        if (mode == RING_NONE) return null;
        int f = px(frame), a = px(avatarSize), inner = a + 2 * px(4), outer = a + 2 * px(9);
        GradientDrawable in = new GradientDrawable(); in.setShape(GradientDrawable.OVAL);
        in.setColor(mode == RING_LIVE ? TvStyle.BRAND : TvStyle.INK);
        if (mode == RING_WHITE) {
            LayerDrawable d = new LayerDrawable(new Drawable[]{in});
            int i = Math.max(0, (f - inner) / 2); d.setLayerInset(0, i, i, i, i);
            return d;
        }
        GradientDrawable out = new GradientDrawable(); out.setShape(GradientDrawable.OVAL); out.setColor(0x59fe2c55);
        LayerDrawable d = new LayerDrawable(new Drawable[]{out, in});
        int o = Math.max(0, (f - outer) / 2), i = Math.max(0, (f - inner) / 2);
        d.setLayerInset(0, o, o, o, o); d.setLayerInset(1, i, i, i, i);
        return d;
    }

    /**
     * One rail glyph in its two states: the native drawables when the app has them (they carry their
     * own soft shadow), otherwise the icon font with a drop shadow. Display only.
     */
    private final class RailGlyph {
        final View view;
        private final ImageView image;
        private final TextView text;
        private final Drawable off, on;
        private final String fontOff, fontOn;
        private final int onColor;
        private int state = -1;

        RailGlyph(String nativeOff, String nativeOn, String fontOff, String fontOn, int onColor) {
            Drawable a = nativeIcon(nativeOff), b = nativeOn == null ? a : nativeIcon(nativeOn);
            this.fontOff = fontOff; this.fontOn = fontOn == null ? fontOff : fontOn; this.onColor = onColor;
            if (a != null && b != null) {
                off = a; on = b; text = null;
                image = new ImageView(activity);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setFocusable(false);
                image.setTag("rail-native");
                image.setLayoutParams(new LinearLayout.LayoutParams(px(RAIL_ICON), px(RAIL_ICON)));
                view = image;
            } else {
                off = null; on = null; image = null;
                text = TvStyle.icon(activity, fontOff, 56, TvStyle.INK);
                text.setShadowLayer(px(8), 0, px(3), 0x80000000);
                text.setGravity(Gravity.CENTER);
                text.setLayoutParams(new LinearLayout.LayoutParams(px(RAIL_ICON), px(RAIL_ICON)));
                view = text;
            }
        }

        void set(boolean active) {
            int next = active ? 1 : 0;
            if (next == state) return;
            state = next;
            if (image != null) { image.setImageDrawable(active ? on : off); return; }
            String g = glyph(active ? fontOn : fontOff);
            if (!g.contentEquals(text.getText())) text.setText(g);
            text.setTextColor(active ? onColor : TvStyle.INK);
        }
    }

    private TextView railCount() {
        TextView v = TvStyle.digits(shadow(TvStyle.text(activity, "", 24, 0xe6ffffff, false)));
        v.setSingleLine(true); v.setGravity(Gravity.CENTER_HORIZONTAL);
        return v;
    }

    private LinearLayout railItem(RailGlyph glyph, TextView count) {
        LinearLayout item = TvStyle.column(activity);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.addView(glyph.view);
        item.addView(count, margins(new LinearLayout.LayoutParams(-2, -2), 0, 2, 0, 0));
        return item;
    }


    private SmoothRect glass(Context c, int color, int radius) {
        SmoothRect d = TvStyle.round(c, color, radius);
        d.setStroke(Math.max(1, px(1.5f)), 0x1fffffff);
        return d;
    }

    private TextView shadow(TextView v) { v.setShadowLayer(px(6), 0, px(2), TEXT_SHADOW); return v; }

    private String glyph(String iconName) {
        String g = glyphs.get(iconName);
        if (g == null) { g = String.valueOf(TvStyle.icon(activity, iconName, 10, TvStyle.INK).getText()); glyphs.put(iconName, g); }
        return g;
    }

    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams lp, int l, int t, int r, int b) {
        lp.setMargins(l == 0 ? 0 : px(l), t == 0 ? 0 : (t < 0 ? -px(-t) : px(t)), r == 0 ? 0 : px(r), b == 0 ? 0 : (b < 0 ? -px(-b) : px(b)));
        return lp;
    }

    private int px(float v) { return TvStyle.px(activity, v); }

    private static void setText(TextView v, String value) { if (!value.contentEquals(v.getText())) v.setText(value); }
    private static void setVis(View v, boolean shown) { int target = shown ? View.VISIBLE : View.GONE; if (v.getVisibility() != target) { v.animate().cancel(); Spring.stop(v); v.setAlpha(1f); v.setVisibility(target); } }
    private static boolean main() { return Looper.myLooper() == Looper.getMainLooper(); }

    /** Thick spec-02 track: 10px rgba(255,255,255,.28), white fill, 26px knob with a 6px halo. */
    private static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float fraction = -1f;
        Bar(Context c) { super(c); setFocusable(false); }
        void set(float value) { if (Math.abs(value - fraction) > .0005f) { fraction = value; invalidate(); } }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), cy = h / 2f, f = Math.max(0f, fraction);
            float track = TvStyle.px(getContext(), 10), knob = TvStyle.px(getContext(), 13), halo = TvStyle.px(getContext(), 6);
            paint.setColor(0x47ffffff);
            rect.set(0, cy - track / 2f, w, cy + track / 2f);
            canvas.drawRoundRect(rect, track / 2f, track / 2f, paint);
            paint.setColor(0xffffffff);
            rect.set(0, cy - track / 2f, w * f, cy + track / 2f);
            if (w * f > 0) canvas.drawRoundRect(rect, track / 2f, track / 2f, paint);
            float x = w * f;
            paint.setColor(0x40ffffff); canvas.drawCircle(x, cy, knob + halo, paint);
            paint.setColor(0xffffffff); canvas.drawCircle(x, cy, knob, paint);
        }
    }

    // ================================================================== reflection (fail-safe)

    private static final Object MISSING = new Object();
    private static final Map<String, Object> methods = Collections.synchronizedMap(new HashMap<String, Object>());

    /** Public no-arg method (inherited included), cached per class; null when absent or failing. */
    static Object call(Object target, String methodName) {
        if (target == null) return null;
        Method m = method(target.getClass(), methodName);
        if (m == null) return null;
        try { return m.invoke(target); } catch (Throwable failure) { return null; }
    }

    private static Method method(Class<?> type, String methodName, Class<?>... params) {
        StringBuilder key = new StringBuilder(type.getName()).append('#').append(methodName);
        for (Class<?> p : params) key.append(',').append(p.getName());
        String k = key.toString();
        Object cached = methods.get(k);
        if (cached == MISSING) return null;
        if (cached instanceof Method) return (Method) cached;
        Method found = null;
        try { found = type.getMethod(methodName, params); } catch (Throwable absent) { found = null; }
        methods.put(k, found == null ? MISSING : found);
        return found;
    }

    private static Object field(Object target, String fieldName) {
        if (target == null) return null;
        try { return target.getClass().getField(fieldName).get(target); } catch (Throwable absent) { return null; }
    }

    private static long number(Object value) { return value instanceof Number ? ((Number) value).longValue() : -1; }
    private static String text(Object value) { return value instanceof CharSequence ? value.toString() : ""; }
}
