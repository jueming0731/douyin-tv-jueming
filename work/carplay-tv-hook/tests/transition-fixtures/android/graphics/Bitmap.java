package android.graphics;
public final class Bitmap {public enum Config{ARGB_8888}public boolean recycled;public static Bitmap createBitmap(int w,int h,Config c){if(w!=2||h!=2)throw new AssertionError("only2x2probe");return new Bitmap();}public void recycle(){recycled=true;}}
