package org.tv.douyin.qa;

import android.view.*;
import android.widget.*;
import androidx.constraintlayout.widget.ConstraintLayout;
import com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ProfileContentLayoutRegressionTest {
    private ActivityController<CarPlayMainActivity> controller;
    private CarPlayMainActivity app;private FrameLayout host;private My page;private ProfileContentLayout layout;
    /** Original fragment identity + unchanged native page/list protocol, actual profile root shape. */
    public static class My extends f.b.a.a.a.a.c.a.d {
        public final ConstraintLayout nativeRoot;public final ScrollView info;public final FrameLayout tabs;
        public final View back,footerIcon,footerText;public final ConstraintLayout.a original;
        My(android.content.Context context){
            super(context);nativeRoot=new ConstraintLayout(context);info=new ScrollView(context);info.setId(0x7f0a133f);
            TextView detail=new TextView(context);detail.setText("native profile information");info.addView(detail);
            nativeRoot.addView(info,new ConstraintLayout.a(0,-1));
            tabs=new FrameLayout(context);tabs.setId(0x7f0a155d);view.removeView(strip);tabs.addView(strip,new FrameLayout.LayoutParams(-1,44));nativeRoot.addView(tabs,new ConstraintLayout.a(0,44));
            back=chrome(context,0x7f0a0304,View.VISIBLE);footerIcon=chrome(context,0x7f0a094a,View.GONE);footerText=chrome(context,0x7f0a15e0,View.INVISIBLE);
            view.removeView(pager);original=new ConstraintLayout.a(0,0);original.topMargin=10;original.rightMargin=16;original.setMarginEnd(16);nativeRoot.addView(pager,original);
        }
        private View chrome(android.content.Context context,int id,int visibility){View result=new View(context);result.setId(id);result.setVisibility(visibility);nativeRoot.addView(result,new ConstraintLayout.a(16,16));return result;}
        @Override public View getView(){return nativeRoot;}
    }
    @Before public void start(){controller=Robolectric.buildActivity(CarPlayMainActivity.class).setup().windowFocusChanged(true);app=controller.get();host=new FrameLayout(app);app.setContentView(host);page=new My(app);host.addView(page.nativeRoot,new FrameLayout.LayoutParams(-1,-1));app.j.V=0;app.j.Q=page;page.Vc(1);layout=new ProfileContentLayout(app);measure();}
    @After public void stop(){layout.release();controller.pause().stop().destroy();}
    private void measure(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);}
    @Test public void expandsOriginalPagerAndRetainsNativeChildrenAndAdapter(){
        assertTrue(page.pager.getWidth()<page.nativeRoot.getWidth());Object adapter=new Object();page.pager.setAdapter(adapter);View current=page.n.get(1).view;AtomicBoolean clicked=new AtomicBoolean();current.setOnClickListener(v->clicked.set(true));int selectionCalls=page.selectCalls;
        assertTrue(layout.refresh());measure();assertEquals(0,page.pager.getLeft());assertEquals(0,page.pager.getTop());assertEquals(page.nativeRoot.getWidth(),page.pager.getWidth());assertEquals(page.nativeRoot.getHeight(),page.pager.getHeight());
        assertSame(page.nativeRoot,page.pager.getParent());assertSame(adapter,page.pager.getAdapter());assertSame(current,ProfileActions.currentContentRoot(app));current.performClick();assertTrue(clicked.get());assertEquals(selectionCalls,page.selectCalls);
        assertEquals(View.GONE,page.info.getVisibility());assertEquals(View.GONE,page.tabs.getVisibility());assertEquals(View.GONE,page.back.getVisibility());assertEquals(View.GONE,page.footerIcon.getVisibility());assertEquals(View.GONE,page.footerText.getVisibility());
    }
    @Test public void favoriteSwitchKeepsNativePagerAndWideContent(){assertTrue(layout.refresh());Object wide=page.pager.getLayoutParams();assertTrue(ProfileActions.select(app,"profile:favorite"));assertTrue(layout.refresh());measure();assertSame(wide,page.pager.getLayoutParams());assertSame(page.n.get(2).view,ProfileActions.currentContentRoot(app));assertEquals(page.nativeRoot.getWidth(),page.pager.getWidth());}
    @Test public void repeatedObservationDoesNotRequestMoreLayouts(){assertTrue(layout.refresh());measure();Object wide=page.pager.getLayoutParams();assertFalse(page.nativeRoot.isLayoutRequested());assertTrue(layout.refresh());assertSame(wide,page.pager.getLayoutParams());assertFalse(page.nativeRoot.isLayoutRequested());}
    @Test public void leavingMyRestoresOriginalParamsAndExactVisibility(){assertTrue(layout.refresh());app.j.V=1;assertFalse(layout.refresh());assertSame(page.original,page.pager.getLayoutParams());assertEquals(View.VISIBLE,page.info.getVisibility());assertEquals(View.VISIBLE,page.tabs.getVisibility());assertEquals(View.VISIBLE,page.back.getVisibility());assertEquals(View.GONE,page.footerIcon.getVisibility());assertEquals(View.INVISIBLE,page.footerText.getVisibility());}
    @Test public void hiddenOrDetachedRetainedMyIsRestored(){assertTrue(layout.refresh());page.nativeRoot.setVisibility(View.GONE);assertFalse(layout.refresh());assertSame(page.original,page.pager.getLayoutParams());page.nativeRoot.setVisibility(View.VISIBLE);measure();assertTrue(layout.refresh());host.removeView(page.nativeRoot);assertFalse(layout.refresh());assertSame(page.original,page.pager.getLayoutParams());}
    @Test public void ordinaryAuthorAndLoginViewsWithSameIdsAreUntouched(){
        Object nonMy=new Object(){public View getView(){return page.nativeRoot;}};app.j.Q=nonMy;
        assertFalse(layout.refresh());assertSame(page.original,page.pager.getLayoutParams());assertEquals(View.VISIBLE,page.info.getVisibility());
    }
    @Test public void unsupportedLayoutFailsBeforeHidingAnything(){page.pager.setLayoutParams(new FrameLayout.LayoutParams(500,500));assertFalse(layout.refresh());assertEquals(View.VISIBLE,page.info.getVisibility());assertEquals(View.VISIBLE,page.tabs.getVisibility());}
    @Test public void wrongParentDoesNotModifyLookalikePager(){page.nativeRoot.removeView(page.pager);page.tabs.addView(page.pager,new FrameLayout.LayoutParams(-1,-1));assertFalse(layout.refresh());assertEquals(View.VISIBLE,page.info.getVisibility());}
    @Test public void replacementPageRestoresOldBeforeAdaptingNew(){assertTrue(layout.refresh());My next=new My(app);host.addView(next.nativeRoot,new FrameLayout.LayoutParams(-1,-1));app.j.Q=next;measure();assertTrue(layout.refresh());assertSame(page.original,page.pager.getLayoutParams());assertEquals(View.VISIBLE,page.info.getVisibility());assertEquals(View.GONE,next.info.getVisibility());assertNotSame(next.original,next.pager.getLayoutParams());}
    @Test public void releasePreservesAnExternalNewLayoutAndVisibility(){assertTrue(layout.refresh());ConstraintLayout.a replacement=new ConstraintLayout.a(640,480);page.pager.setLayoutParams(replacement);page.info.setVisibility(View.INVISIBLE);layout.release();assertSame(replacement,page.pager.getLayoutParams());assertEquals(View.INVISIBLE,page.info.getVisibility());assertFalse(layout.refresh());}
    @Test public void nativeReplacementWhileActiveBecomesNewRestoreBaseline(){assertTrue(layout.refresh());ConstraintLayout.a replacement=new ConstraintLayout.a(640,480);page.pager.setLayoutParams(replacement);page.info.setVisibility(View.INVISIBLE);assertTrue(layout.refresh());layout.release();assertSame(replacement,page.pager.getLayoutParams());assertEquals(View.INVISIBLE,page.info.getVisibility());}
    @Test public void workerCannotMutateLayout()throws Exception{AtomicBoolean result=new AtomicBoolean(true);Thread worker=new Thread(()->result.set(layout.refresh()));worker.start();worker.join();assertFalse(result.get());assertSame(page.original,page.pager.getLayoutParams());assertEquals(View.VISIBLE,page.info.getVisibility());}
    @Test public void accountOverlayAndHistoryOverlayKeepTheirFullWidthAndVisibility(){FrameLayout account=new FrameLayout(app),history=new FrameLayout(app);host.addView(account,new FrameLayout.LayoutParams(-1,-1));host.addView(history,new FrameLayout.LayoutParams(-1,-1));assertTrue(layout.refresh());measure();assertEquals(host.getWidth(),history.getWidth());assertEquals(View.VISIBLE,account.getVisibility());assertEquals(View.VISIBLE,history.getVisibility());}
}
