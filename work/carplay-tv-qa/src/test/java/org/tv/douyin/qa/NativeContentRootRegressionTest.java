package org.tv.douyin.qa;

import android.view.*;import android.widget.FrameLayout;
import com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity;
import com.ss.android.ugc.aweme.views.RtlViewPager;
import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.android.controller.ActivityController;import org.robolectric.annotation.*;import org.tv.douyin.patch.NativeActions;import static org.junit.Assert.*;

/** Content focus must use the selected native child even while retained sibling views are attached. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeContentRootRegressionTest {
 private ActivityController<CarPlayMainActivity> controller;private CarPlayMainActivity app;private FrameLayout scene;
 @Before public void start(){controller=Robolectric.buildActivity(CarPlayMainActivity.class).setup().windowFocusChanged(true);app=controller.get();scene=new FrameLayout(app);app.setContentView(scene);}
 @After public void stop(){controller.pause().stop().destroy();}
 private void layout(){View v=app.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));v.layout(0,0,1920,1080);}
 public static final class Child {public final FrameLayout view;public Child(FrameLayout view){this.view=view;}public View getView(){return view;}}
 private Child child(FrameLayout pager){FrameLayout view=new FrameLayout(app);pager.addView(view,new FrameLayout.LayoutParams(-1,-1));return new Child(view);}
 @Test public void homeUsesNativeCurrentChildWithoutChangingThePager(){f.b.a.a.a.a.r.w.b holder=new f.b.a.a.a.a.r.w.b();holder.m=new f.b.a.a.a.a.r.e();RtlViewPager pager=new RtlViewPager(app);holder.m.p=pager;scene.addView(pager,new FrameLayout.LayoutParams(-1,-1));Child first=child(pager),second=child(pager);holder.m.w.add(first);holder.m.w.add(second);pager.current=1;app.j.V=1;app.j.Q=holder;layout();assertSame(second.view,NativeActions.currentContentRoot(app));assertEquals(1,pager.current);pager.current=0;assertSame(first.view,NativeActions.currentContentRoot(app));}
 @Test public void homeDetachedOrOutOfRangeSelectedChildHasNoFallbackToRetainedViews(){f.b.a.a.a.a.r.w.b holder=new f.b.a.a.a.a.r.w.b();holder.m=new f.b.a.a.a.a.r.e();RtlViewPager pager=new RtlViewPager(app);holder.m.p=pager;scene.addView(pager,new FrameLayout.LayoutParams(-1,-1));Child retained=child(pager),selected=child(pager);holder.m.w.add(retained);holder.m.w.add(selected);app.j.V=1;app.j.Q=holder;pager.current=1;layout();pager.removeView(selected.view);assertNull(NativeActions.currentContentRoot(app));pager.current=8;assertNull(NativeActions.currentContentRoot(app));app.j.V=7;assertNull(NativeActions.currentContentRoot(app));}
 @Test public void discoverScopesToActualAdapterLogicalCurrentChild(){f.b.a.a.a.w.d.e page=new f.b.a.a.a.w.d.e(app);scene.addView(page.view,new FrameLayout.LayoutParams(-1,-1));Child retained=child(page.pager),selected=child(page.pager);page.n.b.add(retained);page.n.b.add(selected);page.pager.current=1;app.j.V=7;app.j.Q=page;layout();assertSame(selected.view,NativeActions.currentContentRoot(app));selected.view.setVisibility(View.GONE);assertNull(NativeActions.currentContentRoot(app));selected.view.setVisibility(View.VISIBLE);page.pager.setAdapter(new Object());assertNull(NativeActions.currentContentRoot(app));}
 @Test public void cachedChildAttachedOutsideItsCurrentPagerIsRejected(){f.b.a.a.a.w.d.e page=new f.b.a.a.a.w.d.e(app);scene.addView(page.view,new FrameLayout.LayoutParams(-1,-1));Child wrong=child(scene);page.n.b.add(wrong);app.j.V=7;app.j.Q=page;layout();assertTrue(wrong.view.isAttachedToWindow());assertNull(NativeActions.currentContentRoot(app));}
 @Test public void liveReadsAlreadyCreatedCategoryCacheWithoutInstantiatingFragments(){f.a.a.a.f.f1 page=new f.a.a.a.f.f1(app);page.bind(new f.a.a.a.f.z1.f(300,"热门"),new f.a.a.a.f.z1.f(23,"关注"));scene.addView(page.n,new FrameLayout.LayoutParams(-1,-1));Child retained=child(page.n),selected=child(page.n);page.t.b.put(300L,retained);page.t.b.put(23L,selected);page.n.current=1;f.a.a.a.s.f drawer=new f.a.a.a.s.f();drawer.K=page;app.j.V=8;app.j.Q=drawer;layout();assertSame(selected.view,NativeActions.currentContentRoot(app));page.t.b.remove(23L);assertNull(NativeActions.currentContentRoot(app));assertEquals(1,page.t.b.size());page.n.adapter=new Object();assertNull(NativeActions.currentContentRoot(app));}
 @Test public void unknownNativePrimaryAndUninitializedHostNeverExposeWholeActivity(){app.j.V=5;app.j.Q=new Object();layout();assertNull(NativeActions.currentContentRoot(app));app.j=null;assertNull(NativeActions.currentContentRoot(app));}
}
