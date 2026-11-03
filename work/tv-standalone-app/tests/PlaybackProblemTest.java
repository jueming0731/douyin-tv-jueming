package org.tv.douyin.standalone;
public final class PlaybackProblemTest {
 private static int checks;private static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args){
  for(int status:new int[]{401,403}){check(PlaybackProblem.message(2004,status).contains("不能据此判定非公开视频"));check(!PlaybackProblem.canTryAlternative(2004,status));}
  check(!PlaybackProblem.canTryAlternative(2004,429));check(PlaybackProblem.message(2004,429).contains("稍后"));
  for(int status:new int[]{404,410})check(PlaybackProblem.message(2004,status).contains("更新来源"));
  check(PlaybackProblem.message(2004,503).contains("服务暂时不可用"));check(PlaybackProblem.message(2004,418).contains("HTTP 418"));
  check(PlaybackProblem.message(2001,0).contains("网络连接失败"));check(PlaybackProblem.message(2002,0).contains("超时"));
  check(PlaybackProblem.message(2005,0).contains("不存在"));check(!PlaybackProblem.canTryAlternative(2006,0));
  check(PlaybackProblem.message(3002,0).contains("媒体格式"));check(PlaybackProblem.message(4001,0).contains("硬件解码"));
  check(PlaybackProblem.message(6008,0).contains("DRM"));check(!PlaybackProblem.canTryAlternative(6008,0));
  check(PlaybackProblem.message(0,0).contains("手动重试"));check(PlaybackProblem.canTryAlternative(2002,0));
  System.out.println("Playback problems: "+checks+" checks passed (classification only, no network/decoder)");
 }
}
