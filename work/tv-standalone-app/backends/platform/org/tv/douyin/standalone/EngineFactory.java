package org.tv.douyin.standalone;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.view.Surface;

final class EngineFactory {
    static boolean supportsNetwork(){return false;}
    static PlayerEngine create(){return new PlatformEngine();}
    static String name(){return "MediaPlayer";}
    private static final class PlatformEngine implements PlayerEngine {
        private final MediaPlayer player=new MediaPlayer();
        public void prepare(Context context,LocalSource source,Surface surface,Events events)throws Exception {
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            player.setVolume(0,0);player.setSurface(surface);
            player.setOnPreparedListener(p->events.prepared());
            player.setOnInfoListener((p,what,extra)->{if(what==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START)events.frame();return false;});
            player.setOnVideoSizeChangedListener((p,w,h)->events.size(w,h));
            player.setOnErrorListener((p,what,extra)->{events.error(extra!=0?extra:what,0);return true;});
            player.setOnCompletionListener(p->events.ended());
            source.bind(context,player);player.prepareAsync();
        }
        public void setVolume(float l,float r){player.setVolume(l,r);}
        public void start(){player.start();} public void pause(){player.pause();}
        public void release(){player.release();} public boolean isPlaying(){return player.isPlaying();}
        public long getCurrentPosition(){return player.getCurrentPosition();}
        public long getDuration(){return player.getDuration();}
        public void seekTo(long p){player.seekTo((int)Math.min(Integer.MAX_VALUE,p));}
    }
}
