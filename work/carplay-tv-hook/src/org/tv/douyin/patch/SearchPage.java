package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/**
 * v5 screen 13 search page: a full-page layer ({@link #coversPlayback()}) in CarPlayMainActivity,
 * drawn by us over {@link NativeSearch}. Three columns at 1080p: keyboard (x 96, w 560), 联想 / 热搜
 * (x 720, w 400) and results (x 1170 to the right safe edge, tabs 视频 / 用户 + 3-column cards).
 *
 * <h3>Keys (DOWN events; the host swallows the paired UP)</h3>
 * <ul>
 * <li>Arrows move inside a column; LEFT/RIGHT at a column edge cross to the neighbouring column
 *   (empty columns are skipped). In the results the first card row goes UP to the tabs and moving
 *   across the tabs switches 视频 / 用户.</li>
 * <li>OK on a key types it (letters lower-case, as in the spec mock) and re-requests suggestions
 *   after a 300 ms pause; 删除 / 清空 edit; 系统输入法 opens the system IME on a hidden EditText whose
 *   text is mirrored into our input. OK on a history / suggestion / hot word runs the search (the
 *   input itself is kept). OK on a result opens it: videos fullscreen with native from_search paging,
 *   users through {@link Listener#onOpenAuthor} (native carplay profile route if no listener). OK
 *   on a tab retries a failed load.</li>
 * <li>MENU and KEYCODE_DEL delete one character; KEYCODE_A..Z, 0..9 (and numpad), SPACE type directly;
 *   KEYCODE_SEARCH searches the literal input.</li>
 * <li>BACK: leaves IME mode first; then clears a non-empty input; then closes the page and
 *   opens the channel list (spec: “返回先清空输入，再按一次回到频道列表”).</li>
 * </ul>
 * Input, focus and results survive {@link #onClose()}/{@link #onOpen()} (e.g. around fullscreen
 * playback in DetailActivity); only the BACK-close and {@link #reset()} clear them.
 *
 * <h3>Unverified</h3>
 * <ul>
 * <li>IME mode assumes the host routes keys from Activity.dispatchKeyEvent (after the IME stage),
 *   so a visible soft keyboard receives D-pad/BACK first. If the host intercepts earlier
 *   (pre-IME), keys typed into the IME still work but D-pad would leave IME mode. IME visibility is
 *   only observable on API 30+ (WindowInsets); below that IME mode ends on the first key that
 *   reaches this layer or when the EditText loses focus.</li>
 * <li>No search request, result card or DetailActivity from_search session has been observed in a
 *   full-app run or on a television; see {@link NativeSearch}.</li>
 * </ul>
 */
public final class SearchPage implements TvUi.Layer {

    /** Wired by the host: opens our v5 author grid for a user result. Main thread. */
    public interface Listener { void onOpenAuthor(String uid, String secUid, String nickname); }

    // ---- 1080p geometry
    private static final int KB_X = 96, KB_Y = TvStyle.SAFE_Y, KB_W = 560, INPUT_H = 76, KB_GAP = 18, KEY_GAP = 10, WIDE_H = 72;
    private static final int SG_X = 720, SG_W = 400, SG_ROW_H = 58, SG_GAP = 6;
    private static final int SR_X = 1170, SR_W = 1920 - TvStyle.SAFE_X - SR_X, TAB_H = 58, TABS_GAP = 22, CARD_GAP = 22;
    private static final int CARD_W = (SR_W - 2 * CARD_GAP) / 3, IMG_H = CARD_W * 4 / 3, AVATAR = 150;
    private static final int VIEW_PAD = 24, SIDE_PAD = 10;
    private static final int MAX_INPUT = 40, MAX_TOP_ROWS = 5, MAX_MID_ROWS = 13, MAX_HOT = 10;
    private static final long DEBOUNCE_MS = 300;
    private static final int CARD_TITLE = 0xffdfe3ea, TAB_IDLE = 0xffc9cfda, TILE = 0xff1c1e24;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final String KEYS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final String[] WIDE = {"删除", "清空", "系统输入法"};
    private static final int GRID_KEYS = 36, KEY_COUNT = GRID_KEYS + 3, KEY_DELETE = 36, KEY_CLEAR = 37, KEY_IME = 38;
    private static final int COL_KB = 0, COL_MID = 1, COL_RES = 2;
    private static final int TAB_VIDEO = 0, TAB_USER = 1;

    private final TvUi.Host host;
    private final Context c;
    private Listener listener;

    // ---- views
    private FrameLayout root, content, viewport;
    private TextView inputText, footer;
    private TvState status;
    private final TextView[] keys = new TextView[KEY_COUNT];
    private LinearLayout middle, grid;
    private final TextView[] tabs = new TextView[2];
    private EditText edit;

    // ---- state
    private final StringBuilder input = new StringBuilder();
    private int column = COL_KB, keyIndex = 3, lastGridCol = 3, midIndex, resIndex = -1, tab = TAB_VIDEO;
    private boolean built, imeActive, imeSeen, syncingEdit, editFocusedOnce;
    private long imeStartedAt;
    private Runnable pendingSuggest;
    private String sugFor = "";
    private List<String> suggestions = Collections.emptyList();
    private boolean sugLoading;
    private List<String> history = Collections.emptyList();
    private List<NativeSearch.HotWord> hot;
    private boolean hotLoading, hotFailed;
    private String searched = "";
    private NativeSearch.VideoSearch videos;
    private final ArrayList<NativeSearch.UserItem> users = new ArrayList<>();
    private long userCursor;
    private boolean userHasMore, userLoading, userLoaded, userFailed;
    private int userGeneration;
    private float contentOffset;
    private boolean followPending;

