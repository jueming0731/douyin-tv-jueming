package org.tv.douyin.qa;
import android.app.Activity;
import android.graphics.*;
import android.widget.TextView;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.TvTheme;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TvThemeAssetTest {
 @Test public void officialFontAndCodepointsLoadAndDrawARealFullscreenGlyph() throws Exception {
  ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
  try{Activity app=controller.get();try(InputStream font=app.getAssets().open("tv/MaterialIconsOutlined-Regular.otf")){assertTrue(font.read()>=0);}
   TextView icon=TvTheme.icon(app,"fullscreen",48);assertEquals(new String(Character.toChars(0xe5d0)),""+icon.getText());assertNotNull(icon.getTypeface());
   Bitmap pixels=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(pixels);TvTheme.drawIcon(canvas,new Paint(Paint.ANTI_ALIAS_FLAG),app,"fullscreen",48,70,48,Color.WHITE);
   int painted=0;for(int y=0;y<96;y++)for(int x=0;x<96;x++)if(Color.alpha(pixels.getPixel(x,y))>0)painted++;assertTrue("Real font produces visible icon pixels",painted>50);
  }finally{controller.pause().stop().destroy();}
 }
}
