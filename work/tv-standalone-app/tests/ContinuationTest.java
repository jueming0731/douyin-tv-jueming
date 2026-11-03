package org.tv.douyin.standalone;
public final class ContinuationTest {
 static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  PlaybackSelection s=new PlaybackSelection(5,0);
  check(s.step(1)==1);check(s.step(1)==2);check(s.step(1)==3); // no presented frame between presses
  check(s.step(-1)==2);check(s.target()==2); // newest reverse intent replaces pending target
  s.reset(4);check(s.step(1)==-1);check(s.target()==4);check(s.step(-1)==3);
  s.reset(-1);check(s.target()==0);check(s.step(-1)==-1);check(s.step(9)==-1);
  s=new PlaybackSelection(0,0);check(s.target()==-1);check(s.step(1)==-1);
  s=new PlaybackSelection(1,9);check(s.target()==0);check(s.step(1)==-1);
  for(String u:new String[]{"https://www.douyin.com/","https://douyin.com/video/123","https://sso.douyin.com/login","https://www.douyin.com:443/"})check(OfficialWebPolicy.allowed(u));
  for(String u:new String[]{null,"","javascript:alert(1)","http://www.douyin.com/","https://douyin.com.evil.test/","https://evildouyin.com/","https://x@www.douyin.com/","https://www.douyin.com:8443/","file:///etc/passwd","intent://login"})check(!OfficialWebPolicy.allowed(u));
  System.out.println("Continuation: "+checks+" checks passed (intent and navigation policy, not online video)");
 }
}
