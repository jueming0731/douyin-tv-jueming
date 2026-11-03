package com.ss.android.ugc.aweme.views;
import android.content.Context;import android.widget.FrameLayout;
/** Native getAdapter returns the original unwrapped adapter, getCurrentItem is logical order. */
public final class RtlViewPager extends FrameLayout {
 public int current;private Object adapter;
 public RtlViewPager(Context c){super(c);}
 public Object getAdapter(){return adapter;}public void setAdapter(Object value){adapter=value;}public int getCurrentItem(){return current;}
}
