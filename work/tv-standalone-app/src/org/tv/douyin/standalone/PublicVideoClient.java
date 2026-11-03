package org.tv.douyin.standalone;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class PublicVideoClient {
 private volatile HttpURLConnection active;
 private volatile boolean cancelled;
 void cancel(){cancelled=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
 PublicVideo fetch(String id)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(PublicVideo.endpoint(id)).openConnection();
  active=c;if(cancelled){c.disconnect();throw new IOException("请求已取消");}
  c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);
  c.setRequestProperty("Accept","application/json");
  try{
   int status=c.getResponseCode();if(status!=200)throw new IOException(PublicVideo.httpError(status));
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
    byte[] buffer=new byte[4096];int n;long deadline=System.nanoTime()+15000000000L;
    while((n=in.read(buffer))!=-1){if(out.size()+n>262144)throw new IOException("官方响应过大");if(System.nanoTime()>deadline)throw new SocketTimeoutException();out.write(buffer,0,n);}
    return PublicVideo.parse(id,new String(out.toByteArray(),StandardCharsets.UTF_8));
   }
  }catch(SocketTimeoutException e){throw new IOException("官方接口连接超时，请检查网络后重试。");}
  finally{c.disconnect();active=null;}
 }
}
