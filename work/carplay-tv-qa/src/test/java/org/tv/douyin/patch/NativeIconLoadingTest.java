package org.tv.douyin.patch;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.io.*;
import java.util.zip.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/**
 * The right column's native icons must not depend on resource-name lookups alone: when the table
 * does not answer (as on the TV that showed the outlined stand-ins), the image is read from the
 * installed APK itself.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeIconLoadingTest {
 @Test public void readsTheIconFromTheApkWhenTheResourceTableDoesNotAnswer()throws Exception{
  File apk=File.createTempFile("tvicons",".apk");apk.deleteOnExit();
  Bitmap heart=Bitmap.createBitmap(120,120,Bitmap.Config.ARGB_8888);heart.eraseColor(0xffeeeeee);
  ByteArrayOutputStream png=new ByteArrayOutputStream();heart.compress(Bitmap.CompressFormat.PNG,100,png);
  try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(apk))){zip.putNextEntry(new ZipEntry("res/drawable-xxhdpi/"+FullscreenHud.NATIVE_LIKE+".webp"));zip.write(png.toByteArray());zip.closeEntry();}
  final String path=apk.getPath();
  Context device=new ContextWrapper(RuntimeEnvironment.getApplication()){@Override public String getPackageCodePath(){return path;}};
  Drawable d=FullscreenHud.loadNative(device,FullscreenHud.NATIVE_LIKE);
  assertNotNull("the original heart, straight from the APK",d);assertEquals(120,d.getIntrinsicWidth());
  assertNull("an icon that is nowhere stays null (the icon font stands in)",FullscreenHud.loadNative(device,"APKTOOL_RENAMED_0x7f0aaaaa"));
 }
}
