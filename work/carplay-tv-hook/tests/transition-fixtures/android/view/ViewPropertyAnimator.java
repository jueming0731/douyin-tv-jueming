package android.view;
public class ViewPropertyAnimator {
 private final View target;private float nextAlpha;public long duration;public Runnable endAction;public int cancels;public boolean started;
 public ViewPropertyAnimator(View target){this.target=target;}
 public void cancel(){cancels++;started=false;}
 public ViewPropertyAnimator alpha(float value){nextAlpha=value;return this;}
 public ViewPropertyAnimator setDuration(long value){duration=value;return this;}
 public ViewPropertyAnimator setInterpolator(android.animation.TimeInterpolator value){return this;}
 public ViewPropertyAnimator withEndAction(Runnable value){endAction=value;return this;}
 public void start(){started=true;}
 public void complete(){target.setAlpha(nextAlpha);Runnable callback=endAction;started=false;if(callback!=null)callback.run();}
}