    /** Focusable middle entries in display order (history/suggestion/literal/hot). */
    private final ArrayList<MidItem> midItems = new ArrayList<>();
    /** Result cards currently on screen, in index order. */
    private final ArrayList<Card> cards = new ArrayList<>();
    private final ArrayList<LinearLayout> cardRows = new ArrayList<>();
    private int boundTab = -1;
    private Object boundSource;

    private static final class MidItem {
        final String text; final boolean hot; final View view;
        MidItem(String text, boolean hot, View view) { this.text = text; this.hot = hot; this.view = view; }
    }

    private CoverBackdrop backdrop;

    private static final class Card {
        final Object item; final LinearLayout view; final View image; final TextView title;
        Card(Object item, LinearLayout view, View image, TextView title) { this.item = item; this.view = view; this.image = image; this.title = title; }
    }

    public SearchPage(TvUi.Host host) {
        this.host = host;
        this.c = host.activity();
    }

    /** Callback for user results. May be set any time; null falls back to the native profile route. */
    public void setListener(Listener listener) { this.listener = listener; }

    /**
     * Preset a keyword (voice search, outside keyword) and run it. Main thread; safe before the
     * first open. The host still opens the layer.
     */
    public void search(String keyword) {
        String word = NativeSearch.clean(keyword, MAX_INPUT);
        if (word.isEmpty()) return;
        ensureBuilt();
        input.setLength(0); input.append(word);
        renderInput();
        refreshSuggestions();
        runSearch(word);
    }

    /** Forget input, results and focus (next open starts clean). Main thread. */
    public void reset() {
        cancelSuggest();
        input.setLength(0);
        suggestions = Collections.emptyList(); sugFor = ""; sugLoading = false;
        searched = "";
        if (videos != null) { videos.release(); videos = null; }
        clearUsers();
        column = COL_KB; keyIndex = 3; lastGridCol = 3; midIndex = 0; resIndex = -1; tab = TAB_VIDEO;
        contentOffset = 0;
        if (built) { grid.setTranslationY(0); renderInput(); renderMiddle(); renderResults(true); renderFocus(); }
    }

    // ------------------------------------------------------------------ layer

    @Override public View view() { ensureBuilt(); return root; }

    @Override public boolean coversPlayback() { return true; }

    @Override public void onOpen() {
        ensureBuilt();
        backdrop.setTint(host.tint());
        history = NativeSearch.history(MAX_TOP_ROWS);
        if (hot == null || hotFailed) loadHot();
        // DetailActivity may have paged further through the shared native model.
        if (videos != null) videos.refreshItems();
        renderInput();
        renderMiddle();
        renderResults(false);
        renderFocus();
        if (column == COL_RES && resIndex >= 0) root.post(this::ensureCardVisible);
        TvStyle.enter(content, 0);
    }

    @Override public void onClose() {
        if (backdrop != null) backdrop.pause();
        cancelSuggest();
        exitIme(false);
    }

    @Override public void tick() {
        if (!imeActive || edit == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsets insets = root.getRootWindowInsets();
            if (insets != null) {
                boolean visible = insets.isVisible(WindowInsets.Type.ime());
                if (visible) imeSeen = true;
                else if (imeSeen) { exitIme(true); return; }
            }
        }
        if (edit.hasFocus()) editFocusedOnce = true;
        if (SystemClock.uptimeMillis() - imeStartedAt > 800 && (editFocusedOnce ? !edit.hasFocus() : true)) exitIme(true);
    }

