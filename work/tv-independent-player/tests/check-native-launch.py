#!/usr/bin/env python3
"""Exercise the actual launch bridge against explicit Android/native lifecycle fixtures."""
import os, subprocess, tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[3]; src=repo/'work/carplay-tv-hook/src/org/tv/douyin/patch'
java=Path(os.environ['JAVA_HOME'])/'bin'
fixtures={
'android/os/Looper.java': 'package android.os; public class Looper { static final Looper L=new Looper(); public static Looper myLooper(){return L;} public static Looper getMainLooper(){return L;} }',
'android/os/Bundle.java': 'package android.os; import java.util.*; public class Bundle { public final Map<String,Object> data=new HashMap<>(); public void putString(String k,String v){data.put(k,v);} public void putStringArrayList(String k,ArrayList<String> v){data.put(k,v);} public void putLong(String k,long v){data.put(k,v);} public void putInt(String k,int v){data.put(k,v);} }',
'android/content/Intent.java': 'package android.content; import android.os.Bundle; import java.util.*; public class Intent { public String action,pkg,cls; public boolean paused; public ArrayList<Bundle> rows; public Intent(String a){action=a;} public Intent setClassName(String p,String c){pkg=p;cls=c;return this;} public void putParcelableArrayListExtra(String k,ArrayList<Bundle> v){rows=v;} public void putExtra(String k,boolean v){paused=v;} }',
'android/app/Activity.java': 'package android.app; import android.content.Intent; public class Activity { public Intent launched; public boolean fail; public void startActivity(Intent i){if(fail)throw new IllegalStateException(); launched=i;} }',
'org/tv/douyin/patch/MediaSourceResolver.java': 'package org.tv.douyin.patch; import java.util.*; public class MediaSourceResolver { static List<PublicPlaybackSource> sources; static List<PublicPlaybackSource> publicPlaybackWindow(Object p){return sources;} }',
'org/tv/douyin/patch/QualityPolicy.java': 'package org.tv.douyin.patch; public class QualityPolicy { public static boolean togglePlayback(){f.b.a.a.a.q0.e.o.paused=!f.b.a.a.a.q0.e.o.paused;return true;} }',
'f/b/a/a/a/q0/e/o.java': 'package f.b.a.a.a.q0.e; public class o { public static Object b=new Aweme(); public static final o p=new o(); public static boolean paused,ack=true; public boolean j(){return paused;} public void p(boolean u,boolean a){if(ack)paused=true;} public static class Aweme {public String getAid(){return "123";}} }',
'org/tv/douyin/patch/LaunchTest.java': '''package org.tv.douyin.patch;
import android.app.Activity; import java.util.*; import f.b.a.a.a.q0.e.o;
public class LaunchTest {
 static int checks; static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  PublicPlaybackSource s=new PublicPlaybackSource("123",Collections.singletonList("https://cdn.example/a?sig=x"),4102444800L,"video/avc",640,360,30);
  MediaSourceResolver.sources=Collections.singletonList(s);
  Activity a=new Activity();check(IndependentPlayerLaunch.open(a,new Object()));check(o.paused);check(!a.launched.paused);check(a.launched.pkg.equals("org.tv.douyin.playerlab"));check(a.launched.rows.get(0).data.size()==7);
  a=new Activity();check(IndependentPlayerLaunch.open(a,new Object()));check(a.launched.paused);
  o.paused=false;a=new Activity();a.fail=true;check(!IndependentPlayerLaunch.open(a,new Object()));check(!o.paused);
  o.paused=true;a=new Activity();a.fail=true;check(!IndependentPlayerLaunch.open(a,new Object()));check(o.paused);
  o.paused=false;o.ack=false;a=new Activity();check(!IndependentPlayerLaunch.open(a,new Object()));check(a.launched==null);
  o.ack=true;MediaSourceResolver.sources=Collections.emptyList();check(!IndependentPlayerLaunch.open(a,new Object()));check(!o.paused);
  System.out.println("Native launch: "+checks+" checks passed (fixtures only)");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='native-launch-') as out:
 root=Path(out)
 for name,body in fixtures.items():
  p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body)
 subprocess.run([str(java/'javac'),'--release','8','-d',out,str(src/'PublicPlaybackSource.java'),str(src/'IndependentPlayerLaunch.java'),*map(str,root.rglob('*.java'))],check=True)
 subprocess.run([str(java/'java'),'-ea','-cp',out,'org.tv.douyin.patch.LaunchTest'],check=True)
