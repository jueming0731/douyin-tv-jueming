# Native car version preloading and supplemental start gate audit — 2026-11-02

Scope: static inspection of the already decoded car APK and current patch source.
No television actions, new network probes, throughput measurements or decoder benchmarks.
All native paths below are relative to work/carplay-tv-patch/smali_classes4/.

Original implementation observed:
- f/b/a/a/a/d/n/p0.smali:293 builds FullScreenFeedPreloadController from the real
  ViewPager2, adapter Aweme list and original preload strategies. Lifecycle calls
  start/shutdown; our TV pager still invokes the native smooth-scroll callback path.
- q0/l/f/c.smali:42-59 default provider supplies engine "new", maximum parallel
  count 3, prefix 0x80000 (512 KiB), idle 0x7d0 (2000 ms), disk 0x3200000 (50 MiB).
  Full prefix for these and remaining q0 paths is f/b/a/a/a/.
  q0/l/k/i$b.smali reads AwemeSettings.getVideoPreloadParams; actual TV remote
  overrides have not been read. Defaults are not proof of active runtime values.
- q0/l/d/i.smali:89,96,103 select PLAY_IDLE_PRELOAD_NEXT,
  PAUSED_PRELOAD_MORE and REPEAT_PLAY_PRELOAD under the "new" strategy.
- q0/l/i/m$a.smali:67,79 accepts an Auto transition into Playing, checks current
  item/task state, then line 219 uses current index + 1 and line 270 creates its
  original video preload task. q0/l/i/l.smali:153-177 waits configured idle then
  queues it. The paused path q0/l/i/i.smali:153-269 uses the same idle and scans
  from current + 1 up to current + 1 + configured max_parallel_num, bounded by list.
- g0/a/k/c$a.smali:6447-6465 j1 constructs the task via v1(video); v1 is the common
  source selector now hooked to QualityPolicy at line 8380. Task i1 uses the real
  selected address and native representation cache key d0. Thus the original
  preloader can already select the requested native 720/1080 representation.
- q0/l/l/b.smali builds Exo DataSpec at position 0 with task byte count and native
  key. q0/l/k/g.smali:35-73 obtains q0/e/y1/d's CacheDataSource and CacheWriter.cache.
  Playback q0/h/f.smali:378 uses the same custom representation key.
- q0/l/l/c.smali:89-153 uses TTVideoEngine.addTask with PreloaderVideoModelItem
  or PreloaderURLItem and the configured byte count. Exo cache must not be presented
  as TT cache. q0/l/g/e chooses the corresponding worker for the actual player type.

Observed additional latency in our patch's code, not an attribution from TV timings:
- MediaSourceResolver.beforePlay previously waited up to 1500 ms for supplemental
  metadata even if native preloading already selected an exact supported 720/1080
  source on the same original Video model. That extra gate can discard the latency
  benefit of the native media prefix. Cover fade is only 130 ms and follows first
  frame; these are separate phases, not evidence that decoder speed is the cause.
- Supplemental metadata uses one worker. Its prior priority rule retained an active
  lookahead query whenever it remained in the new three-item window, even if the
  newly selected foreground item lacked a source and sat behind that request.

Implemented in MediaSourceResolver only:
- A pure memory predicate accepts only same-model diagnostics produced by native
  source selection: selected or selected_primary, unchanged 720/1080 target, exact
  short edge. No codec enumeration, HTTP, model mutation or new decoder on key path.
- Such a fixed native target starts without the supplemental gate, avoids duplicate
  supplemental lookup, and permits next1 prefix caching while next2 metadata loads.
- MAX, changed target, missing exact tier, unsupported source, and expired merely
  supplemental diagnostics keep the normal bounded gate. Normal native permission,
  private/deleted status checks and visible fallback remain authoritative.
- Uncached foreground requests preempt obsolete/background metadata jobs and requeue
  still-wanted lookahead, rather than poisoning it with failure cooldown. A wanted
  response already in its local parse/capability pass is allowed to finish, avoiding
  an unnecessary duplicate network request. Completed media prefixes remain in the
  original SimpleCache; this change never clears or replaces that cache.
- Added safe waitedMs gate telemetry. No content IDs, titles, URLs, cookies or tokens.

Unchanged bounds: current plus next2 source window, source cache 16, native Exo next1
prefix up to 2 MiB, one 64 KiB transfer buffer, one low-priority prefix worker. No
late-source Stop/Play after a first frame, no extra network identity or cache pool.
Tests added: MediaSourceResolverTest exact-native, target/MAX/capability rejection,
foreground priority and early exact-prefix fixtures; NativePreloadSourceContractTest.
Final offline verification: 35 UI suites / 264 tests pass (zero failures/errors/skips);
quality/source/pipeline checks total 403 numbered assertions, including 158 resolver
checks, plus FeedModes and NO_COOKIES checks. Full production javac/D8 and independent
Follow/CommentDrawer/ExitConfirmation scripts pass. 1080p/720p native previews were
generated and navigation/menu reviewed. The tv6.2 APK was installed and its device
hash verified. Controlled TV start-to-first-frame timing remains unmeasured;
follow-up tv6.3 changes are tracked separately.
