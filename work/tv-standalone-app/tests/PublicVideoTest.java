package org.tv.douyin.standalone;
import org.json.JSONObject;
public final class PublicVideoTest {
 private static int checks;
 private static void check(boolean value){checks++;if(!value)throw new AssertionError("check "+checks);}
 private static void invalid(String value){try{PublicVideo.id(value);throw new AssertionError(value);}catch(IllegalArgumentException expected){checks++;}}
 private static String response(String url){return new JSONObject().put("err_no",0).put("data",new JSONObject().put("video_title","公开作品").put("iframe_code","<iframe src=\""+url+"\" allowfullscreen></iframe>")).toString();}
 private static void rejected(String json,String message)throws Exception{try{PublicVideo.parse("7146408143612000000",json);throw new AssertionError(json);}catch(Exception expected){check(expected.getMessage().contains(message));}}
 public static void main(String[] args)throws Exception{
  String id="7146408143612000000",url="https://open.douyin.com/player/video?vid="+id+"&autoplay=0";
  check(PublicVideo.id(" "+id+" ").equals(id));
  check(PublicVideo.id("https://www.douyin.com/video/"+id+"?from=share").equals(id));
  check(PublicVideo.id("https://douyin.com/video/"+id).equals(id));
  for(String bad:new String[]{"", "123", "-"+id,"https://v.douyin.com/abc/","http://www.douyin.com/video/"+id,"https://www.douyin.com.evil.test/video/"+id,"https://evil.test@www.douyin.com/video/"+id,"https://www.douyin.com:443/video/"+id,"https://www.douyin.com/video/"+id+"/more","javascript:alert(1)","<iframe>"})invalid(bad);
  check(PublicVideo.endpoint(id).equals("https://open.douyin.com/api/douyin/v1/video/get_iframe_by_video?video_id="+id));
  PublicVideo result=PublicVideo.parse(id,response(url.replace("&","&amp;")));check(result.url.equals(url));check(result.title.equals("公开作品"));
  for(String bad:new String[]{url.replace("https:","http:"),url.replace("open.douyin.com","open.douyin.com.evil.test"),url.replace("/player/video","/other"),url+"&vid="+id,url+"&redirect=https://evil.test",url+"#x",url.replace(id,"7146408143612000001"),url.replace("open.douyin.com","user@open.douyin.com")})rejected(response(bad),"校验失败");
  rejected("{\"err_no\":28003004}","不是公开视频");rejected("{\"err_no\":28001007}","参数不合法");rejected("{\"err_no\":28001005}","官方接口错误");
  rejected(response(url).replace("<iframe","<script>bad()</script><iframe"),"格式不支持");
  rejected("{}","err_no");check(PublicVideo.httpError(403).contains("不能据此判定非公开"));check(PublicVideo.httpError(429).contains("稍后重试"));
  System.out.println("Official embed contract: "+checks+" checks passed (fixtures, not playback)");
 }
}
