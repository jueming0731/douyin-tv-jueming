package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.TvStyle;
import static org.junit.Assert.*;

/** v5 token helpers: compact counts (native 万/亿 style), mm:ss time, 1080p px scaling and frame tint. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
public class TvStyleFormatTest {
 @Test public void countsBelowTenThousandAreExactAndUnknownIsADash(){
  assertEquals("—",TvStyle.count(-1));assertEquals("0",TvStyle.count(0));assertEquals("3821",TvStyle.count(3821));assertEquals("9999",TvStyle.count(9999));
 }
 @Test public void tenThousandsUseOneTrimmedDecimalUntilOneHundredWan(){
  assertEquals("1万",TvStyle.count(10000));assertEquals("1.2万",TvStyle.count(12345));assertEquals("12.4万",TvStyle.count(124000));
  assertEquals("86.2万",TvStyle.count(862000));assertEquals("10万",TvStyle.count(99999));
  assertEquals("100万",TvStyle.count(1000000));assertEquals("123万",TvStyle.count(1234567));assertEquals("9999万",TvStyle.count(99990000));
 }
 @Test public void hundredMillionsUseYi(){
  assertEquals("1亿",TvStyle.count(100000000L));assertEquals("1.2亿",TvStyle.count(123456789L));assertEquals("12.3亿",TvStyle.count(1230000000L));
 }
 @Test public void timeIsMinutesAndSecondsWithoutHoursAndNeverNegative(){
  assertEquals("00:00",TvStyle.time(-500));assertEquals("00:00",TvStyle.time(999));assertEquals("01:12",TvStyle.time(72000));
  assertEquals("03:08",TvStyle.time(188999));assertEquals("59:59",TvStyle.time(3599000));assertEquals("61:01",TvStyle.time(3661000));
 }
 @Test public void designPixelsScaleWithTheActualWindowWidth(){
  ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
  try{Activity app=controller.get();assertEquals(1920,app.getResources().getDisplayMetrics().widthPixels);
   assertEquals(96,TvStyle.px(app,TvStyle.SAFE_X));assertEquals(600,TvStyle.px(app,TvStyle.RIGHT_PANEL_W));assertEquals("Never zero",1,TvStyle.px(app,0.2f));}
  finally{controller.pause().stop().destroy();}
 }
 @Test public void frameTintFallsBackAndStaysReadableUnderWhiteText(){
  assertEquals(TvStyle.DEFAULT_TINT,TvStyle.tintFrom(null));
  Bitmap white=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);white.eraseColor(Color.WHITE);
  float[] hsv=new float[3];Color.colorToHSV(TvStyle.tintFrom(white),hsv);assertTrue("A white frame still yields a mid-dark sheet tint",hsv[2]<=.551f);
  white.recycle();assertEquals("Recycled bitmaps are never read",TvStyle.DEFAULT_TINT,TvStyle.tintFrom(white));
 }
}
