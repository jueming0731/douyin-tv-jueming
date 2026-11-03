package org.tv.douyin.patch;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;
import android.util.TypedValue;
import java.util.Locale;

/** Small menu-scoped stream readout. Its owner supplies observed values and visibility. */
public final class PlaybackHud extends TextView {
    private String current="";
    public PlaybackHud(Context context){super(context);setTextColor(TvTheme.TEXT);setTextSize(TypedValue.COMPLEX_UNIT_PX,TvTheme.px(context,23));setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);setIncludeFontPadding(false);setPadding(TvTheme.px(context,14),TvTheme.px(context,8),TvTheme.px(context,14),TvTheme.px(context,8));setBackground(TvTheme.surface(context,0x66090b10,8,false));setVisibility(View.GONE);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);}
    public void update(String info){String next=info==null||info.isEmpty()?"—  ·  — fps  ·  — Mbps":info;if(!next.equals(current)){current=next;setText(next);setContentDescription("播放信息 "+next);}}
    public void update(int width,int height,float fps,long bitsPerSecond){String dimensions=width>0&&height>0?width+"×"+height:"—";String rate=fps>0&&!Float.isInfinite(fps)&&!Float.isNaN(fps)?(fps==Math.round(fps)?Integer.toString(Math.round(fps)):String.format(Locale.ROOT,"%.1f",fps)):"—";String bitrate=bitsPerSecond>0?String.format(Locale.ROOT,"%.1f",bitsPerSecond/1000000d):"—";update(dimensions+"  ·  "+rate+" fps  ·  "+bitrate+" Mbps");}
}
