# tv6.3 decoder ownership, first frame and page metadata preparation

This change uses the previously decoded APK and local fixtures. No television
actions, live network probes or runtime performance claims were made here.

## Confirmed static mismatch

`q0/e/o.f()` delegates to `PlayerSelector l1.getPlayer()`. Its factory constructs
`AsyncPlayer q0/h/d`, whose public `a` field owns the real Exo `q0/h/f` or TT
`q0/h/h`. The Exo listener's `g` and TT listener's `b` point to those inner players.
Comparing either listener owner directly to `o.f()` therefore rejected valid
size notifications. NativePreload used the same incorrect outer-class check.
The tv6.2 captured log had no `decoded=` lines and the HUD showed unknown pixels;
those observations are consistent with this proven static mismatch, but are not
evidence of the cause of the cover-to-video flash.

The helper now unwraps only the exact shipped `q0/h/d.a` relationship. An unrelated
object with an `a` field is not unwrapped. Native prepare hooks supply their actual
inner owner. Released owners and a different current native video are rejected.
Exo prefix admission uses the same helper; TT retains its original native cache.

## A rendered frame is separate from dimensions

The original Exo `f$d.onRenderedFirstFrame()` and TT `i.onRenderStart()` now have
independent hooks. Native first-frame dispatch is retained. Size notifications
only update measured dimensions. Ready state, history and a pending user pause
are completed after an actual rendered-frame callback, once per playback session,
with current native owner/video/session checks again on the main thread. Queued
completion from a previous session cannot ready a newer session.

Exo can deduplicate equal consecutive sizes in
`MediaCodecVideoRenderer.maybeNotifyVideoSizeChanged()`. At the genuine first frame,
the hook therefore reads the inner Exo `getVideoSize()` or TT width/height getters.
It never invokes AsyncPlayer's position/duration getters from its own handler
thread, since those getters post work back to that thread and wait up to 500 ms.
Failure to read a size does not invalidate a genuine rendered-frame event.

Telemetry is `firstFrame=true session=<n> startupMs=<n>`. `startupMs` measures the
native inner-player prepare hook to its genuine first-frame callback using a
monotonic nanosecond clock. It is not remote-button-to-screen latency. No video ID,
URL, title, account data or credentials are logged.

## Every fetched page, bounded network work

Before an original background fetch publishes a page, every valid unrestricted
video's existing source metadata is classified against the selected resolution
and device codec support. This pass sends no HTTP, commits no native source Atomic,
does not mutate/reorder/filter the incoming page, and does not report a future
source as already selected or decoded. The result cache has weak keys and at most
128 entries. It is keyed by resolution choice. Exact original 720/1080 candidates
can avoid the supplemental start gate without codec enumeration on the key path.

The pass is skipped on the main thread. Other feed types use
`prepareRelatedFeed`, which never waits on the initial 1500 ms gate; their native
request arguments and response identity remain unchanged. Recommendation's
existing bounded first-page behavior remains separate.

Supplemental HTTP still uses one worker and prioritizes current plus next two
original videos. The Exo media cache still preloads only the nearest next video's
bounded 2 MiB prefix with a 64 KiB transfer buffer. Preparing all metadata does
not launch full-page downloads or unbounded HTTP concurrency. Original status,
permission and nonpublic outcomes remain authoritative.

## Local verification coverage to run during integration

The resolver fixture now models the real AsyncPlayer layer, both decoder types,
equal-size first frames, stale queued sessions, released owners, duplicate surface
notifications, and a blocking-getter trap. Page tests cover full metadata
classification, unchanged native Atomic/order, restricted entries, main-thread
skip, no extra wait for related feeds, and the unchanged three-item HTTP window.
Static hook checks verify native first-frame dispatch and exact ownership fields.
Root integration owns compilation/test execution and later user-authorized TV
measurement; this note does not claim those future checks have passed.
