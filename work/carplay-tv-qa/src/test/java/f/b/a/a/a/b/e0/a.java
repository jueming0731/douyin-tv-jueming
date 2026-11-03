package f.b.a.a.a.b.e0;

/** Boundary proxy for shipped AwemeKtx.hasCollected; source contract is checked separately. */
public final class a {
    public static boolean teen;
    public static boolean b(Object value) throws Exception {
        return ((Number) value.getClass().getMethod(teen ? "getMinorCollectStatus" : "getNormalCollectStatus").invoke(value)).intValue() == 1;
    }
}
