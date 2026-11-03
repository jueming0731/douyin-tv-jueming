# tv6.7 Android component verification

1920x1080 / 240dpi / D-pad. Production PlayerBar, TransitionPolicy, PlaybackLayout, AuthorContent and ModalNavigation are compiled directly, with hashes in build-report.json. Uses real Android MediaPlayer, TextureView/SurfaceView, local authored media and local author/list/detail fixtures. ProfileActions and QualityPolicy are explicitly fixtures; no actual online 2K/4K stream or author API is exercised. This is not the complete ARM32 car APK or TCL hardware performance acceptance.

run-quality-runtime.py checks the five quality choices and real measured geometry. The first two exploratory runs failed because input preceded readiness and the system accessibility dump omitted custom overlay cells; those raw artifacts are preserved. The final runner waits for a first drawn frame and samples actual View rectangles through its fixture Activity, alongside screenshots.

run-author-runtime.py checks the explicit author action, native-style works focus, click, return, scrolling and return to the original player. run-transition-runtime.py checks the cover against actual draw/output replacement/destruction. No ADB operation targets anything except emulator-5554.
