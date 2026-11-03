package bb;import java.io.*;import java.nio.charset.StandardCharsets;
public class g0 {public static long declared=-1;private final byte[] data;g0(String value){data=value.getBytes(StandardCharsets.UTF_8);}public long b(){return declared;}public InputStream a(){return new ByteArrayInputStream(data);}}
