package org.tv.douyin.standalone;
import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.util.*;
/** Private bounded library; no cookies, passwords, analytics or network fetches. */
final class Library {
 static final int MAX_BYTES=262144,MAX_ITEMS=100;
 static List<MediaEntry> parse(InputStream input)throws Exception{
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
  while((n=input.read(buffer))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("列表超过 256 KB");out.write(buffer,0,n);}
  JSONObject root=new JSONObject(new String(out.toByteArray(),"UTF-8"));
  if(root.getInt("version")!=1)throw new IOException("不支持的列表版本");JSONArray rows=root.getJSONArray("items");
  if(rows.length()==0||rows.length()>MAX_ITEMS)throw new IOException("列表需要 1–100 条视频");
  ArrayList<MediaEntry> result=new ArrayList<>();HashSet<String> ids=new HashSet<>();
  for(int i=0;i<rows.length();i++){
   JSONObject r=rows.getJSONObject(i);
   if(r.has("headers")||r.has("cookie")||r.has("authorization"))throw new IOException("不导入登录凭据或自定义请求头");
   MediaEntry e=new MediaEntry(r.getString("id"),r.getString("title"),r.getString("url"),r.optLong("expires",0),r.optString("mime",""),r.optInt("width",0),r.optInt("height",0),r.optInt("fps",0));
   if(!ids.add(e.id))throw new IOException("视频 ID 重复");result.add(e);
  }return result;
 }
 static List<MediaEntry> load(Context c)throws Exception{
  AtomicFile f=new AtomicFile(new File(c.getFilesDir(),"library.json"));if(!f.getBaseFile().exists())return new ArrayList<>();
  try(InputStream in=f.openRead()){return parse(in);}
 }
 static void save(Context c,List<MediaEntry> items)throws Exception{
  JSONArray rows=new JSONArray();for(MediaEntry e:items)rows.put(new JSONObject().put("id",e.id).put("title",e.title).put("url",e.urls.get(0)).put("expires",e.expiresSeconds).put("mime",e.mime).put("width",e.width).put("height",e.height).put("fps",e.fps));
  byte[] bytes=new JSONObject().put("version",1).put("items",rows).toString().getBytes("UTF-8");if(bytes.length>MAX_BYTES)throw new IOException("列表过大");
  AtomicFile f=new AtomicFile(new File(c.getFilesDir(),"library.json"));FileOutputStream out=null;
  try{out=f.startWrite();out.write(bytes);f.finishWrite(out);}catch(Exception failed){if(out!=null)f.failWrite(out);throw failed;}
 }
 static void clear(Context c){new AtomicFile(new File(c.getFilesDir(),"library.json")).delete();c.getSharedPreferences("library",0).edit().clear().apply();}
}
