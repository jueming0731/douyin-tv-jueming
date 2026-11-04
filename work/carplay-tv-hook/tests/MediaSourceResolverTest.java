package org.tv.douyin.patch;

import android.os.Handler;
import fixture2.*;
import f.b.a.a.a.q0.e.o;
import java.lang.reflect.*;
import java.lang.ref.WeakReference;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MediaSourceResolverTest {
 static int checks;
 static void eq(Object value,Object expected,String why){if(!Objects.equals(value,expected))throw new AssertionError(why+": "+value+" != "+expected);checks++;}
 static Object field(String name)throws Exception{Field f=MediaSourceResolver.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
 static void set(String name,Object value)throws Exception{Field f=MediaSourceResolver.class.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
 static void idle()throws Exception{long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(Boolean.TRUE.equals(field("workerRunning"))){if(System.nanoTime()>until)throw new AssertionError("worker timeout");Thread.sleep(2);}}
 static void preloadIdle()throws Exception{Field f=NativePreload.class.getDeclaredField("running");f.setAccessible(true);long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(f.getBoolean(null)){if(System.nanoTime()>until)throw new AssertionError("preload worker timeout");Thread.sleep(2);}}
 static void reset()throws Exception{idle();MediaSourceResolver.invalidateWindow();preloadIdle();com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.clear();com.google.android.exoplayer2.upstream.cache.CacheWriter.entered=null;com.google.android.exoplayer2.upstream.cache.CacheWriter.release=null;for(String key:new String[]{"originals","originalAwemes","cache","pending","desired"})((Map<?,?>)field(key)).clear();((List<?>)field("batches")).clear();set("currentVideo",new WeakReference<Object>(null));set("currentId",null);set("isolatedClient",null);bb.x.requests.clear();bb.z.cancels=0;bb.g0.declared=-1;Handler.queue=true;Handler.drain();QualityPolicy.setSourceUpgradeVisible(false);o.stops=o.plays=0;o.stopped=o.paused=o.preparing=false;o.active=new f.b.a.a.a.q0.h.d(o.player);f.b.a.a.a.q0.h.d.rejectBlockingReads=false;f.b.a.a.a.q0.h.d.blockingReads=0;android.util.Log.messages.clear();}
 static String lastResolve(){synchronized(android.util.Log.messages){for(int i=android.util.Log.messages.size()-1;i>=0;i--){String line=android.util.Log.messages.get(i);if(line.startsWith("mediaResolve="))return line;}}throw new AssertionError("missing resolver telemetry");}
 static String address(int width,int height,String hash){return "{\"width\":"+width+",\"height\":"+height+",\"file_hash\":\""+hash+"\",\"url_list\":[\"https://cdn.example.test/ordinary.mp4?signature=unchanged\"]}";}
 static String media(int shortEdge){int width=shortEdge==1440?2560:shortEdge==1080?1920:shortEdge==720?1280:1024;return "{\"cdn_url_expired\":4102444800,\"bit_rate\":[{\"is_h265\":0,\"is_bytevc1\":0,\"FPS\":30,\"bit_rate\":1446254,\"gear_name\":\"normal_"+shortEdge+"\",\"play_addr\":"+address(width,shortEdge,"file-"+shortEdge)+"}]}";}
 static String payload(String id,int resolution){return "{\"status_code\":0,\"aweme_list\":[{\"aweme_id\":\"9999999\",\"video\":"+media(2160)+"},{\"aweme_id\":\""+id+"\",\"status\":{\"is_delete\":false,\"private_status\":0},\"author\":{\"private_field\":\"must-not-copy\"},\"video\":"+media(resolution)+"}]}";}
 static Video video(int resolution)throws Exception{return (Video)MediaSourceResolver.parseSameId(payload("12345",resolution),"12345",Video.class);}
 static String requested(bb.a0 request){try{return URLDecoder.decode(request.url.substring(request.url.lastIndexOf("aweme_id=")+9),"UTF-8");}catch(Exception e){throw new RuntimeException(e);}}
 static void allowHardware()throws Exception{Field f=QualityPolicy.class.getDeclaredField("codecSupport");f.setAccessible(true);Map<String,Boolean> support=(Map<String,Boolean>)f.get(null);for(int[] size:new int[][]{{1024,576},{1280,720},{1920,1080},{2560,1440}})for(int bitrate:new int[]{0,700000,1446254})for(int fps:new int[]{0,30})support.put("video/avc:"+size[0]+"x"+size[1]+":"+fps+":"+bitrate,true);}
 static void parse()throws Exception{
  Video selected=(Video)MediaSourceResolver.parseSameId(payload("123",1080),"123",Video.class);
  eq(selected.rates.get(0).address.width,1920,"strict same-ID media retained");eq(selected.rates.size(),1,"other recommendation video never merged");
  eq(selected.atomic.get(),null,"normal video constructor initializes selected-result Atomic");
  eq(MediaSourceResolver.parseSameId(payload("123",1080).replace("\"private_status\":0","\"private_status\":1"),"123",Video.class),null,"private supplement rejected");
  eq(MediaSourceResolver.parseSameId(payload("123",1080).replace("\"is_delete\":false","\"is_delete\":true"),"123",Video.class),null,"deleted supplement rejected");
  eq(MediaSourceResolver.parseSameId(payload("123",1080).replace("\"status\":{\"is_delete\":false,\"private_status\":0},",""),"123",Video.class),null,"unknown anonymous visibility rejected");
  eq(MediaSourceResolver.parseSameId(payload("456",1080),"123",Video.class),null,"mismatched video identity rejected");
  eq(MediaSourceResolver.parseSameId("{\"status_code\":8,\"aweme_list\":[]}","123",Video.class),null,"auth/error status not bypassed");
  eq(MediaSourceResolver.parseSameId("{\"status_code\":0,\"aweme_list\":[{\"aweme_id\":123,\"video\":"+media(1080)+"}]}","123",Video.class),null,"ID type is not coerced");
  eq(MediaSourceResolver.parseSameId("{\"status_code\":0,\"aweme_list\":[{\"aweme_id\":\"123\",\"video\":null}]}","123",Video.class),null,"missing media rejected");
 }
 static void pipeline()throws Exception{
  reset();allowHardware();Video a=video(576),b=video(576),c=video(576);Aweme first=new Aweme("101",a),second=new Aweme("102",b),third=new Aweme("103",c);
  List<Aweme> original=new ArrayList<>(Arrays.asList(first,second,third));MediaSourceResolver.registerFeed(original);
  eq(bb.x.requests.size(),0,"feed registration performs no request");eq(original.get(0),first,"recommendation order preserved");
  bb.x.responder=request->payload(requested(request),1080);o.b=first;o.player.position=34567;o.e=1.25f;QualityPolicy.setQuality(null,1080);
  QualityPolicy.selectAddress(a,1080,false,(mime,w,h,fps)->true);long start=System.nanoTime();QualityPolicy.onPlaybackStarted(a);
  eq(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100,true,"playback callback does not block on HTTP");idle();Handler.drain();
  eq(bb.x.requests.size(),3,"only current and two original next sources are fetched");eq(requested(bb.x.requests.get(0)),"101","current request prioritized");eq(requested(bb.x.requests.get(1)),"102","only original next prefetched");
  eq(lastResolve().matches("mediaResolve=resolved phase=parse cause=none site=none http=200 bytes=[1-9][0-9]* elapsedMs=[0-9]+"),true,"success log contains only phase, bounded site, status, byte count and elapsed metadata");
  eq(MediaSourceResolver.cachedVideo(c)!=null,true,"second upcoming item is prefetched");eq(a.rates.size(),1,"original server source list not mutated");eq(a.rates.get(0).address.width,1024,"original video model not replaced");
  eq(o.stops,0,"hidden page never automatically starts player");eq(QualityPolicy.currentDiagnostics().selected.width,1024,"fetch completion does not pretend source was played");
  o.b=third;QualityPolicy.setSourceUpgradeVisible(true);eq(o.stops,0,"cached old clip cannot stop a different native current model");
  o.b=first;QualityPolicy.setSourceUpgradeVisible(false);QualityPolicy.setSourceUpgradeVisible(true);
  eq(o.stops,0,"visible current never upgrades after playback starts");eq(o.plays,0,"no post-start replay from a late source");
  eq(QualityPolicy.applyCurrentQuality(),true,"explicit user quality change can reload current");eq(o.stops,1,"explicit quality request alone causes Stop");eq(o.plays,1,"explicit quality request causes one Play");eq(o.b,first,"account recommendation identity preserved");
  eq(o.player.position,34567,"upgrade retains progress");eq(o.e,1.25f,"upgrade retains playback speed");eq(o.selected.width,1920,"actual native reload requests supplemented1080");
  eq(o.selected.cdnUrlExpired,((Video)MediaSourceResolver.cachedVideo(a)).cdnUrlExpired,"supplemental source keeps its own normal expiry");
  eq(a.atomic.get(),((Video)MediaSourceResolver.cachedVideo(a)).rates.get(0),"Atomic points to real returned supplemental BitRate");
  eq(QualityPolicy.currentDiagnostics().result,"selected_resolved","supplemented source origin explicit");eq(QualityPolicy.currentDiagnostics().actual.width,0,"reload waits for actual decoder dimensions");
  QualityPolicy.setSourceUpgradeVisible(false);QualityPolicy.setSourceUpgradeVisible(true);eq(o.stops,1,"same source cannot repeatedly reload on focus changes");
  QualityPolicy.onDecoded(1920,1080);eq(QualityPolicy.currentDiagnostics().actual.width,1920,"actual quality reported only from decoder callback");
  bb.x.b settings=bb.x.settings;eq(settings.i,bb.m.a,"independent NO_COOKIES jar explicit");eq(settings.e.isEmpty()&&settings.f.isEmpty(),true,"account interceptors absent");
  eq(settings.b,java.net.Proxy.NO_PROXY,"supplement does not inherit a proxy");eq(settings.j==null&&settings.k==null,true,"no shared response cache");eq(settings.u||settings.v||settings.w,false,"redirects and automatic retries disabled");
  eq(settings.x,2000,"connect timeout bounded");eq(settings.y,2500,"read timeout bounded");eq(settings.z,2500,"write timeout bounded");
  for(bb.a0 request:bb.x.requests){eq(request.headers.size(),3,"only fixed public headers");eq(request.headers.containsKey("Cookie"),false,"no user Cookie header");eq(request.url.contains("device_id")||request.url.contains("iid="),false,"no unique device identifiers");}
 }
 static void cancellation()throws Exception{
  reset();Video a=video(576),b=video(576),c=video(576);MediaSourceResolver.registerFeed(Arrays.asList(new Aweme("201",a),new Aweme("202",b),new Aweme("203",c)));
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  bb.x.responder=request->{if(requested(request).equals("201")){entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}}return payload(requested(request),1080);};
  MediaSourceResolver.onPlaybackStarted(a);eq(entered.await(1,TimeUnit.SECONDS),true,"first request entered worker");MediaSourceResolver.onPlaybackStarted(c);release.countDown();idle();Handler.drain();
  eq(bb.z.cancels>0,true,"rapid navigation cancels obsolete active call");eq(MediaSourceResolver.cachedVideo(a),null,"obsolete result discarded");eq(MediaSourceResolver.cachedVideo(b),null,"obsolete next job discarded");
  eq(MediaSourceResolver.cachedVideo(c)!=null,true,"new current still resolved");eq(bb.x.requests.size(),2,"bounded queue never requests old next");eq(requested(bb.x.requests.get(1)),"203","new current replaces queue");
 }
 static void cooldownAndLimits()throws Exception{
  reset();Video a=video(576);MediaSourceResolver.registerFeed(Collections.singletonList(new Aweme("301",a)));bb.x.responder=request->payload("different",1080);
  MediaSourceResolver.onPlaybackStarted(a);idle();MediaSourceResolver.onPlaybackStarted(a);idle();eq(bb.x.requests.size(),1,"same-ID failure cooldown suppresses retry storm");eq(MediaSourceResolver.cachedVideo(a),null,"wrong-ID response never becomes source");
  reset();a=video(576);MediaSourceResolver.registerFeed(Collections.singletonList(new Aweme("302",a)));bb.g0.declared=2000000;bb.x.responder=request->payload(requested(request),1080);MediaSourceResolver.onPlaybackStarted(a);idle();eq(MediaSourceResolver.cachedVideo(a),null,"oversized declared body rejected before parsing");
  eq(lastResolve().matches("mediaResolve=failed phase=read cause=java.io.IOException site=[^ ]+ http=200 bytes=0 elapsedMs=[0-9]+"),true,"body-limit failure reports safe read-stage metadata");
  reset();a=video(576);MediaSourceResolver.registerFeed(Collections.singletonList(new Aweme("303",a)));char[] excessive=new char[1600000];Arrays.fill(excessive,' ');bb.x.responder=request->new String(excessive);MediaSourceResolver.onPlaybackStarted(a);idle();eq(MediaSourceResolver.cachedVideo(a),null,"chunked body byte cap enforced");
  reset();a=video(576);MediaSourceResolver.registerFeed(Collections.singletonList(new Aweme("304",a)));CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}return payload(requested(request),1080);};
  MediaSourceResolver.onPlaybackStarted(a);eq(entered.await(1,TimeUnit.SECONDS),true,"deadline fixture entered request");Handler.timeout();release.countDown();idle();eq(bb.z.cancels>0,true,"absolute-deadline watchdog cancels active call");
  MediaSourceResolver.onPlaybackStarted(a);idle();eq(bb.x.requests.size(),1,"deadline failure enters cooldown");eq(MediaSourceResolver.cachedVideo(a),null,"deadline response never becomes source");
  reset();for(int i=0;i<18;i++){Video v=video(576);MediaSourceResolver.registerFeed(Collections.singletonList(new Aweme(String.valueOf(400+i),v)));bb.x.responder=request->payload(requested(request),1080);MediaSourceResolver.onPlaybackStarted(v);idle();}
  eq(((Map<?,?>)field("cache")).size(),16,"source cache bounded to16 entries");eq(((List<?>)field("batches")).size(),4,"original feed registration batches bounded");
 }
 static final class CauseCycle extends RuntimeException {Throwable next;static int visited;public synchronized Throwable getCause(){visited++;return next;}}
 static void diagnosticPrivacy()throws Exception{
  reset();String privateId="987654321234567890";Video a=video(576);MediaSourceResolver.registerFeed(Collections.singletonList(new Aweme(privateId,a)));
  bb.x.responder=request->{throw new IllegalStateException("https://secret.example/private?cookie=NEVER_LOG&aweme_id="+privateId,new IllegalArgumentException("NEVER_LOG_ROOT_MESSAGE"));};
  MediaSourceResolver.onPlaybackStarted(a);idle();String line=lastResolve();
  eq(line.matches("mediaResolve=failed phase=execute cause=java.lang.IllegalArgumentException site=[^ ]+ http=-1 bytes=0 elapsedMs=[0-9]+"),true,"reflection wrappers reduced to deepest cause class");
  eq(line.contains("InvocationTargetException")||line.contains("IllegalStateException"),false,"wrapper exception classes not logged");
  eq(line.contains("NEVER_LOG")||line.contains("secret.example")||line.contains(privateId),false,"exception messages, URLs and original IDs excluded");
  CauseCycle one=new CauseCycle(),two=new CauseCycle();one.next=two;two.next=one;Method failure=MediaSourceResolver.class.getDeclaredMethod("failureClass",Throwable.class);failure.setAccessible(true);CauseCycle.visited=0;
  eq(failure.invoke(null,one),CauseCycle.class.getName(),"cyclic cause chains still yield only class metadata");eq(CauseCycle.visited<=8,true,"cause traversal is bounded even for cycles");
 }
 static void gate()throws Exception{
  reset();allowHardware();Video a=video(576),b=video(576);Aweme first=new Aweme("710",a),second=new Aweme("711",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception e){}return payload(requested(request),1080);};
  o.b=null;o.stopped=true;QualityPolicy.setQuality(null,1080);long start=System.nanoTime();o.p.w(first,2000,o.d,1.25f);
  eq(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100,true,"preplay gate never blocks UI thread");eq(entered.await(1,TimeUnit.SECONDS),true,"gate starts bounded resolution job");eq(o.plays,0,"native Play not called with low source while gate waiting");
  eq(QualityPolicy.togglePlayback(),true,"pause while awaiting source handled");eq(QualityPolicy.isPaused(),true,"pending pause is visible to UI");
  release.countDown();idle();Handler.drain();eq(o.plays,1,"resolved gate delivers original Play exactly once");eq(o.selected.width,1920,"first Play selects high source");eq(o.stops,0,"start gate never stops/restarts a first frame");eq(o.player.position,2000,"initial requested position preserved");eq(o.e,1.25f,"initial speed preserved");
  synchronized(android.util.Log.messages){eq(android.util.Log.messages.stream().anyMatch(line->line.matches("startGate=ready originalPlay=1 waitedMs=[0-9]+ queueWaitMs=[0-9]+ nativeCallMs=[0-9]+")),true,"gate diagnostics separate queue waiting from original native Play call without identities");}
  render(1920,1080);Handler.drain();eq(o.paused,true,"pause intent restored when decoder starts");Handler.fireThrough(1500);eq(o.plays,1,"removed timeout cannot replay started item");
  reset();a=video(576);first=new Aweme("720",a);MediaSourceResolver.registerFeed(Collections.singletonList(first));CountDownLatch entered2=new CountDownLatch(1),release2=new CountDownLatch(1);
  bb.x.responder=request->{entered2.countDown();try{release2.await(2,TimeUnit.SECONDS);}catch(Exception e){}return payload(requested(request),1080);};o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);eq(entered2.await(1,TimeUnit.SECONDS),true,"timeout fixture entered");
  Handler.fireThrough(1500);eq(o.plays,1,"bounded timeout delegates native original source once");eq(o.selected.width,1024,"timeout retains original native available source");release2.countDown();idle();Handler.drain();eq(o.plays,1,"late completion after timeout never restarts");eq(o.stops,0,"late completion cannot flash with Stop");
  reset();a=video(576);b=video(576);first=new Aweme("730",a);second=new Aweme("731",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));CountDownLatch entered3=new CountDownLatch(1),release3=new CountDownLatch(1);
  bb.x.responder=request->{entered3.countDown();try{release3.await(2,TimeUnit.SECONDS);}catch(Exception e){}return payload(requested(request),1080);};o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);eq(entered3.await(1,TimeUnit.SECONDS),true,"race fixture entered");o.p.w(second,0,o.d,1f);release3.countDown();idle();Handler.drain();eq(o.plays,1,"only latest pending page starts");eq(o.b,second,"stale request cannot play older page");
  reset();a=video(576);first=new Aweme("740",a);MediaSourceResolver.registerFeed(Collections.singletonList(first));CountDownLatch entered4=new CountDownLatch(1),release4=new CountDownLatch(1);
  bb.x.responder=request->{entered4.countDown();try{release4.await(2,TimeUnit.SECONDS);}catch(Exception e){}return payload(requested(request),1080);};o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);eq(entered4.await(1,TimeUnit.SECONDS),true,"cancel fixture entered");MediaSourceResolver.onNativeStop(o.d,"different-old-holder");eq(MediaSourceResolver.hasPendingPlay(),true,"stale holder stop cannot cancel incoming video");MediaSourceResolver.onNativeStop(o.d,"740");release4.countDown();idle();Handler.drain();eq(o.plays,0,"matching native stop prevents delayed resurrection");
 }
 static void restrictions()throws Exception{
  reset();allowHardware();Video a=video(576);Aweme first=new Aweme("810",a);MediaSourceResolver.registerFeed(Collections.singletonList(first));bb.x.responder=request->payload(requested(request),1080);MediaSourceResolver.onPlaybackStarted(a);idle();first.privateStatus=1;
  eq(MediaSourceResolver.cachedVideo(a),null,"native private status overrides previously public cached supplement");first.privateStatus=0;first.type=-1;eq(MediaSourceResolver.cachedVideo(a),null,"native nonpublic Aweme type overrides cached source");
  first.type=0;first.deleted=true;eq(MediaSourceResolver.cachedVideo(a),null,"native deleted status overrides cache");
 }
 static void exactNativeFastPath()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);Video a=video(1080),b=video(576);Aweme first=new Aweme("851",a),second=new Aweme("852",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));
  QualityPolicy.selectAddress(a,1080,false,(m,w,h,fps)->true); // This is also what the original preloader invokes.
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080);};
  o.b=null;o.stopped=true;long start=System.nanoTime();o.p.w(first,0,o.d,1f);
  eq(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100,true,"exact prepared native target introduces no gate wait");eq(o.plays,1,"native exact1080 plays before supplemental response");eq(o.selected.width,1920,"fast start preserves requested1080 rather than downgrading");eq(MediaSourceResolver.hasPendingPlay(),false,"exact native source has no pending gate");
  eq(entered.await(1,TimeUnit.SECONDS),true,"resolver can prepare only needed next source immediately");eq(requested(bb.x.requests.get(0)),"852","already exact native current does not occupy resolver ahead of next");release.countDown();idle();Handler.drain();eq(bb.x.requests.size(),1,"no duplicate media discovery for exact original current");eq(o.plays,1,"late next-source completion never replays current");eq(o.stops,0,"fast path never stops current");
  for(int scenario=0;scenario<3;scenario++){
   reset();allowHardware();a=video(scenario==0?720:1080);first=new Aweme("86"+scenario,a);MediaSourceResolver.registerFeed(Collections.singletonList(first));QualityPolicy.setQuality(null,scenario==1?QualityPolicy.MAX:1080);
   QualityPolicy.selectAddress(a,scenario==0?720:1080,false,scenario==2?(m,w,h,fps)->false:(m,w,h,fps)->true);
   CountDownLatch held=new CountDownLatch(1),done=new CountDownLatch(1);bb.x.responder=request->{held.countDown();try{done.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080);};o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);
   eq(held.await(1,TimeUnit.SECONDS),true,"nonexact/changed/max candidate still prepares normal media");eq(o.plays,0,"old target, MAX or unsupported diagnostics cannot bypass gate scenario"+scenario);done.countDown();idle();Handler.drain();eq(o.plays,1,"normal gate resumes exactly once scenario"+scenario);
  }
 }
 static void exactQhdFastPath()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1440);Video a=video(1440);Aweme first=new Aweme("qhd-fast",a);MediaSourceResolver.registerFeed(Collections.singletonList(first));
  QualityPolicy.selectAddress(a,1440,false,(m,w,h,fps)->true);bb.x.responder=request->{throw new AssertionError("exact native QHD must not wait for supplement");};
  o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);
  eq(QualityPolicy.getQuality(null),1440,"2K target survives normalisation");eq(o.plays,1,"native exact2K starts immediately");eq(o.selected.width,2560,"2K native source selected");eq(MediaSourceResolver.hasPendingPlay(),false,"2K no unnecessary start gate");eq(bb.x.requests.size(),0,"exact2K does not fetch redundant metadata");
 }
 static void foregroundPriority()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);Video a=video(576),b=video(576),c=video(576);Aweme first=new Aweme("871",a),second=new Aweme("872",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second,new Aweme("873",c)));
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);final int[] bCalls={0};bb.x.responder=request->{if(requested(request).equals("872")&&bCalls[0]++==0){entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}}return payload(requested(request),1080);};
  MediaSourceResolver.onPlaybackStarted(b);eq(entered.await(1,TimeUnit.SECONDS),true,"lookahead-priority fixture starts source that stays in new window");o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);eq(bb.z.cancels>0,true,"uncached foreground preempts retained background request");release.countDown();idle();Handler.drain();
  eq(requested(bb.x.requests.get(1)),"871","foreground runs next rather than behind retained lookahead");eq(o.b,first,"foreground result starts the requested native item");eq(o.plays,1,"foreground reprioritization invokes native play once");eq(MediaSourceResolver.cachedVideo(b)!=null,true,"cancelled but still wanted lookahead requeues without failure cooldown");eq(((Map<?,?>)field("desired")).size(),3,"reprioritization keeps current plus two limit");
  reset();allowHardware();a=video(576);b=video(576);first=new Aweme("874",a);second=new Aweme("875",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));
  CountDownLatch parsing=new CountDownLatch(1),finishParse=new CountDownLatch(1);bb.x.responder=request->{if(requested(request).equals("875")){parsing.countDown();try{finishParse.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}}return payload(requested(request),1080);};
  MediaSourceResolver.onPlaybackStarted(b);eq(parsing.await(1,TimeUnit.SECONDS),true,"near-complete background fixture entered");Object job=field("active");Field phase=job.getClass().getDeclaredField("phase");phase.setAccessible(true);phase.set(job,"parse");
  o.b=null;o.stopped=true;o.p.w(first,0,o.d,1f);eq(bb.z.cancels,0,"foreground does not discard already downloaded wanted metadata");finishParse.countDown();idle();Handler.drain();eq(bb.x.requests.size(),2,"completed background metadata is not unnecessarily queried again");eq(MediaSourceResolver.cachedVideo(b)!=null,true,"near-ready background result remains usable");eq(o.plays,1,"foreground still starts once after bounded local parse");
 }
 static void exactNativePrefixCanOverlapUnneededSource()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,720);Video a=video(576),b=video(720),c=video(576);Aweme first=new Aweme("881",a);MediaSourceResolver.registerFeed(Arrays.asList(first,new Aweme("882",b),new Aweme("883",c)));QualityPolicy.selectAddress(b,720,false,(m,w,h,fps)->true);
  CountDownLatch laterEntered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->{if(requested(request).equals("883")){laterEntered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}}return payload(requested(request),720);};o.b=first;QualityPolicy.onPlaybackStarted(a);eq(laterEntered.await(1,TimeUnit.SECONDS),true,"second upcoming metadata remains in progress");
  render(1280,720);preloadIdle();List<com.google.android.exoplayer2.upstream.cache.CacheWriter> tasks=com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks;eq(tasks.size(),1,"next exact native prefix starts without waiting for supplemental metadata");eq(tasks.get(0).spec.key,"file-720","early prefix is the exact manually selected720 representation");eq(tasks.get(0).spec.httpRequestHeaders.isEmpty(),true,"native exact-source prefix does not inherit public-media headers");eq(tasks.get(0).spec.customData,null,"native prefix keeps original request authority semantics");eq(tasks.get(0).spec.length,2097152L,"early prefix still bounded2MiB");eq(MediaSourceResolver.cachedVideo(b),null,"native exact-prefix path does not fabricate a supplemental result");release.countDown();idle();Handler.drain();preloadIdle();eq(bb.x.requests.size(),2,"only unresolved current and second-next query; exact next reuses native source");eq(tasks.size(),1,"source callbacks do not duplicate completed next prefix");
 }
 static void nativePreload()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,720);Video a=video(576),b=video(576),c=video(576),d=video(576);Aweme first=new Aweme("901",a),second=new Aweme("902",b),third=new Aweme("903",c),fourth=new Aweme("904",d);
  MediaSourceResolver.registerFeed(Arrays.asList(first,second,third,fourth));bb.x.responder=request->payload(requested(request),720);o.b=first;QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();
  eq(com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.size(),0,"media prefix waits until current decoder is ready");
  render(1280,720);preloadIdle();
  List<com.google.android.exoplayer2.upstream.cache.CacheWriter> tasks=com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks;
  eq(tasks.size(),1,"only next one media prefix admitted");com.google.android.exoplayer2.upstream.cache.CacheWriter task=tasks.get(0);
  eq(task.spec.key,"file-720","preload uses exact manual720 selected source native cache key");eq(task.spec.httpRequestHeaders.get("Referer"),MediaSourceResolver.PUBLIC_MEDIA_REFERER,"public supplementary prefix matches playback Referer");eq(PublicMediaHeaders.isAnonymousSpec(task.spec),true,"public prefix carries request-local anonymous scope for cookie isolation");eq(task.spec.length,2097152L,"prefix capped at2MiB");eq(task.buffer.length,65536,"working transfer buffer is64KiB");eq(task.completed,true,"prefix written through native cache writer");eq(task.source.closed,true,"cache datasource closed after worker");
  eq(bb.x.requests.size(),3,"source preparation keeps current plus next two only");
  o.b=second;QualityPolicy.onPlaybackStarted(b);idle();Handler.drain();render(1280,720);preloadIdle();eq(bb.x.requests.size(),4,"advancing rolls next-source window forward");eq(tasks.size(),2,"advancing preloads new nearest upcoming item");
  eq(MediaSourceResolver.cachedVideo(d)!=null,true,"new second upcoming source prepared while current plays");
  reset();allowHardware();QualityPolicy.setQuality(null,1080);a=video(576);b=video(576);c=video(576);first=new Aweme("911",a);second=new Aweme("912",b);third=new Aweme("913",c);MediaSourceResolver.registerFeed(Arrays.asList(first,second,third));bb.x.responder=request->payload(requested(request),1080);o.b=first;QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();
  com.google.android.exoplayer2.upstream.cache.CacheWriter.entered=new CountDownLatch(1);com.google.android.exoplayer2.upstream.cache.CacheWriter.release=new CountDownLatch(1);render(1920,1080);eq(com.google.android.exoplayer2.upstream.cache.CacheWriter.entered.await(1,TimeUnit.SECONDS),true,"preload cancellation fixture entered");
  task=com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.get(0);o.b=second;QualityPolicy.onPlaybackStarted(b);eq(task.cancelled,true,"rapid navigation cancels old prefix before another is admitted");render(1920,1080);com.google.android.exoplayer2.upstream.cache.CacheWriter.release.countDown();preloadIdle();eq(com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.size(),2,"single worker carries only latest next prefix");
  task=com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.get(1);eq(task.spec.key,"file-1080","manual1080 applies to rolling next-media prefix");
  MediaSourceResolver.invalidateWindow();preloadIdle();
 }
 public static class Listener {public Object g;Listener(Object owner){g=owner;}}
 static void render(int width,int height){((f.b.a.a.a.q0.h.f)o.player).f.size=new f.b.a.a.a.q0.h.f.Size(width,height);QualityPolicy.onFirstFrameFrom(new Listener(o.player));Handler.drain();}
 static void decodeAttribution()throws Exception{
  reset();allowHardware();Video a=video(576);Aweme first=new Aweme("951",a);bb.x.responder=request->payload(requested(request),1080);o.b=first;QualityPolicy.selectAddress(a,1080,false,(m,w,h,fps)->true);QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();
  QualityPolicy.onDecodedFrom(new Listener(new Object()),4000,2000);eq(QualityPolicy.width(),0,"released decoder cannot overwrite active dimensions");
  QualityPolicy.onDecodedFrom(new Listener(o.player),1024,576);eq(QualityPolicy.width(),1024,"current decoder can publish actual dimensions");
  eq(QualityPolicy.technicalInfo().contains("1024×576 · 源 30 fps"),true,"HUD labels verified dimensions separately from source FPS");eq(QualityPolicy.fallbackReason(),"1080P 暂无可用源 · 当前 576P","manual fallback is explicit");
  o.b=new Aweme("952",video(576));QualityPolicy.onDecodedFrom(new Listener(o.player),1920,1080);eq(QualityPolicy.width(),1024,"callback rejected after native item changes before new startup attribution");MediaSourceResolver.invalidateWindow();
 }
 public static class TTListener {public Object b;TTListener(Object owner){b=owner;}}
 public static class LookalikeAsync extends o.Player {public Object a;LookalikeAsync(Object owner){a=owner;}}
 static long frames(){synchronized(android.util.Log.messages){return android.util.Log.messages.stream().filter(line->line.startsWith("firstFrame=true ")).count();}}
 static void renderedSessions()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);Video a=video(1080),b=video(1080);Aweme first=new Aweme("961",a),second=new Aweme("962",b);
  QualityPolicy.prepareExisting(a,1080,(m,w,h,fps)->true);QualityPolicy.prepareExisting(b,1080,(m,w,h,fps)->true);MediaSourceResolver.registerFeed(Arrays.asList(first,second));o.b=first;
  QualityPolicy.onPlaybackStartedFrom(o.player);eq(QualityPolicy.activeDecoder(),o.player,"exact shipped AsyncPlayer a is unwrapped");
  QualityPolicy.onDecodedFrom(new Listener(o.player),1920,1080);eq(field("currentReady"),false,"size announcement cannot enable prefix before a frame");eq(frames(),0L,"size does not log a rendered frame");
  f.b.a.a.a.q0.h.d.rejectBlockingReads=true;((f.b.a.a.a.q0.h.f)o.player).f.size=new f.b.a.a.a.q0.h.f.Size(1920,1080);
  QualityPolicy.onFirstFrameFrom(new Listener(o.player)); // queued main-thread completion belongs to first
  o.b=second;QualityPolicy.onPlaybackStartedFrom(o.player);Handler.drain();eq(field("currentReady"),false,"queued old-session render cannot ready a newer item");eq(frames(),0L,"stale session completion is not reported as current");
  eq(QualityPolicy.width(),0,"same-size next startup starts with unknown actual pixels");
  QualityPolicy.onFirstFrameFrom(new Listener(new Object()));Handler.drain();eq(field("currentReady"),false,"released decoder cannot publish first frame");
  QualityPolicy.onFirstFrameFrom(new Listener(o.player));Handler.drain();preloadIdle();eq(QualityPolicy.width(),1920,"same-size first frame reads actual inner Exo size without a new size event");eq(field("currentReady"),true,"real current first frame enables prefix");eq(frames(),1L,"one rendered event per playback session");
  QualityPolicy.onFirstFrameFrom(new Listener(o.player));Handler.drain();eq(frames(),1L,"surface renotification does not repeat readiness/history");eq(f.b.a.a.a.q0.h.d.blockingReads,0,"render callback never invokes AsyncPlayer blocking getters");
  synchronized(android.util.Log.messages){eq(android.util.Log.messages.stream().anyMatch(line->line.matches("firstFrame=true session=[0-9]+ startupMs=[0-9]+")),true,"startup telemetry has timing and session only");}
  reset();allowHardware();QualityPolicy.setQuality(null,1080);a=video(1080);b=video(1080);first=new Aweme("963",a);second=new Aweme("964",b);QualityPolicy.prepareExisting(a,1080,(m,w,h,fps)->true);QualityPolicy.prepareExisting(b,1080,(m,w,h,fps)->true);MediaSourceResolver.registerFeed(Arrays.asList(first,second));
  f.b.a.a.a.q0.h.h tt=new f.b.a.a.a.q0.h.h();o.active=new f.b.a.a.a.q0.h.d(tt);o.b=first;QualityPolicy.onPlaybackStartedFrom(tt);QualityPolicy.onFirstFrameFrom(new Listener(o.player));Handler.drain();eq(frames(),0L,"old Exo callback rejected after native engine replacement");
  QualityPolicy.onFirstFrameFrom(new TTListener(tt));Handler.drain();preloadIdle();eq(QualityPolicy.width(),1920,"TT first frame reads its actual engine width");eq(QualityPolicy.height(),1080,"TT first frame reads its actual engine height");eq(field("currentReady"),true,"TT current first frame is accepted through AsyncPlayer");eq(com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.size(),0,"TT never starts Exo prefix cache writer");
  LookalikeAsync fake=new LookalikeAsync(o.player);o.active=fake;eq(QualityPolicy.activeDecoder(),fake,"an unrelated public a field is never treated as AsyncPlayer");QualityPolicy.onFirstFrameFrom(new TTListener(tt));Handler.drain();eq(frames(),1L,"stale inner TT rejected after active wrapper changes");
  MediaSourceResolver.invalidateWindow();
 }
 static void wholeBatchMetadata()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);List<Aweme> batch=new ArrayList<>();for(int i=0;i<7;i++)batch.add(new Aweme(String.valueOf(970+i),video(1080)));batch.get(5).privateStatus=1;
  android.os.Looper.main=false;try{MediaSourceResolver.prepareRelatedFeed(batch);}finally{android.os.Looper.main=true;}idle();
  for(int i=0;i<batch.size();i++){Video video=batch.get(i).getVideo();eq(QualityPolicy.hasExactPreparedNative(video,1080),i!=5,"whole batch existing metadata prepared with native visibility retained");eq(video.atomic.get(),null,"batch prewarm never commits future native source Atomic");eq(QualityPolicy.diagnosticsFor(video),null,"batch prewarm does not claim a source was selected/played");}
  eq(bb.x.requests.size(),0,"whole exact-source batch needs no supplemental HTTP");eq(com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.size(),0,"batch metadata alone never starts media transfers");eq(batch.size(),7,"batch cardinality and order unchanged");
  reset();allowHardware();batch=new ArrayList<>();for(int i=0;i<7;i++)batch.add(new Aweme(String.valueOf(980+i),video(576)));CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080);};
  long start=System.nanoTime();android.os.Looper.main=false;try{MediaSourceResolver.prepareRelatedFeed(batch);}finally{android.os.Looper.main=true;}
  eq(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100,true,"related-feed response never waits on first-source gate");eq(entered.await(1,TimeUnit.SECONDS),true,"rolling source window starts asynchronously");release.countDown();idle();Handler.drain();eq(bb.x.requests.size(),3,"seven-item page still queries only current and next two sources");
  for(int i=0;i<batch.size();i++){final int[] checks={0};QualityPolicy.prepareExisting(batch.get(i).getVideo(),1080,(m,w,h,fps)->{checks[0]++;return true;});eq(checks[0],0,"every valid page item was classified before publication");}
  reset();allowHardware();Video onMain=video(1080);bb.x.responder=request->payload(requested(request),1080);MediaSourceResolver.prepareRelatedFeed(Collections.singletonList(new Aweme("990",onMain)));idle();Handler.drain();eq(QualityPolicy.hasExactPreparedNative(onMain,1080),false,"main-thread feed notification does not enumerate codec capabilities");
 }
 static void sameVideoRestartWaitsForNewFrame()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);Video a=video(1080),b=video(1080);Aweme first=new Aweme("1001",a),second=new Aweme("1002",b);QualityPolicy.prepareExisting(a,1080,(m,w,h,fps)->true);QualityPolicy.prepareExisting(b,1080,(m,w,h,fps)->true);MediaSourceResolver.registerFeed(Arrays.asList(first,second));o.b=first;QualityPolicy.onPlaybackStartedFrom(o.player);render(1920,1080);preloadIdle();
  eq(field("currentReady"),true,"first playback reached a real rendered frame");QualityPolicy.onPlaybackStartedFrom(o.player);
  eq(field("currentReady"),false,"same-video new prepare must not reuse the previous session first frame");eq(MediaSourceResolver.canPreload(b),false,"next prefix waits while same-video replacement decoder prepares");
  QualityPolicy.onDecodedFrom(new Listener(o.player),1920,1080);eq(MediaSourceResolver.canPreload(b),false,"new dimensions alone cannot ready same-video replay");render(1920,1080);preloadIdle();eq(MediaSourceResolver.canPreload(b),true,"same-video replacement first frame reopens prefix gate");
 }
 static void autoDoesNotResolveUnusedSources()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,QualityPolicy.AUTO);Video a=video(576),b=video(576);Aweme first=new Aweme("1011",a),second=new Aweme("1012",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));bb.x.responder=request->payload(requested(request),1080);o.b=first;QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();
  eq(bb.x.requests.size(),0,"AUTO native selection must not request unused anonymous supplements");eq(((Map<?,?>)field("desired")).size(),0,"AUTO has no supplement lookahead window");render(1024,576);preloadIdle();eq(com.google.android.exoplayer2.upstream.cache.CacheWriter.tasks.size(),0,"AUTO retains the original native preloader without additive cache writes");
  reset();allowHardware();QualityPolicy.setQuality(null,1080);a=video(576);b=video(576);first=new Aweme("1013",a);second=new Aweme("1014",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080);};o.b=first;QualityPolicy.onPlaybackStarted(a);eq(entered.await(1,TimeUnit.SECONDS),true,"manual-to-AUTO fixture has an active source request");QualityPolicy.setQuality(null,QualityPolicy.AUTO);eq(bb.z.cancels>0,true,"switch to AUTO cancels the unused active anonymous request");release.countDown();idle();Handler.drain();eq(bb.x.requests.size(),1,"AUTO clears queued next source requests");eq(MediaSourceResolver.cachedVideo(a),null,"AUTO cancellation does not publish a late unused supplement or failure");
  QualityPolicy.setQuality(null,1080);QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();eq(bb.x.requests.size(),3,"return to manual resolution can resolve current and next normally");eq(MediaSourceResolver.cachedVideo(a)!=null,true,"cancelled AUTO transition cannot install a manual retry cooldown");
  reset();allowHardware();QualityPolicy.setQuality(null,1080);Aweme background=new Aweme("1015",video(576));CountDownLatch started=new CountDownLatch(1),finish=new CountDownLatch(1);bb.x.responder=request->{started.countDown();try{finish.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080);};Thread feed=new Thread(()->MediaSourceResolver.prepareFeed(Collections.singletonList(background)));android.os.Looper.main=false;
  try{feed.start();eq(started.await(1,TimeUnit.SECONDS),true,"background first-page supplement wait entered");QualityPolicy.setQuality(null,QualityPolicy.AUTO);feed.join(300);eq(feed.isAlive(),false,"switching AUTO wakes and cancels the optional first-page supplement wait");}finally{finish.countDown();feed.join(2000);android.os.Looper.main=true;}idle();Handler.drain();
 }
 static void listedAddressesRequirePlayableUrls()throws Exception{
  reset();QualityPolicy.setQuality(null,1080);Video low=video(720),high=video(1080);Video.Rate original=low.rates.get(0),broken=high.rates.get(0);low.rates.add(broken);
  for(String invalid:new String[]{"","not-a-url","file:///local/not-media","https://user:password@cdn.example.test/file"}){
   broken.address.urls=Collections.singletonList(invalid);Object selected=QualityPolicy.selectAddress(low,1080,false,(m,w,h,fps)->true);eq(selected,original.address,"malformed listed high source cannot displace valid native720");eq(low.atomic.get(),original,"selected Atomic remains the actual usable listed source");
  }
  String signed="https://cdn.example.test/usable.mp4?sign=a%2Bb%2Fc&x=1&x=2";broken.address.urls=Arrays.asList("",signed);eq(QualityPolicy.selectAddress(low,1080,false,(m,w,h,fps)->true),broken.address,"valid native URL fallback list remains usable");eq(broken.address.urls.get(0),signed,"native first URL is playable and signed text stays byte-for-byte");
  low.rates.clear();low.rates.add(broken);broken.address.urls=Collections.singletonList("");eq(QualityPolicy.selectAddress(low,1080,false,(m,w,h,fps)->true),null,"all malformed listed URLs delegate unchanged to native handling");
 }
 static void expiryAndProvenance()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);Video nativeVideo=video(720);Aweme aweme=new Aweme("1201",nativeVideo);MediaSourceResolver.registerFeed(Collections.singletonList(aweme));o.b=aweme;
  bb.x.responder=request->payload(requested(request),1080).replace("4102444800","1");QualityPolicy.onPlaybackStarted(nativeVideo);idle();Handler.drain();
  eq(MediaSourceResolver.cachedVideo(nativeVideo),null,"expired server media cannot enter a fresh memory-cache TTL");eq(lastResolve().contains("mediaResolve=expired"),true,"expired source is classified without logging signed URLs");
  Object nativeAddress=QualityPolicy.selectAddress(nativeVideo,1080,false,(m,w,h,fps)->true);eq(nativeAddress,nativeVideo.rates.get(0).address,"expired1080 supplement cannot displace usable native720");eq(QualityPolicy.isSupplementAddress(nativeAddress),false,"native URL keeps native provider semantics");
  reset();allowHardware();nativeVideo=video(576);aweme=new Aweme("1202",nativeVideo);MediaSourceResolver.registerFeed(Collections.singletonList(aweme));o.b=aweme;bb.x.responder=request->payload(requested(request),1080);QualityPolicy.onPlaybackStarted(nativeVideo);idle();Handler.drain();
  Video supplement=(Video)MediaSourceResolver.cachedVideo(nativeVideo);Object selected=QualityPolicy.selectAddress(nativeVideo,1080,false,(m,w,h,fps)->true);eq(selected,supplement.rates.get(0).address,"supplement selected from original same-ID metadata");eq(QualityPolicy.isSupplementAddress(selected),true,"selected supplemental address carries provenance by identity");eq(QualityPolicy.isSupplementAddress(video(1080).rates.get(0).address),false,"equal-looking unselected URL cannot borrow supplemental provenance");
  supplement.cdnUrlExpired=1;eq(MediaSourceResolver.cachedVideo(nativeVideo),null,"server expiry is rechecked on cached reads");
  supplement.cdnUrlExpired=0;eq(MediaSourceResolver.sourceExpired(supplement),false,"missing server expiry does not invent an expiration");
  Video expiring=video(1080);QualityPolicy.prepareExisting(expiring,1080,(m,w,h,fps)->true);eq(QualityPolicy.hasExactPreparedNative(expiring,1080),true,"fresh native exact quality can skip redundant discovery");expiring.cdnUrlExpired=1;eq(QualityPolicy.hasExactPreparedNative(expiring,1080),false,"old prepared-native hint cannot bypass server expiry");eq(QualityPolicy.selectAddress(expiring,1080,false,(m,w,h,fps)->true),null,"expired native source is excluded from custom selection");
 }
 static final class RecoveryFixture {
  final Video video;final Aweme aweme;final Video.Address address;final long session;
  RecoveryFixture(String id)throws Exception{reset();allowHardware();QualityPolicy.setQuality(null,1080);video=video(576);aweme=new Aweme(id,video);MediaSourceResolver.registerFeed(Collections.singletonList(aweme));o.b=aweme;bb.x.responder=request->payload(requested(request),1080);QualityPolicy.onPlaybackStarted(video);idle();Handler.drain();address=(Video.Address)QualityPolicy.selectAddress(video,1080,false,(m,w,h,fps)->true);session=QualityPolicy.currentPlaybackSession();}
  boolean refresh(MediaSourceResolver.SourceRefreshCallback callback){return MediaSourceResolver.refreshCurrentSources(aweme,video,1080,session,address,new HashSet<>(address.urls),callback);}
 }
 static String readinessPayload(String id){return payload(id,1080).replace("\"https://cdn.example.test/ordinary.mp4?signature=unchanged\"","\"https://v26-web.douyinvod.com/"+id+"/first.mp4?sign=a%2Bb\",\"https://v11-weba.douyinvod.com/"+id+"/second.mp4?sign=c%2Fd\"");}
 static bb.e0 rangedMedia(){char[] bytes=new char[1024];Arrays.fill(bytes,'v');return new bb.e0(206,new String(bytes),"video/mp4","bytes 0-1023/4096");}
 static void futureReadiness()throws Exception{
  reset();allowHardware();bb.x.probes.clear();QualityPolicy.setQuality(null,1080);Video a=video(576),b=video(576),c=video(576),d=video(576);Aweme first=new Aweme("1251",a),second=new Aweme("1252",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second,new Aweme("1253",c),new Aweme("1254",d)));bb.x.responder=request->readinessPayload(requested(request));List<bb.e0> responses=new ArrayList<>();bb.x.mediaResponder=request->{bb.e0 response=request.url.contains("/first.mp4")||!MediaSourceResolver.PUBLIC_MEDIA_REFERER.equals(request.headers.get("Referer"))?new bb.e0(403,""):rangedMedia();responses.add(response);return response;};o.b=first;QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();
  eq(bb.x.requests.size(),3,"source window stays current plus next two");eq(bb.x.probes.size(),4,"only next two selected representations probe at most two CDNs");for(bb.a0 probe:bb.x.probes){eq(probe.url.contains("/1251/")||probe.url.contains("/1254/"),false,"current and outside-window videos never add probe delay");eq(probe.headers.get("Range"),"bytes=0-1023","each readiness check reads only a1KiB prefix");eq(probe.headers.get("Referer"),MediaSourceResolver.PUBLIC_MEDIA_REFERER,"public supplementary media carries only its fixed public playback context");eq(probe.headers.containsKey("Cookie")||probe.headers.containsKey("Authorization"),false,"public media readiness never imports account authority");}
  for(bb.a0 metadata:bb.x.requests)eq(metadata.headers.containsKey("Referer"),false,"media-only Referer never changes anonymous metadata request semantics");for(bb.e0 response:responses)eq(response.closed,true,"readiness response closes including403");Video supplied=(Video)MediaSourceResolver.cachedVideo(b);String issued=supplied.rates.get(0).address.urls.get(0);eq(issued.contains("first.mp4"),true,"readiness registration does not mutate metadata before selection");eq(b.atomic.get(),null,"future readiness does not commit the native selection Atomic");
  Video.Address selected=(Video.Address)QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0),"https://v11-weba.douyinvod.com/1252/second.mp4?sign=c%2Fd","future playback starts from already verified same-quality backup URL");eq(selected.width,1920,"prevalidation retains requested1080 width");eq(selected.height,1080,"prevalidation retains requested1080 height");eq(selected.urls.get(1),issued,"all original server alternatives remain available unchanged");eq(bb.x.readinessSettings.x,600,"readiness transport has short connect timeout");eq(bb.x.readinessSettings.y,600,"readiness transport has short read timeout");eq(bb.x.readinessSettings.u||bb.x.readinessSettings.v||bb.x.readinessSettings.w,false,"probes do not follow redirect chains or auto retry");
  QualityPolicy.setQuality(null,720);QualityPolicy.setQuality(null,1080);selected=(Video.Address)QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0),issued,"quality epoch change invalidates old healthy-first preference even after target returns");
  QualityPolicy.recordReadyAddress(selected,selected.urls.get(1),((Number)field("readinessEpoch")).longValue(),System.nanoTime()/1000000L-1,4102444800L);QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0),issued,"expired readiness cannot persist for the longer metadata-cache TTL");
  QualityPolicy.recordReadyAddress(selected,selected.urls.get(1),((Number)field("readinessEpoch")).longValue(),System.nanoTime()/1000000L+30000,4102444800L);com.ss.android.ugc.aweme.profile.api.UserManager.logged=true;QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0),issued,"login invalidates anonymous session's old readiness ordering");
  QualityPolicy.recordReadyAddress(selected,selected.urls.get(1),((Number)field("readinessEpoch")).longValue(),System.nanoTime()/1000000L+30000,4102444800L);com.ss.android.ugc.aweme.profile.api.UserManager.uid="another-fixture-account";QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0),issued,"different account cannot reuse prior account scope readiness");com.ss.android.ugc.aweme.profile.api.UserManager.logged=false;
  com.ss.android.ugc.aweme.profile.api.UserManager.logged=true;com.ss.android.ugc.aweme.profile.api.UserManager.uid="account-a";MediaSourceResolver.isReadinessScope(((Number)field("readinessEpoch")).longValue());QualityPolicy.recordReadyAddress(selected,selected.urls.get(1),((Number)field("readinessEpoch")).longValue(),System.nanoTime()/1000000L+30000,4102444800L);com.ss.android.ugc.aweme.profile.api.UserManager.uid="account-b";MediaSourceResolver.onAccountChanged();com.ss.android.ugc.aweme.profile.api.UserManager.uid="account-a";MediaSourceResolver.onAccountChanged();QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0),issued,"native account revision rejects ABA even when final observed login identity matches");com.ss.android.ugc.aweme.profile.api.UserManager.logged=false;
  bb.x.mediaResponder=null;
  reset();allowHardware();bb.x.probes.clear();a=video(576);b=video(576);first=new Aweme("1261",a);second=new Aweme("1262",b);MediaSourceResolver.registerFeed(Arrays.asList(first,second));CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->readinessPayload(requested(request));bb.x.mediaResponder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return rangedMedia();};o.b=first;QualityPolicy.onPlaybackStarted(a);eq(entered.await(1,TimeUnit.SECONDS),true,"future item is probing asynchronously");int priorCancels=bb.z.cancels;o.b=second;QualityPolicy.onPlaybackStarted(b);eq(bb.z.cancels>priorCancels,true,"becoming current immediately cancels readiness transfer");release.countDown();idle();Handler.drain();eq(MediaSourceResolver.cachedVideo(b)!=null,true,"already fetched metadata survives readiness cancellation when item becomes current");selected=(Video.Address)QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0).contains("first.mp4"),true,"stale future probe cannot reorder newly current playback");eq(bb.x.probes.size(),1,"current transition stops further CDN probes");bb.x.mediaResponder=null;
  reset();allowHardware();bb.x.probes.clear();a=video(576);b=video(576);first=new Aweme("1271",a);MediaSourceResolver.registerFeed(Arrays.asList(first,new Aweme("1272",b)));bb.x.responder=request->readinessPayload(requested(request));bb.x.mediaResponder=request->new bb.e0(206,"<html>","text/html","bytes 0-5/6");o.b=first;QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();selected=(Video.Address)QualityPolicy.selectAddress(b,1080,false,(m,w,h,fps)->true);eq(selected.urls.get(0).contains("first.mp4"),true,"nonvideo partial response is never claimed ready");eq(bb.x.probes.size(),2,"failed prevalidation remains bounded without a host ban");bb.x.mediaResponder=null;
 }
 static void sourceRefresh()throws Exception{
  RecoveryFixture fixture=new RecoveryFixture("1210");List<Object> callbacks=new ArrayList<>();String fresh="https://cdn.example.test/fresh.mp4?sign=unchanged%2B&x=1&x=2";
  bb.x.responder=request->payload(requested(request),1080).replace("https://cdn.example.test/ordinary.mp4?signature=unchanged",fresh);
  eq(fixture.refresh(callbacks::add),true,"current exhausted representation admits one metadata refresh");eq(fixture.refresh(callbacks::add),false,"same playback session cannot create a duplicate refresh");idle();eq(callbacks.size(),0,"metadata worker cannot deliver native callback before main dispatch");Handler.drain();
  eq(callbacks.size(),1,"refresh completes exactly once");Video.Address recovered=(Video.Address)callbacks.get(0);eq(recovered.urls.get(0),fresh,"refresh preserves fresh server URL literally");eq(recovered.width,fixture.address.width,"recovery keeps width");eq(recovered.height,fixture.address.height,"recovery keeps height");eq(recovered.hash,fixture.address.hash,"recovery keeps exact selected file identity");eq(recovered.hevc,fixture.address.hevc,"recovery keeps encoded codec");eq(QualityPolicy.isSupplementAddress(recovered),true,"refreshed chosen source preserves supplemental provenance");eq(bb.x.requests.size(),2,"recovery adds one forced same-ID metadata request only");eq(requested(bb.x.requests.get(1)),fixture.aweme.getAid(),"refresh never changes recommendation identity");eq(fixture.refresh(callbacks::add),false,"completed recovery cannot reopen same-session budget");eq(o.plays,0,"source refresh itself cannot call native Play");eq(o.stops,0,"source refresh itself cannot stop playback");
  for(int scenario=0;scenario<7;scenario++){
   fixture=new RecoveryFixture("122"+scenario);callbacks=new ArrayList<>();final int kind=scenario;
   if(kind==6){fixture.video.rates=video(1080).rates;fixture.video.rates.get(0).address.urls=Collections.singletonList("https://cdn.example.test/expired-original.mp4");fixture.video.cdnUrlExpired=1;}
   bb.x.responder=request->{String body=payload(requested(request),kind==1?720:1080);if(kind!=0)body=body.replace("ordinary.mp4","new.mp4");if(kind==2||kind==6)body=body.replace("file-1080","other-representation");if(kind==3)body=body.replace("4102444800","1");if(kind==4)body=body.replace("\"private_status\":0","\"private_status\":1");if(kind==5)body=body.replace("\"is_h265\":0","\"is_h265\":1");return body;};
   eq(fixture.refresh(callbacks::add),true,"bounded refresh admitted scenario"+scenario);idle();Handler.drain();eq(callbacks.size(),1,"unusable metadata returns one ordinary failure scenario"+scenario);eq(callbacks.get(0),null,"old URL, lower resolution, changed hash, expiry, private status or codec cannot recover scenario"+scenario);eq(o.plays,0,"failed refresh never starts native fallback scenario"+scenario);eq(QualityPolicy.getQuality(null),1080,"failed recovery preserves selected quality scenario"+scenario);
  }
  for(int scenario=0;scenario<6;scenario++){
   fixture=new RecoveryFixture("123"+scenario);callbacks=new ArrayList<>();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080).replace("ordinary.mp4","new.mp4");};
   eq(fixture.refresh(callbacks::add),true,"stale refresh admitted scenario"+scenario);eq(entered.await(1,TimeUnit.SECONDS),true,"refresh is held before completion scenario"+scenario);
   if(scenario==0){QualityPolicy.setQuality(null,720);QualityPolicy.setQuality(null,1080);}else if(scenario==1)o.b=new Aweme(fixture.aweme.getAid(),fixture.video);else if(scenario==2)QualityPolicy.onPlaybackStarted(fixture.video);else if(scenario==3)MediaSourceResolver.invalidateWindow();else if(scenario==4)MediaSourceResolver.onNativeStop(o.d,fixture.aweme.getAid());else fixture.aweme.privateStatus=1;
   release.countDown();idle();Handler.drain();eq(callbacks.size(),0,"changed quality revision, aweme identity, session, navigation, stop or restriction discards callback scenario"+scenario);eq(o.plays,0,"stale recovery cannot resume native playback scenario"+scenario);
  }
  fixture=new RecoveryFixture("1240");callbacks=new ArrayList<>();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080).replace("ordinary.mp4","after-deadline.mp4");};
  eq(fixture.refresh(callbacks::add),true,"deadline refresh admitted");eq(entered.await(1,TimeUnit.SECONDS),true,"deadline request started");Handler.fireThrough(5000);eq(callbacks.size(),1,"one absolute watchdog delivers ordinary timeout failure");eq(callbacks.get(0),null,"deadline cannot deliver a fabricated source");release.countDown();idle();Handler.drain();eq(callbacks.size(),1,"late response after timeout cannot call success");eq(fixture.refresh(callbacks::add),false,"timeout cannot reset retry budget");
 }
 static void allowNextSnapshot()throws Exception{Field f=QualityPolicy.class.getDeclaredField("lastSnapshotRequestMs");f.setAccessible(true);f.setLong(null,0);}
 static void playbackSnapshotsNeverBlockUi()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,QualityPolicy.AUTO);Video a=video(1080),b=video(1080);Aweme first=new Aweme("1021",a),second=new Aweme("1022",b);o.b=first;QualityPolicy.onPlaybackStartedFrom(o.player);o.player.position=12345;o.player.positionReads=o.player.durationReads=0;f.b.a.a.a.q0.h.d.rejectBlockingReads=true;
  QualityPolicy.PlaybackSnapshot empty=QualityPolicy.playbackSnapshot();long firstSession=empty.session;eq(empty.available,false,"first UI snapshot explicitly reports unknown");eq(o.player.positionReads,0,"UI getter queues work rather than reading the decoder");eq(o.player.durationReads,0,"UI getter never reads duration inline");
  boolean burstUnknown=true;for(int i=0;i<30;i++)burstUnknown&=!QualityPolicy.playbackSnapshot().available;eq(burstUnknown,true,"key burst does not launch or wait for extra reads");Handler.drain();QualityPolicy.PlaybackSnapshot ready=QualityPolicy.playbackSnapshot();eq(ready.available,true,"native handler sample becomes visible to UI");eq(ready.positionMs,12345,"snapshot contains measured position");eq(ready.durationMs,120000,"snapshot contains native measured duration");eq(o.player.positionReads,1,"one in-flight combined snapshot reads position once");eq(o.player.durationReads,1,"one in-flight combined snapshot reads duration once");eq(f.b.a.a.a.q0.h.d.blockingReads,0,"snapshot never invokes the blocking AsyncPlayer wrappers");
  for(int i=0;i<30;i++)QualityPolicy.playbackSnapshot();Handler.drain();eq(o.player.positionReads,1,"rapid cached UI updates are throttled");
  o.paused=true;o.player.position=23456;allowNextSnapshot();QualityPolicy.playbackSnapshot();Handler.drain();eq(QualityPolicy.playbackSnapshot().positionMs,23456,"paused scene still samples actual position instead of freezing stale cache");
  allowNextSnapshot();QualityPolicy.playbackSnapshot();int before=o.player.positionReads;QualityPolicy.onPlaybackStartedFrom(o.player);QualityPolicy.PlaybackSnapshot restarted=QualityPolicy.playbackSnapshot();eq(restarted.available,false,"same-video new session invalidates old cached time immediately");eq(restarted.session>firstSession,true,"even unknown snapshot identifies the new same-video playback session");Handler.drain();eq(o.player.positionReads,before+1,"old queued same-video session is discarded before decoder read");
  allowNextSnapshot();QualityPolicy.playbackSnapshot();before=o.player.positionReads;o.b=second;QualityPolicy.onPlaybackStartedFrom(o.player);eq(QualityPolicy.playbackSnapshot().available,false,"new video cannot display the old timing snapshot");Handler.drain();eq(o.player.positionReads,before+1,"only the current video handler job reads decoder state");
  allowNextSnapshot();QualityPolicy.playbackSnapshot();before=o.player.positionReads;MediaSourceResolver.invalidateWindow();Handler.drain();eq(o.player.positionReads,before,"explicit leave discards queued snapshot work");eq(f.b.a.a.a.q0.h.d.blockingReads,0,"no timing wrapper was called throughout UI lifecycle");
  f.b.a.a.a.q0.h.d wrapper=(f.b.a.a.a.q0.h.d)o.active;wrapper.c.accepts=false;eq(QualityPolicy.playbackSnapshot().available,false,"a stopped handler cannot fabricate a playback sample");wrapper.c.accepts=true;allowNextSnapshot();QualityPolicy.playbackSnapshot();Handler.drain();eq(QualityPolicy.playbackSnapshot().available,true,"a rejected post does not permanently block future snapshots");
 }
 public static class SlowPlayer extends f.b.a.a.a.q0.h.f {
  final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  @Override public int getCurrentPosition(){entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException error){Thread.currentThread().interrupt();}return super.getCurrentPosition();}
 }
 static void nativeThreadSeekKeepsPrecisePosition()throws Exception{
  reset();QualityPolicy.setQuality(null,QualityPolicy.AUTO);Video a=video(1080),b=video(1080);Aweme first=new Aweme("1031",a),second=new Aweme("1032",b);o.b=first;QualityPolicy.onPlaybackStartedFrom(o.player);o.player.position=5000;o.player.positionReads=o.player.durationReads=o.player.seeks=0;f.b.a.a.a.q0.h.d.rejectBlockingReads=true;
  eq(QualityPolicy.seekBy(10000),true,"relative seek accepted without blocking UI");eq(o.player.positionReads+o.player.durationReads+o.player.seeks,0,"seek command performs no synchronous decoder access");o.player.position=8000;Handler.drain();eq(o.player.position,18000,"relative seek uses actual execution-time position, not old UI snapshot");eq(o.player.seeks,1,"one native inner seek executes");
  int reads=o.player.positionReads;boolean heldAccepted=true;for(int i=0;i<100;i++)heldAccepted&=QualityPolicy.seekBy(10000);eq(heldAccepted,true,"same-direction held seek is coalesced");Handler.drain();eq(o.player.position,120000,"coalesced seek respects actual native duration");eq(o.player.seeks,2,"held key burst posts one native seek");eq(o.player.positionReads,reads+1,"key burst performs one precise position read");
  o.player.position=115000;QualityPolicy.seekBy(10000);QualityPolicy.seekBy(-10000);Handler.drain();eq(o.player.position,110000,"direction reversal preserves sequential end-of-video clamping");
  QualityPolicy.seekBy(10000);QualityPolicy.seekTo(1000);QualityPolicy.seekBy(2000);Handler.drain();eq(o.player.position,3000,"absolute target supersedes queued older deltas and retains later relative input");
  reads=o.player.positionReads;QualityPolicy.seekTo(-99);Handler.drain();eq(o.player.position,0,"absolute target clamps to zero");eq(o.player.positionReads,reads,"absolute seek does not need a blocking position read");QualityPolicy.seekTo(Integer.MAX_VALUE);Handler.drain();eq(o.player.position,120000,"absolute seek uses actual duration bound");
  int seeks=o.player.seeks;QualityPolicy.seekBy(-10000);o.b=second;QualityPolicy.onPlaybackStartedFrom(o.player);Handler.drain();eq(o.player.seeks,seeks,"old video queued seek cannot act on a newly playing item");QualityPolicy.seekBy(-10000);QualityPolicy.onPlaybackStartedFrom(o.player);Handler.drain();eq(o.player.seeks,seeks,"same-video restart invalidates a queued prior-session seek");
  QualityPolicy.seekBy(-10000);MediaSourceResolver.invalidateWindow();Handler.drain();eq(o.player.seeks,seeks,"explicit leave cancels queued seek");
  f.b.a.a.a.q0.h.d wrapper=(f.b.a.a.a.q0.h.d)o.active;wrapper.c.accepts=false;eq(QualityPolicy.seekBy(10000),false,"dead native handler rejects seek instead of claiming success");wrapper.c.accepts=true;
  boolean alternatingAccepted=true;for(int i=0;i<32;i++)alternatingAccepted&=QualityPolicy.seekBy(i%2==0?1000:-1000);eq(alternatingAccepted,true,"bounded alternating seek segment accepted");eq(QualityPolicy.seekBy(1000),false,"busy native queue cannot accumulate unbounded alternating commands");Handler.drain();eq(f.b.a.a.a.q0.h.d.blockingReads,0,"all native-thread seek paths avoid AsyncPlayer's synchronous wrappers");
  SlowPlayer slow=new SlowPlayer();o.active=new f.b.a.a.a.q0.h.d(slow);QualityPolicy.onPlaybackStartedFrom(slow);QualityPolicy.playbackSnapshot();Thread nativeThread=new Thread(Handler::drain);nativeThread.start();eq(slow.entered.await(1,TimeUnit.SECONDS),true,"fixture holds inner timing sample on the native handler thread");long start=System.nanoTime();eq(QualityPolicy.playbackSnapshot().available,false,"UI snapshot remains unknown while native sample is busy");eq(QualityPolicy.seekBy(10000),true,"UI seek can queue while an inner sample is busy");eq(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100,true,"busy player thread cannot lock UI timing/seek entry");
  o.active=new f.b.a.a.a.q0.h.d(o.player);QualityPolicy.onPlaybackStartedFrom(o.player);slow.release.countDown();nativeThread.join(1000);eq(nativeThread.isAlive(),false,"sampling finishes without a dedicated worker leak");eq(slow.durationReads,0,"in-flight stale sample stops before reading a released decoder again");eq(slow.seeks,0,"old queued seek cannot reach released decoder");
 }
 static void visibleWindowCall(Object pager)throws Exception{
  MediaSourceResolver.prepareVisibleWindow(pager);
 }
 static void restoredVisibleWindow()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,QualityPolicy.MAX);
  Video a=video(576),b=video(576),c=video(576),d=video(576);Aweme first=new Aweme("1101",a),second=new Aweme("1102",b),third=new Aweme("1103",c),fourth=new Aweme("1104",d);
  MediaSourceResolver.registerFeed(Arrays.asList(first,second,third,fourth));MediaSourceResolver.invalidateWindow();
  bb.x.responder=request->payload(requested(request),1080);o.b=first;QualityPolicy.onPlaybackStarted(a);idle();Handler.drain();
  eq(bb.x.requests.size(),1,"returning native page has only current metadata after navigation clears batches");
  androidx.viewpager2.widget.ViewPager2 pager=new androidx.viewpager2.widget.ViewPager2();f.b.a.a.a.d.g.n adapter=new f.b.a.a.a.d.g.n(pager,first,second,third,fourth);pager.adapter=adapter;
  visibleWindowCall(pager);idle();Handler.drain();
  eq(bb.x.requests.size(),3,"visible native page must restore current plus next two after navigation invalidation");
  eq(MediaSourceResolver.cachedVideo(b)!=null&&MediaSourceResolver.cachedVideo(c)!=null,true,"restored lookahead is ready before the next remote key");
  eq(MediaSourceResolver.cachedVideo(d),null,"visible bridge cannot expand beyond next two");
  eq(field("currentReady"),false,"observing current page never fabricates decoder first frame");
  eq(QualityPolicy.getQuality(null),QualityPolicy.MAX,"visible preparation preserves maximum quality preference");
  for(int i=0;i<20;i++)visibleWindowCall(pager);idle();Handler.drain();
  eq(bb.x.requests.size(),3,"repeated identical visible snapshot never duplicates supplement requests");eq(((List<?>)field("batches")).size(),0,"visible snapshot does not accumulate fake feed batches");
  o.stopped=true;o.p.w(second,0,o.d,1f);idle();Handler.drain();
  eq(MediaSourceResolver.hasPendingPlay(),false,"prewarmed next item skips source wait at actual native Play");eq(o.selected.width,1920,"next item uses prepared high source instead of lowering quality for speed");
 }
 public static final class LookalikePager {public Object getAdapter(){return null;}public int getCurrentItem(){return 0;}}
 static void visibleWindowBoundaries()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,QualityPolicy.MAX);
  Video a=video(576),b=video(576),c=video(576),d=video(576),e=video(576);Aweme first=new Aweme("1111",a),second=new Aweme("1112",b),third=new Aweme("1113",c),fourth=new Aweme("1114",d),replacement=new Aweme("1115",e);
  o.b=first;androidx.viewpager2.widget.ViewPager2 pager=new androidx.viewpager2.widget.ViewPager2();f.b.a.a.a.d.g.n adapter=new f.b.a.a.a.d.g.n(pager,first,second,third,fourth);pager.adapter=adapter;
  bb.x.responder=request->payload(requested(request),1080);
  visibleWindowCall(new LookalikePager());eq(field("visibleWindow"),null,"lookalike pagers cannot bind a source window");
  pager.adapter=new Object();visibleWindowCall(pager);eq(field("visibleWindow"),null,"unrelated adapters cannot bind a source window");pager.adapter=adapter;
  adapter.b=new Object();visibleWindowCall(pager);eq(field("visibleWindow"),null,"adapter must own the exact observed pager");adapter.b=pager;
  pager.index=1;visibleWindowCall(pager);eq(field("visibleWindow"),null,"moved pager cannot prewarm until native current model agrees");pager.index=0;
  android.os.Looper.main=false;try{visibleWindowCall(pager);}finally{android.os.Looper.main=true;}eq(field("visibleWindow"),null,"background callers cannot inspect a UI adapter");
  first.privateStatus=1;visibleWindowCall(pager);eq(field("visibleWindow"),null,"native private current is never used to restore window");first.privateStatus=0;
  pager.index=adapter.a.size();visibleWindowCall(pager);eq(field("visibleWindow"),null,"native loading placeholder beyond list is not a media item");pager.index=0;
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);bb.x.responder=request->{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(Exception ignored){}return payload(requested(request),1080);};
  long start=System.nanoTime();visibleWindowCall(pager);eq(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<100,true,"visible metadata bridge never blocks for resolver network");eq(entered.await(1,TimeUnit.SECONDS),true,"visible bridge schedules existing source worker");
  for(int i=0;i<20;i++)visibleWindowCall(pager);eq(bb.z.cancels,0,"same visible snapshot cannot cancel and restart active precomputation");
  release.countDown();idle();Handler.drain();eq(bb.x.requests.size(),3,"stable visible list has one request per allowed item");eq(field("currentReady"),false,"source registration cannot grant playback readiness");
  Object prior=field("visibleWindow");for(int i=0;i<20;i++)visibleWindowCall(pager);eq(field("visibleWindow"),prior,"unchanged current plus next identities reuse the same small snapshot");
  bb.x.responder=request->payload(requested(request),1080);adapter.a.set(2,replacement);visibleWindowCall(pager);idle();Handler.drain();eq(MediaSourceResolver.cachedVideo(e)!=null,true,"in-place same-size native list replacement refreshes lookahead");eq(bb.x.requests.size(),4,"same-size replacement queries only the changed row");
  o.b=second;pager.index=1;visibleWindowCall(pager);idle();Handler.drain();eq(MediaSourceResolver.cachedVideo(d)!=null,true,"actual current index advance rolls next-two window forward");eq(bb.x.requests.size(),5,"rolling visible snapshot prepares just newly entering next item");
  for(Object entry:((Map<?,?>)field("cache")).values()){Field until=entry.getClass().getDeclaredField("until");until.setAccessible(true);until.setLong(entry,0);}
  visibleWindowCall(pager);idle();Handler.drain();eq(bb.x.requests.size(),8,"long unchanged clip refreshes expired current plus next metadata before a remote key");eq(QualityPolicy.getQuality(null),QualityPolicy.MAX,"metadata renewal cannot lower selected resolution");
  MediaSourceResolver.invalidateWindow();eq(field("visibleWindow"),null,"navigation invalidation releases visible adapter snapshot");eq(((Map<?,?>)field("desired")).size(),0,"navigation invalidation keeps no active cross-section window");
  QualityPolicy.setQuality(null,QualityPolicy.AUTO);visibleWindowCall(pager);idle();eq(bb.x.requests.size(),8,"AUTO leaves native selection/preloading authoritative");eq(field("visibleWindow"),null,"AUTO does not build unused visible supplemental window");
  QualityPolicy.setQuality(null,QualityPolicy.MAX);second.privateStatus=1;visibleWindowCall(pager);eq(field("visibleWindow"),null,"private native status continues to override a cached same-ID source");
 }
 static void retainedVisiblePlayback()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,QualityPolicy.MAX);Video a=video(576),b=video(576);Aweme first=new Aweme("1121",a),second=new Aweme("1122",b);
  androidx.viewpager2.widget.ViewPager2 pager=new androidx.viewpager2.widget.ViewPager2();pager.adapter=new f.b.a.a.a.d.g.n(pager,first,second);
  bb.x.responder=request->payload(requested(request),1080);o.b=first;QualityPolicy.onPlaybackStarted(a);visibleWindowCall(pager);idle();Handler.drain();render(1920,1080);preloadIdle();
  eq(field("currentReady"),true,"retained fixture has a verified actual first frame");long previousFrames=frames();long session=QualityPolicy.playbackSnapshot().session;
  MediaSourceResolver.invalidateWindow();eq(field("currentReady"),false,"navigation invalidation revokes resolver preloading permission");
  visibleWindowCall(pager);preloadIdle();
  eq(field("currentReady"),true,"returning to unchanged still-rendered native playback must restore prefix eligibility");
  eq(MediaSourceResolver.canPreload(b),true,"retained native session can prefetch its actual next item again");eq(frames(),previousFrames,"retained session restoration cannot dispatch or log another first frame");eq(QualityPolicy.playbackSnapshot().session,session,"retained restoration never fabricates a new playback session");
  MediaSourceResolver.invalidateWindow();o.paused=true;visibleWindowCall(pager);preloadIdle();eq(field("currentReady"),true,"same verified paused session can restore bounded next prefetch without resuming playback");eq(o.paused,true,"preload recovery preserves user pause state");
  MediaSourceResolver.invalidateWindow();o.paused=false;o.stopped=true;visibleWindowCall(pager);eq(field("currentReady"),false,"stopped native state cannot reuse historical first-frame permission");
  MediaSourceResolver.invalidateWindow();o.stopped=false;o.preparing=true;visibleWindowCall(pager);eq(field("currentReady"),false,"native Preparing cannot recover old frame before new decoder prepare callback");o.preparing=false;
  MediaSourceResolver.invalidateWindow();o.stopped=false;o.active=new f.b.a.a.a.q0.h.d(new o.Player());visibleWindowCall(pager);eq(field("currentReady"),false,"replaced decoder cannot inherit prior rendered eligibility");
  MediaSourceResolver.invalidateWindow();o.active=new f.b.a.a.a.q0.h.d(o.player);QualityPolicy.onPlaybackStarted(a);visibleWindowCall(pager);eq(field("currentReady"),false,"same Video newly prepared still waits for its own first frame");
 }
 public static class AutoVideo extends Video {public Address getProperPlayAddr(){return rates.isEmpty()?null:rates.get(0).address;}}
 static void nativeEmbeddedWindow()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,1080);
  Video a=video(1080),b=video(1080);Aweme first=new Aweme("2101",a),second=new Aweme("2102",b);
  o.b=first;androidx.viewpager2.widget.ViewPager2 pager=new androidx.viewpager2.widget.ViewPager2();f.b.a.a.a.d.g.n adapter=new f.b.a.a.a.d.g.n(pager,first,second);pager.adapter=adapter;
  eq(MediaSourceResolver.nativePlaybackWindow(null).size(),0,"null page retains native player");
  eq(MediaSourceResolver.nativePlaybackWindow(new LookalikePager()).size(),0,"only actual pager inspected");
  List<NativePlaybackSource> rows=MediaSourceResolver.nativePlaybackWindow(pager);
  eq(rows.size(),2,"ORIGINAL native current/next accepted without a public supplement");
  NativePlaybackSource source=rows.get(0);eq(source.aweme,first,"native business identity retained in process");eq(source.video,a,"native Video retained");
  eq(QualityPolicy.isSupplementAddress(source.address),false,"native source is not relabelled public");
  eq(source.key,a.rates.get(0).address.hash,"same native representation cache key");eq(bb.x.requests.size(),0,"native selection never requests another API");
  com.google.android.exoplayer2.source.ProgressiveMediaSource media=(com.google.android.exoplayer2.source.ProgressiveMediaSource)source.mediaSource();
  eq(media.item.uri,source.url,"exact native issued URL used");eq(media.factory.key,source.key,"actual media factory receives native cache key");
  com.google.android.exoplayer2.upstream.ResolvingDataSource.Factory factory=(com.google.android.exoplayer2.upstream.ResolvingDataSource.Factory)media.factory.dataSourceFactory;
  eq(factory.upstream instanceof com.google.android.exoplayer2.upstream.cache.CacheDataSource.Factory,true,"native cache transport reused, no replacement HTTP client");
  Map<String,String> headers=new HashMap<>();headers.put("Authorization","fixture-context");headers.put("Cookie","fixture-session");Object context=new Object();
  com.google.android.exoplayer2.upstream.DataSpec spec=new com.google.android.exoplayer2.upstream.DataSpec.Builder().setUri(source.url).setKey(source.key).setPosition(1024).setLength(2048).setFlags(4).setHttpRequestHeaders(headers).setCustomData(context).build();
  com.google.android.exoplayer2.upstream.DataSpec copied=factory.resolver.resolveDataSpec(spec);
  eq(copied.httpRequestHeaders,headers,"native request headers preserved, not stripped/exported");eq(copied.customData,context,"native request context preserved");eq(copied.position,1024L,"range start preserved");eq(copied.length,2048L,"range length preserved");eq(copied.flags,4,"native flags preserved");
  try{factory.resolver.resolveDataSpec(new com.google.android.exoplayer2.upstream.DataSpec.Builder().setUri("https://other.example/changed").build());throw new AssertionError("changed source accepted");}catch(IOException expected){checks++;}
  second.privateStatus=1;eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),2,"own private / friends-only works play through the account's native transport like the original player");second.privateStatus=0;
  second.deleted=true;eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),1,"a deleted next row is not decoded");second.deleted=false;
  first.deleted=true;eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),0,"deleted foreground retains native permission path");first.deleted=false;
  pager.adapter=null;eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),0,"null adapter safe");pager.adapter=adapter;
  adapter.a.set(0,new Aweme("2101",null));o.b=(Aweme)adapter.a.get(0);eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),0,"null Video safe");adapter.a.set(0,first);o.b=first;
  List<String> urls=a.rates.get(0).address.urls;a.rates.get(0).address.urls=null;eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),0,"null URL list safe");a.rates.get(0).address.urls=urls;
  MediaSourceResolver.onAccountChanged();source.requireCurrent();checks++; // a profile refresh of the SAME account keeps the source current
  com.ss.android.ugc.aweme.profile.api.UserManager.logged=true;com.ss.android.ugc.aweme.profile.api.UserManager.uid="";MediaSourceResolver.onAccountChanged();source.requireCurrent();checks++; // unknown identity mid-refresh keeps the last known account
  com.ss.android.ugc.aweme.profile.api.UserManager.uid="account-c";MediaSourceResolver.onAccountChanged();try{source.requireCurrent();throw new AssertionError("old account source accepted");}catch(IOException expected){checks++;}
  source.requireStreamable();checks++; // an already-running stream keeps loading across the account change (data requests check restriction only)
  com.ss.android.ugc.aweme.profile.api.UserManager.logged=false;com.ss.android.ugc.aweme.profile.api.UserManager.uid="fixture-account";MediaSourceResolver.onAccountChanged();
  source=MediaSourceResolver.nativePlaybackWindow(pager).get(0);QualityPolicy.setQuality(null,720);try{source.requireCurrent();throw new AssertionError("old quality source accepted");}catch(IOException expected){checks++;}
  AutoVideo auto=new AutoVideo();auto.rates=video(1080).rates;auto.cdnUrlExpired=4102444800L;first=new Aweme("2201",auto);adapter.a.clear();adapter.a.add(first);o.b=first;QualityPolicy.setQuality(null,QualityPolicy.AUTO);
  rows=MediaSourceResolver.nativePlaybackWindow(pager);eq(rows.size(),1,"AUTO uses existing getProperPlayAddr rather than supplemental endpoint");eq(rows.get(0).address,auto.getProperPlayAddr(),"AUTO native choice preserved");
  auto.rates.clear();eq(MediaSourceResolver.nativePlaybackWindow(pager).size(),0,"null AUTO address safe");
 }
 static void independentPublicWindow()throws Exception{
  reset();allowHardware();QualityPolicy.setQuality(null,QualityPolicy.MAX);
  Video a=video(576),b=video(576),c=video(576);Aweme first=new Aweme("1111",a),second=new Aweme("1112",b),third=new Aweme("1113",c);
  o.b=first;androidx.viewpager2.widget.ViewPager2 pager=new androidx.viewpager2.widget.ViewPager2();f.b.a.a.a.d.g.n adapter=new f.b.a.a.a.d.g.n(pager,first,second,third);pager.adapter=adapter;
  eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),0,"native credential context is never exported as public");
  bb.x.responder=request->payload(requested(request),1080);visibleWindowCall(pager);idle();Handler.drain();
  int requests=bb.x.requests.size();List<PublicPlaybackSource> rows=MediaSourceResolver.publicPlaybackWindow(pager);
  eq(rows.size(),3,"exports current and actual contiguous next two public sources");eq(rows.get(0).id,"1111","current identity retained");eq(rows.get(1).id,"1112","native order retained");
  eq(rows.get(0).urls.get(0),"https://cdn.example.test/ordinary.mp4?signature=unchanged","exact server URL retained");
  eq(rows.get(0).expiresSeconds,4102444800L,"server expiry retained");eq(rows.get(0).knownAvc(),true,"actual representation capability data retained");
  eq(bb.x.requests.size(),requests,"snapshot does not invent or call a new API");
  second.privateStatus=1;eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),1,"restricted next row ends contiguous export");second.privateStatus=0;
  first.privateStatus=1;eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),0,"restricted foreground rejected");first.privateStatus=0;
  pager.index=1;eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),0,"pager and current native identity must agree");pager.index=0;
  android.os.Looper.main=false;try{eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),0,"no UI inspection from worker");}finally{android.os.Looper.main=true;}
  Video cached=(Video)MediaSourceResolver.cachedVideo(a);cached.cdnUrlExpired=0;
  eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),0,"unknown expiry cannot leave native refresh owner");cached.cdnUrlExpired=1;
  eq(MediaSourceResolver.publicPlaybackWindow(pager).size(),0,"expired public source not exported");
 }
 public static void main(String[] args)throws Exception{
  if(args.length>0&&"native-embedded".equals(args[0])){nativeEmbeddedWindow();System.out.println("Native embedded source: "+checks+" checks passed (fixtures only)");return;}
  if(args.length>0&&"independent-public".equals(args[0])){independentPublicWindow();System.out.println("Native public selection: "+checks+" checks passed (fixtures only)");return;}
  if(args.length>0&&"tv66-source".equals(args[0])){expiryAndProvenance();sourceRefresh();futureReadiness();System.out.println("Source recovery: "+checks+" checks passed");return;}
  if(args.length>0&&"tv65-return".equals(args[0])){retainedVisiblePlayback();System.out.println("Retained visible playback: "+checks+" checks passed");return;}
  if(args.length>0&&"tv65-window".equals(args[0])){restoredVisibleWindow();visibleWindowBoundaries();System.out.println("Visible source window: "+checks+" checks passed");return;}
  CookieHandler old=CookieHandler.getDefault();final int[] calls={0};CookieHandler sentinel=new CookieHandler(){public Map<String,List<String>> get(URI uri,Map<String,List<String>> headers){calls[0]++;return Collections.singletonMap("Cookie",Collections.singletonList("private-cookie"));}public void put(URI uri,Map<String,List<String>> headers){calls[0]++;}};
  CookieHandler.setDefault(sentinel);try{parse();pipeline();cancellation();cooldownAndLimits();diagnosticPrivacy();gate();restrictions();exactNativeFastPath();exactQhdFastPath();foregroundPriority();exactNativePrefixCanOverlapUnneededSource();nativePreload();decodeAttribution();renderedSessions();wholeBatchMetadata();sameVideoRestartWaitsForNewFrame();autoDoesNotResolveUnusedSources();listedAddressesRequirePlayableUrls();playbackSnapshotsNeverBlockUi();nativeThreadSeekKeepsPrecisePosition();restoredVisibleWindow();visibleWindowBoundaries();retainedVisiblePlayback();eq(CookieHandler.getDefault(),sentinel,"global account CookieHandler never changed");eq(calls[0],0,"resolver never consults global account cookies");}finally{CookieHandler.setDefault(old);}
  expiryAndProvenance();sourceRefresh();futureReadiness();System.out.println("Media resolver pipeline: "+checks+" checks passed (fixture transport; no real network or TV)");
 }
}
