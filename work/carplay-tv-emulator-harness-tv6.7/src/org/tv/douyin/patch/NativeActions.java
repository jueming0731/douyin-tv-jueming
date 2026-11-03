package org.tv.douyin.patch;
import android.app.Activity;
import android.view.View;
/** Harness-only boundary: no original application or remote service is invoked. */
public final class NativeActions {
  public static View currentContentRoot(Activity activity) { return activity.findViewById(NavViewport.CONTENT_ID); }
  public static String selectedSection(Activity activity) { return "本地测试素材"; }
}
