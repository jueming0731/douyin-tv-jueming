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
import org.tv.douyin.patch.TvStyle;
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
 /** Every outlined icon name the v5 spec and layers use resolves to a real glyph of the bundled font. */
 static final String[] V5_ICONS={"favorite_border","favorite","chat_bubble_outline","star_border","star","person_add","check","grid_view","music_note","tag","high_quality","tune","autorenew","aspect_ratio","visibility_off","play_circle","search","person","settings","logout","live_tv","dynamic_feed","backspace","qr_code","arrow_back","add","pause"};
 @Test public void v5IconNamesAllHaveGlyphsAndUnknownNamesRenderEmpty() throws Exception {
  ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
  try{Activity app=controller.get();
   for(String name:V5_ICONS){TextView icon=TvStyle.icon(app,name,34,Color.WHITE);assertEquals(name+" must be one private-use glyph",1,icon.getText().length());assertTrue(name,icon.getText().charAt(0)>=0xe000);assertEquals(Color.WHITE,icon.getCurrentTextColor());}
   assertEquals("Unknown names never draw a tofu box","",""+TvStyle.icon(app,"no_such_icon_v5",34,Color.WHITE).getText());
  }finally{controller.pause().stop().destroy();}
 }
}
