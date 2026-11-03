package org.tv.douyin.standalone;

import java.net.URI;
import java.util.regex.*;
import org.json.JSONObject;

/** Public documented embed contract. Never accepts caller-provided media or API URLs. */
final class PublicVideo {
 static final String ORIGIN="https://open.douyin.com";
 private static final Pattern ID=Pattern.compile("[0-9]{15,25}");
 private static final Pattern FRAME=Pattern.compile("\\A\\s*<iframe\\b[^>]*\\bsrc\\s*=\\s*([\"'])(.*?)\\1[^>]*>\\s*</iframe>\\s*\\z",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
 final String id,title,url;
 private PublicVideo(String id,String title,String url){this.id=id;this.title=title;this.url=url;}
 static String id(String input){
  String s=input.trim();if(ID.matcher(s).matches())return s;
  try{URI u=new URI(s);String host=u.getHost();
   if(!"https".equalsIgnoreCase(u.getScheme())||u.getRawUserInfo()!=null||u.getPort()!=-1||!("www.douyin.com".equalsIgnoreCase(host)||"douyin.com".equalsIgnoreCase(host)))throw new Exception();
   String path=u.getPath();if(!path.startsWith("/video/"))throw new Exception();
   String id=path.substring(7);if(ID.matcher(id).matches())return id;
  }catch(Exception ignored){}
  throw new IllegalArgumentException("请输入数字 VideoID 或 https://www.douyin.com/video/… 标准链接；短链接请先在浏览器中展开。");
 }
 static String endpoint(String id){return ORIGIN+"/api/douyin/v1/video/get_iframe_by_video?video_id="+id(id);}
 static boolean playerUrl(String url,String id){try{
  URI u=new URI(url);if(!"https".equals(u.getScheme())||!"open.douyin.com".equals(u.getHost())||u.getPort()!=-1||u.getRawUserInfo()!=null||!"/player/video".equals(u.getRawPath())||u.getRawFragment()!=null)return false;
  int vids=0;for(String pair:u.getRawQuery().split("&")){if(pair.equals("vid="+id))vids++;else if(!pair.matches("autoplay=[01]"))return false;}return vids==1;
 }catch(Exception e){return false;}}
 static PublicVideo parse(String id,String json)throws Exception{
  JSONObject root=new JSONObject(json);int code=root.getInt("err_no");
  if(code!=0)throw new Exception(code==28003004?"该视频不是公开视频（28003004）":code==28001007?"视频参数不合法（28001007）":"官方接口错误（"+code+"），可稍后重试");
  JSONObject data=root.getJSONObject("data");Matcher match=FRAME.matcher(data.getString("iframe_code"));
  if(!match.matches())throw new Exception("官方播放器响应格式不支持");
  String url=match.group(2).replace("&amp;","&");
  if(!playerUrl(url,id))throw new Exception("官方播放器地址校验失败");
  String title=data.optString("video_title","");if(title.length()>160)title=title.substring(0,160);
  return new PublicVideo(id,title,url);
 }
 static String httpError(int status){return status==403?"访问被拒绝（HTTP 403）：可能是网络或平台限制，不能据此判定非公开。":status==429?"请求过于频繁（HTTP 429），请稍后重试。":"官方接口 HTTP "+status+"，请稍后重试。";}
}
