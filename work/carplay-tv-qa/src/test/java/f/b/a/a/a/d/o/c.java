package f.b.a.a.a.d.o;

/** Boundary fixture for ColdBootAwemeManager: singleton h, enabled check a(), save task c$c.f. */
public final class c {
    public static final c h = new c();
    public static boolean enabled = true;
    public static int saves, savedBeforeExit = -1;
    public final boolean a() { return enabled; }
    static void recordSave() { saves++; savedBeforeExit = f.b.a.a.a.b.d.exits; }
}
