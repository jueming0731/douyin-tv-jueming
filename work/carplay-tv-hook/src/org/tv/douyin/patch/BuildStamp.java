package org.tv.douyin.patch;

/**
 * Build identity shown in 设置 → 关于 (every build shares one versionName). This checked-in copy is
 * empty; build-offline.sh compiles a generated one ("commit MM-dd HH:mm") in its place.
 */
public final class BuildStamp {
    private BuildStamp() {}
    public static final String ID = "";
}
