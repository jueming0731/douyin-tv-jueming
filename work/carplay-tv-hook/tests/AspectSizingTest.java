import org.tv.douyin.patch.AspectSizing;
import java.util.Arrays;
public final class AspectSizingTest {
 static void expect(int sw,int sh,int w,int h,boolean crop,int ew,int eh){int[] got=AspectSizing.size(sw,sh,w,h,crop);if(got[0]!=ew||got[1]!=eh)throw new AssertionError(Arrays.toString(got)+" expected "+ew+"x"+eh);}
 public static void main(String[] args){
  expect(1920,1080,1728,1080,false,1728,972);
  expect(1920,1080,1920,1080,false,1920,1080);
  expect(1080,1920,1920,1080,false,607,1080);
  expect(1080,1920,1920,1080,true,1920,3414);
  expect(2390,1000,1920,1080,false,1920,803);
  expect(2390,1000,1920,1080,true,2582,1080);
  expect(0,1080,1920,1080,false,0,0);
  for(int sw:new int[]{1,9,720,1080,1920,3840})for(int sh:new int[]{1,16,720,1080,1920,2160})for(boolean crop:new boolean[]{false,true}){
   int[] r=AspectSizing.size(sw,sh,1920,1080,crop);
   if(crop?(r[0]<1920||r[1]<1080):(r[0]>1920||r[1]>1080))throw new AssertionError("Fit/crop containment failed");
   double error=Math.abs((double)r[0]/sw-(double)r[1]/sh);
   if(error>1.0/sw+1.0/sh+0.000001)throw new AssertionError("Aspect error exceeded rounding");
  }
  System.out.println("AspectSizing: stale width, portrait, landscape, ultrawide, crop, invalid input and 72 containment cases passed");
 }
}
