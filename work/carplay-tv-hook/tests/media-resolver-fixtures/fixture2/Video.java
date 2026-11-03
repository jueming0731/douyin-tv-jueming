package fixture2;
import java.util.*;import java.util.concurrent.atomic.AtomicReference;import com.google.gson.annotations.SerializedName;
public class Video {
 @SerializedName("cdn_url_expired")public long cdnUrlExpired=12345;@SerializedName("bit_rate")public List<Rate> rates=new ArrayList<>();
 @SerializedName("play_addr_h264")public Address avc;@SerializedName("play_addr_265")public Address hevc;
 public final AtomicReference<Object> atomic=new AtomicReference<>();
 public boolean isLongVideo(){return false;}public List<Rate> getBitrateList(){return rates;}public AtomicReference<Object> getBitrateSelectResultAtomicReference(){return atomic;}
 public Address getPlayAddrH264(){if(avc!=null)avc.setH265(false);return avc;}public Address getPlayAddrH265(){if(hevc!=null){hevc.setH265(true);hevc.setGearName("playAddrH265");hevc.setBitrate(-1);}return hevc;}
 public static class Address extends f.b.a.a.a.d.m.m {
  @SerializedName("width")public int width;@SerializedName("height")public int height;@SerializedName("file_hash")public String hash;@SerializedName("url_list")public List<String> urls;
  public boolean hevc;public long cdnUrlExpired;public int bits=-1;public String gear="";
  public int getWidth(){return width;}public int getHeight(){return height;}public String getFileHash(){return hash;}public List<String> getUrlList(){return urls;}public String getGearName(){return gear;}
  public void setUrlList(List<String> value){urls=value;}
  public boolean isH265(){return hevc;}public int getBitrate(){return bits;}
  public void setH265(boolean v){hevc=v;}public void setBitrate(int v){bits=v;}public void setGearName(String v){gear=v;}
 }
 public static class Rate {
  @SerializedName("is_h265")public int isH265;@SerializedName("is_bytevc1")public Integer isByteVc1=0;@SerializedName("FPS")public Integer fps=30;
  @SerializedName("play_addr")public Address address;@SerializedName("bit_rate")public int bits;@SerializedName("gear_name")public String gear;
  public Address getPlayAddr(){return address;}public int getBitrate(){return bits;}public String getGearName(){return gear;}
 }
}
