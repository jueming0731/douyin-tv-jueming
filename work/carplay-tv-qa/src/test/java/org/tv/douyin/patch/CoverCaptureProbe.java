package org.tv.douyin.patch;

/** Test access to the package-private cover capture. */
public final class CoverCaptureProbe {
    private CoverCaptureProbe() {}
    public static android.graphics.Bitmap capture(android.widget.ImageView image, int w, int h) {
        return CoverBackdrop.capture(image, w, h, w > 64 ? android.graphics.Bitmap.Config.RGB_565 : android.graphics.Bitmap.Config.ARGB_8888);
    }
}
