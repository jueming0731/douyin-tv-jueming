package org.tv.douyin.qa;
import android.app.Application;
import android.content.res.AssetManager;
import java.io.*;
import java.lang.reflect.Method;
/** Loads exact production assets through Android's actual AssetManager. */
public final class TvAssetApplication extends Application {
 @Override public void onCreate(){super.onCreate();try{
  File packageRoot=new File("build/fixtures/tv-assets.apk").getCanonicalFile();
  Method add=AssetManager.class.getMethod("addAssetPath",String.class);
  int cookie=((Number)add.invoke(getAssets(),packageRoot.getAbsolutePath())).intValue();
  if(cookie==0)throw new AssertionError("Production TV asset archive was not registered");
  try(InputStream font=getAssets().open("tv/MaterialIconsOutlined-Regular.otf");InputStream points=getAssets().open("tv/MaterialIconsOutlined-Regular.codepoints")){if(font.read()<0||points.read()<0)throw new AssertionError("Production TV assets are empty");}
 }catch(Exception e){throw new AssertionError("Cannot load the real production TV font assets",e);}}
}
