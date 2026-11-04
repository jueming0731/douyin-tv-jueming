import org.tv.douyin.patch.PlaybackHandoff;
import org.tv.douyin.patch.PlaybackHandoff.*;
import java.util.*;

/** Deterministic adapter simulation, NOT a decoder or hardware presentation test. */
public final class PlaybackHandoffTest {
    static int assertions, scenarios;
    static void yes(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
    static Item item(String id) { return new Item(id, "1080-avc", 1); }
    static class Rig implements Factory, Host, Clock {
        long time;
        final List<String> events = new ArrayList<>();
        final List<P> players = new ArrayList<>();
        PlaybackHandoff c;
        Ticket initial, visible;
        P audio;
        Item fallback;
        Object background;
        Failure reason;
        int fallbacks, fatals, presentations;
        boolean fallbackPlaying;
        boolean supported = true, openFails, prepareFails, inline, grantFails, presentFails;
        boolean outputFails, staleOutput, releaseFails, retains = true, releaseAbandonsAudio;
        boolean revokeFails, quiesceFails, playFails, fallbackFails, releaseOnce;
        boolean samePlayer, sameOutput;
        Rig() {
            c = new PlaybackHandoff(this, this, this, 500, 80);
            P p = new P(this, "a"); players.add(p);
            initial = c.adopt(item("a"), p, true); visible = initial; audio = p; p.playing = true;
        }
        public long nowMs() { return time; }
        public boolean supports(Item current, Item next) { return supported; }
        public Player open(Item item, Ticket ticket) {
            if (openFails) throw new IllegalStateException("open");
            if(samePlayer)return players.get(0);
            P p = new P(this, item.id); p.ticket = ticket; players.add(p); return p;
        }
        public void revokeAudio() { events.add("revoke"); if(revokeFails) throw new IllegalStateException("revoke"); audio = null; }
        public void present(Ticket ticket, Player player, Object bg) {
            yes(audio == null, "audio silent during UI transaction");
            if (presentFails) throw new IllegalStateException("present");
            events.add("present:" + ticket.item.id); visible = ticket; background = bg; presentations++;
        }
        public void grantAudio(Ticket ticket, Player player) {
            yes(audio == null, "single audio owner");
            yes(visible == ticket, "audio belongs to presented ticket");
            events.add("grant:" + ticket.item.id);
            if (grantFails) throw new IllegalStateException("grant");
            audio = (P) player;
        }
        public void fallback(Item item, boolean playing, Failure failure) {
            yes(audio == null, "fallback starts after revoke");
            for (P p : players) yes(p.released, "all slots released before fallback");
            events.add("fallback"); fallback = item; reason = failure; fallbacks++;fallbackPlaying=playing;
            if(fallbackFails) throw new IllegalStateException("fallback");
        }
        public void fatal(Failure failure) { fatals++; reason = failure; }
        P last() { return players.get(players.size() - 1); }
        Ticket warm(String id) { return c.prewarm(item(id)); }
        void frame(Ticket ticket, P p) { c.rendered(ticket, p.output, 7, 0); }
        void output(Ticket ticket, P p) { c.presented(ticket, p.output, 7); }
        void ready(Ticket ticket, P p) { frame(ticket, p); output(ticket, p); }
    }
    static final class AsyncRig extends Rig implements AsyncHost {
        static final class Work {
            final Receipt receipt; final Ticket ticket; final Player player; final Object bg, previousBg;
            Work(Receipt receipt, Ticket ticket, Player player, Object bg, Object previousBg) {
                this.receipt=receipt;this.ticket=ticket;this.player=player;this.bg=bg;this.previousBg=previousBg;
            }
        }
        final List<Work> work=new ArrayList<>();
        boolean cancelFails, submitFails;
        int cancels;
        public void presentAsync(Receipt receipt, Ticket ticket, Player player, Object bg) {
            events.add("submit:"+ticket.item.id);
            work.add(new Work(receipt,ticket,player,bg,background));
            if(submitFails)throw new IllegalStateException("submit");
        }
        public boolean cancelPresentation(Receipt receipt, Ticket previous, Player player) {
            yes(!receipt.isLive(),"revoke receipt before cancelling adapter work");cancels++;
            if(cancelFails)return false;
            visible=previous;
            for(Work w:work)if(w.receipt==receipt)background=w.previousBg;
            return true;
        }
        Work task() { return work.get(work.size()-1); }
        void apply(Work w) { if(w.receipt.isLive())super.present(w.ticket,w.player,w.bg); }
        void finish(Work w) { apply(w); c.scenePresented(w.receipt,true); }
        Ticket begin(String id) {
            Ticket ticket=warm(id);ready(ticket,last());
            yes(c.request(item(id))==Result.WAITING,"async submit not completed commit");
            return ticket;
        }
    }
    static final class P implements Player {
        final Rig rig; final String id; final Object output = new Object();
        Ticket ticket;
        boolean released, playing;
        int releases;
        P(Rig rig, String id) { this.rig = rig; this.id = id; }
        public Object output() {
            if (rig.outputFails) throw new IllegalStateException("output");
            if(rig.sameOutput && !id.equals("a"))return rig.players.get(0).output;
            return output;
        }
        public void prepare() {
            rig.events.add("prepare:" + id);
            yes(rig.audio != this, "warm slot cannot own audio");
            if (rig.inline) rig.c.rendered(ticket, output, 7, 0);
            if (rig.prepareFails) throw new IllegalStateException("prepare");
        }
        public boolean retainsFrame(long number) { return !released && !rig.staleOutput && rig.retains && number == 7; }
        public void quiesce() { rig.events.add("quiesce:" + id); if(rig.quiesceFails)throw new IllegalStateException("quiesce"); playing = false; }
        public void setPlaying(boolean value) { rig.events.add("play:" + id + ":" + value); if(rig.playFails)throw new IllegalStateException("play"); playing = value; }
        public void release() {
            rig.events.add("release:" + id); releases++;
            if (rig.releaseFails) throw new IllegalStateException("release");
            if(rig.releaseOnce){rig.releaseOnce=false;throw new IllegalStateException("release once");}
            if (rig.releaseAbandonsAudio) rig.audio=null;
            released = true; playing = false;
        }
    }
    static void run(String name, Runnable test) { test.run(); scenarios++; System.out.println("PASS " + name); }
    public static void main(String[] args) throws Exception {
        run("prediction cannot replace an explicit pending target", () -> {
            Rig r=new Rig(); r.c.request(item("b")); P b=r.last();
            yes(r.warm("c")==null,"prediction is lower priority than user");
            r.ready(b.ticket,b); yes(r.visible==b.ticket,"original request preserved");
        });
        run("old release cannot abandon the new audio grant", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); P b=r.last(); r.ready(t,b);
            r.releaseAbandonsAudio=true; r.c.request(item("b"));
            yes(r.audio==b,"release before granting next audio");
        });
        run("late older frame evidence cannot replace newer evidence", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); P b=r.last();
            r.frame(t,b); r.c.rendered(t,b.output,6,0); r.output(t,b);
            yes(r.c.request(item("b"))==Result.COMMITTED,"stale frame ignored");
        });
        run("async scene ACK gates ownership, audio and resource transfer", () -> {
            AsyncRig r=new AsyncRig(); Ticket b=r.begin("b"); P p=r.last();
            yes(r.c.state()==State.PRESENTING && r.audio==null,"explicit presenting state, silent");
            yes(!r.c.ownsForeground(r.initial) && !r.c.ownsForeground(b),"no completion events during transfer");
            yes(!r.players.get(0).released && !p.released,"both slots retained until ACK");
            r.finish(r.task()); yes(r.c.ownsForeground(b) && r.audio==p,"ACK commits ownership");
            yes(!r.task().receipt.isLive(),"receipt single use");
            r.c.scenePresented(r.task().receipt,true); yes(r.presentations==1,"duplicate ACK ignored");
        });
        run("async cancel restores already applied scene and ignores late work", () -> {
            AsyncRig r=new AsyncRig(); Object original=new Object(); r.background=original;
            r.begin("b"); AsyncRig.Work task=r.task(); r.apply(task);
            yes(r.visible==task.ticket,"scene may apply before ACK delivery");
            r.c.cancelRequest(); yes(r.visible==r.initial && r.background==original,"confirmed UI rollback");
            yes(r.audio==r.players.get(0) && r.players.get(0).playing,"old playback restored");
            r.finish(task);yes(r.visible==r.initial && r.c.ownsForeground(r.initial),"stale work cannot resurrect");
        });
        run("async reverse fences old transaction before preparing replacement", () -> {
            AsyncRig r=new AsyncRig();r.begin("b");AsyncRig.Work old=r.task();
            r.c.request(item("previous"));P p=r.last();r.ready(p.ticket,p);AsyncRig.Work latest=r.task();
            r.finish(old);yes(r.visible==r.initial,"old ACK cannot commit new transaction");
            r.finish(latest);yes(r.c.ownsForeground(p.ticket),"latest reverse commits");
        });
        run("async presentation deadline cancels before fallback", () -> {
            AsyncRig r=new AsyncRig();r.begin("b");AsyncRig.Work task=r.task();
            r.time=1001;r.c.tick();yes(r.c.state()==State.FALLBACK && r.reason==Failure.TIMEOUT,"deadline enforced");
            yes(r.cancels==1 && r.fallbacks==1,"cancel fence then release and fallback");
            r.finish(task);yes(r.presentations==0,"late scene not applied after timeout");
        });
        run("late ACK without timer tick still times out", () -> {
            AsyncRig r=new AsyncRig();r.begin("b");r.time=1001;r.finish(r.task());
            yes(r.fallbacks==1 && r.reason==Failure.TIMEOUT,"callback validates deadline too");
        });
        run("async cancel uncertainty is fatal and cannot start fallback", () -> {
            AsyncRig r=new AsyncRig();r.begin("b");r.cancelFails=true;r.c.cancelRequest();
            yes(r.c.state()==State.FATAL && r.c.lastFailure()==Failure.CANCEL_FAILED,"diagnosable fatal");
            yes(r.fallbacks==0 && r.fatals==1 && r.audio==null,"no unsafe restart");
            yes(r.players.stream().allMatch(p->p.released),"still clean independent resources");
        });
        run("async pause changes intent without unmuting either slot", () -> {
            AsyncRig r=new AsyncRig();r.begin("b");r.c.setPlaying(false);
            yes(r.audio==null,"pause while presenting stays silent");r.finish(r.task());
            yes(r.audio==null && !r.last().playing,"new owner paused");
        });
        run("audio focus loss during async commit prevents late unmute", () -> {
            AsyncRig r=new AsyncRig();r.begin("b");r.c.setAudioAllowed(false);r.finish(r.task());
            yes(r.audio==null && !r.last().playing,"late ACK respects focus loss");
            r.c.setAudioAllowed(true);yes(r.audio==r.last() && r.last().playing,"gain restores prior playing intent");
        });
        run("focus gain cannot override user pause or bypass fallback gating", () -> {
            Rig r=new Rig();r.c.setAudioAllowed(false);r.c.setPlaying(false);r.c.setAudioAllowed(true);
            yes(r.audio==null && !r.players.get(0).playing,"user pause survives focus changes");
            r.c.setPlaying(true);r.c.setAudioAllowed(false);r.supported=false;r.c.request(item("b"));
            yes(r.fallbacks==1 && !r.fallbackPlaying,"native fallback not allowed to auto-start after focus loss");
        });
        run("async lifecycle close fences both applied and queued UI", () -> {
            for(boolean apply:new boolean[]{true,false}) {
                AsyncRig r=new AsyncRig();r.begin("b");AsyncRig.Work task=r.task();if(apply)r.apply(task);
                r.c.close();r.finish(task);yes(r.c.state()==State.CLOSED && r.audio==null,"closed stays closed");
                yes(r.players.stream().allMatch(p->p.released),"both slots closed");
            }
        });
        run("async submission failure cancels potentially enqueued work", () -> {
            AsyncRig r=new AsyncRig();Ticket t=r.warm("b");r.ready(t,r.last());r.submitFails=true;
            yes(r.c.request(item("b"))==Result.FALLBACK,"submission exception recovered");
            yes(r.cancels==1,"queued work fenced");r.finish(r.task());yes(r.presentations==0,"no late scene");
        });
        run("async output lost or permission revoked before ACK rejects transfer", () -> {
            for(boolean surface:new boolean[]{true,false}) {
                AsyncRig r=new AsyncRig();r.begin("b");r.staleOutput=surface;r.supported=surface;
                r.finish(r.task());yes(r.fallbacks==1 && r.audio==null,"live state rechecked after async gap");
                yes(r.c.lastFailure()==(surface?Failure.SURFACE_LOST:Failure.UNSUPPORTED),"precise post-ACK failure");
            }
        });
        run("async frame failure during transaction cancels before slot release", () -> {
            AsyncRig r=new AsyncRig();Ticket t=r.begin("b");r.c.unavailable(t,Failure.SURFACE_LOST);
            yes(r.cancels==1 && r.fallbacks==1,"abort transaction then cleanup");
        });
        run("async negative ACK, invalidate and same-item cancellation", () -> {
            for(int mode=0;mode<3;mode++) {
                AsyncRig r=new AsyncRig();r.begin("b");AsyncRig.Work task=r.task();
                if(mode==0)r.c.scenePresented(task.receipt,false);
                else if(mode==1)r.c.invalidateWarm();else r.c.request(item("a"));
                r.finish(task);yes(r.cancels==1 && !r.c.ownsForeground(task.ticket),"no stale commit");
                if(mode>0)yes(r.c.ownsForeground(r.initial),"foreground preserved");
            }
        });
        run("audio revocation failure is fatal not silent recovery", () -> {
            Rig r=new Rig();Ticket t=r.warm("b");r.ready(t,r.last());r.revokeFails=true;
            yes(r.c.request(item("b"))==Result.FATAL,"different terminal result from fallback");
            yes(r.fatals==1 && r.fallbacks==0,"uncertain focus not granted again");
        });
        run("quiesce/play failures and transient release failure clean up", () -> {
            for(int mode=0;mode<3;mode++) {
                Rig r=new Rig();Ticket t=r.warm("b");r.ready(t,r.last());
                r.quiesceFails=mode==0;r.playFails=mode==1;r.releaseOnce=mode==2;
                r.c.request(item("b"));yes(r.fallbacks==1 && r.audio==null,"cleanup confirms stop before fallback");
            }
        });
        run("failed fallback has accurate terminal diagnostic", () -> {
            Rig r=new Rig();r.supported=false;r.fallbackFails=true;
            yes(r.c.request(item("b"))==Result.FATAL && r.c.lastFailure()==Failure.BACKEND,"fallback exception classified");
        });
        run("failed release handles retained for explicit retry without restart", () -> {
            Rig r=new Rig();r.warm("b");r.releaseFails=true;r.c.close();
            yes(r.c.state()==State.FATAL && r.c.pendingReleaseCount()==2,"cleanup references retained");
            yes(r.c.retryReleases()==2,"failed retry retains ownership handles");
            r.releaseFails=false;yes(r.c.retryReleases()==0,"eventually reclaim failed slots");
            yes(r.c.state()==State.FATAL && r.fallbacks==0,"retry never revives playback");
        });
        run("failed speculative release is retained after slot replacement", () -> {
            Rig r=new Rig();r.warm("b");r.releaseOnce=true;r.warm("c");
            yes(r.c.pendingReleaseCount()==1 && r.c.state()==State.FATAL,"dropped slot not forgotten");
            yes(r.c.retryReleases()==0,"lost warm slot can be reclaimed");
        });
        run("broken factory sharing foreground player or output fails closed", () -> {
            for(boolean same:new boolean[]{true,false}) {
                Rig r=new Rig();r.samePlayer=same;r.sameOutput=!same;r.warm("b");
                yes(r.c.state()==State.FATAL && r.c.lastFailure()==Failure.OWNERSHIP,"sharing invalidates whole session");
                yes(r.audio==null && r.fallbacks==0,"no automatic restart on broken ownership");
            }
        });
        run("adoption forbids output callback reentrancy and leaves cleanup with caller", () -> {
            Rig r=new Rig();r.c.close();
            PlaybackHandoff fresh=new PlaybackHandoff(r,r,r,500,80);
            final int[] released={0};
            Player reentrant=new Player(){
                public Object output(){fresh.tick();return new Object();}
                public void prepare(){}public boolean retainsFrame(long f){return false;}
                public void quiesce(){}public void setPlaying(boolean p){}
                public void release(){released[0]++;}
            };
            boolean rejected=false;
            try{fresh.adopt(item("a"),reentrant,true);}catch(IllegalStateException expected){rejected=true;}
            yes(rejected && fresh.state()==State.EMPTY,"failed adoption never installs partial slot");
            yes(released[0]==0,"caller still owns player on failed adoption");
            reentrant.release();fresh.close();yes(released[0]==1,"caller cleanup not duplicated");
        });
        run("requires decoder frame AND matching output, not prepare", () -> {
            Rig r = new Rig(); Ticket t = r.warm("b"); P b = r.last();
            yes(r.c.request(item("b")) == Result.WAITING, "prepare not ready");
            r.frame(t,b); yes(r.presentations == 0, "decoder callback alone not ready");
            r.c.presented(t,b.output,6); yes(r.presentations == 0, "wrong frame not ready");
            r.output(t,b); yes(r.c.ownsForeground(t), "commit with both proofs");
            yes(r.events.indexOf("quiesce:a") < r.events.indexOf("present:b"), "quiesce before present");
            yes(r.events.indexOf("present:b") < r.events.indexOf("grant:b"), "present before audible");
            yes(r.players.get(0).released, "old player reclaimed");
        });
        run("output evidence may arrive first", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); P b=r.last(); r.output(t,b);
            r.c.request(item("b")); yes(r.presentations==0,"no rendered evidence");
            r.frame(t,b); yes(r.presentations==1,"paired evidence commits");
        });
        run("prewarm does not navigate or record foreground", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); r.ready(t,r.last());
            yes(r.presentations==0 && r.c.ownsForeground(r.initial),"only explicit request commits");
            yes(!r.c.ownsForeground(t),"warm history/auto advance rejected");
            yes(r.c.request(item("b"))==Result.COMMITTED,"warm hit immediate");
        });
        run("background snapshot committed with video; late old background ignored", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); Object bg=new Object(); r.c.background(t,bg);
            r.ready(t,r.last()); r.c.request(item("b"));
            yes(r.background==bg,"same transaction"); r.c.background(r.initial,new Object());
            yes(r.background==bg,"stale background cannot change scene");
        });
        run("missing background never blocks real video", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); r.ready(t,r.last()); r.c.request(item("b"));
            yes(r.presentations==1 && r.background==null,"neutral background");
        });
        run("repeat request does not extend timeout", () -> {
            Rig r=new Rig(); r.c.request(item("b")); r.time=490; r.c.request(item("b"));
            r.time=501; r.c.tick(); yes(r.fallbacks==1 && r.reason==Failure.TIMEOUT,"bounded wait");
            r.c.tick(); yes(r.fallbacks==1,"once only");
        });
        run("reverse cancels old ticket and cannot commit stale frame", () -> {
            Rig r=new Rig(); r.c.request(item("b")); Ticket b=r.last().ticket; P pb=r.last();
            r.c.request(item("previous")); Ticket p=r.last().ticket; P pp=r.last();
            r.ready(b,pb); yes(r.presentations==0 && pb.released,"obsolete warm disposed");
            r.ready(p,pp); yes(r.visible==p,"reverse target only");
        });
        run("cancel suppresses late ready navigation", () -> {
            Rig r=new Rig(); r.c.request(item("b")); P p=r.last();
            r.c.cancelRequest(); r.ready(p.ticket,p); r.time=2000; r.c.tick();
            yes(r.presentations==0 && r.fallbacks==0,"no post-cancel navigation");
        });
        run("quality/account revision and seek invalidate evidence", () -> {
            Rig r=new Rig(); Ticket old=r.warm("b"); P p=r.last(); r.ready(old,p);
            Item changed=new Item("b","720-avc",2); r.c.request(changed);
            r.ready(old,p); yes(r.presentations==0,"revision isolated");
            P next=r.last(); r.c.invalidateWarm(); r.ready(next.ticket,next);
            yes(r.presentations==0 && next.released,"seek invalidation");
        });
        run("wrong output and discarded frame cannot pass", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); P b=r.last(); r.c.request(item("b"));
            r.c.rendered(t,new Object(),7,0); r.output(t,b); yes(r.presentations==0,"output identity");
            r.staleOutput=true; r.frame(t,b); yes(r.presentations==0,"live output rechecked");
            r.time=501; r.c.tick(); yes(r.fallbacks==1,"bounded failure");
        });
        run("prewarm must not silently play past beginning", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); P b=r.last(); r.c.request(item("b"));
            r.c.rendered(t,b.output,7,1200); yes(r.fallbacks==1 && r.presentations==0,"late starting position rejected");
        });
        run("paused foreground handoff never acquires audio", () -> {
            Rig r=new Rig(); r.c.setPlaying(false); Ticket t=r.warm("b"); P p=r.last();
            r.ready(t,p); r.c.request(item("b")); yes(!p.playing && r.audio==null,"paused preserved");
            r.c.setPlaying(true); yes(r.audio==p && p.playing,"resume correct slot");
        });
        run("unsupported concurrency falls back only on user request", () -> {
            Rig r=new Rig(); r.supported=false; yes(r.warm("b")==null,"unsupported");
            yes(r.fallbacks==0 && r.players.size()==1,"no allocation or unsolicited switch");
            r.c.request(item("b")); yes(r.fallbacks==1,"safe native fallback");
        });
        run("speculative backend failure preserves current playback", () -> {
            Rig r=new Rig(); r.prepareFails=true; r.warm("b");
            yes(r.fallbacks==0 && r.audio==r.players.get(0),"no background navigation");
            yes(r.last().released,"failed slot released");
            r.c.request(item("b")); yes(r.fallbacks==1,"next explicit request falls back");
        });
        run("output construction failure does not leak player", () -> {
            Rig r=new Rig(); r.outputFails=true; r.warm("b");
            yes(r.last().released && r.fallbacks==0,"allocated player reclaimed");
        });
        run("resource exhaustion disables repeated speculative allocations", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); r.c.unavailable(t,Failure.RESOURCE_LIMIT);
            yes(r.warm("c")==null && r.players.size()==2,"session circuit breaker");
            yes(r.fallbacks==0,"foreground untouched");
        });
        run("speculative decode timeout reclaims slot without navigation", () -> {
            Rig r=new Rig(); r.warm("b"); P p=r.last(); r.time=5001; r.c.tick();
            yes(p.released && r.fallbacks==0 && r.c.ownsForeground(r.initial),"prepare budget enforced");
        });
        run("commit rechecks permission and concurrency capability", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); r.ready(t,r.last()); r.supported=false;
            r.c.request(item("b")); yes(r.presentations==0 && r.reason==Failure.UNSUPPORTED,"revoked capability");
        });
        run("presentation/audio grant failures stop both before fallback", () -> {
            for(boolean present:new boolean[]{true,false}) {
                Rig r=new Rig(); Ticket t=r.warm("b"); r.ready(t,r.last());
                r.presentFails=present; r.grantFails=!present; r.c.request(item("b"));
                yes(r.fallbacks==1 && r.audio==null,"no half-committed owner");
            }
        });
        run("uncertain release never starts another decoder", () -> {
            Rig r=new Rig(); Ticket t=r.warm("b"); r.ready(t,r.last()); r.releaseFails=true;
            r.c.request(item("b")); yes(r.fallbacks==0 && r.fatals==1,"fail closed");
        });
        run("background/destroy releases all and rejects late events", () -> {
            Rig r=new Rig(); r.c.request(item("b")); P p=r.last(); r.c.close();
            r.ready(p.ticket,p); r.c.close();
            yes(r.presentations==0 && r.audio==null,"no resurrection");
            for(P player:r.players) yes(player.releases==1,"idempotent close");
        });
        run("inline adapter callbacks rejected instead of reentrant commit", () -> {
            Rig r=new Rig(); r.inline=true; r.warm("b");
            yes(r.last().released && r.presentations==0,"broken adapter isolated");
        });
        run("sequential forward and reverse keep bounded resources", () -> {
            Rig r=new Rig();
            for(int i=0;i<150;i++) {
                String id=i%2==0?"b":"a"; Ticket t=r.warm(id); P p=r.last();
                r.ready(t,p); yes(r.c.request(item(id))==Result.COMMITTED,"warm commit");
                long alive=r.players.stream().filter(x->!x.released).count();
                yes(alive==1,"old slot reclaimed after each swap");
            }
            r.c.close(); yes(r.players.stream().allMatch(x->x.released),"all released");
        });
        run("landing before the warm frame hands the in-flight player over instead of restarting", () -> {
            Rig r=new Rig(); r.warm("b"); P b=r.last(); P a=r.players.get(0);
            Player kept=r.c.takeWarm(item("b"));
            yes(kept==b,"the half-prepared warm player is handed over, not released");
            yes(!b.released && b.releases==0,"kept player keeps decoding");
            yes(a.released && r.audio==null,"old foreground stopped and silent at once");
            yes(r.c.state()==State.FALLBACK && r.fallbacks==0,"session closed without a restart fallback");
            r.c.close(); yes(!b.released,"closing the finished session never touches the handed-over player");
        });
        run("takeWarm refuses another target or a missing warm", () -> {
            Rig r=new Rig(); yes(r.c.takeWarm(item("b"))==null,"no warm: nothing to take");
            r.warm("b"); yes(r.c.takeWarm(item("c"))==null,"other target: nothing taken");
            yes(r.c.state()!=State.FALLBACK && !r.players.get(0).released,"session untouched when nothing was taken");
        });
        run("takeWarm never hands over when the old decoder cannot be released", () -> {
            Rig r=new Rig(); r.warm("b"); P b=r.last(); r.releaseFails=true;
            yes(r.c.takeWarm(item("b"))==null,"no handover while the hardware may be held");
            yes(r.fatals==1 && r.reason==Failure.RELEASE_FAILED,"reported as release failure");
        });
        Rig threadRig=new Rig(); final boolean[] rejected={false};
        Thread t=new Thread(()->{try{threadRig.c.tick();}catch(IllegalStateException expected){rejected[0]=true;}});
        t.start();t.join();yes(rejected[0],"cross-thread mutation rejected");scenarios++;
        System.out.println("PASS " + scenarios + " scenarios / " + assertions + " assertions (adapter simulation only)");
    }
}
