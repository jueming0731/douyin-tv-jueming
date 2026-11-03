package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Static classification of the native Activity the v5 host is running in, plus the intent ids
 * the host needs to show OUR grid pages instead of the native car author / music / topic pages.
 * Pure reads: nothing here starts, finishes or mutates an Activity. Safe on any thread, but the
 * Activity must still be alive (intent reads are plain {@link Intent} getters).
 *
 * <p>Every class name below is declared in work/carplay-tv-patch/AndroidManifest.xml and its smali
 * {@code .super} is {@code com.ss.android.ugc.aweme.base.activity.AmeSSActivity}, so the
 * AmeSSActivity onResume/onDestroy/dispatchKeyEvent hooks (and therefore the v5 host) run in all
 * of them. Matching walks the Activity's superclass chain, so a subclass classifies like its base.
 *
 * <h3>Intent extras (verified in each Activity's smali onCreate)</h3>
 * <ul>
 * <li>{@code CarPlayUserProfileActivity.onCreate}: getStringExtra "uid", "type", "video_id",
 * "profile_from", "sec_uid". It finishes itself when both uid and sec_uid are empty, and shows the
 * native 我的 fragment when uid equals {@code UserManager.inst().getCurUserId()} (public static
 * inst(), public getCurUserId()Ljava/lang/String;). The author nickname is NOT an extra.</li>
 * <li>{@code CarPlayMusicDetailActivity}: lazy fields (CarPlayMusicDetailActivity$a in
 * smali_classes5) read getStringExtra "id" (music id; the Activity finishes when empty),
 * "aweme_id", "extra_music_from"; CarPlayMusicDetailActivity$b reads getIntExtra "click_reason".
 * The static launcher r(Context,String musicId,String from,int) writes the same keys. The music
 * name is NOT an extra.</li>
 * <li>{@code CarPlayChallengeDetailActivity.onCreate}: getStringExtra "id" (finishes when empty),
 * "challenge_name", getBooleanExtra "extra_challenge_is_hashtag", getStringExtra "aweme_id",
 * "extra_challenge_from", "extra_enterprise_challenge_uid", getIntExtra "click_reason". The native
 * hashtag click routes "aweme://challenge/detail/&lt;id&gt;?challenge_name=&lt;name&gt;"; the router is
 * expected to copy those into extras, and {@link #topicArgs} additionally falls back to the intent
 * data Uri.</li>
 * <li>{@code CarplayContainerActivity.onCreate}: getIntExtra "from_type". Title table
 * f.b.a.a.a.a.v.a.a.a(int,Context): 1 account_safety, 2 general_setting, 3 community_regulation,
 * 4 protocol, 5 privacy_policy, 6 about, 7 clear_cache, 8 flow_statistic, 10 challenge,
 * 11 business_certificate, 12 sticker, 13 video_report. For from_type 10 it reads
 * getSerializableExtra("10") as ChallengeDetailEvent f.b.a.a.a.a.r.r.a (public final
 * getChallengeId(), getAwemeId(), getFrom(), getClickReason(); no name) — such an Activity is
 * classified {@link Kind#TOPIC}.</li>
 * <li>{@code LivePlayerActivity}: getLongExtra "room_id", getBundleExtra "argument"
 * (LivePlayerActivity$b.b puts both).</li>
 * </ul>
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>No call site constructing ChallengeDetailEvent was found in smali, so the container
 * from_type 10 route may be dead; it is supported only because onCreate supports it.</li>
 * <li>Whether the native router copies the challenge_name query parameter into the extra was not
 * traced; the Uri fallback covers the router-only case.</li>
 * <li>LivePlayerActivity is singleTask; whether it calls setIntent in onNewIntent was not checked,
 * so {@link #liveRoomId} can return the first room after a native in-place room switch.</li>
 * <li>Nothing here has been run on a television or in the full application.</li>
 * </ul>
 */
public final class TvActivities {
    private TvActivities() {}

    public enum Kind { MAIN, FEED_DETAIL, LIVE, LOGIN, AUTHOR, MUSIC, TOPIC, SETTINGS, CONTAINER, REPORT, OTHER }

    public static final String MAIN_ACTIVITY = "com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity";
    public static final String DETAIL_ACTIVITY = "com.ss.android.ugc.aweme.detail.ui.DetailActivity";
    /** 短剧 (theater) immersive player; classified as {@link Kind#FEED_DETAIL}. */
    public static final String THEATER_ACTIVITY = "com.ss.android.ugc.aweme.theater.ui.ImmersiveVideoActivity";
    public static final String LIVE_ACTIVITY = "com.bytedance.android.live.base.LivePlayerActivity";
    public static final String LOGIN_ACTIVITY = "com.ss.android.ugc.aweme.carplay.account.common.FlowStepContainerActivity";
    public static final String AUTHOR_ACTIVITY = "com.ss.android.ugc.aweme.carplay.profile.CarPlayUserProfileActivity";
    public static final String MUSIC_ACTIVITY = "com.ss.android.ugc.aweme.carplay.music.CarPlayMusicDetailActivity";
    public static final String TOPIC_ACTIVITY = "com.ss.android.ugc.aweme.carplay.challenge.CarPlayChallengeDetailActivity";
    public static final String SETTINGS_ACTIVITY = "com.ss.android.ugc.aweme.carplay.setting.view.CarplaySettingActivity";
    public static final String CONTAINER_ACTIVITY = "com.ss.android.ugc.aweme.carplay.setting.view.CarplayContainerActivity";
    public static final String REPORT_ACTIVITY = "com.ss.android.ugc.aweme.carplay.browser.report.CarPlayReportActivity";

    /** CarplayContainerActivity "from_type" values (see the title table in the class doc). */
    public static final int CONTAINER_ACCOUNT_SAFETY = 1, CONTAINER_GENERAL = 2, CONTAINER_COMMUNITY = 3,
            CONTAINER_PROTOCOL = 4, CONTAINER_PRIVACY = 5, CONTAINER_ABOUT = 6, CONTAINER_CLEAR_CACHE = 7,
            CONTAINER_FLOW = 8, CONTAINER_CHALLENGE = 10, CONTAINER_BUSINESS = 11, CONTAINER_STICKER = 12,
            CONTAINER_VIDEO_REPORT = 13;

    private static final String CHALLENGE_EVENT = "f.b.a.a.a.a.r.r.a";
    private static final String USER_MANAGER = "com.ss.android.ugc.aweme.profile.api.UserManager";

    /** Kind of the Activity (superclass chain, exact names); {@link Kind#OTHER} for null/unknown. */
    public static Kind of(Activity activity) {
        if (activity == null) return Kind.OTHER;
        for (Class<?> type = activity.getClass(); type != null && type != Activity.class; type = type.getSuperclass()) {
            Kind kind = ofClassName(type.getName());
            if (kind == Kind.CONTAINER) return containerType(activity) == CONTAINER_CHALLENGE ? Kind.TOPIC : Kind.CONTAINER;
            if (kind != Kind.OTHER) return kind;
        }
        return Kind.OTHER;
    }

    /** Exact class-name lookup (no superclass walk, no intent inspection). */
    public static Kind ofClassName(String name) {
        if (name == null) return Kind.OTHER;
        switch (name) {
            case MAIN_ACTIVITY: return Kind.MAIN;
            case DETAIL_ACTIVITY: case THEATER_ACTIVITY: return Kind.FEED_DETAIL;
            case LIVE_ACTIVITY: return Kind.LIVE;
            case LOGIN_ACTIVITY: return Kind.LOGIN;
            case AUTHOR_ACTIVITY: return Kind.AUTHOR;
            case MUSIC_ACTIVITY: return Kind.MUSIC;
            case TOPIC_ACTIVITY: return Kind.TOPIC;
            case SETTINGS_ACTIVITY: return Kind.SETTINGS;
            case CONTAINER_ACTIVITY: return Kind.CONTAINER;
            case REPORT_ACTIVITY: return Kind.REPORT;
            default: return Kind.OTHER;
        }
    }

    public static boolean is(Activity activity, Kind kind) { return of(activity) == kind; }

    /** True for the 短剧 ImmersiveVideoActivity (a {@link Kind#FEED_DETAIL}). */
    public static boolean isTheater(Activity activity) { return chain(activity, THEATER_ACTIVITY); }

    /** True for DetailActivity itself (single-aweme / list detail route). */
    public static boolean isDetail(Activity activity) { return chain(activity, DETAIL_ACTIVITY); }

    /**
     * Kinds whose native page is replaced or fully covered by v5 UI; LegacyChromeSuppressor hides
     * native status views and BackView only there. CONTAINER/REPORT (protocol, privacy, report web
     * pages) and OTHER stay native.
     */
    public static boolean drawsOwnUi(Kind kind) {
        switch (kind) {
            case MAIN: case FEED_DETAIL: case LIVE: case LOGIN: case AUTHOR: case MUSIC: case TOPIC: case SETTINGS: return true;
            default: return false;
        }
    }

    /** Kinds for which the host should open one of OUR grid pages instead of the native car page. */
    public static boolean showsOwnGrid(Kind kind) { return kind == Kind.AUTHOR || kind == Kind.MUSIC || kind == Kind.TOPIC; }

    /**
     * {uid, secUid, nickname} for CarPlayUserProfileActivity, never null members ("" when absent);
     * null when this is not an author Activity or both ids are empty (native finishes then).
     * The nickname is not part of the intent and is always "" — load it with the profile.
     */
    public static String[] authorArgs(Activity activity) {
        if (of(activity) != Kind.AUTHOR) return null;
        Intent intent = intent(activity);
        if (intent == null) return null;
        String uid = string(intent, "uid"), secUid = string(intent, "sec_uid");
        if (uid.isEmpty() && secUid.isEmpty()) return null;
        return new String[]{uid, secUid, ""};
    }

    /** "video_id" of the author intent (the aweme the author was opened from), "" when absent. */
    public static String authorVideoId(Activity activity) {
        if (of(activity) != Kind.AUTHOR) return "";
        Intent intent = intent(activity);
        return intent == null ? "" : string(intent, "video_id");
    }

    /** "profile_from" of the author intent, "" when absent. */
    public static String authorFrom(Activity activity) {
        if (of(activity) != Kind.AUTHOR) return "";
        Intent intent = intent(activity);
        return intent == null ? "" : string(intent, "profile_from");
    }

    /**
     * True when the author Activity shows the logged-in user (native then shows the 我的 fragment):
     * extra uid equals UserManager.inst().getCurUserId(). False when unknown.
     */
    public static boolean authorIsSelf(Activity activity) {
        String[] args = authorArgs(activity);
        if (args == null || args[0].isEmpty()) return false;
        try {
            Object manager = Class.forName(USER_MANAGER).getMethod("inst").invoke(null);
            Object current = manager.getClass().getMethod("getCurUserId").invoke(manager);
            return args[0].equals(current);
        } catch (Throwable unavailable) { return false; }
    }

    /**
     * {musicId, awemeId, from} for CarPlayMusicDetailActivity ("" when absent); null when this is
     * not a music Activity or the music id is empty (native finishes then). No music name in the
     * intent.
     */
    public static String[] musicArgs(Activity activity) {
        if (of(activity) != Kind.MUSIC) return null;
        Intent intent = intent(activity);
        if (intent == null) return null;
        String id = string(intent, "id");
        if (id.isEmpty()) return null;
        return new String[]{id, string(intent, "aweme_id"), string(intent, "extra_music_from")};
    }

    /**
     * {challengeId, challengeName, awemeId, from} for CarPlayChallengeDetailActivity, or for
     * CarplayContainerActivity with from_type 10 (name "" there: ChallengeDetailEvent has none).
     * Falls back to the "aweme://challenge/detail/&lt;id&gt;?challenge_name=" data Uri. Null when this
     * is not a topic Activity or no id can be found.
     */
    public static String[] topicArgs(Activity activity) {
        Kind kind = of(activity);
        if (kind != Kind.TOPIC) return null;
        Intent intent = intent(activity);
        if (intent == null) return null;
        if (chain(activity, CONTAINER_ACTIVITY)) return containerChallenge(intent);
        String id = string(intent, "id"), name = string(intent, "challenge_name");
        Uri data = null;
        try { data = intent.getData(); } catch (Throwable ignored) {}
        if (data != null) {
            try {
                if (id.isEmpty()) {
                    List<String> segments = data.getPathSegments();
                    int at = segments.indexOf("detail");
                    if ("challenge".equals(data.getHost()) && at >= 0 && at + 1 < segments.size()) id = nonNull(segments.get(at + 1));
                }
                if (name.isEmpty()) name = nonNull(data.getQueryParameter("challenge_name"));
            } catch (Throwable ignored) {}
        }
        if (id.isEmpty()) return null;
        return new String[]{id, name, string(intent, "aweme_id"), string(intent, "extra_challenge_from")};
    }

    /** extra_challenge_is_hashtag of a topic intent (false when absent or not a topic page). */
    public static boolean topicIsHashtag(Activity activity) {
        if (!chain(activity, TOPIC_ACTIVITY)) return false;
        Intent intent = intent(activity);
        try { return intent != null && intent.getBooleanExtra("extra_challenge_is_hashtag", false); }
        catch (Throwable unreadable) { return false; }
    }

    /** CarplayContainerActivity "from_type" (0 when absent or not a container). */
    public static int containerType(Activity activity) {
        if (!chain(activity, CONTAINER_ACTIVITY)) return 0;
        Intent intent = intent(activity);
        try { return intent == null ? 0 : intent.getIntExtra("from_type", 0); }
        catch (Throwable unreadable) { return 0; }
    }

    /** LivePlayerActivity "room_id" (0 when absent or not a live room). See class doc: singleTask. */
    public static long liveRoomId(Activity activity) {
        if (of(activity) != Kind.LIVE) return 0L;
        Intent intent = intent(activity);
        try { return intent == null ? 0L : intent.getLongExtra("room_id", 0L); }
        catch (Throwable unreadable) { return 0L; }
    }

    /** Any String extra of the Activity's current intent, "" when absent/unreadable. */
    public static String extra(Activity activity, String key) {
        Intent intent = intent(activity);
        return intent == null || key == null ? "" : string(intent, key);
    }

    private static String[] containerChallenge(Intent intent) {
        try {
            Serializable event = intent.getSerializableExtra(String.valueOf(CONTAINER_CHALLENGE));
            if (event == null || !CHALLENGE_EVENT.equals(event.getClass().getName())) return null;
            String id = text(call(event, "getChallengeId"));
            if (id.isEmpty()) return null;
            return new String[]{id, "", text(call(event, "getAwemeId")), text(call(event, "getFrom"))};
        } catch (Throwable unreadable) { return null; }
    }

    private static Object call(Object target, String name) throws Exception {
        Method method = target.getClass().getMethod(name);
        return method.invoke(target);
    }

    private static Intent intent(Activity activity) {
        if (activity == null) return null;
        try { return activity.getIntent(); } catch (Throwable unavailable) { return null; }
    }

    private static String string(Intent intent, String key) {
        try { return nonNull(intent.getStringExtra(key)); }
        catch (Throwable unreadable) { return ""; } // BadParcelableException / wrong type
    }

    private static boolean chain(Activity activity, String name) {
        if (activity == null) return false;
        for (Class<?> type = activity.getClass(); type != null && type != Activity.class; type = type.getSuperclass())
            if (name.equals(type.getName())) return true;
        return false;
    }

    private static String text(Object value) { return value instanceof CharSequence ? value.toString() : ""; }
    private static String nonNull(String value) { return value == null ? "" : value; }
}
