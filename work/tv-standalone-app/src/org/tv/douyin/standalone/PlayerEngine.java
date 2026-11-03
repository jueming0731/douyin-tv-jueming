package org.tv.douyin.standalone;

import android.content.Context;
import android.view.Surface;

/** One engine per output lifetime. Callbacks and methods run on the main thread. */
interface PlayerEngine {
    interface Events {
        void prepared(); void frame(); void size(int width,int height);
        void error(int code,int httpStatus); void ended();
    }
    void prepare(Context context,LocalSource source,Surface surface,Events events) throws Exception;
    void setVolume(float left,float right);
    void start(); void pause(); void release();
    boolean isPlaying(); long getCurrentPosition(); long getDuration(); void seekTo(long position);
}
