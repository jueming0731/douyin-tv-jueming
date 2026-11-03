package org.tv.douyin.standalone;
import java.net.URI;
import java.util.*;
/** User-supplied playable media, never a claimed recommendation API response. */
final class MediaEntry {
 final String id,title,mime; final List<String> urls; final long expiresSeconds;
 final int width,height,fps;
 MediaEntry(String id,String title,String url,long expires,String mime,int width,int height,int fps){
  if(id==null||!id.matches("[A-Za-z0-9_-]{1,80}")||title==null||title.trim().isEmpty()||title.length()>200||url==null||url.length()>8192)throw new IllegalArgumentException("无效的媒体条目");
  URI u=URI.create(url);
  if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getFragment()!=null)throw new IllegalArgumentException("需要 HTTPS 媒体直链");
  if(expires<0||width<0||height<0||width>8192||height>8192||fps<0||fps>120)throw new IllegalArgumentException("无效的媒体参数");
  this.id=id;this.title=title;urls=Collections.singletonList(url);expiresSeconds=expires;this.mime=mime==null?"":mime;this.width=width;this.height=height;this.fps=fps;
 }
 boolean expired(long now){return expiresSeconds>0&&now>=expiresSeconds;}
 boolean knownAvc(){return "video/avc".equals(mime)&&width>0&&height>0&&fps>0;}
}
