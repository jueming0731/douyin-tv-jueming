package bb;
public class z {public static volatile int cancels;private final a0 request;private volatile boolean cancelled;
 z(a0 request){this.request=request;}
 public e0 c(){if(request.headers.containsKey("Range")){x.probes.add(request);e0 response=x.mediaResponder==null?new e0(403,""):x.mediaResponder.apply(request);if(cancelled)throw new IllegalStateException("cancelled");return response;}x.requests.add(request);String json=x.responder.apply(request);if(cancelled)throw new IllegalStateException("cancelled");return new e0(200,json);}
 public void cancel(){cancelled=true;cancels++;}
}
