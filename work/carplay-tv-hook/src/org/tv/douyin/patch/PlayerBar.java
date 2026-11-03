package org.tv.douyin.patch;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.ArrayList;
import java.util.Locale;

/** A single focus-owned bottom surface. Direction keys never leave it or seek video. */
public final class PlayerBar extends LinearLayout {
    public interface Actions {
        void play(); void seek(int delta); void seekTo(int milliseconds);
        boolean autoNext(); void autoNext(boolean enabled);
        boolean clean(); void clean(boolean enabled);
        boolean fullscreen(); void fullscreen(boolean enabled);
        void settings(); void interacted();
        default int mode(){return 0;} default void mode(int value){}
        default int quality(){return 0;} default void quality(int value){}
        default boolean crop(){return false;} default void crop(boolean value){}
        default boolean dualPlayer(){return false;} default void dualPlayer(boolean value){}
        default boolean pointer(){return false;} default void pointer(boolean value){}
        default boolean hasVideo(){return true;}
        default boolean canAuthor(){return false;} default void author(){}
        default boolean canLike(){return false;} default boolean canComment(){return false;} default boolean canFavorite(){return false;}
        default boolean liked(){return false;} default boolean favorited(){return false;}
        default void like(){} default void comments(){} default void favorite(){}
        default void dismiss(){} default void exit(){}
    }
    private interface State { boolean get(); }
    private final Activity activity;
    private final Actions actions;
    private final LinearLayout shell, actionRow, details;
    private final ArrayList<ArrayList<Cell>> rows=new ArrayList<>();
    private final TextView time, hint, progressTime;
    private final Progress progress;
    private final Cell play, like, favorite, clean, quality;
    private final DecelerateInterpolator easing=new DecelerateInterpolator();
    private boolean remoteFocus, expanded;
    private int rowIndex, columnIndex=1, motionGeneration;
    private String lastClock="";
    private int lastPosition=-1,lastDuration=-1;
    private boolean lastPaused,lastClockAvailable;

