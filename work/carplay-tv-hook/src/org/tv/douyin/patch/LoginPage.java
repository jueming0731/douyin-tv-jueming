package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Looper;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * v5 screen 14 (登录) for {@code com.ss.android.ugc.aweme.carplay.account.common.FlowStepContainerActivity}.
 * A controller over the NATIVE login flow: it never fetches a QR code, polls, sends a code or
 * reports success itself. The native {@code FlowStepContainerFragment} (host {@code ahp 0x7f0a0773},
 * step container {@code 0x7f0a073b}) keeps running every step; this class only restyles the
 * step view that is currently the last child of the container and draws the v5 text around it.
 *
 * <h3>QR step ({@code f.b.a.a.a.a.b.a.q.a}, layout 0x7f0d00d6)</h3>
 * <ul>
 * <li>Our opaque page backdrop ({@link TvStyle#page} with the spec's green tint over an opaque
 *   base) is set as the background of native host {@code 0x7f0a0773}, i.e. BEHIND the native step
 *   view, so the translucent activity no longer shows the feed underneath.</li>
 * <li>The native QR ({@code QRCodeViewComponent b5f 0x7f0a1167}, image {@code b5e 0x7f0a1166})
 *   stays the real view. Its card (the RelativeLayout parent of include {@code bh1 0x7f0a0dbd})
 *   becomes the 380 px white 32 px-radius tile, moved by LayoutParams onto the tile slot of our
 *   overlay (left column, 1080p x 370, y ~366); the QR inside is 324 px (28 px padding as in the
 *   spec). Card title {@code bh8}, subtitle, close {@code bh0}, guide images/texts
 *   {@code at4 at5 ct0 ct1} are GONE and scrim {@code cyu 0x7f0a169c} is INVISIBLE (its
 *   click-to-cancel is unreachable). The native in-QR status texts {@code bh6 0x7f0a0dc2} and
 *   {@code bh4 0x7f0a0dc0} get a transparent text colour (their visibility, which native code
 *   animates, is left alone and read as state); the native cover and status icons stay.</li>
 * <li>Our overlay ({@link #view()}): title 扫码登录抖音 (44 px), status line under the QR, right
 *   column with the three steps and the agreement row 我已阅读并同意用户协议和隐私政策.</li>
 * <li>Consent gate: the checkbox is unchecked for every new activity instance, never persisted,
 *   and changes only by an explicit OK while it is focused. While unchecked the native QR
 *   component is drawn at alpha 0 (it keeps loading/polling/refreshing natively) and the tile shows
 *   请先勾选同意协议后显示二维码, so nothing can be scanned before consent. The spec's
 *   “没勾时扫码确认会提示先勾选” cannot be honoured literally: the native QR step has no agreement
 *   and confirmation happens on the phone; masking the code is the replacement.</li>
 * <li>Status line from the public native field {@code QRCodeViewComponent.w} (initialised "new";
 *   set from each poll to new/scanned/confirmed/expired/refused) and native views: retry
 *   {@code bh4} visible → 网络异常，按确定重试 (focusable; OK clicks the native retry listener);
 *   loading {@code DmtStatusView bh7 0x7f0a0dc3} visible or expired/refused → 正在刷新二维码;
 *   scanned → 已扫码，请在手机上确认; confirmed → the native success text of {@code bh6} if shown,
 *   else 正在登录; otherwise 二维码 2 分钟内有效，过期自动刷新.</li>
 * <li>Protocol links 用户协议 / 隐私政策 are shown only if the NATIVE ClickableSpans could be taken
 *   from a detached native {@code AccountPrivacyView} (text {@code ctb 0x7f0a15c2}, spans
 *   {@code f.b.a.a.a.s0.a$b} → CarplayContainerActivity from_type 4 and {@code s0.a$a} →
 *   from_type 5). OK calls that span's own {@code onClick}; we never build the intent.
 *   If the spans are not found the links are omitted.</li>
 * </ul>
 *
 * <h3>Keys ({@link #key}, before native dispatch)</h3>
 * QR step: UP/DOWN move checkbox ↔ link row ↔ retry (retry only while the network error shows);
 * LEFT/RIGHT move between the two links, LEFT from the right column goes to retry and RIGHT from
 * retry returns to the checkbox. OK (DPAD_CENTER/ENTER/NUMPAD_ENTER, DOWN with repeat 0) toggles
 * the checkbox / opens a link / retries. D-pad, OK, MENU and digit keys are consumed (DOWN and UP)
 * so native focus can never land on and click a hidden native control. BACK always returns false:
 * the native OnBackPressedCallback {@code f.b.a.a.a.a.b.c.e} cancels on the first step (or pops a
 * later one). Every other step: everything returns false (native input, IME, native focus).
 *
 * <h3>Other steps</h3>
 * Xiaodu SMS ({@code f.b.a.a.a.a.b.a.b.a}, CodeInputView {@code 0x7f0a0998}) and check-self
 * ({@code z1 0x7f0a0410}): backdrop, scrim invisible, car close {@code xu 0x7f0a03b9} invisible
 * (BACK cancels natively), one {@link TvUi.Host#hint} on entry; input stays native. Empty
 * one-key step ({@code cmy 0x7f0a14c2}): backdrop only. No phone-number login is offered: the
 * app has no native typed-phone flow.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>Everything here is source/smali-verified only; not run in the full app or on a television.</li>
 * <li>The QR retry listener ({@code g/o0}) is installed by native lazy {@code g/p0} on the
 *   QRCodeViewComponent itself, not on {@code bh4}; OK therefore clicks the component when it has
 *   listeners (else {@code bh4} if it ever gets one). The listener exists only after the first
 *   error made native code evaluate the retry view.</li>
 * <li>The "2 分钟" validity is spec text; the real lifetime is server driven and not in smali.</li>
 * <li>The native toast 二维码已失效，正在刷新 ({@code UIUtils.displayToast} in {@code vb}) is not
 *   suppressed: there is no safe hook without changing native code.</li>
 * <li>The native ClickableSpans use a continuous-click guard ({@code f.b.a.a.a.a.x.d.a}, 500 ms)
 *   and the current-activity tracker {@code f.c.d.b()}; opening was not observed.</li>
 * <li>Moving the card relies on the step root being a FrameLayout and include {@code bh1}'s parent
 *   a RelativeLayout (layout 0x7f0d00d6). If that structure differs, the QR step is left in its
 *   native look (backdrop only) rather than half-styled. The same native look is kept while
 *   {@link #view()} has no parent (the host has not added it to its overlay yet).</li>
 * <li>Until our slot is laid out the native card is drawn at alpha 0 (so it never flashes at
 *   the native centre position); it appears once {@link #view()} has been laid out.</li>
 * </ul>
 */
public final class LoginPage implements TvUi.Layer {

    // ---- native classes and ids (res/values/public.xml, smali_classes4)
    static final String QR_VIEW = "com.ss.android.ugc.aweme.carplay.account.ui.QRCodeViewComponent";
    static final String PRIVACY_VIEW = "com.ss.android.ugc.aweme.carplay.account.ui.AccountPrivacyView";
    private static final int HOST = 0x7f0a0773, CONTAINER = 0x7f0a073b, SCRIM = 0x7f0a169c;
    private static final int QR = 0x7f0a1167, QR_INCLUDE = 0x7f0a0dbd;
    private static final int GUIDE_IMG_1 = 0x7f0a0961, GUIDE_IMG_2 = 0x7f0a0962, GUIDE_TEXT_1 = 0x7f0a15db, GUIDE_TEXT_2 = 0x7f0a15dc;
    private static final int QR_COVER = 0x7f0a0dbe, QR_STATUS = 0x7f0a0dc2, QR_RETRY = 0x7f0a0dc0, QR_LOADING = 0x7f0a0dc3;
    private static final int SMS_INPUT = 0x7f0a0998, CODE_CLOSE = 0x7f0a03b9, CHECK_CONFIRM = 0x7f0a0410, EMPTY_STATUS = 0x7f0a14c2;
    private static final int PRIVACY_TEXT = 0x7f0a15c2;
    private static final int GUIDE_QR = 0x7f0a0db9, GUIDE_CLOSE = 0x7f0a0db4;

    // ---- v5 texts
    private static final String TITLE = "扫码登录抖音";
    private static final String[] STEPS = {"打开手机上的抖音", "点左上角“扫一扫”", "在手机上确认登录"};
    private static final String AGREE = "我已阅读并同意用户协议和隐私政策";
    private static final String MASK = "请先勾选同意协议后显示二维码";
    private static final String S_DEFAULT = "二维码 2 分钟内有效，过期自动刷新", S_SCANNED = "已扫码，请在手机上确认";
    private static final String S_REFRESHING = "正在刷新二维码", S_ERROR = "网络异常，按确定重试", S_CONFIRMED = "正在登录";

    // ---- 1080p geometry (spec .lg: 2 columns of 800 px inside 160 px side padding)
    private static final int COL_W = 800, LEFT_X = 160, RIGHT_X = 960, TILE = 380, TILE_PAD = 28, GAP = 24;
    private static final int RIGHT_PAD = 80, RIGHT_GAP = 22, STEP_DOT = 48;
    private static final int GREEN = 0xff347862, SUB = 0xffc3c9d6, PAGE_BASE = 0xff07090d, DOT_FILL = 0x1fffffff;

    // ---- steps / focus targets
    private static final int NONE = 0, STEP_QR = 1, STEP_SMS = 2, STEP_CHECK = 3, STEP_EMPTY = 4, STEP_OTHER = 5;
    private static final int T_CHECK = 0, T_AGREEMENT = 1, T_PRIVACY = 2, T_RETRY = 3;

    /** Consent per login Activity instance; never persisted, never set without an explicit OK. */
    private static final Map<Activity, Boolean> CONSENT = new WeakHashMap<>();
    private static final Map<View, Integer> HIDDEN_GUIDES = new WeakHashMap<>();
    private static Field statusField;
    private static boolean statusFieldTried;

    private final TvUi.Host host;
    private final Context context;
    private final FrameLayout root;
    private final LinearLayout leftColumn, rightColumn, statusRow, checkRow, linkRow;
    private final FrameLayout slot, checkBox;
    private final View mask;
    private final TextView statusIcon, statusText, checkIcon, checkLabel, agreementLink, privacyLink;

    /** Restore actions of the current step's native views (cleared on every step change). */
    private final ArrayList<Runnable> stepRestores = new ArrayList<>();
    private final IdentityHashMap<View, Set<String>> stepSaved = new IdentityHashMap<>();
    /** Restore actions of activity-level changes (backdrop); run on release only. */
    private final ArrayList<Runnable> pageRestores = new ArrayList<>();
    private final IdentityHashMap<View, Set<String>> pageSaved = new IdentityHashMap<>();

    private WeakReference<View> stepRef = new WeakReference<>(null);
    private WeakReference<FrameLayout> stageRef = new WeakReference<>(null);
    private WeakReference<View> cardRef = new WeakReference<>(null);
    private WeakReference<View> qrRef = new WeakReference<>(null);
    private int step = NONE;
    private boolean qrStyled, degraded, error;
    private int focus = T_CHECK, lastLink = T_AGREEMENT;
    private Drawable backdrop, tileBackground;
    private ClickableSpan agreementSpan, privacySpan;
    private boolean spansTried;

    /** Builds the overlay content; call on the main thread inside FlowStepContainerActivity. */
    public LoginPage(TvUi.Host host) {
        this.host = host;
        this.context = host.activity();
        Context c = context;
        root = new FrameLayout(c);
        root.setTag("carplay-tv-overlay");
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setFocusable(false);
        root.setClickable(false);
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- left column: title, tile slot (native QR is moved under it), status line
        leftColumn = TvStyle.column(c);
        leftColumn.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams lp = TvStyle.frame(TvStyle.px(c, COL_W), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        lp.leftMargin = TvStyle.px(c, LEFT_X);
        root.addView(leftColumn, lp);

        TextView title = TvStyle.text(c, TITLE, 44, TvStyle.INK, true);
        title.setGravity(Gravity.CENTER);
        leftColumn.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        slot = new FrameLayout(c);
        slot.setClipChildren(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(TvStyle.px(c, TILE), TvStyle.px(c, TILE));
        slp.topMargin = TvStyle.px(c, GAP);
        leftColumn.addView(slot, slp);

        LinearLayout maskBox = TvStyle.column(c);
        maskBox.setGravity(Gravity.CENTER);
        maskBox.setBackground(TvStyle.round(c, 0xffffffff, 32));
        maskBox.setPadding(TvStyle.px(c, 40), 0, TvStyle.px(c, 40), 0);
        TextView maskIcon = TvStyle.icon(c, "visibility_off", 72, 0xff3a4150);
        maskBox.addView(maskIcon, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView maskText = TvStyle.text(c, MASK, 26, TvStyle.FOCUS_INK, true);
        maskText.setGravity(Gravity.CENTER);
        maskText.setLineSpacing(TvStyle.px(c, 8), 1f);
        LinearLayout.LayoutParams mtp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtp.topMargin = TvStyle.px(c, 22);
        maskBox.addView(maskText, mtp);
        mask = maskBox;
        slot.addView(mask, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        slot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (qrStyled) positionCard(); });

        statusRow = TvStyle.line(c);
        statusRow.setGravity(Gravity.CENTER);
        statusRow.setPadding(TvStyle.px(c, 22), TvStyle.px(c, 10), TvStyle.px(c, 22), TvStyle.px(c, 10));
        statusIcon = TvStyle.icon(c, "autorenew", 30, TvStyle.INK);
        statusIcon.setVisibility(View.GONE);
        statusRow.addView(statusIcon, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        statusText = TvStyle.text(c, S_DEFAULT, 26, SUB, false);
        statusText.setSingleLine(true);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.leftMargin = TvStyle.px(c, 12);
        statusRow.addView(statusText, stp);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srp.topMargin = TvStyle.px(c, GAP - 10);
        leftColumn.addView(statusRow, srp);

        // ---- right column: hairline + steps + agreement row (+ native protocol links)
        LinearLayout right = TvStyle.line(c);
        right.setGravity(Gravity.NO_GRAVITY);
        FrameLayout.LayoutParams rp = TvStyle.frame(TvStyle.px(c, COL_W), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        rp.leftMargin = TvStyle.px(c, RIGHT_X);
        root.addView(right, rp);
        View divider = new View(c);
        divider.setBackgroundColor(0x1affffff);
        right.addView(divider, new LinearLayout.LayoutParams(TvStyle.px(c, 2), ViewGroup.LayoutParams.MATCH_PARENT));
        rightColumn = TvStyle.column(c);
        rightColumn.setPadding(TvStyle.px(c, RIGHT_PAD), 0, 0, 0);
        right.addView(rightColumn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        for (int i = 0; i < STEPS.length; i++) {
            LinearLayout row = TvStyle.line(c);
            TextView dot = TvStyle.text(c, String.valueOf(i + 1), 24, TvStyle.INK, true);
            dot.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            dot.setGravity(Gravity.CENTER);
            dot.setBackground(TvStyle.pill(c, DOT_FILL));
            row.addView(dot, new LinearLayout.LayoutParams(TvStyle.px(c, STEP_DOT), TvStyle.px(c, STEP_DOT)));
            TextView label = TvStyle.text(c, STEPS[i], 28, TvStyle.INK, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.leftMargin = TvStyle.px(c, 18);
            row.addView(label, llp);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = TvStyle.px(c, RIGHT_GAP);
            rightColumn.addView(row, rlp);
        }

        checkRow = TvStyle.line(c);
        checkRow.setPadding(TvStyle.px(c, 18), TvStyle.px(c, 12), TvStyle.px(c, 18), TvStyle.px(c, 12));
        checkBox = new FrameLayout(c);
        checkIcon = TvStyle.keep(TvStyle.icon(c, "check", 28, TvStyle.FOCUS_INK));
        checkBox.addView(checkIcon, TvStyle.frame(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        checkRow.addView(checkBox, new LinearLayout.LayoutParams(TvStyle.px(c, 34), TvStyle.px(c, 34)));
        checkLabel = TvStyle.text(c, AGREE, 22, SUB, false);
        checkLabel.setSingleLine(true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = TvStyle.px(c, 14);
        checkRow.addView(checkLabel, clp);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = TvStyle.px(c, RIGHT_GAP);
        rightColumn.addView(checkRow, crp);

        linkRow = TvStyle.line(c);
        agreementLink = link(c, "用户协议");
        privacyLink = link(c, "隐私政策");
        linkRow.addView(agreementLink, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = TvStyle.px(c, 12);
        linkRow.addView(privacyLink, plp);
        LinearLayout.LayoutParams krp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        krp.topMargin = TvStyle.px(c, 6);
        krp.leftMargin = TvStyle.px(c, 34 + 14);
        linkRow.setVisibility(View.GONE);
        rightColumn.addView(linkRow, krp);

        root.setVisibility(View.GONE);
        render();
    }

    private static TextView link(Context c, String text) {
        TextView v = TvStyle.text(c, text, 22, SUB, false);
        v.setSingleLine(true);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(TvStyle.px(c, 18), TvStyle.px(c, 10), TvStyle.px(c, 18), TvStyle.px(c, 10));
        v.setVisibility(View.GONE);
        return v;
    }

    /** True for the native login activity this page controls. */
    public static boolean appliesTo(Activity activity) { return NativeAccount.isLoginActivity(activity); }

    /** Full-screen overlay content (MATCH_PARENT, transparent where the native QR shows through).
     * The host adds it to {@link TvUi.Host#overlay()}; it must be attached for the QR to appear. */
    @Override public View view() { return root; }

    @Override public void onOpen() { refresh(); }

    @Override public void onClose() { release(); }

    @Override public void tick() { refresh(); }

    /** The login page is a full page; nothing plays inside the login activity. */
    @Override public boolean coversPlayback() { return true; }

    /** Whether the user explicitly ticked the agreement in this activity instance. */
    public boolean consented() {
        Activity a = host.activity();
        return a != null && Boolean.TRUE.equals(CONSENT.get(a));
    }

    /**
     * Key routing before native dispatch (main thread). Returns false for BACK always, and for
     * every key outside the styled QR step, so native handling (OnBackPressedCallback, IME,
     * native focus) stays intact. On the QR step consumes D-pad/OK/MENU/digits, DOWN and UP.
     */
    @Override public boolean key(KeyEvent event) {
        if (event == null || !main()) return false;
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) refresh();
        if (step != STEP_QR || !qrStyled) return false;
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean nav = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean swallow = code == KeyEvent.KEYCODE_MENU || (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9)
                || (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9);
        if (!ok && !nav && !swallow) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (ok) { if (event.getRepeatCount() == 0) activate(); return true; }
        if (nav) move(code);
        return true;
    }

    private void move(int code) {
        boolean links = agreementLink.getVisibility() == View.VISIBLE || privacyLink.getVisibility() == View.VISIBLE;
        int firstLink = agreementLink.getVisibility() == View.VISIBLE ? T_AGREEMENT : T_PRIVACY;
        int target = focus;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (focus == T_AGREEMENT || focus == T_PRIVACY) target = T_CHECK;
                else if (focus == T_RETRY) target = links ? (visible(lastLink) ? lastLink : firstLink) : T_CHECK;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (focus == T_CHECK) target = links ? (visible(lastLink) ? lastLink : firstLink) : (error ? T_RETRY : T_CHECK);
                else if (focus == T_AGREEMENT || focus == T_PRIVACY) target = error ? T_RETRY : focus;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (focus == T_PRIVACY && visible(T_AGREEMENT)) target = T_AGREEMENT;
                else if (focus != T_RETRY && error) target = T_RETRY;
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (focus == T_AGREEMENT && visible(T_PRIVACY)) target = T_PRIVACY;
                else if (focus == T_RETRY) target = T_CHECK;
                break;
            default: break;
        }
        if (target == T_AGREEMENT || target == T_PRIVACY) lastLink = target;
        if (target != focus) { focus = target; render(); }
    }

    private boolean visible(int target) {
        switch (target) {
            case T_CHECK: return true;
            case T_AGREEMENT: return agreementLink.getVisibility() == View.VISIBLE;
            case T_PRIVACY: return privacyLink.getVisibility() == View.VISIBLE;
            case T_RETRY: return error;
            default: return false;
        }
    }

    private void activate() {
        switch (focus) {
            case T_CHECK: {
                Activity a = host.activity();
                if (a == null) return;
                boolean next = !consented();
                CONSENT.put(a, next);
                refresh();
                break;
            }
            case T_AGREEMENT: openSpan(agreementSpan, agreementLink); break;
            case T_PRIVACY: openSpan(privacySpan, privacyLink); break;
            case T_RETRY: retry(); break;
            default: break;
        }
    }

    private void openSpan(ClickableSpan span, View widget) {
        if (span == null) return;
        try { span.onClick(widget); } catch (Throwable failed) { host.hint("协议页面暂时无法打开"); }
    }

    /** Native retry: the listener g/o0 sits on QRCodeViewComponent (set by lazy g/p0). */
    private void retry() {
        View qr = qrRef.get();
        if (qr == null || !error) return;
        try {
            if (qr.hasOnClickListeners()) { qr.performClick(); return; }
            View text = qr.findViewById(QR_RETRY);
            if (text != null && text.hasOnClickListeners()) { text.performClick(); return; }
        } catch (Throwable ignored) { }
        host.hint("暂时无法重试，请稍后再按确定");
    }

    /**
     * ~4 Hz on the main thread (and on open). Detects the current step from the last child of
     * container 0x7f0a073b in host 0x7f0a0773; on a step change restores the previous step's
     * native views and styles the new one; otherwise re-applies the (idempotent) styling and
     * re-reads the native QR status. Never fetches or polls anything itself.
     */
    public void refresh() {
        if (!main()) return;
        Activity a = host.activity();
        if (a == null || a.isFinishing() || a.getWindow() == null) return;
        try {
            View hostView = a.findViewById(HOST);
            applyBackdrop(hostView != null ? hostView : host.root());
            View current = currentStep(hostView);
            int kind = kindOf(current);
            if (current != stepRef.get() || kind != step) {
                restore(stepRestores, stepSaved);
                stepRef = new WeakReference<>(current);
                step = kind;
                degraded = false;
                qrStyled = false;
                focus = T_CHECK;
                enter(kind);
            }
            if (kind == STEP_QR && !degraded && root.getParent() == null) {
                // Overlay not added by the host: keep the native QR card untouched (no half page).
                restore(stepRestores, stepSaved);
                qrStyled = false;
            } else if (kind == STEP_QR && !degraded) {
                qrStyled = applyQr(current);
                if (!qrStyled) { restore(stepRestores, stepSaved); degraded = true; }
            } else if (kind == STEP_SMS || kind == STEP_CHECK) {
                applyMinimal(current);
            }
            if (!qrStyled) { qrRef = new WeakReference<>(null); cardRef = new WeakReference<>(null); stageRef = new WeakReference<>(null); }
            boolean show = kind == STEP_QR && qrStyled;
            if (show && root.getVisibility() != View.VISIBLE) TvStyle.enter(root, 0f);
            else if (!show && root.getVisibility() != View.GONE) root.setVisibility(View.GONE);
            if (show) { readStatus(); render(); }
        } catch (Throwable unavailable) {
            // Never break the native login: drop our step styling and keep the native flow.
            restore(stepRestores, stepSaved);
            qrStyled = false;
            degraded = true;
            root.setVisibility(View.GONE);
        }
    }

    /** Restores every native view we touched and removes our overlay from its parent. Idempotent. */
    public void release() {
        if (!main()) return;
        restore(stepRestores, stepSaved);
        restore(pageRestores, pageSaved);
        stepRef = new WeakReference<>(null);
        qrRef = new WeakReference<>(null);
        cardRef = new WeakReference<>(null);
        stageRef = new WeakReference<>(null);
        step = NONE;
        qrStyled = false;
        degraded = false;
        root.animate().cancel();
        root.setVisibility(View.GONE);
        ViewParent parent = root.getParent();
        if (parent instanceof ViewGroup) { try { ((ViewGroup) parent).removeView(root); } catch (Throwable ignored) { } }
    }

    // ------------------------------------------------------------------ step detection

    private static View currentStep(View hostView) {
        if (hostView == null) return null;
        View container = hostView.findViewById(CONTAINER);
        if (!(container instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) container;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            if (child != null && child.getVisibility() == View.VISIBLE) return child;
        }
        return null;
    }

    private static int kindOf(View step) {
        if (step == null) return NONE;
        if (isClass(step.findViewById(QR), QR_VIEW) && step.findViewById(QR_INCLUDE) != null) return STEP_QR;
        if (step.findViewById(SMS_INPUT) != null) return STEP_SMS;
        if (step.findViewById(CHECK_CONFIRM) != null) return STEP_CHECK;
        if (step.findViewById(EMPTY_STATUS) != null) return STEP_EMPTY;
        return STEP_OTHER;
    }

    private void enter(int kind) {
        if (kind == STEP_SMS) host.hint("输入 6 位验证码，遥控器数字键也能直接输入");
        else if (kind == STEP_CHECK) host.hint("按确定选择，按返回取消登录");
    }

    // ------------------------------------------------------------------ styling

    private void applyBackdrop(View target) {
        if (target == null) return;
        if (backdrop == null) {
            backdrop = new LayerDrawable(new Drawable[]{new ColorDrawable(PAGE_BASE), TvStyle.page(context, GREEN)});
        }
        if (!saved(pageSaved, target, "background")) {
            final View v = target;
            final Drawable original = target.getBackground();
            pageRestores.add(() -> v.setBackground(original));
        }
        if (target.getBackground() != backdrop) target.setBackground(backdrop);
    }

    private void applyMinimal(View step) {
        hide(step.findViewById(SCRIM), View.INVISIBLE);
        hide(step.findViewById(CODE_CLOSE), View.INVISIBLE);
    }

    private boolean applyQr(View step) {
        View qr = step.findViewById(QR);
        View include = step.findViewById(QR_INCLUDE);
        if (!isClass(qr, QR_VIEW) || include == null || !isDescendant(qr, include)) return false;
        if (!(include.getParent() instanceof RelativeLayout)) return false;
        RelativeLayout card = (RelativeLayout) include.getParent();
        if (!(card.getParent() instanceof FrameLayout)) return false;
        if (!(qr.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return false;
        FrameLayout stage = (FrameLayout) card.getParent();
        qrRef = new WeakReference<>(qr);
        cardRef = new WeakReference<>(card);
        stageRef = new WeakReference<>(stage);
        ensureSpans();

        int tile = TvStyle.px(context, TILE), inner = tile - 2 * TvStyle.px(context, TILE_PAD);
        // native chrome off
        hide(step.findViewById(SCRIM), View.INVISIBLE);
        for (int i = 0; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            if (child != include) hide(child, View.GONE);
        }
        hide(include.findViewById(GUIDE_IMG_1), View.GONE);
        hide(include.findViewById(GUIDE_IMG_2), View.GONE);
        hide(include.findViewById(GUIDE_TEXT_1), View.GONE);
        hide(include.findViewById(GUIDE_TEXT_2), View.GONE);
        // card → white tile
        if (tileBackground == null) tileBackground = TvStyle.round(context, 0xffffffff, 32);
        background(card, tileBackground);
        padding(card, 0, 0, 0, 0);
        elevation(card, TvStyle.px(context, 30));
        // include centred in the tile, QR inside at 324 px
        ViewGroup.LayoutParams ilp = include.getLayoutParams();
        if (!(ilp instanceof RelativeLayout.LayoutParams) || ilp.width != inner || ilp.height != inner
                || ((RelativeLayout.LayoutParams) ilp).getRule(RelativeLayout.CENTER_IN_PARENT) == 0
                || ((RelativeLayout.LayoutParams) ilp).topMargin != 0) {
            RelativeLayout.LayoutParams next = new RelativeLayout.LayoutParams(inner, inner);
            next.addRule(RelativeLayout.CENTER_IN_PARENT);
            replaceParams(include, next);
        }
        sizeInPlace(qr, inner);
        // native in-QR texts are mirrored by our status line
        transparentText(qr.findViewById(QR_STATUS));
        transparentText(qr.findViewById(QR_RETRY));
        // card follows our slot; hidden until it can be placed
        if (!positionCard()) alpha(card, 0f);
        // consent gate
        boolean consent = consented();
        alpha(qr, consent ? 1f : 0f);
        mask.setVisibility(consent ? View.GONE : View.VISIBLE);
        return true;
    }

    /** Moves the native card onto our tile slot (screen coordinates; robust to overlay offsets). */
    private boolean positionCard() {
        View card = cardRef.get();
        FrameLayout stage = stageRef.get();
        if (card == null || stage == null || card.getParent() != stage) return false;
        if (root.getVisibility() != View.VISIBLE || slot.getWindowToken() == null || !slot.isLaidOut() || slot.getWidth() == 0) return false;
        int[] s = new int[2], p = new int[2];
        slot.getLocationOnScreen(s);
        stage.getLocationOnScreen(p);
        int left = s[0] - p[0], top = s[1] - p[1], tile = TvStyle.px(context, TILE);
        ViewGroup.LayoutParams cur = card.getLayoutParams();
        boolean same = cur instanceof FrameLayout.LayoutParams && cur.width == tile && cur.height == tile
                && ((FrameLayout.LayoutParams) cur).gravity == (Gravity.TOP | Gravity.LEFT)
                && ((FrameLayout.LayoutParams) cur).leftMargin == left && ((FrameLayout.LayoutParams) cur).topMargin == top;
        if (!same) {
            FrameLayout.LayoutParams next = new FrameLayout.LayoutParams(tile, tile, Gravity.TOP | Gravity.LEFT);
            next.leftMargin = left;
            next.topMargin = top;
            replaceParams(card, next);
        }
        alpha(card, 1f);
        return true;
    }

    private void readStatus() {
        View qr = qrRef.get();
        String state = status(qr);
        View retry = qr != null ? qr.findViewById(QR_RETRY) : null;
        View loading = qr != null ? qr.findViewById(QR_LOADING) : null;
        View cover = qr != null ? qr.findViewById(QR_COVER) : null;
        View nativeText = qr != null ? qr.findViewById(QR_STATUS) : null;
        String text;
        error = shown(retry);
        if (error) text = S_ERROR;
        else if (shown(loading)) text = S_REFRESHING;
        else if ("confirmed".equals(state)) {
            CharSequence value = shown(nativeText) && nativeText instanceof TextView ? ((TextView) nativeText).getText() : null;
            text = TextUtils.isEmpty(value) ? S_CONFIRMED : value.toString();
        } else if ("scanned".equals(state) || (state == null && shown(cover) && shown(nativeText))) text = S_SCANNED;
        else if ("expired".equals(state) || "refused".equals(state)) text = S_REFRESHING;
        else text = S_DEFAULT;
        if (!TextUtils.equals(statusText.getText(), text)) statusText.setText(text);
        statusIcon.setVisibility(error ? View.VISIBLE : View.GONE);
        if (!error && focus == T_RETRY) focus = T_CHECK;
        if (!visible(focus)) focus = T_CHECK;
    }

    /** Public native field {@code QRCodeViewComponent.w:String} ("new" initially). Null if absent. */
    private static String status(View qr) {
        if (qr == null) return null;
        try {
            if (!statusFieldTried) {
                statusFieldTried = true;
                Field f = qr.getClass().getField("w");
                if (f.getType() == String.class) statusField = f;
            }
            Object value = statusField != null ? statusField.get(qr) : null;
            return value instanceof String ? (String) value : null;
        } catch (Throwable unavailable) { return null; }
    }

    /** Takes the native protocol ClickableSpans from a detached native AccountPrivacyView. */
    private void ensureSpans() {
        if (spansTried) return;
        spansTried = true;
        try {
            Object view = Class.forName(PRIVACY_VIEW).getConstructor(Context.class, AttributeSet.class).newInstance(context, null);
            if (!(view instanceof View)) return;
            View text = ((View) view).findViewById(PRIVACY_TEXT);
            if (!(text instanceof TextView) || !(((TextView) text).getText() instanceof Spanned)) return;
            Spanned spanned = (Spanned) ((TextView) text).getText();
            String all = spanned.toString();
            for (ClickableSpan span : spanned.getSpans(0, spanned.length(), ClickableSpan.class)) {
                int start = spanned.getSpanStart(span), end = spanned.getSpanEnd(span);
                if (start < 0 || end > all.length() || start >= end) continue;
                String covered = all.substring(start, end);
                if (covered.contains("用户协议") && agreementSpan == null) agreementSpan = span;
                else if (covered.contains("隐私政策") && privacySpan == null) privacySpan = span;
            }
        } catch (Throwable unavailable) {
            agreementSpan = null;
            privacySpan = null;
        }
        agreementLink.setVisibility(agreementSpan != null ? View.VISIBLE : View.GONE);
        privacyLink.setVisibility(privacySpan != null ? View.VISIBLE : View.GONE);
        linkRow.setVisibility(agreementSpan != null || privacySpan != null ? View.VISIBLE : View.GONE);
        if (agreementSpan == null && privacySpan != null) lastLink = T_PRIVACY;
    }

    private void render() {
        boolean consent = consented();
        boolean checkFocused = focus == T_CHECK;
        TvStyle.row(checkRow, checkFocused, false);
        if (!checkFocused) checkLabel.setTextColor(SUB);
        int ink = checkFocused ? TvStyle.FOCUS_INK : TvStyle.INK;
        GradientDrawable box = TvStyle.round(context, consent ? ink : 0x00000000, 8);
        box.setStroke(TvStyle.px(context, 3), ink);
        checkBox.setBackground(box);
        checkIcon.setTextColor(checkFocused ? TvStyle.FOCUS_FILL : TvStyle.FOCUS_INK);
        checkIcon.setVisibility(consent ? View.VISIBLE : View.INVISIBLE);
        checkRow.setContentDescription(AGREE + (consent ? "，已勾选" : "，未勾选"));

        styleLink(agreementLink, focus == T_AGREEMENT);
        styleLink(privacyLink, focus == T_PRIVACY);

        if (error) {
            TvStyle.row(statusRow, focus == T_RETRY, false);
        } else {
            if (statusRow.getScaleX() != 1f) { statusRow.animate().cancel(); statusRow.setScaleX(1f); statusRow.setScaleY(1f); }
            statusRow.setBackground(null);
            statusRow.setElevation(0);
            statusText.setTextColor(SUB);
        }
    }

    private static void styleLink(TextView link, boolean focused) {
        if (link.getVisibility() != View.VISIBLE) return;
        TvStyle.row(link, focused, false);
        if (!focused) link.setTextColor(SUB);
    }

    // ------------------------------------------------------------------ restorable native edits

    private boolean saved(IdentityHashMap<View, Set<String>> map, View view, String aspect) {
        Set<String> set = map.get(view);
        if (set == null) { set = new HashSet<>(); map.put(view, set); }
        return !set.add(aspect);
    }

    private void hide(View view, int visibility) {
        if (view == null) return;
        if (!saved(stepSaved, view, "visibility")) {
            final int original = view.getVisibility();
            stepRestores.add(() -> view.setVisibility(original));
        }
        if (view.getVisibility() != visibility) view.setVisibility(visibility);
    }

    private void alpha(View view, float value) {
        if (view == null) return;
        if (!saved(stepSaved, view, "alpha")) {
            final float original = view.getAlpha();
            stepRestores.add(() -> view.setAlpha(original));
        }
        if (view.getAlpha() != value) view.setAlpha(value);
    }

    private void background(View view, Drawable drawable) {
        if (!saved(stepSaved, view, "background")) {
            final Drawable original = view.getBackground();
            stepRestores.add(() -> view.setBackground(original));
        }
        if (view.getBackground() != drawable) view.setBackground(drawable);
    }

    private void padding(View view, int l, int t, int r, int b) {
        if (!saved(stepSaved, view, "padding")) {
            final int ol = view.getPaddingLeft(), ot = view.getPaddingTop(), or = view.getPaddingRight(), ob = view.getPaddingBottom();
            stepRestores.add(() -> view.setPadding(ol, ot, or, ob));
        }
        if (view.getPaddingLeft() != l || view.getPaddingTop() != t || view.getPaddingRight() != r || view.getPaddingBottom() != b) view.setPadding(l, t, r, b);
    }

    private void elevation(View view, float value) {
        if (!saved(stepSaved, view, "elevation")) {
            final float original = view.getElevation();
            stepRestores.add(() -> view.setElevation(original));
        }
        if (view.getElevation() != value) view.setElevation(value);
    }

    private void transparentText(View view) {
        if (!(view instanceof TextView)) return;
        TextView text = (TextView) view;
        if (!saved(stepSaved, view, "textColor")) {
            final ColorStateList original = text.getTextColors();
            stepRestores.add(() -> { if (original != null) text.setTextColor(original); });
        }
        if (text.getCurrentTextColor() != 0x00000000) text.setTextColor(0x00000000);
    }

    /** Replaces LayoutParams with a new object; the original object is put back on restore. */
    private void replaceParams(View view, ViewGroup.LayoutParams next) {
        if (!saved(stepSaved, view, "params")) {
            final ViewGroup.LayoutParams original = view.getLayoutParams();
            stepRestores.add(() -> { if (original != null) view.setLayoutParams(original); });
        }
        view.setLayoutParams(next);
    }

    /** Native ConstraintLayout params cannot be rebuilt here: mutate size/margins, restore values. */
    private void sizeInPlace(View view, int size) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (!saved(stepSaved, view, "size")) {
            final int w = lp.width, h = lp.height, l = lp.leftMargin, t = lp.topMargin, r = lp.rightMargin, b = lp.bottomMargin;
            final int start = lp.getMarginStart(), end = lp.getMarginEnd();
            stepRestores.add(() -> {
                ViewGroup.LayoutParams now = view.getLayoutParams();
                if (now != lp) return;
                lp.width = w; lp.height = h;
                lp.setMargins(l, t, r, b);
                lp.setMarginStart(start); lp.setMarginEnd(end);
                view.setLayoutParams(lp);
            });
        }
        if (lp.width != size || lp.height != size || lp.leftMargin != 0 || lp.topMargin != 0 || lp.rightMargin != 0 || lp.bottomMargin != 0
                || lp.getMarginStart() != 0 || lp.getMarginEnd() != 0) {
            lp.width = size; lp.height = size;
            lp.setMargins(0, 0, 0, 0);
            lp.setMarginStart(0); lp.setMarginEnd(0);
            view.setLayoutParams(lp);
        }
    }

    private static void restore(ArrayList<Runnable> restores, IdentityHashMap<View, Set<String>> saved) {
        for (int i = restores.size() - 1; i >= 0; i--) {
            try { restores.get(i).run(); } catch (Throwable ignored) { }
        }
        restores.clear();
        saved.clear();
    }

    // ------------------------------------------------------------------ in-feed login guide

    /**
     * Hides the native CommentLoginGuideQRFragment ({@code f.b.a.a.a.a.b.g.d0}, layout 0x7f0d00c3:
     * QR {@code bhx 0x7f0a0db9}, close {@code bhs 0x7f0a0db4}) if its view is in this activity's
     * window. Call from the host tick in any activity (main thread). Returns true while such a guide
     * is present (hidden now or earlier), false when none is found. Static evidence: the only
     * creator {@code f.b.a.a.a.h0.g.f(h0.i)} returns the fragment and all four call sites drop the
     * result, so this is expected to return false in this build.
     */
    public static boolean suppressGuide(Activity activity) {
        if (activity == null || !main() || activity.getWindow() == null) return false;
        try {
            View decor = activity.getWindow().getDecorView();
            View qr = decor.findViewById(GUIDE_QR);
            if (!isClass(qr, QR_VIEW)) return false;
            View close = decor.findViewById(GUIDE_CLOSE);
            if (close == null || !(close.getParent() instanceof View)) return false;
            View guide = (View) close.getParent();
            if (!isDescendant(qr, guide) || "carplay-tv-overlay".equals(guide.getTag())) return false;
            if (!HIDDEN_GUIDES.containsKey(guide)) HIDDEN_GUIDES.put(guide, guide.getVisibility());
            if (guide.getVisibility() != View.GONE) guide.setVisibility(View.GONE);
            return true;
        } catch (Throwable unavailable) {
            return false;
        }
    }

    /** Puts back the visibility of guides hidden by {@link #suppressGuide} in this activity. */
    public static void restoreGuide(Activity activity) {
        if (activity == null || !main() || activity.getWindow() == null) return;
        View decor = activity.getWindow().getDecorView();
        for (Map.Entry<View, Integer> entry : new ArrayList<>(HIDDEN_GUIDES.entrySet())) {
            View guide = entry.getKey();
            if (guide == null || guide.getRootView() != decor.getRootView()) continue;
            try { guide.setVisibility(entry.getValue()); } catch (Throwable ignored) { }
            HIDDEN_GUIDES.remove(guide);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static boolean shown(View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.getAlpha() > 0.05f;
    }

    private static boolean isDescendant(View child, View ancestor) {
        for (View v = child; v != null; ) {
            if (v == ancestor) return true;
            ViewParent parent = v.getParent();
            v = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static boolean isClass(Object value, String name) {
        if (value == null) return false;
        for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) if (name.equals(type.getName())) return true;
        return false;
    }

    private static boolean main() { return Looper.myLooper() == Looper.getMainLooper(); }
}
