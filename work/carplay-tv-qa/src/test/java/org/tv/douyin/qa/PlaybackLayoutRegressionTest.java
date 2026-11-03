package org.tv.douyin.qa;
import android.app.Activity;
import android.view.*;
import android.widget.FrameLayout;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.tv.douyin.patch.PlaybackLayout;
import static org.junit.Assert.*;
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackLayoutRegressionTest {
 private ActivityController<Activity> controller;private Activity app;private FrameLayout parent;private View surface;
 @Before public void start(){controller=Robolectric.buildActivity(Activity.class).setup();app=controller.get();parent=new FrameLayout(app);app.setContentView(parent);surface=new View(app);parent.addView(surface,new FrameLayout.LayoutParams(1,1));PlaybackLayout.setCrop(app,false);PlaybackLayout.setFullscreen(false);}
 @After public void stop(){PlaybackLayout.clear();controller.pause().stop().destroy();}
 private void parentSize(int w,int h){parent.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));parent.layout(0,0,w,h);}
 @Test public void liveSurfaceRefitsWhenSidebarIsRemovedWithoutRecreatingVideo(){parentSize(1728,1080);PlaybackLayout.resize(surface,1920,1080);assertEquals(1728,surface.getLayoutParams().width);assertEquals(972,surface.getLayoutParams().height);parentSize(1920,1080);assertEquals(1920,surface.getLayoutParams().width);assertEquals(1080,surface.getLayoutParams().height);}
 @Test public void cropChoiceAppliesOnlyToFullscreen(){parentSize(1920,1080);PlaybackLayout.resize(surface,720,1280);PlaybackLayout.setCrop(app,true);assertEquals(607,surface.getLayoutParams().width);PlaybackLayout.setFullscreen(true);assertEquals(1920,surface.getLayoutParams().width);assertTrue(surface.getLayoutParams().height>1080);PlaybackLayout.setFullscreen(false);assertEquals(607,surface.getLayoutParams().width);}
 @Test public void recycledSurfaceUsesNewVideosDimensions(){parentSize(1920,1080);PlaybackLayout.resize(surface,1920,1080);assertEquals(1920,surface.getLayoutParams().width);PlaybackLayout.resize(surface,720,1280);assertEquals(607,surface.getLayoutParams().width);assertEquals(1080,surface.getLayoutParams().height);}
 @Test public void recycledVideoDropsStaleZoomAndTextureMatrix(){parent.removeView(surface);android.view.TextureView texture=new android.view.TextureView(app);parent.addView(texture,new FrameLayout.LayoutParams(1,1));parentSize(1920,1080);texture.setScaleX(2f);texture.setScaleY(2f);texture.setTranslationX(240);texture.setTranslationY(80);android.graphics.Matrix matrix=new android.graphics.Matrix();matrix.setScale(2f,2f);texture.setTransform(matrix);PlaybackLayout.resize(texture,1920,1080);assertEquals(1f,texture.getScaleX(),0);assertEquals(1f,texture.getScaleY(),0);assertEquals(0f,texture.getTranslationX(),0);assertTrue(texture.getTransform(new android.graphics.Matrix()).isIdentity());}
 @Test public void decodedRotationAndPixelAspectUseDisplayGeometry(){parentSize(1920,1080);PlaybackLayout.resizeDecoded(surface,1920,1080,90,1f);assertEquals(1080,surface.getLayoutParams().width);assertEquals(607,surface.getLayoutParams().height);assertEquals(90f,surface.getRotation(),0);PlaybackLayout.resizeDecoded(surface,1440,1080,0,4f/3f);assertEquals(1920,surface.getLayoutParams().width);assertEquals(1080,surface.getLayoutParams().height);assertEquals(0f,surface.getRotation(),0);}

}
