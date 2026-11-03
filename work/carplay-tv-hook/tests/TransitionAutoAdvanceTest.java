import android.view.View;
import org.tv.douyin.patch.TransitionPolicy;
import org.tv.douyin.patch.AutoAdvance;
import com.ss.android.ugc.aweme.carplay.autoplay.AutoPlayManager;

public class TransitionAutoAdvanceTest {
 public static class Holder {public View mCoverView,p;public boolean n=true;public Object c0=new Object();Holder(View value){mCoverView=value;}}
 public static class OutputHolder extends Holder {public android.view.Surface m=new android.view.Surface();OutputHolder(View value){super(value);p=new View();}}
 public static class Event {public Object d;Event(Object value){d=value;}}
 public static class Pager extends View {public int index=-1;public boolean smooth;public void f(int value,boolean animated){index=value;smooth=animated;}}
 public static class Recycler extends android.view.ViewGroup {public Holder holder;public Holder findViewHolderForAdapterPosition(int position){return holder;}}
 public static class RealPager extends android.view.ViewGroup {
  public int index;public boolean fail,protectedWhenStopped;public Holder holder;
  public int getCurrentItem(){return index;}
  public void f(int value,boolean animated){protectedWhenStopped=holder.mCoverView.getVisibility()==View.VISIBLE;if(fail)throw new IllegalStateException("rejected");index=value;}
 }
 static int checks;
 static void check(boolean okay,String message){checks++;if(!okay)throw new AssertionError(message);}
 public static void main(String[] args){
  View cover=new View();Holder holder=new Holder(cover);
  Event preparing=new Event(new f.b.a.a.a.q0.e.n1$r()),firstFrame=new Event(new f.b.a.a.a.q0.e.n1$i()),resume=new Event(new f.b.a.a.a.q0.e.n1$p());
  TransitionPolicy.showCover(cover);
  check(TransitionPolicy.keepCoverUntilFirstFrame(holder,preparing),"StartToPlay must never expose an unrendered black surface");
  check(TransitionPolicy.keepCoverUntilFirstFrame(holder,resume),"Early pause/resume before first frame must keep cover");
  check(!TransitionPolicy.keepCoverUntilFirstFrame(holder,firstFrame),"Actual first frame may reveal native video");
  check(!TransitionPolicy.keepCoverUntilFirstFrame(holder,resume),"Normal resume after first frame must not keep stale cover");
  TransitionPolicy.hideCover(cover);
  check(cover.getVisibility()==View.VISIBLE&&!cover.animator.started&&cover.getAlpha()==1f,"First frame keeps an opaque cover without an alpha fade");
  cover.frame();check(cover.getVisibility()==View.VISIBLE,"One UI traversal cannot expose the surface yet");
  cover.frame();check(cover.getVisibility()==View.VISIBLE&&cover.frames.size()==1,"Second stable traversal schedules reveal after its draw");
  TransitionPolicy.keepCoverUntilFirstFrame(holder,firstFrame);TransitionPolicy.hideCover(cover);
  check(cover.frames.size()==1&&cover.observer.listeners.size()==1,"Repeated same-generation first frame does not reset or duplicate waiting");
  cover.frame();check(cover.getVisibility()==View.GONE&&cover.getAlpha()==1f,"Stable draw barrier removes cover atomically at full alpha");
  check(cover.observer.listeners.isEmpty()&&cover.attaches.isEmpty()&&cover.frames.isEmpty(),"Revealed cover leaves no permanent observer or frame loop");
  TransitionPolicy.showCover(cover);TransitionPolicy.hideCover(cover);cover.frame();cover.frame();Runnable stale=cover.frames.get(0);
  TransitionPolicy.showCover(cover);stale.run();
  check(cover.getVisibility()==View.VISIBLE&&cover.getAlpha()==1f,"Canceled older draw callback cannot hide a newly rebound video cover");
  check(cover.observer.listeners.isEmpty()&&cover.frames.isEmpty(),"Show/rebind removes old observer and queued callback");
  check(TransitionPolicy.keepCoverUntilFirstFrame(holder,resume),"Rebind resets first-frame readiness");
  View root=new View();cover.parent=root;TransitionPolicy.hideCover(cover);cover.frame();cover.frame();stale=cover.frames.get(0);TransitionPolicy.releaseRoot(root);stale.run();
  check(cover.getVisibility()==View.VISIBLE&&cover.getAlpha()==1f,"Destroyed-root cleanup cancels and invalidates old callbacks");
  check(cover.observer.listeners.isEmpty()&&cover.attaches.isEmpty(),"Destroyed root removes draw and attach listeners");
  View detached=new View();detached.attached=false;TransitionPolicy.hideCover(detached);
  check(detached.frames.isEmpty()&&detached.observer.listeners.isEmpty(),"Detached first-frame waits without scheduling orphan frames");
  detached.attach();detached.frame();detached.frame();detached.frame();check(detached.getVisibility()==View.GONE,"Same-generation attach resumes reveal instead of leaving a permanent cover");
  View recycled=new View();TransitionPolicy.hideCover(recycled);recycled.frame();recycled.frame();stale=recycled.frames.get(0);recycled.detach();stale.run();
  check(recycled.getVisibility()==View.VISIBLE&&recycled.frames.isEmpty(),"Detach invalidates queued reveal before it can expose a recycled surface");
  TransitionPolicy.showCover(recycled);recycled.attach();recycled.frame();recycled.frame();recycled.frame();
  check(recycled.getVisibility()==View.VISIBLE&&recycled.attaches.isEmpty(),"Rebound detached holder cannot reuse the old first-frame readiness");
  View modelCover=new View();Holder modelHolder=new Holder(modelCover);TransitionPolicy.showCover(modelCover);TransitionPolicy.keepCoverUntilFirstFrame(modelHolder,firstFrame);TransitionPolicy.hideCover(modelCover);modelCover.frame();modelCover.frame();modelHolder.c0=new Object();modelCover.frame();
  check(modelCover.getVisibility()==View.VISIBLE&&modelCover.observer.listeners.isEmpty(),"Binding-object replacement rejects an old reveal even without a show callback");
  check(TransitionPolicy.keepCoverUntilFirstFrame(modelHolder,resume),"Binding replacement cannot reuse prior video's first-frame readiness on resume");
  TransitionPolicy.keepCoverUntilFirstFrame(modelHolder,firstFrame);TransitionPolicy.hideCover(modelCover);modelCover.frame();modelCover.frame();
  Holder replacement=new Holder(modelCover);TransitionPolicy.keepCoverUntilFirstFrame(replacement,firstFrame);TransitionPolicy.hideCover(modelCover);
  check(modelCover.frames.isEmpty()&&modelCover.observer.listeners.size()==1,"Different holder for one cover invalidates pending reveal and starts its own barrier");
  modelCover.frame();modelCover.frame();modelCover.frame();check(modelCover.getVisibility()==View.GONE,"Replacement holder's own stable first frame reveals normally");
  View bufferCover=new View();OutputHolder bufferHolder=new OutputHolder(bufferCover);bufferHolder.p=new android.view.SurfaceView();TransitionPolicy.showCover(bufferCover);TransitionPolicy.keepCoverUntilFirstFrame(bufferHolder,firstFrame);TransitionPolicy.hideCover(bufferCover);bufferCover.frame();bufferCover.frame();bufferCover.frame();
  check(bufferCover.getVisibility()==View.VISIBLE&&android.view.PixelCopy.pending.size()==1,"SurfaceView cover waits for actual buffer availability");
  android.view.PixelCopy.complete(android.view.PixelCopy.ERROR_SOURCE_NO_DATA);bufferCover.frame();bufferCover.frame();check(bufferCover.getVisibility()==View.VISIBLE&&android.view.PixelCopy.pending.size()==1,"No-data Surface buffer retries without exposing black");
  android.view.PixelCopy.complete(android.view.PixelCopy.SUCCESS);bufferCover.frame();check(bufferCover.getVisibility()==View.GONE&&android.view.PixelCopy.last.recycled,"Ready buffer reveals and releases tiny sample");
  TransitionPolicy.showCover(bufferCover);TransitionPolicy.keepCoverUntilFirstFrame(bufferHolder,firstFrame);TransitionPolicy.hideCover(bufferCover);bufferCover.frame();bufferCover.frame();bufferCover.frame();TransitionPolicy.showCover(bufferCover);android.view.PixelCopy.complete(android.view.PixelCopy.SUCCESS);bufferCover.frame();check(bufferCover.getVisibility()==View.VISIBLE,"Stale PixelCopy cannot reveal new video");
  View textureCover=new View();OutputHolder textureHolder=new OutputHolder(textureCover);textureHolder.p=new android.view.TextureView();TransitionPolicy.showCover(textureCover);TransitionPolicy.keepCoverUntilFirstFrame(textureHolder,preparing);TransitionPolicy.keepCoverUntilFirstFrame(textureHolder,firstFrame);TransitionPolicy.hideCover(textureCover);textureCover.frame();textureCover.frame();textureCover.frame();check(textureCover.getVisibility()==View.VISIBLE,"Decoder notification alone does not reveal unlatched TextureView");TransitionPolicy.onTextureUpdated(textureHolder.p);textureCover.frame();check(textureCover.getVisibility()==View.GONE,"Latched texture frame permits stable reveal");
  TransitionPolicy.showCover(textureCover);TransitionPolicy.keepCoverUntilFirstFrame(textureHolder,preparing);TransitionPolicy.keepCoverUntilFirstFrame(textureHolder,firstFrame);TransitionPolicy.hideCover(textureCover);textureCover.frame();textureCover.frame();textureCover.frame();check(textureCover.getVisibility()==View.VISIBLE,"Previous video's texture update cannot count for recycled view");TransitionPolicy.onTextureUpdated(textureHolder.p);textureCover.frame();check(textureCover.getVisibility()==View.GONE,"Recycled texture needs its own update");
  View moving=new View();TransitionPolicy.hideCover(moving);moving.frame();moving.y=40;moving.frame();moving.y=80;moving.frame();
  check(moving.frames.isEmpty()&&moving.getVisibility()==View.VISIBLE,"Native pager movement keeps opaque cover until geometry stabilizes");
  moving.frame();moving.frame();check(moving.getVisibility()==View.GONE,"Pager settling still reveals normally");
  View layoutCover=new View(),layoutParent=new View();layoutCover.parent=layoutParent;TransitionPolicy.hideCover(layoutCover);layoutCover.frame();layoutCover.frame();layoutParent.layoutRequested=true;layoutCover.frame();
  check(layoutCover.getVisibility()==View.VISIBLE,"Layout requested between traversal and reveal invalidates the barrier");
  layoutParent.layoutRequested=false;layoutCover.frame();layoutCover.frame();layoutCover.frame();check(layoutCover.getVisibility()==View.GONE,"Layout completion can restart and finish the barrier");
  View surfaceCover=new View(),surface=new View();Holder surfaceHolder=new Holder(surfaceCover);surfaceHolder.p=surface;
  TransitionPolicy.showCover(surfaceCover);TransitionPolicy.keepCoverUntilFirstFrame(surfaceHolder,firstFrame);TransitionPolicy.hideCover(surfaceCover);surfaceCover.frame();surface.width=1280;surfaceCover.frame();
  check(surfaceCover.frames.isEmpty(),"Decoded surface resize has its own stable geometry check");
  surfaceCover.frame();surfaceCover.frame();check(surfaceCover.getVisibility()==View.GONE,"Stable resized surface can reveal");
  View swapCover=new View(),oldSurface=new View(),newSurface=new View();Holder swapHolder=new Holder(swapCover);swapHolder.p=oldSurface;
  TransitionPolicy.showCover(swapCover);TransitionPolicy.keepCoverUntilFirstFrame(swapHolder,firstFrame);TransitionPolicy.hideCover(swapCover);swapCover.frame();swapCover.frame();Runnable oldReveal=swapCover.frames.get(0);
  oldSurface.detach();swapHolder.p=newSurface;TransitionPolicy.keepCoverUntilFirstFrame(swapHolder,firstFrame);TransitionPolicy.hideCover(swapCover);oldReveal.run();
  check(swapCover.getVisibility()==View.VISIBLE&&swapCover.observer.listeners.size()==1,"Replacing a render surface invalidates its previous pending reveal");
  swapCover.frame();swapCover.frame();swapCover.frame();check(swapCover.getVisibility()==View.GONE&&swapCover.observer.listeners.isEmpty(),"Same-model first frame from replacement surface can complete its own barrier");
  View staleSurfaceCover=new View();Holder staleSurfaceHolder=new Holder(staleSurfaceCover);staleSurfaceHolder.p=new View();
  TransitionPolicy.showCover(staleSurfaceCover);TransitionPolicy.keepCoverUntilFirstFrame(staleSurfaceHolder,firstFrame);TransitionPolicy.hideCover(staleSurfaceCover);staleSurfaceCover.frame();staleSurfaceCover.frame();staleSurfaceHolder.p=new View();staleSurfaceCover.frame();
  check(staleSurfaceCover.getVisibility()==View.VISIBLE&&staleSurfaceCover.observer.listeners.isEmpty(),"Renderer replacement without its own first frame must not reveal using old callback");
  View noObserver=new View();noObserver.observer=null;TransitionPolicy.hideCover(noObserver);noObserver.frame();noObserver.frame();noObserver.frame();
  check(noObserver.getVisibility()==View.GONE&&noObserver.frames.isEmpty()&&noObserver.attaches.isEmpty(),"Unavailable observer has a bounded native-first-frame fallback");
  View canceledDraw=new View();boolean[] postpone={true};canceledDraw.observer.addOnPreDrawListener(()->!postpone[0]);
  TransitionPolicy.hideCover(canceledDraw);canceledDraw.frame();canceledDraw.frame();canceledDraw.frame();
  check(canceledDraw.observer.acceptedDraws==0&&canceledDraw.getVisibility()==View.VISIBLE,"Canceled native pre-draws cannot count as a presented UI traversal or remove the cover");
  postpone[0]=false;canceledDraw.frame();check(canceledDraw.getVisibility()==View.VISIBLE,"First accepted draw after postponement still retains the cover");
  canceledDraw.frame();canceledDraw.frame();check(canceledDraw.getVisibility()==View.GONE&&canceledDraw.observer.drawListeners.isEmpty(),"Two accepted stable draws finish the handoff and release draw listeners");
  View outputCover=new View();OutputHolder outputHolder=new OutputHolder(outputCover);
  TransitionPolicy.showCover(outputCover);TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,firstFrame);TransitionPolicy.hideCover(outputCover);outputCover.frame();outputCover.frame();outputHolder.m=null;outputCover.frame();
  check(outputCover.getVisibility()==View.VISIBLE&&outputCover.observer.drawListeners.isEmpty(),"Destroyed output Surface behind the same View invalidates a queued reveal");
  check(TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,resume),"Destroyed output cannot reuse first-frame readiness on resume");
  check(TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,firstFrame),"A first-frame event without a live output Surface cannot expose the cover");
  outputHolder.m=new android.view.Surface();TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,firstFrame);TransitionPolicy.hideCover(outputCover);outputCover.frame();outputCover.frame();outputHolder.m=new android.view.Surface();outputCover.frame();
  check(outputCover.getVisibility()==View.VISIBLE,"Replacement output behind the same View cannot reuse an old reveal");
  TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,firstFrame);TransitionPolicy.hideCover(outputCover);outputCover.frame();outputCover.frame();outputCover.frame();
  check(outputCover.getVisibility()==View.GONE,"Replacement output with its own first frame and stable draws reveals normally");
  TransitionPolicy.showCover(outputCover);TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,firstFrame);TransitionPolicy.hideCover(outputCover);outputCover.frame();outputCover.frame();outputHolder.m.release();outputCover.frame();
  check(outputCover.getVisibility()==View.VISIBLE&&TransitionPolicy.keepCoverUntilFirstFrame(outputHolder,resume),"Released Surface wrapper invalidates pending reveal and resume readiness");
  View nativeRebind=new View();boolean[] once={true};
  nativeRebind.observer.addOnDrawListener(()->{if(once[0]){once[0]=false;TransitionPolicy.showCover(nativeRebind);}});
  TransitionPolicy.hideCover(nativeRebind);nativeRebind.frame();android.os.Handler.drain();nativeRebind.frame();
  check(nativeRebind.getVisibility()==View.VISIBLE&&nativeRebind.observer.drawListeners.size()==1&&nativeRebind.attaches.isEmpty(),"Native rebind during OnDraw defers listener removal safely and leaves only native listener");
  View nativeDetach=new View();boolean[] detachOnce={true};
  nativeDetach.observer.addOnDrawListener(()->{if(detachOnce[0]){detachOnce[0]=false;nativeDetach.detach();}});
  TransitionPolicy.hideCover(nativeDetach);nativeDetach.frame();android.os.Handler.drain();
  check(!nativeDetach.isAttachedToWindow()&&nativeDetach.observer.drawListeners.size()==1&&nativeDetach.frames.isEmpty(),"OnDraw detach without reattachment still removes the old draw listener on the main Looper and queues no detached frame");
  android.util.Log.entries.clear();View logCover=new View();Holder logHolder=new Holder(logCover);boolean[] logsBlocked={true};logCover.observer.addOnPreDrawListener(()->!logsBlocked[0]);
  TransitionPolicy.showCover(logCover);TransitionPolicy.keepCoverUntilFirstFrame(logHolder,firstFrame);TransitionPolicy.hideCover(logCover);
  for(int i=0;i<30;i++){TransitionPolicy.keepCoverUntilFirstFrame(logHolder,firstFrame);TransitionPolicy.hideCover(logCover);logCover.frame();}
  check(android.util.Log.entries.size()==2,"Canceled draws and repeated first-frame effects produce no repeated transition diagnostics");
  logsBlocked[0]=false;logCover.frame();logCover.frame();logCover.frame();logCover.frame();
  check(android.util.Log.entries.size()==3&&android.util.Log.entries.get(0).contains("action=show")&&android.util.Log.entries.get(1).contains("action=first_frame")&&android.util.Log.entries.get(2).contains("action=removed")&&android.util.Log.entries.get(2).contains("draws=2"),"Show, first-frame and actual removal each log once with a correlated draw barrier");
  Pager pager=new Pager();check(TransitionPolicy.movePager(pager,3)&&pager.index==3&&pager.smooth,"Remote switching must use the shipped smooth pager path");
  check(!TransitionPolicy.movePager(null,1)&&!TransitionPolicy.movePager(pager,-1),"Invalid pager input is bounded");
  View outgoingCover=new View();outgoingCover.setVisibility(View.GONE);Holder outgoingHolder=new Holder(outgoingCover);
  RealPager realPager=new RealPager();Recycler recycler=new Recycler();recycler.holder=outgoingHolder;realPager.holder=outgoingHolder;realPager.child=recycler;
  TransitionPolicy.keepCoverUntilFirstFrame(outgoingHolder,firstFrame);
  check(TransitionPolicy.movePager(realPager,1)&&realPager.protectedWhenStopped,"Outgoing page must be covered before native selection can clear its player");
  check(TransitionPolicy.keepCoverUntilFirstFrame(outgoingHolder,firstFrame),"Late old-player first frame cannot uncover the departing page");
  TransitionPolicy.hideCover(outgoingCover);outgoingCover.frame();outgoingCover.frame();outgoingCover.frame();
  check(outgoingCover.getVisibility()==View.VISIBLE,"Departing cover survives until native recycle/restart");
  TransitionPolicy.showCover(outgoingCover);TransitionPolicy.keepCoverUntilFirstFrame(outgoingHolder,firstFrame);TransitionPolicy.hideCover(outgoingCover);outgoingCover.frame();outgoingCover.frame();outgoingCover.frame();
  check(outgoingCover.getVisibility()==View.GONE,"Re-entering the old holder can render and reveal normally");
  realPager.fail=true;outgoingCover.setAlpha(.8f);
  check(!TransitionPolicy.movePager(realPager,2)&&outgoingCover.getVisibility()==View.GONE&&outgoingCover.getAlpha()==.8f,"Rejected native move restores old cover visibility and alpha");
  AutoPlayManager.state=0;check(AutoAdvance.isEnabled(),"Native setting enabled");check(AutoAdvance.allowedForCurrentScene(),"Native current scene eligible");
  AutoPlayManager.state=12;check(AutoAdvance.isEnabled(),"Temporary seek/background blockers do not alter checkbox state");check(!AutoAdvance.allowedForCurrentScene(),"Native runtime blockers remain effective");
  AutoAdvance.setEnabled(null,false);check(AutoPlayManager.state==13&&!AutoAdvance.isEnabled(),"Disable preserves all unrelated native state bits");check(AutoPlayManager.persisted==9&&AutoPlayManager.disables==1,"Disable must call native persisted setting implementation");
  AutoAdvance.setEnabled(null,true);check(AutoPlayManager.state==12&&AutoAdvance.isEnabled(),"Enable preserves temporary blockers");check(AutoPlayManager.persisted==8&&AutoPlayManager.enables==1,"Enable must call native persisted implementation");
  AutoPlayManager.state=AutoPlayManager.persisted;check(AutoAdvance.isEnabled(),"Restored native persisted token retains enabled setting");
  System.out.println("Transition/AutoAdvance: "+checks+" checks passed (opaque draw barrier, stable pager/layout/surface, epoch and binding races, detach/rebind, native persisted setting)");
 }
}
