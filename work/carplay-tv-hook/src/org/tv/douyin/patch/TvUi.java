package org.tv.douyin.patch;

import android.app.Activity;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * v5 UI contracts shared by every TV layer. TvControls is the only host: it owns the layer stack,
 * routes each remote key to the TOP layer first, blocks auto-advance while any layer is open and
 * keeps native views (pager, social controls) alive underneath. Layers never call each other.
 */
public final class TvUi {
    private TvUi() {}

    /** One screen layer (right panel, channel list, exit dialog, grid page, search, ...). */
    public interface Layer {
        /** The layer's root view; the host adds it to {@link Host#overlay()} on first open. */
        View view();
        /** Called after the view is attached and visible. Restore focus/state here. */
        void onOpen();
        /** Called before the view is hidden; cancel timers, release native sessions. */
        void onClose();
        /**
         * DOWN and UP events for the top layer. Return true to consume. The host already swallows
         * the paired UP of a DOWN that this layer consumed, so layers act on DOWN with repeatCount==0
         * (or on repeats for continuous lists). BACK/MENU handling belongs to the layer: call
         * {@link Host#close(Layer)} to leave.
         */
        boolean key(KeyEvent event);
        /** Periodic refresh (~4 Hz) while open: re-read native state, never fetch per tick. */
        default void tick() {}
        /** True when the video should shrink to the left (right-side panels). */
        default boolean shrinksVideo() { return false; }
        /** True for full-page layers (grid/search) that fully cover playback: playback pauses. */
        default boolean coversPlayback() { return false; }
    }

    /** What a layer may ask of the host. All calls on the main thread. */
    public interface Host {
        Activity activity();
        /** Full-window overlay above native content; layers are children of it. */
        FrameLayout overlay();
        /** android.R.id.content of the activity. */
        View root();
        /** Visible native short-video ViewPager2 (feed or detail), or null on non-feed pages. */
        View feedPager();
        /** Current video colour for sheet tints (TvStyle.DEFAULT_TINT when unknown). */
        int tint();
        Handler ui();
        /** v5 top hint pill (replaces every Toast). Short single line, auto-hides after ~2.5s. */
        void hint(String text);
        void open(Layer layer);
        void close(Layer layer);
        boolean isOpen(Layer layer);
        /** Open the right "this video" panel (also used by the channel list's 当前视频 item). */
        void openVideoPanel();
        /** Open the left channel list. */
        void openChannels();
        /** Open a full page layer by key: "search", "profile", "settings", "login". */
        void openPage(String key);
        /** Ask native login (QR) when an action needs an account; returns false if unavailable. */
        boolean requireLogin();
    }
}
