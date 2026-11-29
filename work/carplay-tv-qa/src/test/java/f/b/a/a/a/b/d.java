package f.b.a.a.a.b;

/** Boundary fixture for the original app's exit routine (AppUtils "exit_douyin"): records the call
 * and finishes like the native one does before it ends the process (the fixture never kills). */
public final class d {
    public static int exits;
    public static android.app.Activity last;
    public static void a(android.app.Activity activity) { exits++; last = activity; if (activity != null) activity.finish(); }
}
