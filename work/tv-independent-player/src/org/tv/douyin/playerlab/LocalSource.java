package org.tv.douyin.playerlab;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.net.Uri;
import java.io.IOException;

/** Explicit local inputs only. Never converts an app page URL into an allegedly playable stream. */
final class LocalSource {
    final String id;
    private final String asset;
    private final Uri uri;
    private LocalSource(String id, String asset, Uri uri) { this.id=id; this.asset=asset; this.uri=uri; }
    static LocalSource asset(String name) { return new LocalSource(name,name,null); }
    static LocalSource selected(Uri uri, int index) {
        if(uri==null || !"content".equals(uri.getScheme())) throw new IllegalArgumentException("content URI required");
        return new LocalSource("selected-"+index,null,uri);
    }
    Uri mediaUri(){return asset!=null?Uri.parse("asset:///"+asset):uri;}
    void bind(Context context, MediaPlayer player) throws IOException {
        try(AssetFileDescriptor fd=asset!=null?context.getAssets().openFd(asset):context.getContentResolver().openAssetFileDescriptor(uri,"r")) {
            if(fd==null)throw new IOException("local media unavailable");
            if(fd.getDeclaredLength()<0) {
                if(fd.getStartOffset()!=0)throw new IOException("unknown subrange");
                player.setDataSource(fd.getFileDescriptor());
            } else player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
        }
    }
}
