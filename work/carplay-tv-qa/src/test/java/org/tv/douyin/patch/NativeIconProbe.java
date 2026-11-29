package org.tv.douyin.patch;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import java.io.File;

/**
 * Lets design previews draw the HUD rail with the native app's own drawables, read from the locally
 * prepared tree (work/carplay-tv-patch, never committed). Without that tree nothing changes and the
 * HUD's icon-font stand-ins are drawn.
 */
public final class NativeIconProbe {
    private static FullscreenHud.IconSource saved;
    private NativeIconProbe() {}

    public static boolean useLocalTree(String res) {
        final File dir = new File(res, "drawable-xxhdpi");
        if (!new File(dir, FullscreenHud.NATIVE_LIKE + ".webp").isFile()) return false;
        if (saved == null) saved = FullscreenHud.icons;
        FullscreenHud.icons = (c, name) -> {
            File file = new File(dir, name + ".webp");
            Bitmap bitmap = file.isFile() ? BitmapFactory.decodeFile(file.getPath()) : null;
            return bitmap == null ? null : new BitmapDrawable(c.getResources(), bitmap);
        };
        return true;
    }

    public static void reset() { if (saved != null) { FullscreenHud.icons = saved; saved = null; } }

    /** Native drawable names the rail asks for; "更多" (share) is not among them. */
    public static String[] railNames() {
        return new String[]{FullscreenHud.NATIVE_LIKE, FullscreenHud.NATIVE_LIKED, FullscreenHud.NATIVE_COMMENT,
                FullscreenHud.NATIVE_FAVORITE, FullscreenHud.NATIVE_FAVORITED, FullscreenHud.NATIVE_DISC};
    }
}
