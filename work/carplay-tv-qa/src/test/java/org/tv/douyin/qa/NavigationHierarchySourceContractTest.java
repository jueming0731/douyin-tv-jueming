package org.tv.douyin.qa;
import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.regex.*;import org.junit.Test;import static org.junit.Assert.*;
/**
 * The original app's page hierarchy must survive: a channel opens the list of its level (room grid,
 * discovery list, drama albums, followed lives) and the user picks; nothing enters "the first item"
 * by itself, and BACK walks back level by level. Source contract over the production sources.
 */
public class NavigationHierarchySourceContractTest {
 private static final Path SRC=Paths.get("../carplay-tv-hook/src/org/tv/douyin/patch");
 private static String read(String f)throws Exception{return new String(Files.readAllBytes(SRC.resolve(f)),StandardCharsets.UTF_8);}
 private static String method(String text,String signature){int at=text.indexOf(signature);assertTrue(signature,at>=0);int end=text.indexOf("\n        }\n",at);return text.substring(at,end<0?text.length():end);}
 @Test public void channelsOpenTheirListLevelAndNeverTheFirstItem()throws Exception{
  String dir=read("ChannelDirectory.java");
  assertTrue(method(dir,"private boolean openLiveRoom(").contains("GridPage.liveChannel("));
  assertTrue(method(dir,"private boolean openDiscoverItem(").contains("GridPage.discoverChannel("));
  assertTrue(method(dir,"private boolean openTheater(").contains("GridPage.dramaChannel("));
  assertTrue(method(dir,"private boolean openFollowLive(").contains("GridPage.followLive(host)"));
  assertFalse("no first-item click helper",dir.contains("clickFirst"));
  assertFalse("LiveEntry no longer enters a room by itself",read("LiveEntry.java").contains("enterFirstRoom"));
 }
 @Test public void noSourceClicksIndexZeroOfANativeList()throws Exception{
  Pattern first=Pattern.compile("(rooms|items|cards|list)\\s*(\\([^)]*\\))?\\s*\\.get\\(0\\)\\s*\\.(key|roomId|itemView)");
  try(DirectoryStream<Path> files=Files.newDirectoryStream(SRC,"*.java")){
   for(Path f:files){String text=new String(Files.readAllBytes(f),StandardCharsets.UTF_8);Matcher m=first.matcher(text);assertFalse(f.getFileName()+": "+(m.find()?m.group():""),first.matcher(text).find());}
  }
 }
 @Test public void channelCardPagesGoBackToTheChannelList()throws Exception{
  String grid=read("GridPage.java");
  for(String factory:new String[]{"discoverChannel(","liveChannel(","dramaChannel(","followLive("}){
   int at=grid.indexOf("public static GridPage "+factory);assertTrue(factory,at>=0);
   String body=grid.substring(at,grid.indexOf("return page;",at));
   assertTrue(factory+" BACK → channel list",body.contains("page.onBack = host::openChannels;"));
  }
  assertTrue("BACK closes the page first, then runs the level-up action",grid.contains("if (first) { host.close(owner); if (onBack != null) onBack.run(); }"));
 }
}
