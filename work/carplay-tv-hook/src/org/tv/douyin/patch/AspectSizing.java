package org.tv.douyin.patch;

/** Integer geometry shared by the live layout hook and host-side boundary tests. */
public final class AspectSizing {
    private AspectSizing() {}

    public static int[] size(int sourceWidth, int sourceHeight, int width, int height, boolean crop) {
        if (sourceWidth <= 0 || sourceHeight <= 0 || width <= 0 || height <= 0) return new int[]{0, 0};
        double factor = crop
                ? Math.max((double) width / sourceWidth, (double) height / sourceHeight)
                : Math.min((double) width / sourceWidth, (double) height / sourceHeight);
        double desiredWidth = sourceWidth * factor;
        double desiredHeight = sourceHeight * factor;
        int resultWidth = crop ? (int) Math.ceil(desiredWidth - 0.0000001) : (int) Math.floor(desiredWidth + 0.0000001);
        int resultHeight = crop ? (int) Math.ceil(desiredHeight - 0.0000001) : (int) Math.floor(desiredHeight + 0.0000001);
        return new int[]{Math.max(1, resultWidth), Math.max(1, resultHeight)};
    }
}
