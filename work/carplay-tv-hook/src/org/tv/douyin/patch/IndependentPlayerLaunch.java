package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;

/** Explicit opt-in from the native pager. Never exports account/native request headers. */
public final class IndependentPlayerLaunch {
    public static final String ACTION="org.tv.douyin.playerlab.PUBLIC_SELECTION";
    private IndependentPlayerLaunch(){}
    public static boolean open(Activity activity,Object pager){
        if(activity==null||pager==null||Looper.myLooper()!=Looper.getMainLooper())return false;
        try{
            List<PublicPlaybackSource> sources=MediaSourceResolver.publicPlaybackWindow(pager);
            if(sources.isEmpty())return false;
            ArrayList<Bundle> rows=new ArrayList<>();
            for(PublicPlaybackSource s:sources){
                Bundle b=new Bundle();b.putString("id",s.id);b.putStringArrayList("urls",new ArrayList<>(s.urls));
                b.putLong("expires",s.expiresSeconds);b.putString("mime",s.mime);b.putInt("width",s.width);b.putInt("height",s.height);b.putInt("fps",s.fps);rows.add(b);
            }
            Intent intent=new Intent(ACTION).setClassName("org.tv.douyin.playerlab","org.tv.douyin.playerlab.PlayerActivity");
            intent.putParcelableArrayListExtra("sources",rows);
            Class<?> nativeType=Class.forName("f.b.a.a.a.q0.e.o");
            Object current=nativeType.getField("b").get(null),manager=nativeType.getField("p").get(null);
            if(current==null||!sources.get(0).id.equals(String.valueOf(current.getClass().getMethod("getAid").invoke(current))))return false;
            boolean wasPaused=Boolean.TRUE.equals(nativeType.getMethod("j").invoke(manager));
            intent.putExtra("paused",wasPaused);
            if(!wasPaused){
                // Existing native pause command, not a synthetic Complete or history callback.
                nativeType.getMethod("p",boolean.class,boolean.class).invoke(manager,true,true);
                if(!Boolean.TRUE.equals(nativeType.getMethod("j").invoke(manager)))return false;
            }
            try{activity.startActivity(intent);return true;}
            catch(RuntimeException unavailable){
                if(!wasPaused&&nativeType.getField("b").get(null)==current&&Boolean.TRUE.equals(nativeType.getMethod("j").invoke(manager)))QualityPolicy.togglePlayback();
                return false;
            }
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
}
