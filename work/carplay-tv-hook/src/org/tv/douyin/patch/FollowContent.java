package org.tv.douyin.patch;

/**
 * Smali facade only. The follow skylight patch in {@code f.b.a.a.a.d.i.f} (o()V and p(Z)V, markers
 * TV_FOLLOW_CONTENT_RESTORE) calls {@link #onNativeCollapsed(Object)} after the native rail collapsed.
 * The legacy explicit rail-focus mode it used to re-apply is gone in v5: the 关注 avatar strip is drawn
 * by {@link FullscreenHud} and the followed live rooms are read through {@link FollowActions}, so
 * there is nothing to re-apply. The descriptor {@code (Ljava/lang/Object;)V} must stay public static.
 */
public final class FollowContent {
    private FollowContent() {}

    /** Native collapse finished; intentionally a no-op in v5 (the rail stays collapsed and unfocusable). */
    public static void onNativeCollapsed(Object component) {}
}
