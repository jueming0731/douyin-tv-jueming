package org.tv.douyin.standalone;
import java.io.*;import java.util.*;
public final class LibraryTest {
 static int checks;
 static void check(boolean value){checks++;if(!value)throw new AssertionError("check "+checks);}
 static List<MediaEntry> parse(String s)throws Exception{return Library.parse(new ByteArrayInputStream(s.getBytes("UTF-8")));}
 static void reject(String s)throws Exception{try{parse(s);throw new AssertionError("accepted invalid input");}catch(IllegalArgumentException|org.json.JSONException|IOException expected){checks++;}}
 static String row(String id){return "{\"id\":\""+id+"\",\"title\":\"真实导入标题\",\"url\":\"https://media.example/video.mp4\"}";}
 static String wrap(String rows){return "{\"version\":1,\"items\":["+rows+"]}";}
 public static void main(String[] args)throws Exception{
  MediaEntry e=parse(wrap(row("one"))).get(0);check(e.id.equals("one"));check(!e.expired(Long.MAX_VALUE));check(!e.knownAvc());check(e.urls.get(0).equals("https://media.example/video.mp4"));
  e=new MediaEntry("video_1","Title","https://media.example/v?sig=unchanged",100,"video/avc",1080,1920,30);check(e.knownAvc());check(!e.expired(99));check(e.expired(100));
  reject("{}");reject("not json");reject("{\"version\":2,\"items\":[]}");reject(wrap(""));reject(wrap(row("one")+","+row("one")));reject(wrap("null"));
  for(String url:new String[]{"http://media.example/v","file:///x","javascript:alert(1)","https://a:b@media.example/v","https://media.example/v#fragment",""})reject(wrap(row("one").replace("https://media.example/video.mp4",url)));
  reject(wrap(row("one").replace("真实导入标题"," ")));reject(wrap(row("one").replace("\"one\"","null")));
  for(String field:new String[]{"headers","cookie","authorization"})reject(wrap(row("one").replace("}",",\""+field+"\":\"credential\"}")));
  reject(wrap(row("one").replace("}",",\"expires\":-1}")));reject(wrap(row("one").replace("}",",\"fps\":121}")));
  StringBuilder rows=new StringBuilder();for(int n=0;n<100;n++){if(n>0)rows.append(',');rows.append(row("v"+n));}check(parse(wrap(rows.toString())).size()==100);reject(wrap(rows+","+row("extra")));
  byte[] large=new byte[Library.MAX_BYTES+1];try{Library.parse(new ByteArrayInputStream(large));throw new AssertionError();}catch(IOException expected){checks++;}
  System.out.println("Library: "+checks+" checks passed (JVM parser/model only; no Android UI/network)");
 }
}
