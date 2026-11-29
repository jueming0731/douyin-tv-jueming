package org.tv.douyin.patch;

import android.app.Activity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 短剧 episodes in the original ImmersiveVideoActivity, through its own view model (verified in
 * work/carplay-tv-patch smali): the activity's fragment f.b.a.a.a.g.a.s.a (ImmersiveVideoFragment)
 * → public final sc() panel f.b.a.a.a.g.a.s.b (ImmersiveVideoFragmentPanel) → public final D0()
 * view model f.b.a.a.a.g.a.f (ImmersiveViewModel) → public final field d (StateFlow ya.a.i2.k0) whose
 * value is PageState f.b.a.a.a.g.b.d with getEpisodeMetaList() (EpisodeMetaInfoStructNew
 * f.b.a.a.a.g.d.i.g: getSeq(), getTitle(), getEpisodeId()) and getCurrentEpisodeItem() (getSeq(),
 * getEpisodeId()). Switching an episode is the view model's own W5(meta) — the very call the native
 * "next episode" (panel x0) makes — so locks, history and playback stay native. The episode pager
 * holds the current episode, so ↑↓ switch episodes here instead of paging. Main thread.
 */
public final class TheaterEpisodes {
    public static final int SWITCHED = 0, FIRST = 1, LAST = 2, UNAVAILABLE = 3;
    private static final String FRAGMENT = "f.b.a.a.a.g.a.s.a", META = "f.b.a.a.a.g.d.i.g", FLOW = "ya.a.i2.k0";

    private TheaterEpisodes() {}

    public static final class Episode {
        public final Object meta;
        public final int seq;
        public final String title;
        public final boolean current;
        Episode(Object meta, int seq, String title, boolean current) { this.meta = meta; this.seq = seq; this.title = title; this.current = current; }
        /** "第 3 集", plus the native title when it says more than the number. */
        public String label() {
            String base = "第 " + seq + " 集";
            return title.isEmpty() || title.contains(String.valueOf(seq)) && title.length() <= 6 ? base : base + " · " + title;
        }
    }

    /** All episodes of the album in native order, the playing one marked; empty when unavailable. */
    public static List<Episode> episodes(Activity activity) {
        try {
            Object state = state(viewModel(activity));
            if (state == null) return Collections.emptyList();
            Object list = state.getClass().getMethod("getEpisodeMetaList").invoke(state);
            if (!(list instanceof List)) return Collections.emptyList();
            Object item = state.getClass().getMethod("getCurrentEpisodeItem").invoke(state);
            String currentId = item == null ? "" : text(item.getClass().getMethod("getEpisodeId").invoke(item));
            Object currentSeq = item == null ? null : item.getClass().getMethod("getSeq").invoke(item);
            ArrayList<Episode> out = new ArrayList<>();
            for (Object meta : new ArrayList<>((List<?>) list)) {
                if (meta == null || !meta.getClass().getName().equals(META)) continue;
                int seq = ((Number) meta.getClass().getMethod("getSeq").invoke(meta)).intValue();
                String id = text(meta.getClass().getMethod("getEpisodeId").invoke(meta));
                boolean current = !currentId.isEmpty() ? currentId.equals(id) : currentSeq instanceof Number && ((Number) currentSeq).intValue() == seq;
                out.add(new Episode(meta, seq, text(meta.getClass().getMethod("getTitle").invoke(meta)).trim(), current));
            }
            return out;
        } catch (Throwable unavailable) { return Collections.emptyList(); }
    }

    /** Previous (−1) / next (+1) episode through the native W5. */
    public static int step(Activity activity, int delta) {
        List<Episode> all = episodes(activity);
        int at = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).current) { at = i; break; }
        if (at < 0) return UNAVAILABLE;
        int target = at + delta;
        if (target < 0) return FIRST;
        if (target >= all.size()) return LAST;
        return play(activity, all.get(target)) ? SWITCHED : UNAVAILABLE;
    }

    /** Plays {@code episode} through the native view model; false when it cannot be reached. */
    public static boolean play(Activity activity, Episode episode) {
        try {
            Object vm = viewModel(activity);
            if (vm == null || episode == null) return false;
            vm.getClass().getMethod("W5", Class.forName(META)).invoke(vm, episode.meta);
            return true;
        } catch (Throwable unavailable) { return false; }
    }

    private static Object viewModel(Activity activity) throws Exception {
        if (activity == null || !TvActivities.isTheater(activity)) return null;
        Object manager = activity.getClass().getMethod("getSupportFragmentManager").invoke(activity);
        Object fragments = manager == null ? null : manager.getClass().getMethod("P").invoke(manager);
        if (!(fragments instanceof List)) return null;
        for (Object f : (List<?>) fragments) {
            if (f == null || !f.getClass().getName().equals(FRAGMENT)) continue;
            Object panel = f.getClass().getMethod("sc").invoke(f);
            return panel == null ? null : panel.getClass().getMethod("D0").invoke(panel);
        }
        return null;
    }

    private static Object state(Object vm) throws Exception {
        if (vm == null) return null;
        Object flow = vm.getClass().getField("d").get(vm);
        return flow == null ? null : Class.forName(FLOW).getMethod("getValue").invoke(flow);
    }

    private static String text(Object v) { return v instanceof CharSequence ? v.toString() : ""; }
}
