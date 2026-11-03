package androidx.constraintlayout.widget;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** Narrow geometry fixture for native profile XML 0x7f0d00c0, not an AndroidX solver replacement.
 * Native a(int,int) creates unconstrained params; MATCH_PARENT spans the parent minus margins.
 * The original zero-width profile pager is constrained to the right half below the tab wrapper. */
public class ConstraintLayout extends FrameLayout {
    public ConstraintLayout(Context context){super(context);}
    public static class a extends FrameLayout.LayoutParams {
        public a(int width,int height){super(width,height);}
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec),height=MeasureSpec.getSize(heightSpec);setMeasuredDimension(width,height);
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);if(child.getVisibility()==GONE)continue;
            ViewGroup.LayoutParams raw=child.getLayoutParams();a p=(a)raw;
            int w=p.width<0?width:p.width==0?width/2:p.width;
            int h=p.height<0?height:p.height==0?height-44:p.height;
            child.measure(MeasureSpec.makeMeasureSpec(Math.max(0,w-p.leftMargin-p.rightMargin),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(0,h-p.topMargin-p.bottomMargin),MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);if(child.getVisibility()==GONE)continue;a p=(a)child.getLayoutParams();
            int x=p.width==0&&child.getId()==0x7f0a0300?(right-left)/2:0;
            int y=p.height==0&&child.getId()==0x7f0a0300?44:0;
            child.layout(x+p.leftMargin,y+p.topMargin,x+p.leftMargin+child.getMeasuredWidth(),y+p.topMargin+child.getMeasuredHeight());
        }
    }
}
