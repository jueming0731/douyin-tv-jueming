package org.tv.douyin.patch;

import android.os.SystemClock;
import org.json.JSONArray;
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
    private static final String API = "https://api.github.com";
    private static final String REPO = "/repos/jueming0731/douyin-tv-jueming";
    private static final long MAX_APK = 128L * 1024 * 1024;

    final int versionCode;
    final String versionName;
    final long assetId, size;
    final byte[] hash;

    private ReleaseFeed(int versionCode, String versionName, long assetId, long size, byte[] hash) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.assetId = assetId;
        this.size = size;
        this.hash = hash;
    }

    static ReleaseFeed latest(String token) throws Exception {
        JSONObject release = new JSONObject(readText(API + REPO + "/releases/latest", token, false, 1024 * 1024));
        String tag = release.getString("tag_name");
        if (release.getBoolean("draft") || release.getBoolean("prerelease")
                || !tag.matches("v[0-9]+\\.[0-9]+\\.[0-9]+")) return null;
        JSONObject manifest = asset(release, "update.json");
        JSONObject apk = asset(release, APK);
        JSONObject metadata = new JSONObject(readText(assetUrl(manifest.getLong("id")), token, true, 4096));
        return parse(tag, apk, metadata);
    }

    static ReleaseFeed parse(String tag, JSONObject apk, JSONObject metadata) throws JSONException {
        int code = metadata.getInt("versionCode");
        String name = metadata.getString("versionName");
        long id = apk.getLong("id"), size = metadata.getLong("size");
        String hash = metadata.getString("sha256");
        if (!tag.matches("v[0-9]+\\.[0-9]+\\.[0-9]+")
                || metadata.getInt("schema") != 1 || !PACKAGE.equals(metadata.getString("packageName"))
                || !tag.equals(metadata.getString("tag"))
                || !(tag.substring(1).equals(name) || ("9.9.2002-tv." + tag.substring(1)).equals(name))
                || !APK.equals(metadata.getString("apk")) || code <= 0 || id <= 0
                || size <= 0 || size > MAX_APK || size != apk.getLong("size") || !hash.matches("[a-f0-9]{64}")) {
            throw new JSONException("Invalid release metadata");
        }
        byte[] bytes = new byte[32];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(hash.substring(i * 2, i * 2 + 2), 16);
        return new ReleaseFeed(code, name, id, size, bytes);
    }

    private static JSONObject asset(JSONObject release, String name) throws JSONException {
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject item = assets.getJSONObject(i);
            if (name.equals(item.getString("name")) && "uploaded".equals(item.getString("state"))) return item;
        }
        throw new JSONException("Release asset is missing");
    }

    void download(String token, File output) throws Exception {
        HttpsURLConnection connection = open(assetUrl(assetId), token, true);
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

    private static String assetUrl(long id) throws IOException {
        if (id <= 0) throw new IOException("Invalid GitHub asset ID");
        return API + REPO + "/releases/assets/" + id;
    }

    private static String readText(String url, String token, boolean asset, int limit) throws IOException {
        HttpsURLConnection connection = open(url, token, asset);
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

    private static HttpsURLConnection open(String address, String token, boolean asset) throws IOException {
        URL url = new URL(address);
        for (int i = 0; i <= 3; i++) {
            String host = url.getHost();
            boolean api = "api.github.com".equalsIgnoreCase(host);
            if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null
                    || (url.getPort() != -1 && url.getPort() != 443)
                    || (!api && !(asset && assetHost(host)))) throw new IOException("Unexpected GitHub download origin");
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(20000);
            connection.setRequestProperty("Accept", asset ? "application/octet-stream" : "application/vnd.github+json");
            if (api) {
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            }
            boolean success = false;
            try {
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_OK) {
                    success = true;
                    return connection;
                }
                String redirect = connection.getHeaderField("Location");
                // API asset redirects must move to GitHub's asset CDN, which does not receive the token.
                if (!asset || redirect == null || status < 300 || status >= 400) throw new HttpStatus(status);
                url = new URL(url, redirect);
                if (!assetHost(url.getHost())) throw new IOException("Unexpected GitHub asset redirect");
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
