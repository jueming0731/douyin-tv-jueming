package org.tv.douyin.patch;
import android.content.Context;import android.net.Uri;import android.view.View;import android.widget.ImageView;
import java.lang.reflect.*;import java.util.*;
/** Recycled covers use the original asynchronous image loader/cache, including bounded decode size. */
public final class HistoryImages {
 private static final Map<View,String> bindings=new WeakHashMap<>();
 private HistoryImages(){}
 public static View create(Context context){
  try{View view=(View)Class.forName("com.ss.android.ugc.aweme.base.ui.RemoteImageView").getConstructor(Context.class).newInstance(context);view.setBackgroundColor(0xff1c1e24);return view;}
  catch(ReflectiveOperationException|RuntimeException missing){ImageView fallback=new ImageView(context);fallback.setScaleType(ImageView.ScaleType.CENTER_CROP);fallback.setBackgroundColor(0xff1c1e24);return fallback;}
 }
 public static void bind(View view,String url,int width,int height){
  String value=url==null?"":url,key=value+"\n"+width+"x"+height;if(key.equals(bindings.get(view)))return;
  try{
   view.getClass().getMethod("setImageURI",Uri.class).invoke(view,new Object[]{null});
   if(value.isEmpty()){view.getClass().getMethod("setImageURI",Uri.class).invoke(view,new Object[]{null});bindings.put(view,key);return;}
   Class<?> modelType=Class.forName("com.ss.android.ugc.aweme.base.model.UrlModel");Object model=modelType.getConstructor().newInstance();modelType.getMethod("setUrlList",List.class).invoke(model,Collections.singletonList(value));
   for(Method method:Class.forName("f.b.a.a.a.m.i").getMethods()){Class<?>[] t=method.getParameterTypes();if(method.getName().equals("d")&&Modifier.isStatic(method.getModifiers())&&t.length==5&&t[0].isInstance(view)&&t[1].isInstance(model)&&t[2]==int.class&&t[3]==int.class&&!t[4].isPrimitive()){method.invoke(null,view,model,Math.min(384,Math.max(1,width)),Math.min(216,Math.max(1,height)),null);bindings.put(view,key);return;}}
  }catch(ReflectiveOperationException|RuntimeException unavailable){/* Keep placeholder; never use synchronous UI networking. */}
 }
}
