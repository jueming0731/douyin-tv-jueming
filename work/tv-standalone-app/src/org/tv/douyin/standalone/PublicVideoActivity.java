package org.tv.douyin.standalone;

import android.app.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.net.http.SslError;
import android.widget.*;
import java.util.concurrent.*;

/** Official web player is isolated from Media3, native playback state and watch history. */
public final class PublicVideoActivity extends Activity {
 private final Handler ui=new Handler(Looper.getMainLooper());
 private final ExecutorService io=Executors.newSingleThreadExecutor();
 private LinearLayout root,bar;private TextView status;private EditText input;private Button open;
 private WebView web;private int generation;private Future<?> pending;private PublicVideoClient client;private boolean stopped,failed;
 private int px(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle state){super.onCreate(state);
  getWindow().getDecorView().setSystemUiVisibility(5894);
  root=new LinearLayout(this);root.setOrientation(1);root.setPadding(px(24),px(12),px(24),px(12));root.setBackgroundColor(0xff10151f);setContentView(root);
  TextView title=new TextView(this);title.setText("抖音公开视频 · 官方网页播放器");title.setTextColor(-1);title.setTextSize(24);root.addView(title);
  input=new EditText(this);input.setSingleLine(true);input.setTextColor(-1);input.setHintTextColor(0xffaabbd0);input.setHint("VideoID 或 https://www.douyin.com/video/…");
  input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
  input.setText(state!=null?state.getString("input",""):getPreferences(0).getString("lastInput",""));root.addView(input);
  bar=new LinearLayout(this);root.addView(bar);
  open=button("打开 / 重试",this::load);button("进入播放器",()->{if(web!=null){web.requestFocus();status.setText("方向键移动官方网页焦点，确定激活 · 菜单/返回回到操作栏；网页不保证支持遥控暂停或快进。");}});
  button("更换视频",()->input.requestFocus());button("返回影库",this::finish);
  status=new TextView(this);status.setTextColor(0xffc7d5e8);status.setTextSize(15);status.setPadding(0,px(6),0,px(6));root.addView(status);
  status.setText("输入公开作品后打开。短链接需先展开；没有推荐流、账号登录或平台互动。网页播放不使用双播放器预热。");
  open.requestFocus();
 }
 private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setOnClickListener(v->action.run());bar.addView(b);return b;}
 private void disposeWeb(){if(web!=null){root.removeView(web);web.stopLoading();web.loadUrl("about:blank");web.destroy();web=null;}ui.removeCallbacksAndMessages(null);}
 private void load(){
  final String id;try{id=PublicVideo.id(input.getText().toString());}catch(IllegalArgumentException bad){status.setText(bad.getMessage());input.requestFocus();return;}
  // At most one request: avoid unbounded queues on repeated remote clicks.
  if(!open.isEnabled())return;
  int token=++generation;disposeWeb();failed=false;open.setEnabled(false);
  status.setText("正在请求官方公开视频接口…");
  client=new PublicVideoClient();final PublicVideoClient request=client;
  pending=io.submit(()->{PublicVideo result=null;String error=null;try{result=request.fetch(id);}catch(Exception e){error=e.getMessage();if(error==null||error.length()>240)error="官方接口请求失败，请检查网络后重试。";}
   final PublicVideo value=result;final String problem=error;
   ui.post(()->{if(token!=generation||isDestroyed()||stopped)return;open.setEnabled(true);if(value==null){status.setText(problem);open.requestFocus();return;}
    getPreferences(0).edit().putString("lastInput",id).apply();show(value,token);
   });
  });
 }
 @SuppressWarnings("deprecation") private void show(PublicVideo video,int token){
  try{web=new WebView(this);}catch(RuntimeException unavailable){status.setText("系统 WebView 不可用，请安装或更新系统网页组件。");return;}
  WebView view=web;WebSettings settings=view.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
  settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  settings.setMediaPlaybackRequiresUserGesture(true);settings.setSupportMultipleWindows(false);
  CookieManager.getInstance().setAcceptThirdPartyCookies(view,false);
  // No JS bridge, private API, DOM injection, spoofed user agent, or native media URL extraction.
  view.setWebViewClient(new WebViewClient(){
   private boolean current(){return token==generation&&web==view&&!stopped;}
   private boolean block(String url){if(PublicVideo.playerUrl(url,video.id))return false;
    if(current())status.setText("此链接需要离开播放器；请在抖音官方应用或浏览器处理登录、作者和互动。");return true;}
   @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return block(url);}
   @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return block(r.getUrl().toString());}
   @Override public void onPageFinished(WebView v,String url){if(current()&&!failed&&PublicVideo.playerUrl(url,video.id))status.setText((video.title.isEmpty()?"VideoID "+video.id:video.title)+" · 页面已加载，实际播放状态未知。选择“进入播放器”后操作官方控件；无法播放可重试或更换视频。");}
   private void fail(String message){if(current()){failed=true;status.setText(message);open.requestFocus();}}
   @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())fail("官方播放器加载失败，请检查网络或更新 WebView 后重试。");}
   @Override public void onReceivedError(WebView v,int code,String description,String url){fail("官方播放器加载失败，请检查网络后重试。");}
   @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse response){if(r.isForMainFrame())fail(PublicVideo.httpError(response.getStatusCode()));}
   @Override public void onReceivedSslError(WebView v,SslErrorHandler handler,SslError error){handler.cancel();fail("官方播放器证书校验失败，已停止连接；请检查设备时间和网络。");}
   @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){if(current()){failed=true;disposeWeb();status.setText("系统网页进程已退出，请重试或更新 WebView。");open.requestFocus();}return true;}
  });
  root.addView(view,new LinearLayout.LayoutParams(-1,0,1));view.setFocusable(true);
  status.setText("正在加载官方播放器；加载完成不等于已播放。");view.loadUrl(video.url);
  ui.postDelayed(()->{if(token==generation&&web==view&&!stopped&&!failed)status.setText("若官方画面仍空白或提示受限，请重试或更换视频。网页没有提供本应用可验证的首帧状态。");},25000);
 }
 @Override public boolean dispatchKeyEvent(KeyEvent e){
  if(e.getKeyCode()==KeyEvent.KEYCODE_MENU){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0)open.requestFocus();return true;}
  return super.dispatchKeyEvent(e);
 }
 @Override public void onBackPressed(){if(web!=null&&web.hasFocus()){open.requestFocus();return;}super.onBackPressed();}
 @Override protected void onSaveInstanceState(Bundle state){state.putString("input",input.getText().toString());super.onSaveInstanceState(state);}
 @Override protected void onStart(){super.onStart();stopped=false;}
 @Override protected void onPause(){stopped=true;++generation;if(pending!=null)pending.cancel(true);if(client!=null)client.cancel();disposeWeb();open.setEnabled(true);status.setText("播放已停止。返回后选择“打开 / 重试”重新加载。");super.onPause();}
 @Override protected void onResume(){super.onResume();stopped=false;}
 @Override protected void onDestroy(){++generation;disposeWeb();io.shutdownNow();super.onDestroy();}
}
