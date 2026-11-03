package org.tv.douyin.standalone;
/** No URL, exception text, token or content-visibility inference in user-facing errors. */
final class PlaybackProblem {
 static String message(int code,int http){
  if(http==401||http==403)return "媒体访问被拒绝（HTTP "+http+"）；请检查播放授权或更新来源，不能据此判定非公开视频。";
  if(http==404||http==410)return "媒体地址不可用（HTTP "+http+"），请更新来源。";
  if(http==429)return "媒体请求过于频繁（HTTP 429），请稍后手动重试。";
  if(http>=500)return "媒体服务暂时不可用（HTTP "+http+"），请稍后手动重试。";
  if(http>0)return "媒体请求失败（HTTP "+http+"）。";
  if(code==2001)return "媒体网络连接失败，请检查网络。";
  if(code==2002||code==1003)return "媒体读取超时，请检查网络后重试。";
  if(code==2005)return "媒体文件不存在或已失效，请重新选择来源。";
  if(code==2006||code==-4)return "没有媒体读取权限，请重新选择或授权来源。";
  if(code==2003||code>=3001&&code<=3004)return "来源未返回支持的媒体格式；网页链接不能当作媒体直链播放。";
  if(code>=4001&&code<=4006)return "硬件解码不可用或资源不足；请换用设备支持的视频格式。";
  if(code>=6000&&code<=6008)return "媒体需要受支持的 DRM 授权；当前导入播放不提供此授权。";
  return "播放器失败（代码 "+code+"），可手动重试或更换视频。";
 }
 static boolean canTryAlternative(int code,int http){return http!=401&&http!=403&&http!=429&&code!=2006&&code!=-4&&!(code>=6000&&code<=6008);}
}
