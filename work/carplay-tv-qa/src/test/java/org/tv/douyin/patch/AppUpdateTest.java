package org.tv.douyin.patch;

import android.content.pm.Signature;
import android.net.Uri;
import java.io.FileNotFoundException;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public final class AppUpdateTest {
    private static final String TAG = "v6.8.0";

    @Test public void manifestMatchesReleaseAsset() throws Exception {
        ReleaseFeed release = ReleaseFeed.parse(TAG, apk(), manifest());
        assertEquals(9902015, release.versionCode);
        assertEquals("9.9.2002-tv.6.8.0", release.versionName);
        assertEquals(42, release.assetId);
        assertEquals(100, release.size);
    }

    @Test public void publicVersionNameIsIndependentOfAndroidUpgradeCode() throws Exception {
        JSONObject metadata = manifest().put("tag", "v1.0.0")
                .put("versionName", "1.0.0").put("versionCode", 9902017);
        ReleaseFeed release = ReleaseFeed.parse("v1.0.0", apk(), metadata);
        assertEquals("1.0.0", release.versionName);
        assertEquals(9902017, release.versionCode);
    }

    @Test public void rejectsAssetLengthPackageAndTagMismatches() throws Exception {
        assertThrows(JSONException.class, () -> ReleaseFeed.parse(TAG, apk(), manifest().put("size", 101)));
        assertThrows(JSONException.class, () -> ReleaseFeed.parse(TAG, apk(), manifest().put("packageName", "other.app")));
        assertThrows(JSONException.class, () -> ReleaseFeed.parse("v6.8.1", apk(), manifest()));
        assertThrows(JSONException.class, () -> ReleaseFeed.parse(TAG, apk(), manifest().put("sha256", "invalid")));
    }

    @Test public void upgradesRequireTheInstalledSigner() {
        Signature current = new Signature(new byte[]{1, 2});
        Signature other = new Signature(new byte[]{3, 4});
        assertTrue(AppUpdate.sameSigner(new Signature[]{current}, new Signature[]{current}));
        assertFalse(AppUpdate.sameSigner(new Signature[]{current}, new Signature[]{other}));
        assertFalse(AppUpdate.sameSigner(new Signature[]{current}, new Signature[]{current, other}));
        assertFalse(AppUpdate.sameSigner(new Signature[]{current}, null));
    }

    @Test public void providerRejectsOtherFilesAndWriteAccess() {
        UpdateApkProvider provider = new UpdateApkProvider();
        Uri other = UpdateApkProvider.URI.buildUpon().appendPath("other.apk").build();
        assertThrows(FileNotFoundException.class, () -> provider.openFile(other, "r"));
        assertThrows(FileNotFoundException.class, () -> provider.openFile(UpdateApkProvider.URI, "rw"));
    }

    private static JSONObject apk() throws JSONException {
        return new JSONObject().put("id", 42).put("size", 100);
    }

    private static JSONObject manifest() throws JSONException {
        return new JSONObject().put("schema", 1).put("tag", TAG).put("apk", "douyin-tv.apk")
                .put("versionCode", 9902015).put("versionName", "9.9.2002-tv.6.8.0")
                .put("packageName", "org.tv.douyin.carplay").put("size", 100)
                .put("sha256", "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
    }
}
