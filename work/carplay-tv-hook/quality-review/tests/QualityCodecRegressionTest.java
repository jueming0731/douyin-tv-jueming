import org.tv.douyin.patch.QualityPolicy;import java.util.*;import java.util.concurrent.atomic.AtomicReference;
public final class QualityCodecRegressionTest{
 static int checks;
 static void equal(Object got,Object wanted,String why){if(!Objects.equals(got,wanted))throw new AssertionError(why+": got "+got+", expected "+wanted);checks++;}
 public static final class Address {
  public long cdnUrlExpired;public final int width,height;public boolean hevc;public int bitrate;public String gear;
  public Address(int w,int h){width=w;height=h;}
  public int getWidth(){return width;}public int getHeight(){return height;}
  public List<String> getUrlList(){return Collections.singletonList("https://example.test/ordinary-returned-source.mp4");}
  public void setH265(boolean value){hevc=value;}public void setBitrate(int value){bitrate=value;}public void setGearName(String value){gear=value;}
 }
 public static final class Bitrate {
  public final int isH265;public final Integer isByteVc1,fps=30;public final Address address;public final int bits;
  Bitrate(int w,int h,boolean hevc,int bits){this(w,h,hevc,bits,0);}
  Bitrate(int w,int h,boolean hevc,int bits,int bytevc){isH265=hevc?1:0;isByteVc1=bytevc;address=new Address(w,h);this.bits=bits;}
  public Address getPlayAddr(){return address;}public int getBitrate(){return bits;}public String getGearName(){return (isH265==1?"hevc":"avc")+"_"+address.height;}
 }
 public static final class Video {
  public long cdnUrlExpired=4102444800L;public final List<Bitrate> rates;public final AtomicReference<Object> selected=new AtomicReference<>();
  Video(Bitrate...values){rates=Arrays.asList(values);}public boolean isLongVideo(){return false;}public List<Bitrate> getBitrateList(){return rates;}public AtomicReference<Object> getBitrateSelectResultAtomicReference(){return selected;}
 }
 static final QualityPolicy.DecoderSupport ALL=(mime,w,h,fps)->true,AVC=(mime,w,h,fps)->mime.equals("video/avc"),HEVC=(mime,w,h,fps)->mime.equals("video/hevc");
 public static void main(String[] args){
  Bitrate avc1080=new Bitrate(1920,1080,false,3_000_000),hevc576=new Bitrate(974,576,true,400_000);Video video=new Video(hevc576,avc1080);
  // Regression observed in the original response: preference HEVC, but only AVC has Full HD.
  equal(QualityPolicy.selectAddress(video,1080,true,ALL),avc1080.address,"Full HD beats low-resolution preferred codec");
  equal(avc1080.address.hevc,false,"selected AVC address flag is false");equal(video.selected.get(),avc1080,"atomic result matches selected AVC");equal(avc1080.address.cdnUrlExpired,4102444800L,"ordinary expiry metadata retained");
  // Hardware capability is a restriction, unlike the codec preference.
  equal(QualityPolicy.selectAddress(video,1080,true,HEVC),hevc576.address,"unsupported AVC must not be forced");equal(hevc576.address.hevc,true,"selected HEVC address flag is true");
  equal(QualityPolicy.selectAddress(video,1080,false,HEVC),hevc576.address,"capability beats opposite preference");
  equal(QualityPolicy.selectAddress(video,1080,true,AVC),avc1080.address,"supported AVC works under HEVC preference");
  Bitrate hevc1080=new Bitrate(1920,1080,true,1_200_000);Video sameResolution=new Video(avc1080,hevc1080);
  equal(QualityPolicy.selectAddress(sameResolution,1080,true,ALL),hevc1080.address,"equal resolution retains HEVC preference");
  equal(QualityPolicy.selectAddress(sameResolution,1080,false,ALL),avc1080.address,"equal resolution retains AVC preference");
  equal(avc1080.address.hevc,false,"codec flag stays accurate after selection switches");
  Bitrate avc720=new Bitrate(1280,720,false,1_000_000);Video target720=new Video(hevc1080,avc720);
  equal(QualityPolicy.selectAddress(target720,720,true,ALL),avc720.address,"720 cap beats codec preference");
  Bitrate hevc2160=new Bitrate(3840,2160,true,5_000_000);Video maximum=new Video(avc1080,hevc2160);
  equal(QualityPolicy.selectAddress(maximum,Integer.MAX_VALUE,false,ALL),hevc2160.address,"maximum spans supported codecs");
  equal(QualityPolicy.selectAddress(maximum,Integer.MAX_VALUE,false,AVC),avc1080.address,"maximum respects hardware support");
  Bitrate unknown=new Bitrate(3840,2160,true,9_000_000,2);Video unknownCodec=new Video(unknown,avc1080);
  equal(QualityPolicy.selectAddress(unknownCodec,1080,true,ALL),avc1080.address,"unknown ByteVC not selected");
  equal(QualityPolicy.selectAddress(video,1080,true,(m,w,h,f)->false),null,"no hardware source delegates original");
  equal(QualityPolicy.selectAddress(video,0,true,ALL),null,"auto delegates original unchanged");
  equal(video.rates.size(),2,"raw server list remains unchanged");
  System.out.println("Quality codec regression: "+checks+" checks passed");
 }
}
