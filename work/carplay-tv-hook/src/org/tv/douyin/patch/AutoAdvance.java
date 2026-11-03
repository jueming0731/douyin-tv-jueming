package org.tv.douyin.patch;

import android.content.Context;
import java.lang.reflect.InvocationTargetException;

/** A UI binding to the car app's real persisted auto-next setting and completion pipeline. */
public final class AutoAdvance {
    private static final String MANAGER = "com.ss.android.ugc.aweme.carplay.autoplay.AutoPlayManager";
    private static volatile boolean interactionBlocked;
    private AutoAdvance() {}
    public static void setInteractionBlocked(boolean blocked) { interactionBlocked = blocked; }
    public static boolean isInteractionBlocked() { return interactionBlocked; }

    public static void initialize(Context context) { manager(); }

    /** Reads only the original enable/disable bit; temporary comment/seek/background blockers stay separate. */
    public static boolean isEnabled(Context context) {
        try { return Boolean.TRUE.equals(manager().getMethod("b").invoke(null)); }
        catch (ReflectiveOperationException error) { throw failure(error); }
    }

    public static boolean isEnabled() { return isEnabled(null); }

    /** Native c/d preserve all other state bits and save autoPlayToken in the original preference cache. */
    public static void setEnabled(Context context, boolean enabled) {
        try {
            Class<?> manager = manager();
            manager.getMethod(enabled ? "c" : "d").invoke(null);
            boolean actual = Boolean.TRUE.equals(manager.getMethod("b").invoke(null));
            if (actual != enabled) throw new IllegalStateException("自动连播设置未生效");
        } catch (ReflectiveOperationException error) { throw failure(error); }
    }

    /** Useful for status, not the setting switch: native runtime blockers still control actual advancement. */
    public static boolean allowedForCurrentScene() {
        if (interactionBlocked) return false;
        try {
            Class<?> player = Class.forName("f.b.a.a.a.q0.e.o");
            Object scene = player.getField("d").get(null);
            return scene instanceof String && Boolean.TRUE.equals(manager().getMethod("h", String.class).invoke(null, scene));
        } catch (ReflectiveOperationException error) { return false; }
    }

    private static Class<?> manager() {
        try { return Class.forName(MANAGER); }
        catch (ClassNotFoundException error) { throw new IllegalStateException("原版自动连播入口不可用", error); }
    }

    private static IllegalStateException failure(ReflectiveOperationException error) {
        Throwable cause = error instanceof InvocationTargetException ? ((InvocationTargetException) error).getCause() : error;
        return new IllegalStateException("无法更新自动连播设置", cause);
    }
}
