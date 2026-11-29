#!/usr/bin/env python3
"""Deterministic future-source readiness tests. No device, network, media or credentials."""
from pathlib import Path
import subprocess
import tempfile
import os
import shutil

project = Path(__file__).resolve().parents[1]
root = project.parents[1]
configured = os.environ.get('JAVA_HOME')
java = root / 'work/toolchains/jdk-17.0.21+9/Contents/Home/bin'
if configured:
    java = Path(configured) / 'bin'
elif not (java / 'javac').is_file():
    compiler = shutil.which('javac')
    java = Path(compiler).resolve().parent if compiler else None
if java is None or not (java / 'javac').is_file() or not (java / 'java').is_file():
    raise SystemExit('Set JAVA_HOME to JDK 17 or newer, or put it on PATH.')
fixture = r'''
package org.tv.douyin.patch;
import java.util.*;
import java.lang.reflect.*;
public final class CandidateReadinessTest {
  static int checks;
  static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
  static final String A="https://v26.example/video.mp4?sig=A%2Fb&x=1",B="https://v11.example/video.mp4?sig=B%2Fc&x=2",C="https://v11.example/another.mp4?sig=C";
  static final class Clock implements CandidateReadiness.Clock {long wall=100000,elapsed=100;public long wallMillis(){return wall;}public long monotonicMillis(){return elapsed;}void advance(long v){wall+=v;elapsed+=v;}}
  static class Probe implements CandidateReadiness.Probe {
    boolean current=true;String good=B;final List<String> sent=new ArrayList<>();Runnable action;
    public boolean isCurrent(){return current;}
    public boolean probe(String url)throws Exception{sent.add(url);if(action!=null)action.run();return url.equals(good);}
  }
  static CandidateReadiness.Result run(List<String> urls,long expiry,long scope,Probe p,Clock c){return CandidateReadiness.check(urls,expiry,scope,p,c);}
  static void reset(){CandidateReadiness.clear();Thread.interrupted();}
  static int cacheSize()throws Exception{Field f=CandidateReadiness.class.getDeclaredField("cache");f.setAccessible(true);return ((Map<?,?>)f.get(null)).size();}
  public static void main(String[] args)throws Exception {
    reset();Clock c=new Clock();Probe p=new Probe();List<String> urls=Arrays.asList(A,B,"https://www.douyin.com/aweme/v1/play/?sign=untouched");
    CandidateReadiness.Result r=run(urls,200,1,p,c);
    check(B.equals(r.usableUrl)&&r.attempted==2,"403 primary followed by valid same-representation backup");
    check(p.sent.equals(Arrays.asList(A,B)),"Issued URL bytes and order unchanged");
    check(!r.stale&&!r.expired,"Ordinary result status");
    check(r.validUntilElapsedMillis==30100,"Result exposes original monotonic deadline");
    p.sent.clear();r=run(urls,200,1,p,c);check(B.equals(r.usableUrl)&&r.attempted==0&&p.sent.isEmpty(),"Positive and negative hits avoid extra requests");
    c.advance(5000);p.sent.clear();r=run(urls,200,1,p,c);check(r.attempted==1&&p.sent.equals(Arrays.asList(A))&&B.equals(r.usableUrl),"Failure expires at five seconds without extending positive cache");
    check(r.validUntilElapsedMillis==30100,"Cached preference application cannot renew readiness deadline");
    c.advance(25000);p.sent.clear();r=run(urls,200,1,p,c);check(r.attempted==2,"Readiness expires at thirty seconds even if repeatedly read");

    reset();c=new Clock();p=new Probe();p.good=A;r=run(Arrays.asList(A,B),101,2,p,c);check(A.equals(r.usableUrl)&&r.attempted==1,"First validated source stops bounded work");
    check(r.validUntilElapsedMillis==1100,"Exported preference deadline is also capped by server expiry");
    r=run(Arrays.asList(A),200,2,p,c);check(r.attempted==0&&r.validUntilElapsedMillis==1100,"New metadata cannot extend a cached observation before old server expiry");
    c.advance(1000);r=run(Arrays.asList(A,B),101,2,p,c);check(r.usableUrl==null&&r.expired&&r.attempted==0,"Server expiry takes precedence over memory TTL");
    reset();c=new Clock();p=new Probe();p.good=A;final Clock during=c;p.action=()->during.advance(1000);r=run(Arrays.asList(A),101,3,p,c);check(r.expired&&r.usableUrl==null&&cacheSize()==0,"URL expiring during probe cannot be published");
    reset();c=new Clock();p=new Probe();p.good=A;run(Arrays.asList(A),101,4,p,c);c.advance(1000);p.action=null;r=run(Arrays.asList(A),200,4,p,c);check(r.attempted==1,"New metadata cannot prolong old cached server expiry");
    reset();c=new Clock();p=new Probe();p.good=A;run(Arrays.asList(A),0,5,p,c);c.advance(30000);r=run(Arrays.asList(A),0,5,p,c);check(r.attempted==1,"Unknown server expiry still has a finite readiness TTL");

    reset();c=new Clock();p=new Probe();p.current=false;r=run(urls,200,6,p,c);check(r.stale&&r.attempted==0&&p.sent.isEmpty(),"Cancelled window does no work");
    p=new Probe();p.good=A;final Probe cancelDuring=p;p.action=()->cancelDuring.current=false;r=run(urls,200,7,p,c);check(r.stale&&r.usableUrl==null&&r.attempted==1&&cacheSize()==0,"Navigation during request drops result and prevents additional probe");
    p=new Probe();p.good=A;r=run(Arrays.asList(A),200,7,p,c);check(r.attempted==1,"Stale result did not seed cache");
    p.sent.clear();r=run(Arrays.asList(A),200,8,p,c);check(r.attempted==1,"Quality or account scope change cannot reuse prior success");
    p.sent.clear();r=run(Arrays.asList(A),200,9,p,c);check(r.attempted==1,"Returning to old quality with a fresh epoch still probes");
    reset();c=new Clock();p=new Probe(){public boolean isCurrent(){CandidateReadiness.clear();return true;}};p.good=A;r=run(Arrays.asList(A),200,10,p,c);check(A.equals(r.usableUrl),"Current check may acquire caller locks without cache lock inversion");
    reset();c=new Clock();p=new Probe();p.good=A;p.action=CandidateReadiness::clear;r=run(Arrays.asList(A),200,11,p,c);check(A.equals(r.usableUrl),"Probe runs outside cache lock");

    reset();c=new Clock();p=new Probe();p.good=C;r=run(Arrays.asList(A,B,C),200,12,p,c);check(r.attempted==2&&r.usableUrl==null&&p.sent.equals(Arrays.asList(A,B)),"Never probes whole representation list");
    p.sent.clear();r=run(Arrays.asList(A,B,C),200,12,p,c);check(r.attempted==0&&p.sent.isEmpty(),"Cached failures do not make a later call fan out to the rest");
    p.good=C;r=run(Arrays.asList(C),200,12,p,c);check(C.equals(r.usableUrl)&&r.attempted==1,"Failure is full-URL local, not a permanent host blacklist");
    reset();c=new Clock();p=new Probe();r=run(Arrays.asList(A,A,B),200,13,p,c);check(r.attempted==2&&B.equals(r.usableUrl),"Duplicate URLs do not consume the two candidate budget twice");
    reset();c=new Clock();p=new Probe();r=run(Arrays.asList(null,"","file:///tmp/media","javascript:noop","https://user:pass@cdn.example/v","https://www.douyin.com/aweme/v1/play/?sig=x","https://www.douyin.com/aweme/v2/play/?sig=x","https://www.douyin.com/aweme%2fv1%2fplay%2f?sig=x",B),200,14,p,c);check(r.attempted==1&&B.equals(r.usableUrl),"Only direct HTTP media candidates, no credentialed or play redirect URLs");
    reset();c=new Clock();p=new Probe();List<String> malformed=new ArrayList<>();for(int i=0;i<16;i++)malformed.add("invalid");malformed.add(B);r=run(malformed,200,15,p,c);check(r.attempted==0,"Oversized malformed input scan is bounded");
    r=run(null,200,15,p,c);check(r.usableUrl==null&&r.attempted==0,"Null list is an empty candidate set");
    r=run(urls,200,15,null,c);check(r.stale&&r.attempted==0,"Unavailable ownership check fails closed");

    reset();c=new Clock();p=new Probe(){public boolean probe(String url)throws Exception{sent.add(url);throw new java.io.IOException("transport");}};r=run(urls,200,16,p,c);check(r.usableUrl==null&&r.attempted==2&&!r.stale,"Transport exceptions are bounded misses, not visibility verdicts");
    r=run(urls,200,16,p,c);check(r.attempted==0,"Transport failures receive short URL-local backoff");
    reset();c=new Clock();p=new Probe(){public boolean probe(String url)throws Exception{throw new InterruptedException();}};r=run(urls,200,17,p,c);check(r.stale&&r.attempted==1&&Thread.currentThread().isInterrupted()&&cacheSize()==0,"Interrupted worker stops promptly and preserves interrupt status");Thread.interrupted();
    reset();c=new Clock();p=new Probe(){public boolean isCurrent(){throw new IllegalStateException();}};r=run(urls,200,18,p,c);check(r.stale&&r.attempted==0,"Ownership check failure cannot publish a source");

    reset();c=new Clock();p=new Probe();p.good=A;
    for(int i=0;i<70;i++)run(Arrays.asList(A),200,i,p,c);
    check(cacheSize()==64,"Cache bounded to 64 URL and scope pairs");
    r=run(Arrays.asList(A),200,69,p,c);check(r.attempted==0,"Recent cache entry retained");
    r=run(Arrays.asList(A),200,0,p,c);check(r.attempted==1,"Old scope evicted and cannot silently reappear");
    CandidateReadiness.clear();check(cacheSize()==0,"Explicit reset releases cached URL strings");
    System.out.println("Candidate readiness: "+checks+" checks passed");
  }
}
'''
with tempfile.TemporaryDirectory(prefix='candidate-readiness-') as directory:
    temp = Path(directory)
    source = temp / 'org/tv/douyin/patch/CandidateReadinessTest.java'
    source.parent.mkdir(parents=True)
    source.write_text(fixture)
    classes = temp / 'classes'
    classes.mkdir()
    subprocess.run([str(java/'javac'), '--release', '8', '-d', str(classes), str(project/'src/org/tv/douyin/patch/CandidateReadiness.java'), str(source)], check=True)
    subprocess.run([str(java/'java'), '-cp', str(classes), 'org.tv.douyin.patch.CandidateReadinessTest'], check=True, timeout=15)
