package org.tv.douyin.patch;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.*;
import android.widget.TextView;
import java.io.*;
import java.util.*;

/** Shared TV typography, spacing, focus surfaces and licensed Material icon font. */
public final class TvTheme {
    public static final int BACKGROUND=0xff101217, SURFACE=0xff1b1e25, TEXT=0xfff1f2f5, MUTED=0xff9298a6, ACCENT=0xffff456b;
    public static final int PRIMARY_HEIGHT=96, SECONDARY_HEIGHT=68, BAR_HEIGHT=118;
    private static Typeface icons;
    private static final Map<String,String> glyphs=new HashMap<>();
    private static boolean iconAttempted;
    private static final Map<TextView,Float> captionSizes=new WeakHashMap<>();
    private TvTheme(){}
    public static int px(Context context,int value){return Math.max(1,Math.round(value*context.getResources().getDisplayMetrics().widthPixels/1920f));}
    public static TextView text(Context c,String value,int size,int color){TextView v=new TextView(c);v.setText(value);v.setTextColor(color);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(c,size));v.setIncludeFontPadding(false);return v;}
    public static GradientDrawable surface(Context c,int fill,int radius,boolean focused){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(px(c,radius));if(focused)d.setStroke(px(c,2),TEXT);return d;}
    public static void focus(View view,boolean focused,boolean selected){view.setBackground(surface(view.getContext(),focused?0xff383d49:selected?0xff252932:0x00ffffff,12,focused));if(view instanceof TextView)((TextView)view).setTextColor(focused||selected?TEXT:MUTED);}
    private static synchronized void loadIcons(Context context){
        if(iconAttempted)return;iconAttempted=true;
        try{
            icons=Typeface.createFromAsset(context.getAssets(),"tv/MaterialIconsOutlined-Regular.otf");
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(context.getAssets().open("tv/MaterialIconsOutlined-Regular.codepoints"),"UTF-8"))){String line;while((line=reader.readLine())!=null){String[] parts=line.trim().split(" +");if(parts.length==2)glyphs.put(parts[0],new String(Character.toChars(Integer.parseInt(parts[1],16))));}}
        }catch(Exception unavailable){icons=null;glyphs.clear();}
    }
    public static void drawIcon(Canvas canvas,Paint paint,Context context,String name,float x,float baseline,int size,int color){
        loadIcons(context);String glyph=glyphs.get(name);if(icons==null||glyph==null)return;
        Typeface old=paint.getTypeface();paint.setTypeface(icons);paint.setStyle(Paint.Style.FILL);paint.setColor(color);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(px(context,size));canvas.drawText(glyph,x,baseline,paint);paint.setTypeface(old);
    }
    public static TextView icon(Context c,String name,int size){loadIcons(c);TextView v=text(c,glyphs.containsKey(name)?glyphs.get(name):"",size,TEXT);if(icons!=null)v.setTypeface(icons);v.setGravity(Gravity.CENTER);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    public static void compactCaptions(View root){walkCaptions(root,false);}
    private static void walkCaptions(View view,boolean inside){
        if(view==null||"carplay-tv-overlay".equals(view.getTag()))return;
        inside=inside||view.getId()==0x7f0a1b47;
        if(inside&&view instanceof TextView&&(view.getId()==0x7f0a1623||view.getId()==0x7f0a0185)){
            TextView text=(TextView)view;float target=px(view.getContext(),view.getId()==0x7f0a1623?28:24);
            if(!captionSizes.containsKey(text))captionSizes.put(text,text.getTextSize());
            if(Math.abs(text.getTextSize()-target)>.2f)text.setTextSize(TypedValue.COMPLEX_UNIT_PX,target);
        }
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)walkCaptions(group.getChildAt(i),inside);}
    }
    public static void releaseRoot(View root){if(root==null)return;Iterator<Map.Entry<TextView,Float>> iterator=captionSizes.entrySet().iterator();while(iterator.hasNext()){Map.Entry<TextView,Float> entry=iterator.next();TextView v=entry.getKey();if(v==null||v.getRootView()==root.getRootView()){if(v!=null)v.setTextSize(TypedValue.COMPLEX_UNIT_PX,entry.getValue());iterator.remove();}}}
}
