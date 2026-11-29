package com.ss.android.ugc.aweme.theater.ui;
import android.app.Activity;
import java.util.*;
/** Boundary fixture: the 短剧 activity with its fragment manager (P() = fragments). */
public class ImmersiveVideoActivity extends Activity {
    public final f.b.a.a.a.g.a.s.a fragment = new f.b.a.a.a.g.a.s.a();
    public static final class Manager { final List<Object> fragments; Manager(List<Object> f) { fragments = f; } public List<Object> P() { return fragments; } }
    private final Manager manager = new Manager(Arrays.<Object>asList(new Object(), fragment));
    public Manager getSupportFragmentManager() { return manager; }
}
