package org.tv.douyin.qa;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.CompactSocialColumn;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
public class CompactSocialColumnRegressionTest {
    private ActivityController<Activity> controller;
    private Activity app;
    private FrameLayout root,metadata,column,moreContainer;
    private View surface,like,more,bar;
    private int clicks;

    @Before public void start(){
        controller=Robolectric.buildActivity(Activity.class).setup();app=controller.get();root=new FrameLayout(app);app.setContentView(root);
        surface=new View(app);root.addView(surface,new FrameLayout.LayoutParams(1920,1080));
        metadata=new FrameLayout(app);metadata.setId(CompactSocialColumn.METADATA_ID);root.addView(metadata,new FrameLayout.LayoutParams(-1,-1));
        column=new FrameLayout(app);column.setId(CompactSocialColumn.COLUMN_ID);metadata.addView(column,new FrameLayout.LayoutParams(106,865));
        for(int i=0;i<4;i++){View action=new View(app);column.addView(action,new FrameLayout.LayoutParams(93,120));if(i==1){like=action;like.setOnClickListener(v->clicks++);}}
        // The native More frame can retain its old layout bounds after its child is hidden.
        moreContainer=new FrameLayout(app);column.addView(moreContainer,new FrameLayout.LayoutParams(106,180));
        more=new View(app);more.setId(0x7f0a09c4);moreContainer.addView(more,new FrameLayout.LayoutParams(93,180));more.setVisibility(View.GONE);
        bar=new View(app);root.addView(bar,new FrameLayout.LayoutParams(1920,260));bar.setVisibility(View.GONE);
        root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080);
        column.layout(1767,148,1873,1013);
        for(int i=0;i<4;i++)column.getChildAt(i).layout(0,i*160,93,i*160+120);
        moreContainer.layout(0,660,106,840);more.layout(0,0,93,180);bar.layout(0,820,1920,1080);
    }
    @After public void stop(){CompactSocialColumn.releaseRoot(root);controller.pause().stop().destroy();}
    private float contentTop(){return column.getTop()+column.getTranslationY()+column.getPivotY()*(1-column.getScaleY());}
    private float contentBottom(){return contentTop()+600*column.getScaleY();}
    private void assertCentered(float center){assertEquals(center,(contentTop()+contentBottom())/2,.01f);}

    @Test public void visibleActionsAreCenteredInsteadOfTheStaleBottomAlignedContainer(){
        CompactSocialColumn.apply(root,bar);
        assertEquals(.6f,column.getScaleX(),.001f);assertEquals(.6f,column.getScaleY(),.001f);assertEquals(106,column.getPivotX(),.001f);
        assertCentered(540);assertEquals(360,contentTop(),.01f);assertEquals(720,contentBottom(),.01f);
        assertEquals(1920,surface.getLayoutParams().width);assertEquals(1080,surface.getLayoutParams().height);assertEquals(1,surface.getScaleX(),0);
        assertEquals(106,column.getLayoutParams().width);assertEquals(865,column.getLayoutParams().height);
        assertEquals(0,clicks);like.performClick();assertEquals("Native listener remains intact",1,clicks);
    }
    @Test public void hiddenMoreAndItsEmptyParentDoNotChangeTheVisibleCenter(){
        CompactSocialColumn.apply(root);float y=column.getTranslationY();
        moreContainer.layout(0,660,106,1030);more.setVisibility(View.VISIBLE);more.layout(0,0,93,370);
        CompactSocialColumn.apply(root);assertEquals(y,column.getTranslationY(),.001f);assertCentered(540);
    }
    @Test public void repeatedLayoutAndIconPulseDoNotAccumulateOrMoveTheGroup(){
        for(int n=0;n<20;n++){like.setScaleY(n%2==0?1.2f:1f);CompactSocialColumn.apply(root);}
        assertEquals(.6f,column.getScaleX(),.001f);assertCentered(540);assertEquals(0,clicks);
    }
    @Test public void menuOnlyMovesTheColumnWhenItsRealTopWouldOverlap(){
        bar.setVisibility(View.VISIBLE);CompactSocialColumn.apply(root,bar);assertCentered(540);
        bar.layout(0,650,1920,1080);CompactSocialColumn.apply(root,bar);
        assertEquals("Actions end above actual menu plus gap",618,contentBottom(),.01f);assertEquals(.6f,column.getScaleY(),.001f);
        bar.setVisibility(View.GONE);CompactSocialColumn.apply(root,bar);assertCentered(540);
    }
    @Test public void parentViewportScalingIsRetainedAndBarOcclusionIsMappedBackToLocalSpace(){
        metadata.setPivotX(0);metadata.setPivotY(0);metadata.setScaleX(.8f);metadata.setScaleY(.8f);metadata.setTranslationX(300);metadata.setTranslationY(108);
        CompactSocialColumn.apply(root);assertCentered(540);
        bar.setVisibility(View.VISIBLE);bar.layout(0,650,1920,1080);CompactSocialColumn.apply(root,bar);
        assertEquals((650-108)/.8f-32,contentBottom(),.1f);
        assertEquals(.8f,metadata.getScaleX(),0);assertEquals(.8f,metadata.getScaleY(),0);assertEquals(300,metadata.getTranslationX(),0);assertEquals(108,metadata.getTranslationY(),0);
    }
    @Test public void smallerNativeParentCentersLocallyWithoutUsingScreenHeight(){
        metadata.layout(0,0,1280,720);column.layout(1170,80,1276,945);for(int i=0;i<4;i++)column.getChildAt(i).layout(0,i*160,93,i*160+120);
        CompactSocialColumn.apply(root);assertCentered(360);assertEquals(.6f,column.getScaleY(),.001f);
    }
    @Test public void releaseRestoresAllOriginalTransforms(){
        column.setPivotX(8);column.setPivotY(9);column.setScaleX(.9f);column.setScaleY(.8f);column.setTranslationX(4);column.setTranslationY(5);
        CompactSocialColumn.apply(root);assertEquals(.54f,column.getScaleX(),.001f);assertCentered(540);
        CompactSocialColumn.releaseRoot(root);assertEquals(8,column.getPivotX(),.001f);assertEquals(9,column.getPivotY(),.001f);assertEquals(.9f,column.getScaleX(),.001f);assertEquals(.8f,column.getScaleY(),.001f);assertEquals(4,column.getTranslationX(),.001f);assertEquals(5,column.getTranslationY(),.001f);
    }
    @Test public void matchingIdOutsideNativeMetadataTreeIsUntouched(){
        FrameLayout other=new FrameLayout(app);other.setId(CompactSocialColumn.COLUMN_ID);root.addView(other,new FrameLayout.LayoutParams(100,500));other.layout(0,0,100,500);
        CompactSocialColumn.apply(root);assertEquals(1,other.getScaleX(),0);assertEquals(0,other.getTranslationY(),0);
    }
    @Test public void recycledColumnsUseTheirOwnVisibleContentBounds(){
        CompactSocialColumn.apply(root);FrameLayout next=new FrameLayout(app);next.setId(CompactSocialColumn.COLUMN_ID);metadata.addView(next,new FrameLayout.LayoutParams(106,865));next.layout(1767,148,1873,1013);
        View action=new View(app);next.addView(action,new FrameLayout.LayoutParams(93,200));action.layout(0,40,93,240);CompactSocialColumn.apply(root);
        assertEquals(.6f,next.getScaleX(),.001f);assertCentered(540);assertEquals(540,next.getTop()+next.getTranslationY()+140*next.getScaleY(),.01f);
    }
    @Test public void nativeSocialPassDoesNotTraverseOurOverlay(){
        FrameLayout overlay=new FrameLayout(app);overlay.setTag("carplay-tv-overlay");root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        CountingView child=new CountingView(app);overlay.addView(child,new FrameLayout.LayoutParams(40,40));child.visibilityReads=0;
        CompactSocialColumn.apply(root,bar);
        assertEquals("Our navigation and menu are outside the native social scan",0,child.visibilityReads);assertEquals(.6f,column.getScaleX(),.001f);assertCentered(540);
    }
    private static final class CountingView extends View {int visibilityReads;CountingView(android.content.Context context){super(context);}@Override public int getVisibility(){visibilityReads++;return super.getVisibility();}}
}
