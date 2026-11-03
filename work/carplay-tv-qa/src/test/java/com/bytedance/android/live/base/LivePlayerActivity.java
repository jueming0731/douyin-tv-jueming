package com.bytedance.android.live.base;

/** Native class identity fixture; its pager is live navigation, not short-video playback. */
public class LivePlayerActivity extends android.app.Activity {
    public androidx.viewpager2.widget.ViewPager2 pager;
    @Override public void onCreate(android.os.Bundle state) {
        super.onCreate(state);
        pager = new androidx.viewpager2.widget.ViewPager2(this);
        setContentView(pager);
    }
}
