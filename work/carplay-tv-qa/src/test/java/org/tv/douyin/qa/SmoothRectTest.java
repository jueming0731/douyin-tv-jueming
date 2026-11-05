package org.tv.douyin.qa;

import android.graphics.*;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.SmoothRect;
import static org.junit.Assert.*;

/**
 * Continuous ("squircle") corners: same bounds as the rectangle, the corner starts curving earlier
 * than a circular arc of the same radius (so it covers slightly less of the corner), capsules stay
 * capsules, and the outline stays clippable on every API level.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SmoothRectTest {
 private static int filled(Path path,int w,int h){Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Paint p=new Paint();p.setColor(Color.WHITE);new Canvas(b).drawPath(path,p);int n=0;for(int y=0;y<h;y++)for(int x=0;x<w;x++)if(Color.alpha(b.getPixel(x,y))>127)n++;b.recycle();return n;}
 @Test public void continuousCornerStartsEarlierThanACircularOne(){
  Path smooth=new Path();SmoothRect.addPath(smooth,0,0,400,300,80);
  RectF bounds=new RectF();smooth.computeBounds(bounds,true);
  assertEquals(0f,bounds.left,0.5f);assertEquals(0f,bounds.top,0.5f);assertEquals(400f,bounds.right,0.5f);assertEquals(300f,bounds.bottom,0.5f);
  Path circular=new Path();circular.addRoundRect(new RectF(0,0,400,300),80,80,Path.Direction.CW);
  int a=filled(smooth,400,300),c=filled(circular,400,300);
  assertTrue("the smooth corner removes a little more of the corner ("+a+" vs "+c+")",a<c&&a>c-4*80*80*0.2);
  // On the top edge, r from the corner the circular arc has already reached the straight edge; the
  // continuous curve is still about 0.8 px below it (it keeps curving out to 1.6 r).
  Bitmap s=Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888),k=Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888);Paint p=new Paint();p.setColor(Color.WHITE);
  new Canvas(s).drawPath(smooth,p);new Canvas(k).drawPath(circular,p);
  assertTrue(Color.alpha(s.getPixel(200,0))>127);assertTrue("circular: straight at r",Color.alpha(k.getPixel(79,0))>127);
  assertTrue("continuous: still curving at r",Color.alpha(s.getPixel(79,0))<127);
 }
 @Test public void capsuleEndsStayRound(){
  Path pill=new Path();SmoothRect.addPath(pill,0,0,300,60,999);
  Path capsule=new Path();capsule.addRoundRect(new RectF(0,0,300,60),30,30,Path.Direction.CW);
  assertEquals("a capsule has no room to smooth: it is the plain capsule",filled(capsule,300,60),filled(pill,300,60),12);
 }
 @Test public void drawableFillStrokeAndClippableOutline(){
  SmoothRect d=new SmoothRect(0xff112233,40);d.setStroke(4,0xffffffff);d.setBounds(0,0,200,120);
  Bitmap b=Bitmap.createBitmap(200,120,Bitmap.Config.ARGB_8888);d.draw(new Canvas(b));
  assertEquals(0xff112233,b.getPixel(100,60));assertEquals("inside stroke",0xffffffff,b.getPixel(100,1));assertEquals("corner left empty",0,Color.alpha(b.getPixel(2,2)));
  Outline o=new Outline();d.getOutline(o);assertTrue("API < 33 falls back to a clippable rounded rect",o.canClip());
  View v=new View(RuntimeEnvironment.getApplication());SmoothRect.clip(v,30);assertTrue(v.getClipToOutline());
 }
}