    public PlayerBar(Activity activity, Actions actions) {
        super(activity);this.activity=activity;this.actions=actions;
        setOrientation(VERTICAL);setGravity(Gravity.BOTTOM);setPadding(px(64),0,px(64),px(26));
        setClipChildren(false);setClipToPadding(false);
        shell=new LinearLayout(activity);shell.setOrientation(VERTICAL);shell.setPadding(px(16),0,px(16),0);
        GradientDrawable surface=TvTheme.surface(activity,0x880d1017,14,false);surface.setStroke(px(1),0x40ffffff);shell.setBackground(surface);
        addView(shell,new LayoutParams(-1,-2));
        progress=new Progress();shell.addView(progress,new LayoutParams(-1,px(14)));
        actionRow=new LinearLayout(activity);actionRow.setGravity(Gravity.CENTER_VERTICAL);shell.addView(actionRow,new LayoutParams(-1,px(58)));
        rows.add(new ArrayList<>());
        play=action(actionRow,"播放 / 暂停","pause",64,actions::play,()->false,actions::hasVideo);
        time=TvTheme.text(activity,"",23,TvTheme.TEXT);time.setGravity(Gravity.CENTER_VERTICAL);time.setPadding(px(8),0,px(12),0);actionRow.addView(time,new LayoutParams(px(200),-1));
        View spacer=new View(activity);actionRow.addView(spacer,new LayoutParams(0,1,1));
        like=action(actionRow,"点赞","favorite_border",148,actions::like,actions::liked,actions::canLike);
        action(actionRow,"评论","chat_bubble_outline",142,actions::comments,()->false,actions::canComment);
        favorite=action(actionRow,"收藏","bookmark_border",148,actions::favorite,actions::favorited,actions::canFavorite);
        action(actionRow,"作者作品","person_outline",182,actions::author,()->false,actions::canAuthor);
        clean=action(actionRow,"清屏","visibility_off",142,()->applySetting(()->actions.clean(!actions.clean())),actions::clean,actions::hasVideo);
        quality=action(actionRow,"画质","high_quality",154,()->expandSettings(2),()->false,()->true);
        action(actionRow,"设置","tune",140,()->expandSettings(1),()->expanded,()->true);
        details=new LinearLayout(activity);details.setOrientation(VERTICAL);details.setPadding(px(10),px(5),px(10),px(5));details.setVisibility(GONE);shell.addView(details,new LayoutParams(-1,-2));
        LinearLayout[] first=detailRow();
        choiceGroup(first[0],"播放方式",new String[]{"循环当前","自动连播"},new State[]{()->!actions.autoNext(),actions::autoNext},new Runnable[]{()->actions.autoNext(false),()->actions.autoNext(true)});
        choiceGroup(first[1],"推荐方向",new String[]{"混合","横屏","竖屏"},new State[]{()->actions.mode()==0,()->actions.mode()==1,()->actions.mode()==2},new Runnable[]{()->actions.mode(0),()->actions.mode(1),()->actions.mode(2)});
        LinearLayout[] second=detailRow();
        choiceGroup(second[0],"清晰度",new String[]{"最高可用","2K","1080P","720P","自动"},new State[]{()->actions.quality()==Integer.MAX_VALUE,()->actions.quality()==1440,()->actions.quality()==1080,()->actions.quality()==720,()->actions.quality()==0},new Runnable[]{()->actions.quality(Integer.MAX_VALUE),()->actions.quality(1440),()->actions.quality(1080),()->actions.quality(720),()->actions.quality(0)});
        second[1].setVisibility(GONE); // Five quality choices occupy one full-width row.
        LinearLayout[] third=detailRow();
        choiceGroup(third[0],"辅助操作",new String[]{"遥控导航","光标","双播放器"},new State[]{()->!actions.pointer(),actions::pointer,actions::dualPlayer},new Runnable[]{()->actions.pointer(false),()->actions.pointer(true),()->actions.dualPlayer(!actions.dualPlayer())});
        choiceGroup(third[1],"画面比例",new String[]{"完整画面","铺满裁切"},new State[]{()->!actions.crop(),actions::crop},new Runnable[]{()->actions.crop(false),()->actions.crop(true)});
        hint=TvTheme.text(activity,"方向键选择  ·  确定应用  ·  菜单 / 返回关闭",17,TvTheme.MUTED);hint.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);hint.setPadding(0,0,px(10),0);shell.addView(hint,new LayoutParams(-1,px(20)));
        progressTime=TvTheme.text(activity,"",20,TvTheme.TEXT);progressTime.setGravity(Gravity.RIGHT);progressTime.setPadding(0,px(2),px(12),px(7));shell.addView(progressTime,new LayoutParams(-1,px(32)));
        renderMode();update();setVisibility(GONE);
    }
    private int px(int value){return TvTheme.px(activity,value);}
    public int preferredHeight(){return px(remoteFocus?(expanded?260:118):72);}
    public boolean isExpanded(){return expanded;}
    public boolean isRemoteFocused(){return remoteFocus;}
    public String focusedLabel(){return remoteFocus?rows.get(rowIndex).get(columnIndex).label:"";}
    public void focusControls(){
        cancelMotion();remoteFocus=true;expanded=false;rowIndex=0;columnIndex=1;renderMode();update();
        setVisibility(VISIBLE);setAlpha(0f);setTranslationY(px(18));animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(easing).start();
    }
    public void exitFocus(){
        progress.cancelGesture();
        if(!remoteFocus){return;}
        remoteFocus=false;final int generation=++motionGeneration;animate().cancel();
        // Logical focus is released immediately; pixels leave in one compositor-only pass.
        animate().alpha(0f).translationY(px(14)).setDuration(150).setInterpolator(easing).withEndAction(()->{
            if(generation==motionGeneration&&!remoteFocus){setVisibility(GONE);expanded=false;renderMode();setAlpha(1f);setTranslationY(0f);}
        }).start();
    }
    public void dismissImmediately(){cancelMotion();remoteFocus=false;expanded=false;renderMode();setVisibility(GONE);}
    public void showProgress(){cancelMotion();remoteFocus=false;expanded=false;renderMode();update();setVisibility(VISIBLE);}
    private void cancelMotion(){progress.cancelGesture();motionGeneration++;animate().cancel();animate().withEndAction(null);setAlpha(1f);setTranslationY(0f);}
    public int rememberFocus(){return remoteFocus?1+columnIndex+(rowIndex<<8):0;}
    /** Restoring a temporary focus interruption differs from opening a new menu. */
    public void restoreFocus(int state){
        if(state==0)return;cancelMotion();remoteFocus=true;rowIndex=Math.max(0,Math.min(rows.size()-1,state>>8));expanded=rowIndex>0;
        columnIndex=Math.max(0,Math.min(rows.get(rowIndex).size()-1,(state&255)-1));renderMode();update();setVisibility(VISIBLE);
    }
    public boolean key(int key){
        if(!remoteFocus)return false;
        if(key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_MENU||key==KeyEvent.KEYCODE_ESCAPE||key==KeyEvent.KEYCODE_TV_CONTENTS_MENU||key==KeyEvent.KEYCODE_TV_MEDIA_CONTEXT_MENU){closeMenu();return true;}
        if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){columnIndex=Math.max(0,Math.min(rows.get(rowIndex).size()-1,columnIndex+(key==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1)));}
        else if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){
            int next=Math.max(0,Math.min(expanded?rows.size()-1:0,rowIndex+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)));
            if(next!=rowIndex){float origin=rows.get(rowIndex).get(columnIndex).horizontalCenter();rowIndex=next;columnIndex=nearestColumn(rowIndex,origin);}
        }else if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER){rows.get(rowIndex).get(columnIndex).performClick();}
        else return false;
        actions.interacted();update();return true;
    }
    private int nearestColumn(int row,float origin){int best=0;float distance=Float.MAX_VALUE;for(int i=0;i<rows.get(row).size();i++){float candidate=Math.abs(rows.get(row).get(i).horizontalCenter()-origin);if(candidate<distance){distance=candidate;best=i;}}return best;}
    private void closeMenu(){exitFocus();actions.dismiss();}
    private void applySetting(Runnable action){action.run();closeMenu();}
    private void expandSettings(int targetRow){
        if(!remoteFocus)return;boolean first=!expanded;expanded=true;rowIndex=Math.max(1,Math.min(rows.size()-1,targetRow));columnIndex=selectedColumn(rowIndex);
        renderMode();update();
        if(first){cancelMotion();setTranslationY(px(142));animate().translationY(0f).setDuration(180).setInterpolator(easing).start();}
    }
    private int selectedColumn(int row){for(int i=0;i<rows.get(row).size();i++)if(rows.get(row).get(i).active.get())return i;return 0;}
    private void renderMode(){actionRow.setVisibility(remoteFocus?VISIBLE:GONE);details.setVisibility(remoteFocus&&expanded?VISIBLE:GONE);hint.setVisibility(remoteFocus?VISIBLE:GONE);progressTime.setVisibility(remoteFocus?GONE:VISIBLE);}
    private Cell action(LinearLayout parent,String label,String icon,int width,Runnable action,State active,State enabled){
        Cell cell=new Cell(label,icon,action,active,enabled,false);cell.fallbackX=rows.get(0).isEmpty()?.03f:.62f+(rows.get(0).size()-1)*.08f;rows.get(0).add(cell);parent.addView(cell,new LayoutParams(px(width),px(52)));return cell;
    }
    private LinearLayout[] detailRow(){
        LinearLayout line=new LinearLayout(activity);line.setGravity(Gravity.CENTER_VERTICAL);details.addView(line,new LayoutParams(-1,px(44)));rows.add(new ArrayList<>());
        LinearLayout[] groups={new LinearLayout(activity),new LinearLayout(activity)};
        for(int i=0;i<groups.length;i++){groups[i].setGravity(Gravity.CENTER_VERTICAL);groups[i].setTag(Integer.valueOf(i));LayoutParams lp=new LayoutParams(0,-1,1);if(i>0)lp.leftMargin=px(28);line.addView(groups[i],lp);}return groups;
    }
    private void choiceGroup(LinearLayout group,String label,String[] labels,State[] selected,Runnable[] actions){
        TextView heading=TvTheme.text(activity,label,21,TvTheme.MUTED);heading.setGravity(Gravity.CENTER_VERTICAL);group.addView(heading,new LayoutParams(px(128),-1));
        ArrayList<Cell> cells=rows.get(rows.size()-1);
        for(int i=0;i<labels.length;i++){final Runnable choice=actions[i];Cell cell=new Cell(labels[i],null,()->applySetting(choice),selected[i],()->true,true);cell.fallbackX=(((Integer)group.getTag())==0?.11f:.61f)+i*.087f;cells.add(cell);LayoutParams lp=new LayoutParams(px(146),px(40));lp.rightMargin=px(8);group.addView(cell,lp);}
    }
    public void update(){
        QualityPolicy.PlaybackSnapshot snapshot=QualityPolicy.playbackSnapshot();
        int position=snapshot.available?snapshot.positionMs:0,duration=snapshot.available?snapshot.durationMs:0;
        if(snapshot.available!=lastClockAvailable||position/1000!=lastPosition/1000||duration/1000!=lastDuration/1000||lastClock.isEmpty()){
            lastClockAvailable=snapshot.available;lastClock=snapshot.available?clock(position)+" / "+clock(duration):"— / —";time.setText(lastClock);progressTime.setText(lastClock);time.setContentDescription("播放时间 "+lastClock);
        }
        if(position!=lastPosition||duration!=lastDuration){lastPosition=position;lastDuration=duration;progress.invalidate();}
        if(!remoteFocus)return; // Progress-only hints never inspect hidden social/settings state.
        boolean paused=QualityPolicy.isPaused();if(paused!=lastPaused){lastPaused=paused;play.icon=paused?"play_arrow":"pause";play.invalidate();}
        like.setLabel(actions.liked()?"已点赞":"点赞");favorite.setLabel(actions.favorited()?"已收藏":"收藏");
        int target=actions.quality();quality.setLabel(target==Integer.MAX_VALUE?"最高":target==1440?"2K":target>0?target+"P":"自动");
        for(int row=0;row<rows.size();row++)for(int column=0;column<rows.get(row).size();column++)rows.get(row).get(column).refresh(remoteFocus&&row==rowIndex&&column==columnIndex);
    }
    private static String clock(int milliseconds){int s=Math.max(0,milliseconds/1000);return String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);}
    @Override protected void onDetachedFromWindow(){cancelMotion();super.onDetachedFromWindow();}
    private final class Progress extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean tracking;private long gestureDownTime,gestureSession;private int gesturePointer;
        void cancelGesture(){tracking=false;}
        Progress(){super(activity);setContentDescription("视频进度");setClickable(true);}
        @Override protected void onDraw(Canvas canvas){float center=getHeight()/2f,half=px(2)/2f;paint.setColor(0x55ffffff);canvas.drawRect(0,center-half,getWidth(),center+half,paint);float fraction=lastDuration>0?Math.min(1f,Math.max(0f,lastPosition/(float)lastDuration)):0;paint.setColor(TvTheme.ACCENT);canvas.drawRect(0,center-half,getWidth()*fraction,center+half,paint);}
        @Override public boolean onTouchEvent(MotionEvent event){
            int kind=event.getActionMasked();
            if(kind==MotionEvent.ACTION_DOWN){
                tracking=false;QualityPolicy.PlaybackSnapshot snapshot=QualityPolicy.playbackSnapshot();
                if(isShown()&&actions.hasVideo()&&snapshot.available&&snapshot.durationMs>0){tracking=true;gestureDownTime=event.getDownTime();gestureSession=snapshot.session;gesturePointer=event.getPointerId(0);}
            }else if(kind==MotionEvent.ACTION_CANCEL)cancelGesture();
            else if(kind==MotionEvent.ACTION_POINTER_UP&&event.getPointerId(event.getActionIndex())==gesturePointer)cancelGesture();
            else if(kind==MotionEvent.ACTION_UP&&tracking&&gestureDownTime==event.getDownTime()){
                tracking=false;QualityPolicy.PlaybackSnapshot snapshot=QualityPolicy.playbackSnapshot();int pointer=event.findPointerIndex(gesturePointer);
                if(pointer>=0&&isShown()&&actions.hasVideo()&&snapshot.available&&snapshot.session==gestureSession&&snapshot.durationMs>0){
                    float fraction=Math.max(0f,Math.min(1f,event.getX(pointer)/Math.max(1,getWidth())));
                    actions.seekTo((int)Math.min(snapshot.durationMs,Math.round((double)snapshot.durationMs*fraction)));
                    performClick();actions.interacted();update();
                }
            }
            return true;
        }
    }
    private final class Cell extends View {
        String label,icon;final Runnable action;final State active,enabled;final boolean choice;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean focused,selected,available=true;float fallbackX;
        Cell(String label,String icon,Runnable action,State active,State enabled,boolean choice){super(activity);this.label=label;this.icon=icon;this.action=action;this.active=active;this.enabled=enabled;this.choice=choice;setContentDescription(label);setClickable(true);setOnClickListener(view->{
            if(!remoteFocus)return;
            if(!enabled.get()){Toast.makeText(activity,"当前内容暂不支持这项操作",Toast.LENGTH_SHORT).show();return;}
            try{action.run();}catch(RuntimeException failure){Toast.makeText(activity,failure.getMessage()==null?"暂时无法应用":failure.getMessage(),Toast.LENGTH_SHORT).show();}
            actions.interacted();update();
        });}
        float horizontalCenter(){if(getWidth()<=0)return fallbackX*Math.max(1,PlayerBar.this.getWidth());float center=getX()+getWidth()/2f;ViewParent parent=getParent();while(parent instanceof View&&parent!=PlayerBar.this){center+=((View)parent).getX();parent=parent.getParent();}return center;}
        void setLabel(String value){if(!label.equals(value)){label=value;setContentDescription(value);invalidate();}}
        void refresh(boolean focus){boolean on=active.get(),ok=enabled.get();if(focused!=focus||selected!=on||available!=ok){focused=focus;selected=on;available=ok;setSelected(on);invalidate();}}
        @Override protected void onDraw(Canvas canvas){
            float center=getHeight()/2f;int foreground=available?TvTheme.TEXT:TvTheme.MUTED;
            paint.setStyle(Paint.Style.FILL);
            if(focused){paint.setColor(0x22ffffff);canvas.drawRoundRect(px(3),px(3),getWidth()-px(3),getHeight()-px(3),px(8),px(8),paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(px(2));paint.setColor(TvTheme.TEXT);canvas.drawRoundRect(px(3),px(3),getWidth()-px(3),getHeight()-px(3),px(8),px(8),paint);paint.setStyle(Paint.Style.FILL);}
            if(choice){paint.setColor(selected?TvTheme.ACCENT:0x66ffffff);canvas.drawCircle(px(22),center,px(4),paint);paint.setColor(foreground);paint.setTextSize(px(23));paint.setTextAlign(Paint.Align.LEFT);canvas.drawText(label,px(39),center+px(8),paint);}
            else if(this==play){TvTheme.drawIcon(canvas,paint,activity,icon,getWidth()/2f,center+px(12),34,foreground);}
            else{TvTheme.drawIcon(canvas,paint,activity,icon,px(28),center+px(11),30,selected?TvTheme.ACCENT:foreground);paint.setColor(selected?TvTheme.ACCENT:foreground);paint.setTextSize(px(24));paint.setTextAlign(Paint.Align.LEFT);canvas.drawText(label,px(52),center+px(8),paint);}
        }
    }
}
