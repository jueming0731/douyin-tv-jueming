package fixture;
import java.util.*;import java.util.concurrent.atomic.AtomicReference;
public class Video {
 public long cdnUrlExpired=4102444800L;public final List<Rate> rates;public final AtomicReference<Object> atomic=new AtomicReference<>();public final Rate automatic;
 public Video(Rate low,Rate high){rates=Arrays.asList(low,high);automatic=low;}
 public boolean isLongVideo(){return false;}public List<Rate> getBitrateList(){return rates;}public AtomicReference<Object> getBitrateSelectResultAtomicReference(){return atomic;}
 public static final class Address {
  public final int width,height;public long cdnUrlExpired;public boolean hevc;public int bits;public String gear;
  public Address(int w,int h){width=w;height=h;}public int getWidth(){return width;}public int getHeight(){return height;}
  public List<String> getUrlList(){return Collections.singletonList("https://example.test/ordinary-source.mp4");}public void setH265(boolean v){hevc=v;}public void setBitrate(int v){bits=v;}public void setGearName(String v){gear=v;}
 }
 public static final class Rate {
  public final int isH265=0;public final Integer isByteVc1=0,fps=30;public final Address address;
  public Rate(int w,int h){address=new Address(w,h);}public Address getPlayAddr(){return address;}public int getBitrate(){return address.width*1000;}public String getGearName(){return "normal_"+Math.min(address.width,address.height)+"_0";}
 }
}
