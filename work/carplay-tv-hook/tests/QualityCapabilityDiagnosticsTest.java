import org.tv.douyin.patch.QualityPolicy;
import java.util.*;import java.util.concurrent.atomic.AtomicReference;
public final class QualityCapabilityDiagnosticsTest {
 static int checks;
 static void equal(Object actual,Object expected,String why){if(!Objects.equals(actual,expected))throw new AssertionError(why+": "+actual+" != "+expected);checks++;}
 static void yes(boolean value,String why){equal(value,true,why);}
 static final class Caps implements QualityPolicy.VideoCapability {
  int wa,ha,maxW,maxH,maxFps,sizeCalls,rateCalls,lastW,lastH;double lastFps;
  Caps(int wa,int ha,int w,int h,int fps){this.wa=wa;this.ha=ha;maxW=w;maxH=h;maxFps=fps;}
  public int widthAlignment(){return wa;}public int heightAlignment(){return ha;}
  public boolean supportsSize(int w,int h){sizeCalls++;lastW=w;lastH=h;return w<=maxW&&h<=maxH;}
  public boolean supportsSizeAndRate(int w,int h,double fps){rateCalls++;lastW=w;lastH=h;lastFps=fps;return w<=maxW&&h<=maxH&&fps<=maxFps;}
 }
 public static final class Url {
  final int w,h;boolean hevc;public long cdnUrlExpired;int bitrate;String gear;
  Url(int w,int h){this.w=w;this.h=h;}public int getWidth(){return w;}public int getHeight(){return h;}
  public List<String> getUrlList(){return Collections.singletonList("https://example.test/returned.mp4");}
  public void setH265(boolean value){hevc=value;}public void setBitrate(int value){bitrate=value;}public void setGearName(String value){gear=value;}
 }
 public static final class Row {
  public final int isH265;public final Integer isByteVc1=0,fps;final Url url;final int bitrate;
  Row(int w,int h,boolean hevc,int bitrate,Integer fps){isH265=hevc?1:0;url=new Url(w,h);this.bitrate=bitrate;this.fps=fps;}
  public Url getPlayAddr(){return url;}public int getBitrate(){return bitrate;}public String getGearName(){return "normal_"+Math.min(url.w,url.h)+"_0";}
 }
 public static final class Model {
  public long cdnUrlExpired=4102444800L;final List<Row> rows;final AtomicReference<Object> selected=new AtomicReference<>();
  Model(Row...rows){this.rows=Arrays.asList(rows);}public boolean isLongVideo(){return false;}public List<Row> getBitrateList(){return rows;}public AtomicReference<Object> getBitrateSelectResultAtomicReference(){return selected;}
 }
 static Row row(int w,int h,boolean hevc,int fps){return new Row(w,h,hevc,1_000_000,fps);}
 static QualityPolicy.DecoderSupport ALL=(mime,w,h,fps)->true;
 public static void main(String[] args)throws Exception{
  yes(QualityPolicy.hardwareDecoderAllowed("OMX.vendor.avc",28,false,false),"legacy vendor decoder remains eligible for capability checks");
  yes(QualityPolicy.hardwareDecoderAllowed("c2.vendor.hevc",29,false,true),"API29 advertised hardware is eligible");
  equal(QualityPolicy.hardwareDecoderAllowed("c2.vendor.hevc",29,false,false),false,"API29 nonsoftware alone is not hardware proof");
  equal(QualityPolicy.hardwareDecoderAllowed("c2.vendor.hevc",29,true,true),false,"software-only flag wins over acceleration flag");
  for(String software:new String[]{"OMX.google.h264.decoder","c2.android.avc.decoder","c2.google.hevc.decoder","OMX.ffmpeg.video.decoder","OMX.PV.avcdec","vendor.sw.decoder","OMX.SEC.AVC.SW.Dec"}){
   equal(QualityPolicy.hardwareDecoderAllowed(software,28,false,false),false,"known software name excluded on legacy Android");
   equal(QualityPolicy.hardwareDecoderAllowed(software,34,false,true),false,"known software name cannot borrow hardware flag");
  }
  equal(QualityPolicy.hardwareDecoderAllowed(null,34,false,true),false,"missing decoder name is not hardware proof");
  Row expensive=new Row(1920,1080,false,30_000_000,30),affordable=new Row(1920,1080,false,1_000_000,30);List<Integer> passedRates=new ArrayList<>();
  QualityPolicy.DecoderSupport limitedBitrate=new QualityPolicy.DecoderSupport(){public boolean supports(String mime,int width,int height,int fps){throw new AssertionError("listed bitrate metadata was discarded");}public boolean supports(String mime,int width,int height,int fps,int bitrate){passedRates.add(bitrate);return bitrate<=10_000_000;}};
  Model bitrateModel=new Model(expensive,affordable);equal(QualityPolicy.selectAddress(bitrateModel,1080,false,limitedBitrate),affordable.url,"same-resolution unsupported bitrate cannot override eligible representation");equal(passedRates,Arrays.asList(30_000_000,1_000_000),"actual per-representation bitrate reaches capability gate");
  yes(((QualityPolicy.DecoderSupport)(mime,w,h,fps)->true).supports("video/avc",1920,1080,30,1_000_000),"legacy four-argument test adapters remain compatible");
  java.lang.reflect.Field cacheField=QualityPolicy.class.getDeclaredField("codecSupport");cacheField.setAccessible(true);Map<String,Boolean> cache=(Map<String,Boolean>)cacheField.get(null);
  cache.put("video/avc:1920x1080:30:1000000",true);cache.put("video/avc:1920x1080:30:30000000",false);
  QualityPolicy.setQuality(null,1080);equal(QualityPolicy.selectAddress(new Model(expensive,affordable)),affordable.url,"platform capability cache cannot reuse low-bitrate eligibility for high bitrate");
  equal(QualityPolicy.alignedDimension(974,32),992,"unaligned width rounds up");
  equal(QualityPolicy.alignedDimension(1080,16),1088,"height rounds to decoder block alignment");
  equal(QualityPolicy.alignedDimension(1920,16),1920,"aligned dimension unchanged");
  equal(QualityPolicy.alignedDimension(Integer.MAX_VALUE,32),0,"overflow rejected");
  Caps narrow=new Caps(32,32,992,576,30);
  yes(QualityPolicy.supportsLikeExo(narrow,"vendor.avc","tcl_mt5879_cn",974,576,30),"align before capability check");
  equal(narrow.lastW,992,"hardware queried with padded width");equal(narrow.lastH,576,"hardware queried with padded height");
  Caps portrait=new Caps(16,16,3840,2160,60);
  yes(QualityPolicy.supportsLikeExo(portrait,"OMX.MTK.VIDEO.DECODER.HEVC","tcl_mt5879_cn",2160,3840,60),"portrait retries transposed capability");
  equal(portrait.lastW,3840,"portrait query width transposed");equal(portrait.lastH,2160,"portrait query height transposed");equal(portrait.rateCalls,2,"portrait retries only once");
  Caps blocked=new Caps(16,16,3840,2160,60);
  equal(QualityPolicy.supportsLikeExo(blocked,"OMX.MTK.VIDEO.DECODER.HEVC","mcv5a",2160,3840,60),false,"specific MTK device workaround retained");equal(blocked.rateCalls,1,"blocked device never retries rotated");
  yes(QualityPolicy.supportsLikeExo(new Caps(16,16,3840,2160,60),"vendor.avc","mcv5a",2160,3840,60),"exception is decoder-specific");
  Caps rate=new Caps(16,16,3840,2160,30);
  equal(QualityPolicy.supportsLikeExo(rate,"vendor.hevc","tcl",3840,2160,60),false,"MAX cannot bypass declared frame rate");
  yes(QualityPolicy.supportsLikeExo(rate,"vendor.hevc","tcl",3840,2160,0),"unknown FPS only checks aligned size");equal(rate.sizeCalls,1,"unknown FPS uses size capability");
  equal(QualityPolicy.supportsLikeExo(new Caps(0,16,1920,1088,60),"vendor.avc","tcl",1920,1080,30),false,"invalid alignment fails safely");
  equal(QualityPolicy.supportsLikeExo(null,"vendor.avc","tcl",1920,1080,30),false,"missing capability fails safely");
  Model a=new Model(row(1920,1080,false,30),row(974,576,true,30));
  QualityPolicy.selectAddress(a,1080,true,ALL);
  QualityPolicy.SelectionDiagnostics d=QualityPolicy.diagnosticsFor(a);
  equal(d.requestedTarget,1080,"diagnostics request separate from source");equal(d.returnedCount,2,"raw candidate count");equal(d.maxReturnedAvc,1080,"raw AVC maximum retained");equal(d.maxReturnedHevc,576,"raw HEVC maximum retained");equal(d.selected.width,1920,"selected full HD metadata");equal(d.selected.hevc,false,"selected codec matches actual address");yes(d.selected.frameRateKnown(),"known source FPS marked");
  QualityPolicy.onPlaybackStarted(a);QualityPolicy.onDecoded(974,576);
  equal(QualityPolicy.currentDiagnostics().actual.width,974,"actual decoder is independent of selected source");equal(QualityPolicy.currentDiagnostics().selected.width,1920,"actual decoder never overwrites selected metadata");
  Model b=new Model(row(1280,720,false,30));QualityPolicy.selectAddress(b,720,false,ALL);
  equal(QualityPolicy.currentDiagnostics().selected.width,1920,"next preload cannot change playing source stats");equal(QualityPolicy.currentDiagnostics().actual.width,974,"next preload cannot change playing actual stats");equal(QualityPolicy.width(),974,"next preload cannot change legacy actual size");equal(QualityPolicy.diagnosticsFor(b).actual.width,0,"prefetched source is not claimed decoded");
  long firstSession=QualityPolicy.currentDiagnostics().session;QualityPolicy.onPlaybackStarted(b);
  yes(QualityPolicy.currentDiagnostics().session>firstSession,"new playback receives new session");equal(QualityPolicy.width(),0,"new playback clears old actual size");equal(QualityPolicy.currentDiagnostics().actual.width,0,"new session awaits decoder");equal(QualityPolicy.diagnosticsFor(a).actual.width,974,"past clip keeps its own last decode");
  QualityPolicy.onDecoded(1280,720);QualityPolicy.selectAddress(a,Integer.MAX_VALUE,true,ALL);
  equal(QualityPolicy.currentDiagnostics().actual.width,1280,"previous clip preload cannot pollute current decode");equal(QualityPolicy.diagnosticsFor(a).actual.width,974,"selection update preserves that clip's own actual snapshot");
  yes(QualityPolicy.diagnosticsSummary().contains("源 1280×720 AVC"),"summary identifies selected source");yes(QualityPolicy.diagnosticsSummary().contains("实际 1280×720"),"summary identifies independently decoded pixels");
  Model limited=new Model(row(1920,1080,false,30),row(974,576,true,30));QualityPolicy.selectAddress(limited,1080,true,(mime,w,h,fps)->mime.equals("video/hevc"));
  QualityPolicy.SelectionDiagnostics low=QualityPolicy.diagnosticsFor(limited);
  equal(low.maxReturnedAvc,1080,"source maximum retained after hardware rejection");equal(low.rejectedCapability,1,"hardware rejection counted separately");equal(low.maxSupportedAvc,0,"unsupported AVC not called available");equal(low.maxSupportedHevc,576,"supported HEVC maximum separate");equal(low.selected.height,576,"fallback dimensions honest");
  Model unknownFps=new Model(new Row(1920,1080,false,1_000_000,null));QualityPolicy.selectAddress(unknownFps,1080,false,ALL);equal(QualityPolicy.diagnosticsFor(unknownFps).selected.fps,0,"missing source FPS remains unknown");equal(QualityPolicy.diagnosticsFor(unknownFps).selected.frameRateKnown(),false,"missing FPS never called verified");
  List<Model> keep=new ArrayList<>();for(int i=0;i<120;i++){Model m=new Model(row(1280,720,false,30));keep.add(m);QualityPolicy.selectAddress(m,720,false,ALL);}
  equal(QualityPolicy.currentDiagnostics().actual.width,1280,"bounded history preserves active record");
  System.out.println("Quality capability/diagnostics: "+checks+" checks passed");
 }
}
