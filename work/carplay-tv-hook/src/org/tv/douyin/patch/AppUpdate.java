package org.tv.douyin.patch;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Main-thread update state. Network and APK validation run on one background worker. */
final class AppUpdate {
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final long HALF_HOUR = DAY / 48;

    private static AppUpdate instance;
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private boolean busy;
    private boolean downloaded;
    private long nextCheck;
    private ReleaseFeed available;
    private String status = "按确定检查";
    private boolean pendingNotice;

    static AppUpdate get(Context context) {
        if (instance == null) instance = new AppUpdate(context.getApplicationContext());
        return instance;
    }

    private AppUpdate(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("tv_app_update", Context.MODE_PRIVATE);
        if (prefs.contains("credential")) prefs.edit().remove("credential").apply();
    }

    static boolean supported(Context context) {
        return Build.VERSION.SDK_INT >= 23 && ReleaseFeed.PACKAGE.equals(context.getPackageName());
    }

    String label() {
        if (available != null && downloaded && !UpdateApkProvider.file(context).isFile()) {
            downloaded = false;
            status = "安装包已被系统清理";
        }
        return status;
    }

    void foregroundCheck(TvUi.Host host) {
        if (pendingNotice) {
            pendingNotice = false;
            if (available != null && prefs.getInt("last_notified_version", 0) != available.versionCode) {
                prefs.edit().putInt("last_notified_version", available.versionCode).apply();
                host.hint("有新版本，可前往设置更新");
            }
        }
        if (!downloaded && SystemClock.elapsedRealtime() >= nextCheck) check(false);
    }

    void activate(Activity activity, TvUi.Host host, TvUi.Layer layer) {
        if (busy) return;
        if (available == null) {
            check(true);
        } else if (downloaded && UpdateApkProvider.file(context).isFile()) {
            install(activity, host);
        } else {
            download(() -> {
                if (host.isOpen(layer) && activity.hasWindowFocus()
                        && !activity.isFinishing() && !activity.isDestroyed()) {
                    install(activity, host);
                }
            });
        }
    }

    private void check(boolean manual) {
        if (busy) return;
        busy = true;
        status = "正在检查";
        worker.execute(() -> {
            try {
                ReleaseFeed release = ReleaseFeed.latest();
                int installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
                main.post(() -> {
                    busy = false;
                    nextCheck = SystemClock.elapsedRealtime() + DAY;
                    available = release.versionCode > installed ? release : null;
                    status = available == null ? "已是最新版本" : available.versionName + " · 按确定更新";
                    pendingNotice = available != null && !manual;
                });
            } catch (Exception failure) {
                main.post(() -> {
                    busy = false;
                    nextCheck = SystemClock.elapsedRealtime() + HALF_HOUR;
                    status = available == null ? checkError(failure) : available.versionName + " · 按确定更新";
                });
            }
        });
    }

    private static String checkError(Exception error) {
        if (error instanceof ReleaseFeed.HttpStatus && ((ReleaseFeed.HttpStatus) error).status == 404) {
            return "暂无可用的正式发布";
        }
        return "检查失败，按确定重试";
    }

    private void download(Runnable onReady) {
        final ReleaseFeed release = available;
        busy = true;
        status = "正在下载并校验";
        worker.execute(() -> {
            String result;
            File temp = null;
            try {
                temp = File.createTempFile("tv-update-", ".apk", context.getCacheDir());
                release.download(temp);
                verifyArchive(temp, release);
                if (!temp.renameTo(UpdateApkProvider.file(context))) throw new IOException("Could not store APK");
                result = null;
            } catch (Exception failure) {
                result = "下载或校验失败，按确定重试";
            } finally {
                if (temp != null) temp.delete();
            }
            final String error = result;
            main.post(() -> {
                busy = false;
                downloaded = error == null;
                status = downloaded ? "已校验，按确定安装" : error;
                if (downloaded) onReady.run();
            });
        });
    }

    private void verifyArchive(File apk, ReleaseFeed release) throws Exception {
        PackageManager pm = context.getPackageManager();
        PackageInfo installed = pm.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        if (archive == null || !context.getPackageName().equals(archive.packageName)
                || archive.versionCode <= installed.versionCode || archive.versionCode != release.versionCode
                || !release.versionName.equals(archive.versionName)
                || !sameSigner(installed.signatures, archive.signatures)) {
            throw new IOException("APK identity does not match the installed app");
        }
    }

    static boolean sameSigner(Signature[] installed, Signature[] candidate) {
        return installed != null && candidate != null && installed.length == 1 && candidate.length == 1
                && installed[0].equals(candidate[0]);
    }

    private void install(Activity activity, TvUi.Host host) {
        Intent install = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(UpdateApkProvider.URI, UpdateApkProvider.APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        install.setClipData(ClipData.newRawUri(ReleaseFeed.APK, UpdateApkProvider.URI));
        if (start(activity, install)) return;
        install.setAction(Intent.ACTION_INSTALL_PACKAGE);
        if (start(activity, install)) return;
        if (Build.VERSION.SDK_INT >= 26) {
            Uri app = Uri.fromParts("package", context.getPackageName(), null);
            if (start(activity, new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app))) {
                host.hint("授权后返回此页，再按确定安装");
                return;
            }
        }
        host.hint("系统安装器暂时无法打开");
    }

    private static boolean start(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
