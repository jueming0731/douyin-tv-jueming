package org.tv.douyin.patch;

import android.os.SystemClock;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;

final class ReleaseFeed {
    static final String PACKAGE = "org.tv.douyin.carplay";
    static final String APK = "douyin-tv.apk";
    private static final String RELEASES_PATH = "/jueming0731/douyin-tv-jueming/releases/";
    private static final String RELEASES = "https://github.com" + RELEASES_PATH;
    private static final String TAG_FORMAT = "v[0-9]+\\.[0-9]+\\.[0-9]+";
    private static final long MAX_APK = 128L * 1024 * 1024;

    final int versionCode;
    final String versionName;
    final long size;
    private final String tag;
    final byte[] hash;

    private ReleaseFeed(int versionCode, String versionName, String tag, long size, byte[] hash) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.tag = tag;
        this.size = size;
        this.hash = hash;
    }

    static ReleaseFeed latest() throws Exception {
        String address = RELEASES + "latest/download/update.json";
        return parse(new JSONObject(readText(address, 4096)));
    }

    static ReleaseFeed parse(JSONObject metadata) throws JSONException {
        int code = metadata.getInt("versionCode");
        String tag = metadata.getString("tag");
        String name = metadata.getString("versionName");
        long size = metadata.getLong("size");
        String hash = metadata.getString("sha256");
        if (!tag.matches(TAG_FORMAT) || metadata.getInt("schema") != 1
                || !PACKAGE.equals(metadata.getString("packageName"))
                || !(tag.substring(1).equals(name) || ("9.9.2002-tv." + tag.substring(1)).equals(name))
                || !APK.equals(metadata.getString("apk")) || code <= 0
                || size <= 0 || size > MAX_APK || !hash.matches("[a-f0-9]{64}")) {
            throw new JSONException("Invalid release metadata");
        }
        byte[] bytes = new byte[32];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(hash.substring(i * 2, i * 2 + 2), 16);
        return new ReleaseFeed(code, name, tag, size, bytes);
    }

    String downloadUrl() {
        return RELEASES + "download/" + tag + "/" + APK;
    }

    void download(File output) throws Exception {
        HttpsURLConnection connection = open(downloadUrl());
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = connection.getInputStream(); FileOutputStream file = new FileOutputStream(output)) {
            byte[] buffer = new byte[65536];
            long deadline = SystemClock.elapsedRealtime() + 10 * 60 * 1000L;
            long count = 0;
            for (int read; (read = input.read(buffer)) != -1; ) {
                if (SystemClock.elapsedRealtime() > deadline) throw new IOException("APK download timed out");
                count += read;
                if (count > size) throw new IOException("APK exceeds expected size");
                digest.update(buffer, 0, read);
                file.write(buffer, 0, read);
            }
            if (count != size || !MessageDigest.isEqual(hash, digest.digest())) throw new IOException("APK checksum mismatch");
        } finally {
            connection.disconnect();
        }
    }

    private static String readText(String url, int limit) throws IOException {
        HttpsURLConnection connection = open(url);
        try (InputStream input = connection.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int read; (read = input.read(buffer)) != -1; ) {
                if (bytes.size() + read > limit) throw new IOException("Release response exceeds limit");
                bytes.write(buffer, 0, read);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    private static HttpsURLConnection open(String address) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i <= 3; i++) {
            String host = url.getHost();
            boolean releasePath = "github.com".equalsIgnoreCase(host) && url.getPath().startsWith(RELEASES_PATH);
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null
                    || (url.getPort() != -1 && url.getPort() != 443)
                    || (!releasePath && !assetHost(host))) throw new IOException("Unexpected GitHub download origin");
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(20000);
            boolean success = false;
            try {
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_OK) {
                    success = true;
                    return connection;
                }
                String redirect = connection.getHeaderField("Location");
                if (redirect == null || status < 300 || status >= 400) throw new HttpStatus(status);
                url = new URL(url, redirect);
            } finally {
                if (!success) connection.disconnect();
            }
        }
        throw new IOException("Too many GitHub asset redirects");
    }

    private static boolean assetHost(String host) {
        return "release-assets.githubusercontent.com".equalsIgnoreCase(host)
                || "objects.githubusercontent.com".equalsIgnoreCase(host)
                || "github-releases.githubusercontent.com".equalsIgnoreCase(host);
    }

    static final class HttpStatus extends IOException {
        final int status;
        HttpStatus(int status) { this.status = status; }
    }
}
