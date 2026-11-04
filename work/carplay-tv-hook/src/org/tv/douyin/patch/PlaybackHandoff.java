package org.tv.douyin.patch;

import java.util.Objects;
import java.util.IdentityHashMap;
import java.util.ArrayList;

/**
 * Backend-independent two-player handoff. NOT installed in TvControls until a native adapter
 * proves independent decoder/Surface ownership. All calls, including callbacks and tick(),
 * belong on the creating thread. Adapters must post callbacks, never call back inline.
 * Neither cache completion nor a player's READY state is accepted as frame evidence.
 */
public final class PlaybackHandoff {
    public enum Result { COMMITTED, WAITING, FALLBACK, FATAL, IGNORED }
    public enum Failure { UNSUPPORTED, TIMEOUT, BACKEND, RESOURCE_LIMIT, SURFACE_LOST, RELEASE_FAILED, CANCEL_FAILED, OWNERSHIP }
    public enum State { EMPTY, ACTIVE, WARMING, READY, WAITING, PRESENTING, CLOSED, FALLBACK, FATAL }
    public interface Clock { long nowMs(); }

    /** revision changes for account, feed, quality, source or permission changes. No URL in keys. */
    public static final class Item {
        public final String id, representation;
        public final long revision;
        public Item(String id, String representation, long revision) {
            this.id = Objects.requireNonNull(id);
            this.representation = Objects.requireNonNull(representation);
            this.revision = revision;
            if (id.isEmpty() || representation.isEmpty()) throw new IllegalArgumentException("empty identity");
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Item)) return false;
            Item item = (Item) other;
            return revision == item.revision && id.equals(item.id) && representation.equals(item.representation);
        }
        @Override public int hashCode() { return Objects.hash(id, representation, revision); }
    }

    /** Opaque instance token; a recycled item/Surface cannot reuse an old callback. */
    public static final class Ticket {
        public final Item item;
        private Ticket(Item item) { this.item = item; }
    }

    public interface Player {
        /** Stable output identity for this ticket. Rebinding requires discarding this player. */
        Object output();
        /** Silent prepare, no audio focus, history, auto-advance or current-item mutation.
         * Decode to the initial frame and hold there; do NOT silently play the clip forward. */
        void prepare();
        /** Revalidate live output + retained frame + bounded start position at commit time. */
        boolean retainsFrame(long frameNumber);
        /** Synchronous acknowledgement: paused and inaudible, cannot request audio focus. */
        void quiesce();
        /** Start/resume or remain paused. Does not itself acquire focus or unmute audio. */
        void setPlaying(boolean playing);
        /** Synchronous terminal stop, silent, release decoder and output. Must be idempotent. */
        void release();
    }

    public interface Factory {
        /** Must be false unless backend isolation AND this format/device concurrency are supported.
         * Rechecked at commit: reject changed permissions/revisions or lost device capability. */
        boolean supports(Item current, Item next);
        /** Opens an independent, initially silent slot. Must not allocate on rejection. */
        Player open(Item item, Ticket ticket);
    }

    public interface Host {
        /** Acknowledge that no slot can produce audible output. Coordinator owns audio focus. */
        void revokeAudio();
        /** One UI transaction: actual video surface, background (null = neutral), metadata and
         * foreground native event target. Do not synthesize history for the prewarmed frame. */
        void present(Ticket ticket, Player player, Object background);
        /** The only point that may unmute/acquire focus, after presentation is committed. */
        void grantAudio(Ticket ticket, Player player);
        /** Called only after both managed slots were successfully stopped/released. */
        void fallback(Item target, boolean playing, Failure reason);
        /** Ownership uncertain: do not start another player. Host must resolve/tear down session. */
        void fatal(Failure reason);
    }

    /** Optional asynchronous UI presentation. Audio/stop/release still require synchronous ACKs.
     * Implementations must not merely post work from Host.present and return as if committed. */
    public interface AsyncHost extends Host {
        /** Enqueue a scene transaction; check receipt.isLive immediately before applying it.
         * Post scenePresented(receipt, success) only after the real UI commit completes. */
        void presentAsync(Receipt receipt, Ticket ticket, Player player, Object background);
        /** Synchronous UI-owner-thread fence: cancel queued work and restore the old scene.
         * Return true ONLY if no late work can alter the scene and restoration is complete.
         * No frame recycling/releasing here; the coordinator still owns both players. */
        boolean cancelPresentation(Receipt receipt, Ticket previous, Player player);
    }

    public static final class Receipt {
        private volatile boolean live = true;
        private Receipt() {}
        public boolean isLive() { return live; }
    }

    private static final class Slot {
        final Ticket ticket;
        final Player player;
        final Object output;
        long frame = -1, presented = -1;
        Object background;
        Slot(Ticket ticket, Player player) {
            this.ticket = ticket; this.player = player; this.output = player.output();
        }
        boolean evidenced() { return frame >= 0 && frame == presented && output != null; }
    }

    private final Thread owner = Thread.currentThread();
    private final Factory factory;
    private final Host host;
    private final Clock clock;
    private final long waitMs, maxStartPositionMs;
    private Slot active, warm;
    private Ticket requested;
    private long deadline;
    private long warmDeadline;
    private Receipt presenting;
    private long presentationDeadline;
    private State terminal = State.CLOSED;
    private Failure lastFailure;
    private final IdentityHashMap<Player, Boolean> unreleased = new IdentityHashMap<>();
    private boolean playing, closed, disabled, portCall;
    private boolean audioAllowed = true;

    public PlaybackHandoff(Factory factory, Host host, Clock clock, long waitMs, long maxStartPositionMs) {
        if (waitMs < 0 || waitMs > 5000 || maxStartPositionMs < 0 || maxStartPositionMs > 1000)
            throw new IllegalArgumentException("invalid bounds");
        this.factory = Objects.requireNonNull(factory); this.host = Objects.requireNonNull(host);
        this.clock = Objects.requireNonNull(clock); this.waitMs = waitMs;
        this.maxStartPositionMs = maxStartPositionMs;
    }

    /** Adopt the already-current native player. Ownership transfers until close/fallback.
     * Host must already own its audio and callbacks; the coordinator must not create another current.
     * On failure ownership remains with caller, which must clean up the supplied player. */
    public Ticket adopt(Item item, Player player, boolean playing) {
        check();
        if (closed || disabled || active != null) throw new IllegalStateException("session not empty");
        Ticket ticket = new Ticket(Objects.requireNonNull(item));
        try {
            portCall = true;
            Slot slot = new Slot(ticket, Objects.requireNonNull(player));
            if (slot.output == null) throw new IllegalArgumentException("missing foreground output");
            active = slot; this.playing = playing; return ticket;
        } finally { portCall = false; }
    }

    /** Direction prediction only. A reversed/new target invalidates earlier preparation callbacks. */
    public Ticket prewarm(Item item) {
        check(); Objects.requireNonNull(item);
        if (closed || disabled || active == null || active.ticket.item.equals(item)) return null;
        if (warm != null && warm.ticket.item.equals(item)) return warm.ticket;
        if (requested != null) return null; // prediction cannot override an explicit user intent
        if (!dropWarm()) { fail(item, Failure.RELEASE_FAILED, true); return null; }
        Player opened = null;
        boolean shared = false;
        try {
            portCall = true;
            if (!factory.supports(active.ticket.item, item)) return null;
            Ticket ticket = new Ticket(item);
            opened = Objects.requireNonNull(factory.open(item, ticket));
            if (opened == active.player) {
                opened = null; shared = true;
                throw new IllegalStateException("factory returned foreground player");
            }
            warm = new Slot(ticket, opened);
            opened = null; // slot now owns cleanup, including prepare failures
            warmDeadline = clock.nowMs() + 5000;
            if (warm.output == null) throw new IllegalStateException("missing independent output");
            if (warm.output == active.output || warm.player == active.player) {
                shared = true;
                throw new IllegalStateException("shared native player/output");
            }
            warm.player.prepare();
            return ticket;
        } catch (RuntimeException failure) {
            boolean released = dropWarm();
            if (opened != null) released &= releasePlayer(opened);
            disabled = true;
            // Speculative work must never navigate away from the video the user is watching.
            if (!released || shared) fail(active.ticket.item, shared ? Failure.OWNERSHIP : Failure.RELEASE_FAILED, true);
            return null;
        } finally { portCall = false; }
    }

    /** One explicit navigation request; not called for held-key repeats. Newest target wins. */
    public Result request(Item item) {
        check(); Objects.requireNonNull(item);
        if (closed || active == null) return Result.IGNORED;
        if (active.ticket.item.equals(item)) { cancelRequest(); return closed ? terminalResult() : Result.IGNORED; }
        if (requested != null && !requested.item.equals(item)) cancelRequest();
        if (closed) return terminalResult();
        Ticket ticket = prewarm(item);
        if (closed) return terminalResult();
        if (ticket == null) { fail(item, Failure.UNSUPPORTED, false); return terminalResult(); }
        if (requested != ticket) { requested = ticket; deadline = clock.nowMs() + waitMs; }
        // Repeated requests never extend a slow preparation forever.
        return advance();
    }

    /** Actual decoder-rendered frame only, associated with exact ticket AND output generation. */
    public void rendered(Ticket ticket, Object output, long frameNumber, long positionMs) {
        check();
        if (!matches(ticket, output) || frameNumber < 0 || frameNumber < warm.frame) return;
        if (positionMs < 0 || positionMs > maxStartPositionMs) {
            unavailable(ticket, Failure.BACKEND); return;
        }
        warm.frame = frameNumber;
        advance();
    }

    /** Independent output/presentation evidence for the SAME frame, not STATE_READY or size change.
     * Adapter must establish this from its real output path; PixelCopy success alone is insufficient. */
    public void presented(Ticket ticket, Object output, long frameNumber) {
        check();
        if (!matches(ticket, output) || frameNumber < 0 || frameNumber < warm.presented) return;
        warm.presented = frameNumber;
        advance();
    }

    /** Background work completes before commit or is ignored. Never delay video for background. */
    public void background(Ticket ticket, Object value) {
        check(); if (warm != null && warm.ticket == ticket) warm.background = value;
    }

    /** Host schedules this even without input while a warm slot/request exists (e.g. every 50ms). */
    public void tick() {
        check(); advance();
        if (!closed && requested == null && warm != null && !warm.evidenced() && clock.nowMs() >= warmDeadline)
            invalidateWarm();
    }
    public void cancelRequest() {
        check(); requested = null;
        if (presenting == null) return;
        if (!abortPresentation()) { fail(active.ticket.item, Failure.CANCEL_FAILED, true); return; }
        try {
            portCall = true; active.player.setPlaying(effectivePlaying());
            if (effectivePlaying()) host.grantAudio(active.ticket, active.player);
        } catch (RuntimeException failure) { fail(active.ticket.item, Failure.BACKEND, false); }
        finally { portCall = false; }
    }
    /** Forward playing/paused only to the foreground; prewarm remains held and inaudible. */
    public void setPlaying(boolean value) {
        check(); if (closed || active == null) return;
        playing = value;
        applyPlayback();
    }
    /** Host forwards transient audio-focus loss/gain separately from the user's pause preference.
     * Loss pauses playback; a late scene ACK cannot unmute it. This does not request system focus. */
    public void setAudioAllowed(boolean value) {
        check(); if (closed || active == null) return;
        audioAllowed = value;
        applyPlayback();
    }
    private boolean effectivePlaying() { return playing && audioAllowed; }
    private void applyPlayback() {
        if (presenting != null) return; // apply latest preference after commit or confirmed cancellation
        try {
            portCall = true; host.revokeAudio(); active.player.setPlaying(effectivePlaying());
            if (effectivePlaying()) host.grantAudio(active.ticket, active.player);
        } catch (RuntimeException failure) { fail(active.ticket.item, Failure.BACKEND, false); }
        finally { portCall = false; }
    }

    /** Scene/account/quality change, seek, or modal entry invalidates all pending warm evidence. */
    public void invalidateWarm() {
        check(); cancelRequest();
        if (!dropWarm()) fail(active == null ? null : active.ticket.item, Failure.RELEASE_FAILED, true);
    }

    public boolean ownsForeground(Ticket ticket) { check(); return !closed && presenting == null && active != null && active.ticket == ticket; }

    /** Content-free diagnostics: no IDs, URLs, titles or exception text. */
    public State state() {
        check();
        if (closed) return terminal;
        if (presenting != null) return State.PRESENTING;
        if (requested != null) return State.WAITING;
        if (warm != null) return warm.evidenced() ? State.READY : State.WARMING;
        return active == null ? State.EMPTY : State.ACTIVE;
    }
    public Failure lastFailure() { check(); return lastFailure; }
    public int pendingReleaseCount() { check(); return unreleased.size(); }

    /** Explicit best-effort retry after fatal cleanup. Never reopens the session or starts fallback.
     * Return value is remaining player handles, NOT proof that scene/audio cancellation succeeded. */
    public int retryReleases() {
        check();
        if (!closed) throw new IllegalStateException("cleanup retry requires terminal session");
        try {
            portCall = true;
            try { host.revokeAudio(); } catch (RuntimeException failure) { /* terminal remains unchanged */ }
            for (Player player : new ArrayList<>(unreleased.keySet())) releasePlayer(player);
            return unreleased.size();
        } finally { portCall = false; }
    }

    public void unavailable(Ticket ticket, Failure reason) {
        check();
        if (closed || ticket == null) return;
        if (presenting != null && (active.ticket == ticket || warm.ticket == ticket)) {
            fail(requested.item, reason, false); return;
        }
        if (warm != null && warm.ticket == ticket) {
            Item target = ticket.item; boolean waiting = requested == ticket;
            requested = null;
            if (!dropWarm()) { fail(target, Failure.RELEASE_FAILED, true); return; }
            if (reason == Failure.RESOURCE_LIMIT) disabled = true;
            if (waiting) fail(target, reason, false);
        } else if (active != null && active.ticket == ticket) fail(ticket.item, reason, false);
    }

    /** Pause/background/destroy: host can re-adopt a fresh session on resume, no stale reuse. */
    /**
     * The user has landed on {@code item} but its warm player has no evidenced frame yet. Rather
     * than keep the old video playing behind the new page and, on timeout, stop everything and
     * start over, the caller takes that in-flight warm player (and owns it from now on: it starts as
     * soon as it has a frame), the foreground is stopped and this session closes as FALLBACK. Null
     * when there is no live warm player for {@code item} or a presentation is in flight.
     */
    public Player takeWarm(Item item) {
        check(); Objects.requireNonNull(item);
        if (closed || warm == null || !warm.ticket.item.equals(item) || presenting != null) return null;
        Slot kept = warm; warm = null;
        closed = true; requested = null; terminal = State.FALLBACK;
        boolean previous = portCall; portCall = true;
        boolean stopped = true;
        try {
            try { host.revokeAudio(); } catch (RuntimeException failure) { stopped = false; }
            Slot slot = active; active = null;
            if (slot != null) stopped &= releasePlayer(slot.player);
        } finally { portCall = previous; }
        if (!stopped || !unreleased.isEmpty()) {
            // The old decoder may still hold the hardware: give the kept one back and report it.
            warm = null; releasePlayer(kept.player); notifyFatal(Failure.RELEASE_FAILED); return null;
        }
        return kept.player;
    }

    public void close() {
        check(); if (closed) return;
        closed = true; requested = null;
        boolean aborted = abortPresentation(), stopped = stopAll();
        if (!aborted || !stopped) notifyFatal(!aborted ? Failure.CANCEL_FAILED : Failure.RELEASE_FAILED);
    }

    private boolean matches(Ticket ticket, Object output) {
        return !closed && warm != null && warm.ticket == ticket && warm.output == output;
    }
    private Result advance() {
        if (closed || requested == null || warm == null || warm.ticket != requested) return Result.IGNORED;
        Item target = requested.item;
        if (presenting != null) {
            if (clock.nowMs() >= presentationDeadline) { fail(target, Failure.TIMEOUT, false); return terminalResult(); }
            return Result.WAITING;
        }
        try {
            portCall = true;
            if (warm.evidenced() && warm.player.retainsFrame(warm.frame)) {
                if (!factory.supports(active.ticket.item, target)) {
                    fail(target, Failure.UNSUPPORTED, false); return terminalResult();
                }
                Slot old = active, next = warm;
                host.revokeAudio(); old.player.quiesce();
                if (host instanceof AsyncHost) {
                    presenting = new Receipt(); presentationDeadline = clock.nowMs() + 1000;
                    ((AsyncHost) host).presentAsync(presenting, next.ticket, next.player, next.background);
                    return Result.WAITING;
                }
                host.present(next.ticket, next.player, next.background);
                finishCommit();
                return Result.COMMITTED;
            }
            if (clock.nowMs() >= deadline) { fail(target, Failure.TIMEOUT, false); return terminalResult(); }
            return Result.WAITING;
        } catch (RuntimeException failure) { fail(target, Failure.BACKEND, false); return terminalResult(); }
        finally { portCall = false; }
    }

    /** Scene commit ACK, distinct from the decoded-frame/output evidence used for prewarming. */
    public void scenePresented(Receipt receipt, boolean success) {
        check();
        if (closed || receipt == null || presenting != receipt || !receipt.live) return;
        if (!success || clock.nowMs() >= presentationDeadline) {
            fail(requested.item, success ? Failure.TIMEOUT : Failure.BACKEND, false); return;
        }
        try {
            portCall = true;
            if (!warm.evidenced() || !warm.player.retainsFrame(warm.frame)) {
                fail(requested.item, Failure.SURFACE_LOST, false); return;
            }
            if (!factory.supports(active.ticket.item, warm.ticket.item)) {
                fail(requested.item, Failure.UNSUPPORTED, false); return;
            }
            // ACK fences all scene work; no future UI callback can alter it for this receipt.
            receipt.live = false; presenting = null;
            finishCommit();
        } catch (RuntimeException failure) { fail(requested.item, Failure.BACKEND, false); }
        finally { portCall = false; }
    }
    private void finishCommit() {
        Slot old = active, next = warm;
        // Release may abandon native audio focus; do it BEFORE granting the next owner.
        if (!releasePlayer(old.player)) throw new IllegalStateException("old player release failed");
        next.player.setPlaying(effectivePlaying());
        if (effectivePlaying()) host.grantAudio(next.ticket, next.player);
        active = next; warm = null; requested = null;
    }
    private boolean abortPresentation() {
        Receipt receipt = presenting; presenting = null;
        if (receipt == null) return true;
        receipt.live = false; // adapter must check this before applying queued scene work
        boolean previous = portCall; portCall = true;
        try { return ((AsyncHost) host).cancelPresentation(receipt, active.ticket, active.player); }
        catch (RuntimeException failure) { return false; }
        finally { portCall = previous; }
    }
    private boolean dropWarm() {
        Slot slot = warm; warm = null;
        if (slot == null) return true;
        boolean previous = portCall; portCall = true;
        try { return releasePlayer(slot.player); }
        finally { portCall = previous; }
    }
    private boolean releasePlayer(Player player) {
        try { player.release(); unreleased.remove(player); return true; }
        catch (RuntimeException failure) { unreleased.put(player, Boolean.TRUE); return false; }
    }
    private boolean stopAll() {
        boolean previous = portCall; portCall = true; boolean stopped = true;
        try {
            try { host.revokeAudio(); } catch (RuntimeException failure) { stopped = false; }
            stopped &= dropWarm();
            Slot slot = active; active = null;
            if (slot != null) stopped &= releasePlayer(slot.player);
            stopped &= unreleased.isEmpty();
            return stopped;
        } finally { portCall = previous; }
    }
    private void fail(Item target, Failure reason, boolean ownershipUncertain) {
        if (closed) return;
        closed = true; disabled = true; requested = null; lastFailure = reason;
        boolean aborted = abortPresentation(), stopped = stopAll();
        boolean previous = portCall; portCall = true;
        try {
            if (!aborted) notifyFatal(Failure.CANCEL_FAILED);
            else if (!stopped || ownershipUncertain || target == null)
                notifyFatal(ownershipUncertain ? reason : Failure.RELEASE_FAILED);
            else try { terminal = State.FALLBACK; host.fallback(target, effectivePlaying(), reason); }
                 catch (RuntimeException failure) { notifyFatal(Failure.BACKEND); }
        } finally { portCall = previous; }
    }
    private Result terminalResult() { return terminal == State.FATAL ? Result.FATAL : Result.FALLBACK; }
    private void notifyFatal(Failure reason) {
        terminal = State.FATAL; lastFailure = reason;
        boolean previous = portCall; portCall = true;
        try { host.fatal(reason); } catch (RuntimeException ignored) { /* terminal */ }
        finally { portCall = previous; }
    }
    private void check() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("wrong owner thread");
        if (portCall) throw new IllegalStateException("adapter must enqueue callbacks");
    }
}
