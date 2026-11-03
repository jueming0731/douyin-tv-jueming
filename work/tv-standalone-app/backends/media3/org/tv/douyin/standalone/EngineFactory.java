package org.tv.douyin.standalone;

import android.content.Context;
import android.util.Log;
import android.view.Surface;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import java.util.ArrayList;
import java.util.List;

/** Official Media3 platform-codec backend; no software extension, URL rewriting or native APK code. */
final class EngineFactory {
    static boolean supportsNetwork(){return true;}
    static PlayerEngine create(){return new Media3Engine();}
    static String name(){return "Media3-1.11.1";}
    private static final class Media3Engine implements PlayerEngine {
        private ExoPlayer player;
        private boolean closed,prepared;
        public void prepare(Context context,LocalSource source,Surface surface,Events events) {
            DefaultRenderersFactory renderers=new DefaultRenderersFactory(context);
            renderers.setEnableDecoderFallback(true);
            renderers.setMediaCodecSelector((mime,secure,tunnel)->{
                List<MediaCodecInfo> available=MediaCodecSelector.DEFAULT.getDecoderInfos(mime,secure,tunnel);
                if(!mime.startsWith("video/"))return available;
                List<MediaCodecInfo> hardware=new ArrayList<>();
                for(MediaCodecInfo codec:available)if(codec.hardwareAccelerated&&!codec.softwareOnly)hardware.add(codec);
                return hardware; // Unsupported hardware fails explicitly; never conceal CPU decode as HW success.
            });
            androidx.media3.datasource.DefaultHttpDataSource.Factory http=new androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(4000).setReadTimeoutMs(4000).setAllowCrossProtocolRedirects(false)
                .setUserAgent("NativeTV/0.1 (Android; personal media client)");
            androidx.media3.datasource.DataSource.Factory data=new androidx.media3.datasource.ResolvingDataSource.Factory(
                new androidx.media3.datasource.DefaultDataSource.Factory(context,http),spec->{source.requireFresh();return spec;});
            player=new ExoPlayer.Builder(context,renderers)
                .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(data))
                .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(500,3000,250,500).setTargetBufferBytes(2*1024*1024).setPrioritizeTimeOverSizeThresholds(false).build()).build();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),false);
            player.setVolume(0);player.setVideoSurface(surface);
            player.addListener(new Player.Listener(){
                @Override public void onPlaybackStateChanged(int state){
                    if(closed)return;
                    if(state==Player.STATE_READY&&!prepared){prepared=true;events.prepared();}
                    if(state==Player.STATE_ENDED)events.ended();
                }
                @Override public void onRenderedFirstFrame(){if(!closed)events.frame();}
                @Override public void onVideoSizeChanged(VideoSize size){if(!closed)events.size(Math.round(size.width*(size.pixelWidthHeightRatio>0?size.pixelWidthHeightRatio:1)),size.height);}
                @Override public void onPlayerError(PlaybackException error){if(!closed){
                    int httpStatus=0;Throwable cause=error;
                    for(int depth=0;cause!=null&&depth<8;depth++){
                        if(cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException){httpStatus=((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)cause).responseCode;break;}
                        Throwable next=cause.getCause();if(next==cause)break;cause=next;
                    }
                    events.error(error.errorCode,httpStatus);
                }}
            });
            player.addAnalyticsListener(new AnalyticsListener(){
                @Override public void onVideoDecoderInitialized(EventTime time,String decoder,long timestamp,long duration){
                    if(!closed)Log.i("TVStandalone","engine=Media3 surface="+System.identityHashCode(surface)+" actualVideoDecoder="+decoder+" initMs="+duration);
                }
                @Override public void onDroppedVideoFrames(EventTime time,int count,long elapsed){
                    if(!closed)Log.i("TVStandalone","engine=Media3 surface="+System.identityHashCode(surface)+" droppedFrames="+count+" elapsedMs="+elapsed);
                }
            });
            player.setMediaItem(MediaItem.fromUri(source.mediaUri()));player.prepare();
        }
        public void setVolume(float l,float r){if(player!=null)player.setVolume(Math.min(l,r));}
        public void start(){player.play();} public void pause(){player.pause();}
        public void release(){closed=true;if(player!=null){player.release();player=null;}}
        public boolean isPlaying(){return player.getPlayWhenReady()||player.isPlaying();}
        public long getCurrentPosition(){return player.getCurrentPosition();}
        public long getDuration(){long d=player.getDuration();return d==C.TIME_UNSET?getCurrentPosition():d;}
        public void seekTo(long p){player.seekTo(p);}
    }
}