    @Override public boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        if (imeActive) return imeKey(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        int repeat = event.getRepeatCount();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: move(0, -1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: move(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: move(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: move(1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (repeat == 0) activate(); return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
                if (repeat == 0) back(); return true;
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_DEL: case KeyEvent.KEYCODE_FORWARD_DEL:
                if (repeat == 0 || code != KeyEvent.KEYCODE_MENU) deleteOne(); return true;
            case KeyEvent.KEYCODE_SEARCH:
                if (repeat == 0) runSearch(input.toString()); return true;
            case KeyEvent.KEYCODE_SPACE:
                if (input.length() > 0) type(' '); return true;
            default: break;
        }
        char typed = typedChar(code);
        if (typed != 0) { type(typed); return true; }
        return false;
    }

    /** While the system IME is up: let editing keys reach the EditText; BACK/D-pad leave IME mode. */
    private boolean imeKey(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        switch (code) {
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down && event.getRepeatCount() == 0) exitIme(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_SEARCH:
                if (down && event.getRepeatCount() == 0) { exitIme(true); runSearch(input.toString()); }
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (down && event.getRepeatCount() == 0) { exitIme(true); deleteOne(); }
                return true;
            default:
                return false; // printable keys, DEL: delivered to the focused EditText, mirrored by the watcher
        }
    }

    // ------------------------------------------------------------------ build

    private void ensureBuilt() {
        if (built) return;
        built = true;
        root = new FrameLayout(c);
        root.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setClickable(true);
        root.setClipChildren(false);
        // Video results lend the page their (blurred) cover; owns the page wash too.
        backdrop = new CoverBackdrop(c);
        backdrop.setTint(host.tint());
        root.addView(backdrop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content = new FrameLayout(c);
        content.setClipChildren(false);
        root.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildEdit();
        buildKeyboard();
        buildMiddle();
        buildResults();
        renderInput();
        renderMiddle();
        renderResults(true);
        renderFocus();
    }

    private int px(float v) { return TvStyle.px(c, v); }

    private FrameLayout.LayoutParams at(int x, int y, int w, int h) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w < 0 ? w : px(w), h < 0 ? h : px(h), Gravity.START | Gravity.TOP);
        p.leftMargin = px(x); p.topMargin = px(y);
        return p;
    }

    private void buildEdit() {
        edit = new EditText(c) {
            @Override public boolean onKeyPreIme(int keyCode, KeyEvent event) {
                // IME BACK closes the IME only: leave IME mode, keep the page and the input.
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && imeActive) post(() -> exitIme(true));
                return super.onKeyPreIme(keyCode, event);
            }
        };
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        edit.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        edit.setBackground(null);
        edit.setCursorVisible(false);
        edit.setTextColor(0x00000000);
        edit.setAlpha(0.01f);
        edit.setFocusable(true);
        edit.setFocusableInTouchMode(true);
        edit.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) {
                if (syncingEdit) return;
                String text = s.toString().replaceAll("[\\p{Cntrl}]", "");
                if (text.length() > MAX_INPUT) text = text.substring(0, MAX_INPUT);
                if (text.contentEquals(input)) return;
                input.setLength(0); input.append(text);
                renderInput();
                refreshSuggestions();
            }
        });
        edit.setOnEditorActionListener((v, actionId, event) -> {
            boolean submit = actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
            if (!submit) return false;
            exitIme(true);
            runSearch(input.toString());
            return true;
        });
        root.addView(edit, at(0, 0, 2, 2));
    }

    private void buildKeyboard() {
        FrameLayout box = new FrameLayout(c);
        SmoothRect boxBg = TvStyle.round(c, 0x14ffffff, 16);
        boxBg.setStroke(Math.max(1, px(1.5f)), 0x17ffffff);
        box.setBackground(boxBg);
        box.setPadding(px(26), 0, px(26), 0);
        inputText = TvStyle.text(c, "", 30, TvStyle.INK, false);
        inputText.setLetterSpacing(0.04f);
        inputText.setSingleLine(true);
        inputText.setEllipsize(TextUtils.TruncateAt.START);
        inputText.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        box.addView(inputText, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(box, at(KB_X, KB_Y, KB_W, INPUT_H));

        int key = (KB_W - 5 * KEY_GAP) / 6, top = KB_Y + INPUT_H + KB_GAP;
        for (int i = 0; i < GRID_KEYS; i++) {
            int r = i / 6, col = i % 6;
            TextView k = keyView(String.valueOf(KEYS.charAt(i)), true);
            content.addView(k, at(KB_X + col * (key + KEY_GAP), top + r * (key + KEY_GAP), key, key));
            keys[i] = k;
        }
        int wideTop = top + 6 * (key + KEY_GAP), wideW = 2 * key + KEY_GAP;
        for (int i = 0; i < 3; i++) {
            TextView k = keyView(WIDE[i], false);
            content.addView(k, at(KB_X + i * (wideW + KEY_GAP), wideTop, wideW, WIDE_H));
            keys[GRID_KEYS + i] = k;
        }
    }

    private TextView keyView(String label, boolean mono) {
        TextView k = TvStyle.text(c, label, mono ? 30 : 24, TvStyle.INK, false);
        if (mono) k.setTypeface(MEDIUM);
        k.setGravity(Gravity.CENTER);
        k.setSingleLine(true);
        styleKey(k, false, false);
        return k;
    }

    private void buildMiddle() {
        middle = TvStyle.column(c);
        content.addView(middle, at(SG_X, KB_Y, SG_W, -2));
    }

    private void buildResults() {
        LinearLayout tabRow = TvStyle.line(c);
        String[] labels = {"视频", "用户"};
        for (int i = 0; i < 2; i++) {
            TextView t = TvStyle.text(c, labels[i], 26, TAB_IDLE, false);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(px(30), 0, px(30), 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(TAB_H));
            if (i > 0) p.leftMargin = px(12);
            tabRow.addView(t, p);
            tabs[i] = t;
        }
        content.addView(tabRow, at(SR_X, KB_Y, -2, TAB_H));

        int top = KB_Y + TAB_H + TABS_GAP - VIEW_PAD;
        // The result grid is measured with its full height: a plain FrameLayout caps a wrap_content
        // child at the viewport, so rows below the fold were measured 0 tall and focus moving into them
        // never scrolled (ensureCardVisible kept waiting for a height that never came).
        viewport = new FrameLayout(c) {
            @Override protected void measureChildWithMargins(View child, int wSpec, int wUsed, int hSpec, int hUsed) {
                if (child != grid) { super.measureChildWithMargins(child, wSpec, wUsed, hSpec, hUsed); return; }
                ViewGroup.LayoutParams lp = child.getLayoutParams();
                int w = getChildMeasureSpec(wSpec, getPaddingLeft() + getPaddingRight() + wUsed, lp.width);
                child.measure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
        };
        viewport.setClipChildren(true);
        viewport.setClipToPadding(true);
        FrameLayout.LayoutParams vp = at(SR_X - SIDE_PAD, top, SR_W + 2 * SIDE_PAD, -1);
        vp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        vp.bottomMargin = 0;
        content.addView(viewport, vp);

        grid = TvStyle.column(c);
        grid.setPadding(px(SIDE_PAD), px(VIEW_PAD), px(SIDE_PAD), px(VIEW_PAD + TvStyle.SAFE_Y));
        viewport.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = new TvState(c);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sp.topMargin = px(VIEW_PAD + 160);
        viewport.addView(status, sp);

        footer = TvStyle.muted(TvStyle.text(c, "加载中…", 22, TvStyle.MUTED, false));
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
    }

    // ------------------------------------------------------------------ rendering

    private void renderInput() {
        if (inputText == null) return;
        SpannableStringBuilder s = new SpannableStringBuilder(input.toString());
        int caret = s.length();
        s.append('|');
        s.setSpan(new ForegroundColorSpan(TvStyle.BRAND), caret, caret + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (input.length() == 0) {
            int start = s.length();
            s.append(" 输入搜索内容");
            s.setSpan(new ForegroundColorSpan(TvStyle.FAINT), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        inputText.setText(s);
        styleKey(keys[KEY_IME], column == COL_KB && keyIndex == KEY_IME && !imeActive, imeActive);
    }

    private void renderMiddle() {
        if (middle == null) return;
        MidItem previous = column == COL_MID && midIndex >= 0 && midIndex < midItems.size() ? midItems.get(midIndex) : null;
        middle.removeAllViews();
        midItems.clear();
        int used = 0;
        String typed = input.toString().trim();
        if (typed.isEmpty()) {
            if (!history.isEmpty()) {
                header("历史");
                for (String word : history) { if (used >= MAX_TOP_ROWS) break; midRow(word, -1, -1); used++; }
            }
        } else {
            header("联想");
            boolean fresh = typed.equals(sugFor);
            HashSet<String> seen = new HashSet<>();
            // While a newer request is pending keep showing the previous answer (no flicker per key).
            for (String word : fresh || sugLoading ? suggestions : Collections.<String>emptyList()) {
                if (used >= MAX_TOP_ROWS) break;
                if (seen.add(word)) { midRow(word, -1, -1); used++; }
            }
            boolean ascii = typed.matches("[\\x20-\\x7e]+");
            boolean literal = !seen.contains(typed) && ((fresh && !sugLoading && used == 0) || (!ascii && used < MAX_TOP_ROWS));
            if (literal) { midRow(typed, -1, -1); used++; }
            if (used == 0 && sugLoading) statusRow("加载中…");
        }
        header("热搜");
        if (hot != null && !hot.isEmpty()) {
            int room = Math.min(MAX_HOT, MAX_MID_ROWS - Math.max(used, 1));
            for (int i = 0; i < hot.size() && i < room; i++) midRow(hot.get(i).word, i + 1, hot.get(i).hotValue);
        } else if (hotLoading || hot == null && !hotFailed) statusRow("加载中…");
        else if (hotFailed) statusRow("热搜暂时无法加载");
        else statusRow("暂无热搜");

        if (previous != null) {
            int found = -1;
            for (int i = 0; i < midItems.size(); i++) if (midItems.get(i).text.equals(previous.text) && midItems.get(i).hot == previous.hot) { found = i; break; }
            midIndex = found >= 0 ? found : Math.min(midIndex, midItems.size() - 1);
            if (midItems.isEmpty()) { column = COL_KB; styleKey(keys[keyIndex], true, false); }
        } else midIndex = Math.max(0, Math.min(midIndex, midItems.size() - 1));
        for (int i = 0; i < midItems.size(); i++) styleMid(i, column == COL_MID && i == midIndex);
    }

    private void header(String text) {
        TextView h = TvStyle.text(c, text, 22, TvStyle.FAINT, false);
        h.setLetterSpacing(0.08f);
        TvStyle.keep(h);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = px(20); p.topMargin = px(middle.getChildCount() == 0 ? 12 : 18); p.bottomMargin = px(4 + SG_GAP);
        middle.addView(h, p);
    }

    private void statusRow(String text) {
        TextView t = TvStyle.muted(TvStyle.text(c, text, 24, TvStyle.MUTED, false));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(20), 0, px(20), 0);
        middle.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(SG_ROW_H)));
    }

    private void midRow(String word, int rank, long hotValue) {
        LinearLayout row = TvStyle.line(c);
        row.setPadding(px(20), 0, px(20), 0);
        if (rank > 0) {
            TextView n = TvStyle.text(c, String.valueOf(rank), 26, rank <= 3 ? TvStyle.BRAND : TvStyle.FAINT, false);
            n.setTypeface(MEDIUM);
            TvStyle.keep(n);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(px(28), ViewGroup.LayoutParams.WRAP_CONTENT);
            np.rightMargin = px(14);
            row.addView(n, np);
        }
        TextView t = TvStyle.text(c, word, 27, TvStyle.INK, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (rank > 0 && hotValue > 0) {
            TextView v = TvStyle.digits(TvStyle.muted(TvStyle.text(c, TvStyle.count(hotValue), 20, TvStyle.MUTED, false)));
            v.setSingleLine(true);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.leftMargin = px(12);
            row.addView(v, vp);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(SG_ROW_H));
        p.bottomMargin = px(SG_GAP);
        middle.addView(row, p);
        midItems.add(new MidItem(word, rank > 0, row));
    }

    /** Rebuild or extend the result cards for the current tab. {@code force} rebuilds. */
    private void renderResults(boolean force) {
        if (grid == null) return;
        styleTabs();
        Object source = tab == TAB_VIDEO ? videos : (Object) users;
        List<?> items = tab == TAB_VIDEO ? (videos == null ? Collections.emptyList() : videos.items()) : users;
        boolean prefix = !force && boundTab == tab && boundSource == source && items.size() >= cards.size();
        for (int i = 0; prefix && i < cards.size(); i++) prefix = cards.get(i).item == items.get(i);
        if (!prefix) {
            grid.removeAllViews();
            cards.clear();
            cardRows.clear();
            contentOffset = 0;
            grid.animate().cancel();
            grid.setTranslationY(0);
        } else if (footer.getParent() != null) grid.removeView(footer);
        boundTab = tab; boundSource = source;
        for (int i = cards.size(); i < items.size(); i++) addCard(items.get(i));
        boolean loadingMore = !items.isEmpty() && (tab == TAB_VIDEO ? videos != null && videos.loading() : userLoading);
        if (loadingMore) grid.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(60)));

        boolean resFocus = column == COL_RES;
        if (!items.isEmpty()) status.hide();
        else if (searched.isEmpty()) status.set("manage_search", "用拼音首字母搜索", "例如 dcyd 搜索 稻城亚丁，也可以直接选联想词和热搜", null, false);
        else if (tab == TAB_VIDEO) {
            if (videos == null || videos.failed()) status.set("cloud_off", "加载失败", "检查网络后重试", "重试", resFocus);
            else if (videos.loading()) status.set("hourglass_empty", "正在搜索…", null, null, false);
            else status.set("search_off", "没有找到相关视频", "换个关键词试试", null, false);
        } else {
            if (userFailed) status.set("cloud_off", "加载失败", "检查网络后重试", "重试", resFocus);
            else if (userLoading || !userLoaded) status.set("hourglass_empty", "正在搜索…", null, null, false);
            else status.set("person_outline", "没有找到相关用户", "换个关键词试试", null, false);
        }
        if (resIndex >= cards.size()) resIndex = cards.size() - 1;
        if (column == COL_RES && resIndex >= 0) styleCard(resIndex, true);
        // Results colour the page before focus reaches them (first video), then follow focus.
        if (tab != TAB_VIDEO || cards.isEmpty()) backdrop.clear();
        else if (column != COL_RES || resIndex < 0) followCover(cards.get(0));
    }

    private void followCover(Card card) {
        if (backdrop != null && card != null && card.item instanceof NativeSearch.VideoItem)
            backdrop.follow(card.image, ((NativeSearch.VideoItem) card.item).cover);
    }

    private void addCard(Object item) {
        int index = cards.size();
        LinearLayout row;
        if (index % 3 == 0) {
            row = TvStyle.line(c);
            row.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (index > 0) rp.topMargin = px(CARD_GAP);
            grid.addView(row, rp);
            cardRows.add(row);
        } else row = cardRows.get(cardRows.size() - 1);
        LinearLayout card = TvStyle.column(c);
        View image;
        TextView title;
        if (item instanceof NativeSearch.VideoItem) {
            NativeSearch.VideoItem v = (NativeSearch.VideoItem) item;
            FrameLayout frame = new FrameLayout(c);
            frame.setBackground(TvStyle.round(c, TILE, TvStyle.CARD_RADIUS));
            View cover = HistoryImages.create(c);
            HistoryImages.bind(cover, v.cover, px(CARD_W), px(IMG_H));
            frame.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View shade = new View(c);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x8c000000}));
            frame.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(80), Gravity.BOTTOM));
            if (v.likes >= 0) {
                TextView likes = TvStyle.digits(TvStyle.keep(TvStyle.text(c, "♥ " + TvStyle.count(v.likes), 20, TvStyle.INK, true)));
                likes.setShadowLayer(px(6), 0, px(1), 0x99000000);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.BOTTOM);
                lp.leftMargin = px(12); lp.bottomMargin = px(10);
                frame.addView(likes, lp);
            }
            clip(frame, false, TvStyle.CARD_RADIUS);
            card.addView(frame, new LinearLayout.LayoutParams(px(CARD_W), px(IMG_H)));
            image = frame;
            title = TvStyle.text(c, v.title.isEmpty() ? v.author : v.title, 24, CARD_TITLE, false);
            title.setMaxLines(2);
            title.setLineSpacing(px(6), 1f);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(px(CARD_W), ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = px(10);
            card.addView(title, tp);
        } else {
            NativeSearch.UserItem u = (NativeSearch.UserItem) item;
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout frame = new FrameLayout(c);
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(TILE);
            frame.setBackground(disc);
            TextView placeholder = TvStyle.icon(c, "person", 72, TvStyle.FAINT);
            frame.addView(placeholder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (!u.avatar.isEmpty()) {
                View avatar = HistoryImages.create(c);
                avatar.setBackgroundColor(0x00000000);
                HistoryImages.bind(avatar, u.avatar, px(AVATAR), px(AVATAR));
                frame.addView(avatar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            clip(frame, true, 0);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(px(AVATAR), px(AVATAR));
            ap.topMargin = px(16);
            card.addView(frame, ap);
            image = frame;
            title = TvStyle.text(c, u.nickname.isEmpty() ? u.uniqueId : u.nickname, 24, CARD_TITLE, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(px(CARD_W), ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = px(16);
            card.addView(title, tp);
            TextView fans = TvStyle.digits(TvStyle.muted(TvStyle.text(c, u.followers >= 0 ? "粉丝 " + TvStyle.count(u.followers) : "", 20, TvStyle.MUTED, false)));
            fans.setSingleLine(true);
            fans.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(px(CARD_W), ViewGroup.LayoutParams.WRAP_CONTENT);
            fp.topMargin = px(8); fp.bottomMargin = px(8);
            card.addView(fans, fp);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(px(CARD_W), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (index % 3 > 0) cp.leftMargin = px(CARD_GAP);
        card.setPivotX(px(CARD_W) / 2f);
        card.setPivotY(px(IMG_H) * 0.3f);
        row.addView(card, cp);
        cards.add(new Card(item, card, image, title));
    }

    private void clip(View view, boolean oval, int radius) {
        if (!oval) { SmoothRect.clip(view, px(radius)); return; }
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) { outline.setOval(0, 0, v.getWidth(), v.getHeight()); }
        });
        view.setClipToOutline(true);
    }

    // ------------------------------------------------------------------ focus styling

    private void renderFocus() {
        for (int i = 0; i < KEY_COUNT; i++) styleKey(keys[i], column == COL_KB && i == keyIndex && !imeActive, i == KEY_IME && imeActive);
        for (int i = 0; i < midItems.size(); i++) styleMid(i, column == COL_MID && i == midIndex);
        styleTabs();
        for (int i = 0; i < cards.size(); i++) styleCard(i, column == COL_RES && i == resIndex);
    }

    private void styleKey(TextView k, boolean focused, boolean selected) {
        if (k == null) return;
        SmoothRect bg = TvStyle.round(c, focused ? TvStyle.FOCUS_FILL : selected ? TvStyle.ROW_SELECTED : 0x0dffffff, 14);
        k.setBackground(bg);
        k.setTextColor(focused ? TvStyle.FOCUS_INK : TvStyle.INK);
        float s = focused ? 1.08f : 1f;
        Spring.to(k, Spring.SCALE, s, Spring.FOCUS);
        TvStyle.shadow(k, focused ? TvStyle.SHADOW_LOW : 0);
    }

    private void styleMid(int index, boolean focused) {
        if (index < 0 || index >= midItems.size()) return;
        MidItem item = midItems.get(index);
        TvStyle.row(item.view, focused, !searched.isEmpty() && searched.equals(item.text));
    }

    private void styleTabs() {
        for (int i = 0; i < 2; i++) {
            TextView t = tabs[i];
            if (t == null) continue;
            boolean focused = column == COL_RES && resIndex < 0 && i == tab, selected = i == tab;
            SmoothRect bg = TvStyle.pill(c, focused ? TvStyle.FOCUS_FILL : selected ? 0x24ffffff : 0x00000000);
            if (selected && !focused) bg.setStroke(Math.max(1, px(1.5f)), 0x29ffffff);
            t.setBackground(bg);
            t.setTextColor(focused ? TvStyle.FOCUS_INK : selected ? TvStyle.INK : TAB_IDLE);
            t.getPaint().setFakeBoldText(focused || selected);
            t.invalidate();
        }
    }

    private void styleCard(int index, boolean focused) {
        if (index < 0 || index >= cards.size()) return;
        Card card = cards.get(index);
        boolean user = card.item instanceof NativeSearch.UserItem;
        TvStyle.card(card.view, user ? null : card.image, focused);
        if (focused) followCover(card);
        if (user) {
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(0x00000000);
            if (focused) ring.setStroke(px(5), TvStyle.FOCUS_FILL);
            card.image.setForeground(ring);
        }
        card.title.setTextColor(focused ? TvStyle.INK : CARD_TITLE);
        card.title.getPaint().setFakeBoldText(focused || user);
        card.title.invalidate();
    }

    // ------------------------------------------------------------------ navigation

    private void move(int dx, int dy) {
        int oldColumn = column, oldKey = keyIndex, oldMid = midIndex, oldRes = resIndex, oldTab = tab;
        if (column == COL_KB) moveKeyboard(dx, dy);
        else if (column == COL_MID) moveMiddle(dx, dy);
        else moveResults(dx, dy);
        if (oldColumn == column && oldKey == keyIndex && oldMid == midIndex && oldRes == resIndex && oldTab == tab) return;
        // Restyle only what changed so unchanged cards do not restart their animation.
        if (oldColumn == COL_KB) styleKey(keys[oldKey], false, oldKey == KEY_IME && imeActive);
        if (oldColumn == COL_MID) styleMid(oldMid, false);
        if (oldColumn == COL_RES && oldRes >= 0) styleCard(oldRes, false);
        if (column == COL_KB) styleKey(keys[keyIndex], true, false);
        if (column == COL_MID) styleMid(midIndex, true);
        if (column == COL_RES && resIndex >= 0) { styleCard(resIndex, true); ensureCardVisible(); maybeLoadMore(); }
        else if (column == COL_RES) scrollTo(0);
        if (oldTab != tab) { renderResults(true); ensureUsers(); }
        styleTabs();
    }

    private void moveKeyboard(int dx, int dy) {
        if (keyIndex < GRID_KEYS) {
            int r = keyIndex / 6, col = keyIndex % 6;
            if (dy < 0 && r > 0) keyIndex -= 6;
            else if (dy > 0) keyIndex = r < 5 ? keyIndex + 6 : GRID_KEYS + col / 2;
            else if (dx < 0 && col > 0) keyIndex--;
            else if (dx > 0) { if (col < 5) keyIndex++; else enterRight(COL_MID); }
        } else {
            int w = keyIndex - GRID_KEYS;
            if (dy < 0) keyIndex = 30 + (lastGridCol / 2 == w ? lastGridCol : 2 * w);
            else if (dx < 0 && w > 0) keyIndex--;
            else if (dx > 0) { if (w < 2) keyIndex++; else enterRight(COL_MID); }
        }
        if (column == COL_KB && keyIndex < GRID_KEYS) lastGridCol = keyIndex % 6;
    }

    private void moveMiddle(int dx, int dy) {
        if (dy < 0 && midIndex > 0) midIndex--;
        else if (dy > 0 && midIndex < midItems.size() - 1) midIndex++;
        else if (dx < 0) column = COL_KB;
        else if (dx > 0) enterRight(COL_RES);
    }

    private void moveResults(int dx, int dy) {
        int n = cards.size();
        if (resIndex < 0) {
            if (dx < 0) { if (tab > 0) tab--; else enterLeft(); }
            else if (dx > 0) { if (tab < 1) tab++; }
            else if (dy > 0 && n > 0) resIndex = 0;
            return;
        }
        int col = resIndex % 3;
        if (dx < 0) { if (col > 0) resIndex--; else enterLeft(); }
        else if (dx > 0) { if (col < 2 && resIndex + 1 < n) resIndex++; }
        else if (dy < 0) resIndex = resIndex >= 3 ? resIndex - 3 : -1;
        else if (dy > 0) {
            if (resIndex + 3 < n) resIndex += 3;
            else if (resIndex / 3 < (n - 1) / 3) resIndex = n - 1;
            else maybeLoadMore();
        }
    }

    /** From keyboard (target MID) or middle (target RES) to the next non-empty column on the right. */
    private void enterRight(int target) {
        if (target == COL_MID && !midItems.isEmpty()) { column = COL_MID; midIndex = Math.max(0, Math.min(midIndex, midItems.size() - 1)); return; }
        column = COL_RES;
        if (resIndex >= cards.size()) resIndex = cards.size() - 1;
        if (resIndex < 0 && !cards.isEmpty()) resIndex = 0;
    }

    private void enterLeft() {
        if (!midItems.isEmpty()) { column = COL_MID; midIndex = Math.max(0, Math.min(midIndex, midItems.size() - 1)); }
        else column = COL_KB;
    }

    private void ensureCardVisible() {
        if (resIndex < 0 || resIndex >= cards.size()) { scrollTo(0); return; }
        View row = cardRows.get(resIndex / 3);
        if (row.getHeight() == 0) { if (!followPending) { followPending = true; root.post(() -> { followPending = false; ensureCardVisible(); }); } return; }
        int viewH = viewport.getHeight(), pad = px(VIEW_PAD);
        if (viewH == 0) return;
        int top = row.getTop(), bottom = row.getBottom();
        float offset = contentOffset;
        if (resIndex < 3) offset = 0;
        else if (top + offset < pad) offset = pad - top;
        else if (bottom + offset > viewH - pad - px(TvStyle.SAFE_Y)) offset = viewH - pad - px(TvStyle.SAFE_Y) - bottom;
        scrollTo(Math.min(0, offset));
    }

    private void scrollTo(float offset) {
        if (offset == contentOffset) return;
        contentOffset = offset;
        Spring.to(grid, Spring.TY, offset, Spring.SMOOTH);
    }

    private void maybeLoadMore() {
        int rows = (cards.size() + 2) / 3;
        if (resIndex < 0 || resIndex / 3 < rows - 2) return;
        if (tab == TAB_VIDEO) { if (videos != null && videos.loadMore()) renderResults(false); }
        else if (userHasMore && !userLoading) loadUsers();
    }

    // ------------------------------------------------------------------ actions

    private void activate() {
        if (column == COL_KB) {
            if (keyIndex < GRID_KEYS) type(Character.toLowerCase(KEYS.charAt(keyIndex)));
            else if (keyIndex == KEY_DELETE) deleteOne();
            else if (keyIndex == KEY_CLEAR) clearInput();
            else enterIme();
        } else if (column == COL_MID) {
            if (midIndex >= 0 && midIndex < midItems.size()) runSearch(midItems.get(midIndex).text);
        } else if (resIndex < 0) {
            retryCurrentTab();
        } else if (resIndex < cards.size()) {
            open(cards.get(resIndex));
        }
    }

    private void back() {
        if (input.length() > 0) { clearInput(); return; }
        host.close(this);
        host.openChannels();
        // Clear after the exit motion so the page does not visibly empty while fading out.
        host.ui().postDelayed(() -> { if (!host.isOpen(this)) reset(); }, TvStyle.OUT_MS + 60);
    }

    private void type(char ch) {
        if (input.length() >= MAX_INPUT) return;
        input.append(ch);
        renderInput();
        refreshSuggestions();
    }

    private void deleteOne() {
        if (input.length() == 0) return;
        input.setLength(input.length() - 1);
        renderInput();
        refreshSuggestions();
    }

    private void clearInput() {
        if (input.length() == 0) return;
        input.setLength(0);
        renderInput();
        refreshSuggestions();
    }

    private static char typedChar(int code) {
        if (code >= KeyEvent.KEYCODE_A && code <= KeyEvent.KEYCODE_Z) return (char) ('a' + code - KeyEvent.KEYCODE_A);
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return (char) ('0' + code - KeyEvent.KEYCODE_0);
        if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) return (char) ('0' + code - KeyEvent.KEYCODE_NUMPAD_0);
        return 0;
    }

    private void cancelSuggest() {
        if (pendingSuggest != null) host.ui().removeCallbacks(pendingSuggest);
        pendingSuggest = null;
    }

    /** Debounced (300 ms) suggestion refresh for the current input; stale answers are dropped. */
    private void refreshSuggestions() {
        cancelSuggest();
        final String typed = input.toString().trim();
        if (typed.isEmpty()) {
            NativeSearch.cancelSuggestions();
            suggestions = Collections.emptyList(); sugFor = ""; sugLoading = false;
            history = NativeSearch.history(MAX_TOP_ROWS);
            renderMiddle();
            return;
        }
        sugLoading = true;
        renderMiddle();
        pendingSuggest = () -> {
            pendingSuggest = null;
            NativeSearch.suggest(typed, (list, error) -> {
                if (!typed.equals(input.toString().trim())) return;
                suggestions = list == null ? Collections.<String>emptyList() : list;
                sugFor = typed;
                sugLoading = false;
                renderMiddle();
            });
        };
        host.ui().postDelayed(pendingSuggest, DEBOUNCE_MS);
    }

    private void loadHot() {
        hotLoading = true; hotFailed = false;
        NativeSearch.hotList(false, (list, error) -> {
            hotLoading = false;
            if (list != null) { hot = list; hotFailed = false; } else hotFailed = true;
            renderMiddle();
        });
    }

    private void runSearch(String keyword) {
        String word = NativeSearch.clean(keyword, MAX_INPUT);
        if (word.isEmpty()) return;
        ensureBuilt();
        NativeSearch.addHistory(word);
        history = NativeSearch.history(MAX_TOP_ROWS);
        searched = word;
        if (videos != null) videos.release();
        videos = new NativeSearch.VideoSearch(word, new NativeSearch.VideoListener() {
            @Override public void onVideos(NativeSearch.VideoSearch search) { if (search == videos && built) renderResults(false); }
            @Override public void onVideoError(NativeSearch.VideoSearch search, Throwable error) {
                if (search != videos || !built) return;
                if (!search.items().isEmpty()) host.hint("更多结果加载失败");
                renderResults(false);
            }
        });
        if (!videos.start()) { /* failed() stays false; mark the start failure explicitly */ videos.release(); videos = null; }
        clearUsers();
        resIndex = -1;
        if (column == COL_RES) column = COL_MID;
        renderMiddle();
        renderResults(true);
        ensureUsers();
        renderFocus();
    }

    private void retryCurrentTab() {
        if (searched.isEmpty()) return;
        if (tab == TAB_VIDEO) {
            if (videos == null) { runSearch(searched); return; }
            if (videos.items().isEmpty() && !videos.loading()) { if (!videos.retry()) host.hint("暂时无法搜索"); renderResults(false); }
        } else if (userFailed || (userLoaded && users.isEmpty())) {
            clearUsers();
            ensureUsers();
            renderResults(true);
        }
    }

    private void clearUsers() {
        userGeneration++;
        users.clear();
        userCursor = 0; userHasMore = false; userLoading = false; userLoaded = false; userFailed = false;
    }

    /** User results load lazily: only when the 用户 tab is shown for the current keyword. */
    private void ensureUsers() {
        if (tab == TAB_USER && !searched.isEmpty() && !userLoaded && !userLoading && !userFailed) { loadUsers(); renderResults(false); }
    }

    private void loadUsers() {
        if (userLoading || searched.isEmpty()) return;
        userLoading = true;
        final int generation = userGeneration;
        NativeSearch.users(searched, userCursor, (page, error) -> {
            if (generation != userGeneration) return;
            userLoading = false;
            if (page == null) {
                if (users.isEmpty()) userFailed = true; else host.hint("更多结果加载失败");
            } else {
                HashSet<String> seen = new HashSet<>();
                for (NativeSearch.UserItem u : users) seen.add(u.uid);
                for (NativeSearch.UserItem u : page.users) if (seen.add(u.uid)) users.add(u);
                userCursor = page.cursor;
                userHasMore = page.hasMore && !page.users.isEmpty();
                userLoaded = true;
                userFailed = false;
            }
            if (built && tab == TAB_USER) renderResults(false);
        });
    }

    private void open(Card card) {
        Activity activity = host.activity();
        if (card.item instanceof NativeSearch.VideoItem) {
            if (!NativeSearch.openVideo(activity, videos, (NativeSearch.VideoItem) card.item, card.image)) host.hint("暂时无法播放这个视频");
        } else if (card.item instanceof NativeSearch.UserItem) {
            NativeSearch.UserItem u = (NativeSearch.UserItem) card.item;
            if (listener != null) listener.onOpenAuthor(u.uid, u.secUid, u.nickname);
            else if (!NativeSearch.openUserProfile(activity, u)) host.hint("暂时无法打开这个用户");
        }
    }

    // ------------------------------------------------------------------ system IME

    private void enterIme() {
        if (edit == null) return;
        imeActive = true; imeSeen = false; editFocusedOnce = false;
        imeStartedAt = SystemClock.uptimeMillis();
        syncingEdit = true;
        edit.setText(input.toString());
        edit.setSelection(edit.getText().length());
        syncingEdit = false;
        edit.requestFocus();
        renderFocus();
        renderInput();
        root.post(() -> showIme(0));
    }

    private void showIme(int attempt) {
        if (!imeActive || edit == null) return;
        boolean shown = false;
        try {
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) { if (!edit.hasFocus()) edit.requestFocus(); shown = imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT); }
        } catch (Throwable ignored) {}
        if (shown) return;
        if (attempt < 2) { host.ui().postDelayed(() -> showIme(attempt + 1), 200); return; }
        exitIme(true);
        host.hint("系统输入法无法打开");
    }

    private void exitIme(boolean restoreFocus) {
        if (!imeActive) return;
        imeActive = false;
        try {
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && edit.getWindowToken() != null) imm.hideSoftInputFromWindow(edit.getWindowToken(), 0);
        } catch (Throwable ignored) {}
        edit.clearFocus();
        if (restoreFocus) { column = COL_KB; keyIndex = KEY_IME; }
        if (built) { renderFocus(); renderInput(); }
    }
}
