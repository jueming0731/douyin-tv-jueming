package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;
import org.tv.douyin.patch.*;
import static org.junit.Assert.*;

/**
 * 短剧 channel card page over a native album grid fixture (AlbumListAdapter shape: BaseAdapter.L of
 * AlbumInfoStruct): cards come from the native list, OK scrolls the native grid to that album and
 * clicks its native card (never the first one by itself), BACK returns to the channel list. Also
 * renders build/previews/v5-drama.png (painted covers; layout review only).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,application=TvAssetApplication.class,qualifiers="w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class V5ChannelCardPageTest {
 public static final class Adapter {public final List<Object> L=new ArrayList<>();}
 public static final class Holder {public final View itemView;Holder(View v){itemView=v;}}
 /** Native album grid stand-in: getAdapter / scrollToPosition / findViewHolderForAdapterPosition. */
 public static final class AlbumGrid extends FrameLayout {
  final Adapter adapter=new Adapter();final Map<Integer,Holder> bound=new HashMap<>();final List<Integer> clicks=new ArrayList<>();int scrolledTo=-1;
  AlbumGrid(Activity a){super(a);}
  public Adapter getAdapter(){return adapter;}
  public void scrollToPosition(int p){scrolledTo=p;bind(p);}
  public Holder findViewHolderForAdapterPosition(int p){return bound.get(p);}
  void bind(final int p){if(bound.containsKey(p))return;View v=new View(getContext());v.setOnClickListener(x->clicks.add(p));addView(v,new LayoutParams(10,10));bound.put(p,new Holder(v));}
 }
 private ActivityController<MainActivityFixture> controller;private MainActivityFixture app;private FakeHost host;private AlbumGrid grid;
 private static final String[][] DRAMAS={{"闪婚后大佬每天都在宠我","8.6"},{"重生之我在县城当首富","9.1"},{"替身新娘","0"},{"我的契约老公","7.9"},{"龙王归来","8.2"},{"逆袭人生","0"},{"千金归来","8.8"},{"小镇医生","9.0"}};
 @Before public void start(){
  controller=Robolectric.buildActivity(MainActivityFixture.class).setup().windowFocusChanged(true);app=controller.get();
  app.pager.setVisibility(View.GONE);host=new FakeHost(app);
  grid=new AlbumGrid(app);app.scene.addView(grid,new FrameLayout.LayoutParams(1600,900));
  for(int i=0;i<DRAMAS.length;i++){grid.adapter.L.add(new f.b.a.a.a.g.d.h.c(String.valueOf(700+i),DRAMAS[i][0],DRAMAS[i][1],60+i,"https://cdn.example.test/drama"+i+".jpg"));}
  grid.bind(0);grid.bind(1);layout();
 }
 @After public void stop(){controller.pause().stop().destroy();}
 private void layout(){View decor=app.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);ShadowLooper.shadowMainLooper().idle();}
 private void settle(){for(int i=0;i<3;i++){ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(400));layout();V5GalleryPreviewTest.paintCovers(app.getWindow().getDecorView());}}
 private void key(GridPage page,int code){page.key(new KeyEvent(KeyEvent.ACTION_DOWN,code));page.key(new KeyEvent(KeyEvent.ACTION_UP,code));ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(900));layout();}

 // ---- duck-typed native live room grid (adapter.a = differ, differ.f = rooms; Room getters)
 public static final class Owner {final String n;Owner(String n){this.n=n;}public String getNickName(){return n;}}
 public static final class Room {final long id;final String owner,title;final long viewers;Room(long id,String owner,String title,long viewers){this.id=id;this.owner=owner;this.title=title;this.viewers=viewers;}
  public long getId(){return id;}public Owner getOwner(){return new Owner(owner);}public String getTitle(){return title;}public String getCoverUrl(){return "https://cdn.example.test/live"+id+".jpg";}public long getUserCount(){return viewers;}}
 public static final class RoomItem {final Room room;RoomItem(Room r){room=r;}public Room getRoom(){return room;}}
 public static final class Differ {public final List<Object> f=new ArrayList<>();}
 public static final class LiveAdapter {public final Differ a=new Differ();}
 public static final class LiveGrid extends FrameLayout {final LiveAdapter adapter=new LiveAdapter();LiveGrid(Activity a){super(a);}public LiveAdapter getAdapter(){return adapter;}}

 /** 直播 cards: the anchor's name on one line, the room title on the next, both fully inside the card. */
 @Test public void liveCardsPutTheNameAndTheRoomTitleOnTwoLines()throws Exception{
  LiveGrid live=new LiveGrid(app);app.scene.addView(live,new FrameLayout.LayoutParams(1600,900));
  String[][] rooms={{"峡谷小乔","今晚冲王者，带粉丝上分，欢迎进来聊天"},{"山野厨房","柴火灶炖土鸡，深山直播做饭"},{"夜读电台","陪你读完《人间草木》第三章"},{"球场老张","业余联赛决赛现场直播"},{"手作木工","一块木头做一把勺子"},{"旅行的猫","洱海边日落"},{"深夜食堂","烧烤摊开张啦"},{"钢琴小林","点歌弹给你听"}};
  for(int i=0;i<rooms.length;i++)live.adapter.a.f.add(new RoomItem(new Room(900+i,rooms[i][0],rooms[i][1],1200+i*3700)));
  GridPage.NativeTab tab=new GridPage.NativeTab(){@Override public boolean select(){return true;}@Override public NativeLists.Source open(NativeLists.Callback cb){return NativeLists.liveRooms(live,"推荐",cb);}};
  GridPage page=GridPage.liveChannel(host,Arrays.asList("推荐","游戏","户外"),Arrays.asList(tab,tab,tab),0);host.open(page);settle();settle();
  TextView name=find(page.view(),"峡谷小乔"),title=find(page.view(),"今晚冲王者，带粉丝上分，欢迎进来聊天");
  assertNotNull("name line",name);assertNotNull("room title line",title);assertNotSame(name,title);
  assertTrue("the room title sits below the name",title.getTop()>name.getTop());
  View words=(View)title.getParent();
  assertTrue("both lines fit inside the card's text area",title.getBottom()<=words.getHeight());
  save("v5-live.png");
 }

 /** 直播 / 发现: categories are tabs; a tab is read only after its native category became current. */
 @Test public void categoryTabsSelectTheNativeCategoryBeforeReadingIt(){
  final int[] current={1};final List<String> calls=new ArrayList<>();final List<GridPage.NativeTab> tabs=new ArrayList<>();
  for(int i=0;i<2;i++){final int me=i;tabs.add(new GridPage.NativeTab(){
   @Override public boolean select(){calls.add("select"+me);current[0]=me;return true;}
   @Override public NativeLists.Source open(NativeLists.Callback cb){calls.add("open"+me);return current[0]==me?NativeLists.liveRooms(grid,"c"+me,cb):null;}});}
  GridPage page=GridPage.liveChannel(host,Arrays.asList("推荐","体育"),tabs,1);host.open(page);settle();
  assertEquals("the native current category is read at once",Arrays.asList("select1","open1"),calls.subList(0,2));
  assertTrue("every category is a tab",shows(page.view(),"推荐")&&shows(page.view(),"体育"));
  calls.clear();key(page,KeyEvent.KEYCODE_DPAD_UP);key(page,KeyEvent.KEYCODE_DPAD_LEFT);
  assertEquals("switching selects the native category first",Arrays.asList("select0","open0"),calls.subList(0,2));
  calls.clear();key(page,KeyEvent.KEYCODE_DPAD_RIGHT);
  assertEquals("and back again",Arrays.asList("select1","open1"),calls.subList(0,2));
  key(page,KeyEvent.KEYCODE_BACK);assertEquals("BACK returns to the channel list",1,host.channelOpens);
 }
 private static boolean shows(View v,String text){if(v instanceof TextView&&v.isShown()&&text.contentEquals(((TextView)v).getText()))return true;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)if(shows(((ViewGroup)v).getChildAt(i),text))return true;return false;}

 @Test public void dramaCardsComeFromTheNativeGridAndOkClicksThatNativeCard()throws Exception{
  GridPage page=GridPage.dramaChannel(host,"短剧",grid);host.open(page);settle();
  assertNotNull("cards from the native album list",find(app.getWindow().getDecorView(),DRAMAS[1][0]));
  assertNotNull("score badge",find(app.getWindow().getDecorView(),"9.1 分"));
  assertNotNull("no score → episode count",find(app.getWindow().getDecorView(),"共 62 集"));
  assertTrue("nothing is opened by itself",grid.clicks.isEmpty());
  save("v5-drama.png");
  key(page,KeyEvent.KEYCODE_DPAD_RIGHT);key(page,KeyEvent.KEYCODE_DPAD_RIGHT);key(page,KeyEvent.KEYCODE_DPAD_CENTER);
  assertEquals("OK scrolls the native grid to the focused album",2,grid.scrolledTo);
  assertEquals("and clicks exactly that native card",Collections.singletonList(2),grid.clicks);
  key(page,KeyEvent.KEYCODE_BACK);
  assertFalse(host.isOpen(page));assertEquals("BACK returns to the channel list",1,host.channelOpens);
 }

 private void save(String filename)throws Exception{Bitmap bitmap=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888);app.getWindow().getDecorView().draw(new Canvas(bitmap));File file=new File("build/previews/"+filename);file.getParentFile().mkdirs();try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();}
 private static TextView find(View v,String value){if(v instanceof TextView&&value.contentEquals(((TextView)v).getText())&&v.isShown())return(TextView)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView r=find(g.getChildAt(i),value);if(r!=null)return r;}}return null;}
}
