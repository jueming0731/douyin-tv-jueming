package com.ss.android.ugc.aweme.carplay.autoplay;
public class AutoPlayManager {
 public static int state,persisted,enables,disables;
 public static boolean b(){return (state&1)==0;}
 public static void c(){enables++;state&=~1;persisted=state&~4;}
 public static void d(){disables++;state|=1;persisted=state&~4;}
 public static boolean h(String scene){return state==0&&scene.equals("homepage_hot");}
}
