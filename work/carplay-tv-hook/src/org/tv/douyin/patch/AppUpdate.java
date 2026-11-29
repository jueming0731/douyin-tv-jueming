package org.tv.douyin.patch;

import android.app.Activity;
import android.app.AlertDialog;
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
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;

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
    }

    static boolean supported() { return Build.VERSION.SDK_INT >= 23; }

    boolean configured() { return UpdateCredential.configured(prefs); }

    String label() {
        if (!configured()) return "先配置只读令牌";
        if (available != null && downloaded && !UpdateApkProvider.file(context).isFile()) {
            downloaded = false;
            status = "安装包已被系统清理";
        }
        return status;
    }

    void foregroundCheck(TvUi.Host host) {
        if (!configured()) return;
        if (pendingNotice) {
            pendingNotice = false;
            if (available != null) host.hint("有新版本，可前往设置下载");
        }
        if (!downloaded && SystemClock.elapsedRealtime() >= nextCheck) check(false);
    }

    void activate(Activity activity, TvUi.Host host) {
        if (busy) return;
        if (!configured()) {
            configure(activity, host);
        } else if (available != null && downloaded && UpdateApkProvider.file(context).isFile()) {
            install(activity, host);
        } else if (available != null) {
            download();
        } else {
            check(true);
        }
    }

    void configure(Activity activity, TvUi.Host host) {
        if (busy) {
            host.hint("更新操作进行中");
            return;
        }
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setSaveEnabled(false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("github_pat_…");
        if (Build.VERSION.SDK_INT >= 26) input.setImportantForAutofill(EditText.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("GitHub 更新令牌")
                .setMessage("请使用只授权此仓库 Contents 只读的细粒度令牌。")
                .setView(input)
                .setNegativeButton("取消", null)
                .setNeutralButton("清除令牌", (unused, which) -> {
                    if (busy) return;
                    UpdateCredential.clear(prefs);
                    reset();
                })
                .setPositiveButton("保存", (unused, which) -> {
                    String token = input.getText().toString().trim();
                    input.setText("");
                    if (!token.matches("github_pat_[A-Za-z0-9_]{20,250}")) {
                        host.hint("请输入 GitHub 细粒度令牌");
                        return;
                    }
                    try {
                        UpdateCredential.save(prefs, token);
                        reset();
                        check(true);
                    } catch (Exception unavailable) {
                        host.hint("电视安全存储不可用，令牌未保存");
                    }
                }).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }

    private void reset() {
        available = null;
        downloaded = false;
        pendingNotice = false;
        nextCheck = 0;
        status = "按确定检查";
    }

    private void check(boolean manual) {
        if (busy) return;
        busy = true;
        status = "正在检查";
        worker.execute(() -> {
            try {
                ReleaseFeed release = ReleaseFeed.latest(UpdateCredential.read(prefs));
                int installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
                main.post(() -> {
                    busy = false;
                    nextCheck = SystemClock.elapsedRealtime() + DAY;
                    available = release != null && release.versionCode > installed ? release : null;
                    status = available == null ? "已是最新版本" : "有新版，按确定下载";
                    pendingNotice = available != null && !manual;
                });
            } catch (Exception failure) {
                main.post(() -> {
                    busy = false;
                    nextCheck = SystemClock.elapsedRealtime() + HALF_HOUR;
                    status = available == null ? checkError(failure) : "有新版，按确定下载";
                });
            }
        });
    }

    private static String checkError(Exception error) {
        if (error instanceof ReleaseFeed.HttpStatus) {
            int code = ((ReleaseFeed.HttpStatus) error).status;
            if (code == 404) return "暂无正式版，或令牌无权访问";
            if (code == 401 || code == 403) return "无法读取 Release，请检查令牌";
        }
        if (error instanceof java.security.GeneralSecurityException) return "请重新配置更新令牌";
        return "检查失败，按确定重试";
    }

    private void download() {
        final ReleaseFeed release = available;
        busy = true;
        status = "正在下载并校验";
        worker.execute(() -> {
            String result;
            File temp = null;
            try {
                temp = File.createTempFile("tv-update-", ".apk", context.getCacheDir());
                release.download(UpdateCredential.read(prefs), temp);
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
        try {
            if (Build.VERSION.SDK_INT >= 26 && !context.getPackageManager().canRequestPackageInstalls()) {
                Uri app = Uri.fromParts("package", context.getPackageName(), null);
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app));
                host.hint("授权后返回此页，再按确定安装");
                return;
            }
            Intent install = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(UpdateApkProvider.URI, UpdateApkProvider.APK_MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(install);
        } catch (RuntimeException unavailable) {
            host.hint("系统安装器暂时无法打开");
        }
    }
}
