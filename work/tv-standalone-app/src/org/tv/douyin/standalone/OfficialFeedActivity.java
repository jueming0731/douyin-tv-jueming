package org.tv.douyin.standalone;

import android.app.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import android.net.http.SslError;

/** A normal first-party website session, not a private API feed or Media3 source resolver. */
public final class OfficialFeedActivity extends Activity {
 private LinearLayout root,bar;private FrameLayout viewport;private TextView status;
 private WebView web;private Button enter;private View full;private WebChromeClient.CustomViewCallback fullCallback;
 private boolean failed,active,clearing;private int generation;
 private final Handler ui=new Handler(Looper.getMainLooper());
 @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().getDecorView().setSystemUiVisibility(5894);
  root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff10151f);setContentView(root);
  bar=new LinearLayout(this);root.addView(bar);
  enter=button("进入官网",()->{if(web!=null)web.requestFocus();});button("官网首页",()->load(OfficialWebPolicy.HOME));
  button("重试",()->load(web!=null&&OfficialWebPolicy.allowed(web.getUrl())?web.getUrl():OfficialWebPolicy.HOME));
  button("清除网页会话",this::clearSession);button("返回影库",this::finish);
  status=new TextView(this);status.setTextColor(-1);status.setTextSize(15);status.setPadding(20,8,20,8);root.addView(status);
  viewport=new FrameLayout(this);root.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
  status.setText("官网连续浏览（试验）· 推荐、登录和验证由官网处理。方向键/确定交给网页；菜单回操作栏。未验证电视兼容性。");
  enter.requestFocus();
 }
 private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(v->action.run());bar.addView(b);return b;}
 private void createWeb(){
  if(web!=null)return;
  try{web=new WebView(this);}catch(RuntimeException error){status.setText("系统 WebView 不可用，请更新系统网页组件。");return;}
  WebView current=web;final int token=++generation;
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMediaPlaybackRequiresUserGesture(true);
  s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);
  CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
  web.setWebViewClient(new WebViewClient(){
   private boolean current(){return active&&web==current&&generation==token;}
   private boolean block(String url){if(OfficialWebPolicy.allowed(url))return false;if(current())status.setText("此跳转超出抖音官网，请使用官方应用或系统浏览器继续。未尝试绕过登录或验证。");return true;}
   @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return block(url);}
   @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return block(r.getUrl().toString());}
   private void error(String message){if(current()){failed=true;status.setText(message);enter.requestFocus();}}
   @Override public void onPageFinished(WebView v,String url){if(current()&&!failed)status.setText("官网页面已加载，实际播放状态未知。选择“进入官网”操作；上下/确定按官网规则响应，菜单返回操作栏。");}
   @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())error("官网加载失败，请检查网络或更新 WebView；可重试。");}
   @Override public void onReceivedError(WebView v,int code,String description,String url){error("官网加载失败，请检查网络后重试。");}
   @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse response){if(r.isForMainFrame())error("官网请求失败：HTTP "+response.getStatusCode()+"。可能是网络或平台限制；不等于作品非公开。");}
   @Override public void onReceivedSslError(WebView v,SslErrorHandler handler,SslError e){handler.cancel();error("证书验证失败，连接已停止。请检查设备时间和网络。");}
   @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){if(current()){destroyWeb();status.setText("网页进程退出，选择重试重新打开官网。");}return true;}
  });
  web.setWebChromeClient(new WebChromeClient(){
   @Override public void onShowCustomView(View view,CustomViewCallback callback){if(full!=null||!active){callback.onCustomViewHidden();return;}full=view;fullCallback=callback;viewport.addView(view,new FrameLayout.LayoutParams(-1,-1));current.setVisibility(View.GONE);bar.setVisibility(View.GONE);status.setVisibility(View.GONE);view.requestFocus();}
   @Override public void onHideCustomView(){hideFull();}
   @Override public void onPermissionRequest(PermissionRequest request){request.deny();}
  });
  viewport.addView(web,new FrameLayout.LayoutParams(-1,-1));
 }
 private void load(String url){if(clearing){status.setText("正在清除网页会话，请稍后重试。");return;}if(!OfficialWebPolicy.allowed(url))return;createWeb();if(web==null)return;hideFull();failed=false;status.setText("正在加载官网；登录、验证码和可用性以官网显示为准…");web.loadUrl(url);int token=generation;
  ui.removeCallbacksAndMessages(null);ui.postDelayed(()->{if(active&&web!=null&&token==generation&&!failed)status.setText("若官网仍空白或提示验证，请按官网流程处理或重试。不能保证 WebView 支持当前官网播放器。");},30000);
 }
 private void hideFull(){if(full==null)return;viewport.removeView(full);full=null;WebChromeClient.CustomViewCallback callback=fullCallback;fullCallback=null;if(web!=null)web.setVisibility(View.VISIBLE);bar.setVisibility(View.VISIBLE);status.setVisibility(View.VISIBLE);if(callback!=null)callback.onCustomViewHidden();enter.requestFocus();}
 private void destroyWeb(){++generation;ui.removeCallbacksAndMessages(null);hideFull();if(web!=null){WebView old=web;web=null;viewport.removeView(old);old.stopLoading();old.loadUrl("about:blank");old.destroy();}}
 private void clearSession(){new AlertDialog.Builder(this).setMessage("清除本应用所有网页播放器的 Cookie 与网站存储？这会退出官网登录，不影响 Media3 影库。")
  .setNegativeButton("取消",null).setPositiveButton("清除",(d,n)->{destroyWeb();clearing=true;WebStorage.getInstance().deleteAllData();status.setText("正在清除网页会话…");CookieManager.getInstance().removeAllCookies(ok->{CookieManager.getInstance().flush();clearing=false;if(!isDestroyed())status.setText("网页 Cookie 已清除；重新进入官网需按官网要求登录。");});}).show();}
 @Override public boolean dispatchKeyEvent(KeyEvent event){if(event.getKeyCode()==KeyEvent.KEYCODE_MENU){if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){hideFull();enter.requestFocus();}return true;}return super.dispatchKeyEvent(event);}
 @Override public void onBackPressed(){if(full!=null){hideFull();return;}if(web!=null&&web.hasFocus()){enter.requestFocus();return;}super.onBackPressed();}
 @Override protected void onResume(){super.onResume();active=true;if(web==null)load(OfficialWebPolicy.HOME);}
 @Override protected void onPause(){active=false;destroyWeb();status.setText("已停止官网播放。回到此页会重新打开首页，网页登录会话由系统 WebView 保留。");super.onPause();}
 @Override protected void onDestroy(){destroyWeb();super.onDestroy();}
}
