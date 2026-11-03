package android.os;
public class Handler {public Handler(Looper loop){}public boolean post(Runnable action){action.run();return true;}}
