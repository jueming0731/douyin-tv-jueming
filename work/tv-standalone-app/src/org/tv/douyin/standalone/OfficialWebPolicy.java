package org.tv.douyin.standalone;
import java.net.URI;
/** Navigation policy only. Subresource loading remains the official page's responsibility. */
final class OfficialWebPolicy {
 static final String HOME="https://www.douyin.com/";
 static boolean allowed(String url){try{
  URI u=new URI(url);String host=u.getHost();if(host==null)return false;host=host.toLowerCase(java.util.Locale.ROOT);
  return "https".equalsIgnoreCase(u.getScheme())&&u.getRawUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&(host.equals("douyin.com")||host.endsWith(".douyin.com"));
 }catch(Exception bad){return false;}}
}
