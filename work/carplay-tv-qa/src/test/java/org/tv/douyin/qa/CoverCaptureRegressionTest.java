package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.*;
import android.view.View;
import android.widget.ImageView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Cover capture used to precompute the dual player's ambience/poster and the grid backdrop. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CoverCaptureRegressionTest {
 private ImageView view(Activity a,Bitmap content){ImageView v=new ImageView(a);v.setScaleType(ImageView.ScaleType.FIT_XY);if(content!=null)v.setImageBitmap(content);v.measure(View.MeasureSpec.makeMeasureSpec(607,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));v.layout(0,0,607,1080);return v;}
 private static Bitmap painted(){Bitmap b=Bitmap.createBitmap(90,160,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint();p.setShader(new LinearGradient(0,0,0,160,0xff1e3c72,0xfff6a35b,Shader.TileMode.CLAMP));c.drawRect(0,0,90,160,p);return b;}
 @Test public void notLoadedOrFlatPlaceholderIsNoCover()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();
  assertNull("no drawable",org.tv.douyin.patch.CoverCaptureProbe.capture(view(a,null),32,18));
  Bitmap flat=Bitmap.createBitmap(90,160,Bitmap.Config.ARGB_8888);flat.eraseColor(0xff1c1e24);
  assertNull("flat placeholder",org.tv.douyin.patch.CoverCaptureProbe.capture(view(a,flat),32,18));
 }
 @Test public void loadedCoverIsCapturedAtTheRequestedSizeBothForAmbienceAndPoster()throws Exception{
  Activity a=Robolectric.buildActivity(Activity.class).setup().get();ImageView v=view(a,painted());
  Bitmap tiny=org.tv.douyin.patch.CoverCaptureProbe.capture(v,32,18);assertNotNull(tiny);assertEquals(32,tiny.getWidth());assertEquals(18,tiny.getHeight());
  Bitmap poster=org.tv.douyin.patch.CoverCaptureProbe.capture(v,607,1080);assertNotNull(poster);
  assertTrue("poster keeps the cover's colours top to bottom",Color.blue(poster.getPixel(300,20))>Color.blue(poster.getPixel(300,1060)));
 }
}
