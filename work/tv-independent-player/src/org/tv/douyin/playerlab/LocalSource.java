package org.tv.douyin.playerlab;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.net.Uri;
import java.io.IOException;
import org.tv.douyin.patch.PublicPlaybackSource;

/** Local files or an exact public representation selected by the native application. */
final class LocalSource {
    final String id;
    private final String asset;
    private final Uri uri;
    final PublicPlaybackSource remote;
    final int candidate;
    private LocalSource(String id, String asset, Uri uri) { this.id=id; this.asset=asset; this.uri=uri;this.remote=null;this.candidate=0; }
    private LocalSource(PublicPlaybackSource source,int candidate){id=source.id;asset=null;uri=Uri.parse(source.urls.get(candidate));remote=source;this.candidate=candidate;}
    static LocalSource network(PublicPlaybackSource source){return new LocalSource(source,0);}
    LocalSource nextCandidate(){return remote!=null&&candidate+1<remote.urls.size()?new LocalSource(remote,candidate+1):null;}
    void requireFresh()throws IOException{if(remote!=null&&remote.expired(System.currentTimeMillis()/1000L))throw new IOException("Public media expired; return to native source selection");}
    static LocalSource asset(String name) { return new LocalSource(name,name,null); }
    static LocalSource selected(Uri uri, int index) {
        if(uri==null || !"content".equals(uri.getScheme())) throw new IllegalArgumentException("content URI required");
        return new LocalSource("selected-"+index,null,uri);
    }
    Uri mediaUri(){return asset!=null?Uri.parse("asset:///"+asset):uri;}
    void bind(Context context, MediaPlayer player) throws IOException {
        if(remote!=null)throw new IOException("Network selections require the Media3 variant");
        try(AssetFileDescriptor fd=asset!=null?context.getAssets().openFd(asset):context.getContentResolver().openAssetFileDescriptor(uri,"r")) {
            if(fd==null)throw new IOException("local media unavailable");
            if(fd.getDeclaredLength()<0) {
                if(fd.getStartOffset()!=0)throw new IOException("unknown subrange");
                player.setDataSource(fd.getFileDescriptor());
            } else player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getDeclaredLength());
        }
    }
}
