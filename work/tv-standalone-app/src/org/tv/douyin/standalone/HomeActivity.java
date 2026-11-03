package org.tv.douyin.standalone;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
/** TV-first independent application shell. No hidden source or login emulation. */
public final class HomeActivity extends Activity {
 private final ExecutorService io=Executors.newSingleThreadExecutor();
 private final Handler ui=new Handler(Looper.getMainLooper());
 private LinearLayout list;private TextView status;private String tab="全部";private boolean busy;
 private List<MediaEntry> entries=new ArrayList<>();
 private int px(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 @Override public void onCreate(Bundle state){super.onCreate(state);getWindow().getDecorView().setSystemUiVisibility(5894);
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(px(36),px(20),px(36),px(16));root.setBackgroundColor(0xff10151f);setContentView(root);
  TextView title=new TextView(this);title.setText("决明电视  /  我的影库");title.setTextSize(28);title.setTextColor(Color.WHITE);root.addView(title);
  status=new TextView(this);status.setTextSize(15);status.setTextColor(0xffaabbd0);status.setPadding(0,px(8),0,px(12));root.addView(status);
  LinearLayout publicNav=new LinearLayout(this);root.addView(publicNav);
  button(publicNav,"官网连续浏览（试验）",()->startActivity(new Intent(this,OfficialFeedActivity.class)));
  button(publicNav,"抖音公开视频",()->startActivity(new Intent(this,PublicVideoActivity.class)));
  LinearLayout nav=new LinearLayout(this);root.addView(nav);
  for(String t:new String[]{"全部","收藏","最近"})button(nav,t,()->{tab=t;render();});
  button(nav,"导入列表",()->pick(1,"application/json"));button(nav,"本地视频",()->pick(2,"video/*"));button(nav,"设置",this::settings);
  ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));list=new LinearLayout(this);list.setOrientation(1);scroll.addView(list);
  TextView footer=new TextView(this);footer.setText("方向键选择 · 确定播放 · 返回退出    |    独立客户端，非抖音官方应用");footer.setTextColor(0xffaabbd0);root.addView(footer);
 }
 @Override protected void onResume(){super.onResume();refresh();}
 private void refresh(){if(busy)return;busy=true;io.execute(()->{List<MediaEntry> loaded;String error=null;try{loaded=Library.load(this);}catch(Exception bad){loaded=new ArrayList<>();error="媒体库无法读取，请重新导入";}final List<MediaEntry> result=loaded;final String message=error;ui.post(()->{busy=false;if(isFinishing()||isDestroyed())return;entries=result;render();if(message!=null)status.setText(message);});});}
 private void render(){list.removeAllViews();status.setText("导入内容 · "+entries.size()+" 条    抖音登录、平台推荐与互动尚未接通");
  ArrayList<MediaEntry> shown=new ArrayList<>();android.content.SharedPreferences prefs=getSharedPreferences("library",0);
  for(MediaEntry e:entries)if(tab.equals("全部")||tab.equals("收藏")&&prefs.getBoolean("fav."+e.id,false)||tab.equals("最近")&&prefs.getLong("seen."+e.id,0)>0)shown.add(e);
  if(tab.equals("最近"))java.util.Collections.sort(shown,(a,b)->Long.compare(prefs.getLong("seen."+b.id,0),prefs.getLong("seen."+a.id,0)));
  if(shown.isEmpty()){TextView empty=new TextView(this);empty.setText("这里还没有视频\n\n导入你有权使用的 HTTPS 媒体列表，或选择本地视频。\n要打开抖音公开作品，请选择上方“抖音公开视频”并输入 VideoID 或标准视频链接。\n\n可先用设置中的横竖测试片检查播放；测试片不属于抖音内容。");empty.setTextSize(20);empty.setTextColor(Color.WHITE);empty.setPadding(px(16),px(30),px(16),px(30));list.addView(empty);}
  for(MediaEntry e:shown)button(list,(prefs.getBoolean("fav."+e.id,false)?"★  ":"")+e.title+(e.expired(System.currentTimeMillis()/1000)?"  · 地址已过期":""),()->{
   Intent play=new Intent(this,PlayerActivity.class);play.putExtra("mode","library");play.putExtra("id",e.id);startActivity(play);
  });
 }
 private Button button(LinearLayout parent,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(17);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);b.setPadding(px(18),0,px(18),0);b.setMinHeight(px(52));
  b.setOnFocusChangeListener((v,focused)->{GradientDrawable d=new GradientDrawable();d.setCornerRadius(px(10));d.setColor(focused?0xff315f8b:0xff1c2839);d.setStroke(px(2),focused?0xff8ed7ff:0xff1c2839);v.setBackground(d);});
  GradientDrawable d=new GradientDrawable();d.setCornerRadius(px(10));d.setColor(0xff1c2839);b.setBackground(d);b.setOnClickListener(v->action.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(parent==list?-1:-2,px(56));p.setMargins(0,px(4),px(8),px(4));parent.addView(b,p);return b;
 }
 private void pick(int code,String type){if(busy)return;Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);if(code==2)intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
  try{startActivityForResult(intent,code);}catch(ActivityNotFoundException missing){status.setText("电视未提供系统文件选择器；请在支持文件选择的 Android 环境导入。");}}
 @Override protected void onActivityResult(int code,int result,Intent data){super.onActivityResult(code,result,data);if(result!=RESULT_OK||data==null)return;
  if(code==2){Intent play=new Intent(this,PlayerActivity.class).putExtra("mode","local");play.setData(data.getData());play.setClipData(data.getClipData());play.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(play);return;}
  Uri uri=data.getData();if(code!=1||uri==null||!"content".equals(uri.getScheme())||busy)return;
  busy=true;status.setText("正在校验并导入列表…");io.execute(()->{String message;try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();List<MediaEntry> loaded=Library.parse(in);Library.save(this,loaded);message="导入完成";}catch(Exception failure){message="导入失败：需要 version=1、1–100 条不重复的 HTTPS 媒体条目；原列表保留";}
   final String notice=message;ui.post(()->{busy=false;if(isFinishing()||isDestroyed())return;status.setText(notice);if(notice.equals("导入完成"))refresh();});});
 }
 private void settings(){new AlertDialog.Builder(this).setTitle("设置与内容来源").setItems(new String[]{"自动播放下一条："+(getSharedPreferences("settings",0).getBoolean("autoplay",true)?"开":"关"),"双播放器预热："+(getSharedPreferences("settings",0).getBoolean("dual",true)?"开":"关"),"播放横竖测试片（非抖音内容）","清空媒体库、收藏和记录","关于 / 开源组件"},(d,n)->{
  if(n<2){String key=n==0?"autoplay":"dual";android.content.SharedPreferences p=getSharedPreferences("settings",0);p.edit().putBoolean(key,!p.getBoolean(key,true)).apply();}
  else if(n==2){try{if(getAssets().list("samples").length==0){status.setText("当前精简构建未包含测试片；可导入本地视频验证播放。");return;}}catch(IOException e){return;}startActivity(new Intent(this,PlayerActivity.class).putExtra("mode","demo"));}
  else if(n==3)new AlertDialog.Builder(this).setMessage("清空已导入列表和本机收藏、记录？不会删除原视频文件。").setNegativeButton("取消",null).setPositiveButton("清空",(a,b)->{if(busy)return;busy=true;io.execute(()->{Library.clear(this);ui.post(()->{busy=false;if(!isDestroyed())refresh();});});}).show();
  else new AlertDialog.Builder(this).setTitle("决明电视").setMessage("独立电视播放器；不隶属于抖音。\n\n当前支持：本地视频、用户授权媒体列表、收藏、记录与连续播放。没有可用的平台登录凭据或推荐接口授权，不模拟登录、点赞、评论。\n\nMedia3 / AndroidX / Guava 等开源组件的版本、许可证与来源随源码及 APK assets/THIRD_PARTY_NOTICES.txt 提供。\n\n媒体列表仅存本机私有目录，关闭备份。官网浏览的Cookie由系统WebView管理，可在官网页面操作栏清除；官网本身的数据处理规则仍适用。").setPositiveButton("知道了",null).show();
 }).setNegativeButton("返回",null).show();}
 @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();}
}
