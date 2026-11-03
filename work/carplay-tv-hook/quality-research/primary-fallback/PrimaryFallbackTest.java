import org.tv.douyin.patch.QualityPolicy;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Exercises the candidate helper; sources are local metadata fixtures, never fetched. */
public final class PrimaryFallbackTest {
    static int checks;
    static void eq(Object actual,Object expected,String why){if(!Objects.equals(actual,expected))throw new AssertionError(why+": "+actual+" != "+expected);checks++;}
    static final QualityPolicy.DecoderSupport ALL=(mime,w,h,fps)->true;
    public static final class Address {
        public long cdnUrlExpired=11;
        public final int width,height;
        public final String hash;
        public final List<String> urls;
        public boolean hevc;
        public int bitrate=-1;
        public String gear="";
        Address(int w,int h,String hash){this(w,h,hash,Collections.singletonList("https://cdn.example.test/original.mp4?unchanged=1&sig=ordinary"));}
        Address(int w,int h,String hash,List<String> urls){width=w;height=h;this.hash=hash;this.urls=urls;}
        public int getWidth(){return width;}public int getHeight(){return height;}
        public List<String> getUrlList(){return urls;}public String getFileHash(){return hash;}
        public int getBitrate(){return bitrate;}public String getGearName(){return gear;}
        public void setH265(boolean value){hevc=value;}public void setBitrate(int value){bitrate=value;}public void setGearName(String value){gear=value;}
    }
    public static final class Rate {
        public final int isH265;
        public Integer isByteVc1=0,fps=30;
        public final Address address;
        public final int bits;
        Rate(Address address,boolean hevc,int bits){this.address=address;isH265=hevc?1:0;this.bits=bits;}
        public Address getPlayAddr(){return address;}public int getBitrate(){return bits;}public String getGearName(){return "normal_"+Math.min(address.width,address.height);}
    }
    public static final class Video {
        public long cdnUrlExpired=4102444800L;
        public final List<Rate> rates;
        public final AtomicReference<Object> selected=new AtomicReference<>();
        public Address avc,hevc;
        public boolean longVideo;
        public int typedReads;
        Video(List<Rate> rates,Address avc,Address hevc){this.rates=rates;this.avc=avc;this.hevc=hevc;}
        Video(Address avc,Address hevc,Rate...rates){this(Arrays.asList(rates),avc,hevc);}
        public boolean isLongVideo(){return longVideo;}public List<Rate> getBitrateList(){return rates;}
        public AtomicReference<Object> getBitrateSelectResultAtomicReference(){return selected;}
        public Address getPlayAddrH264(){typedReads++;if(avc!=null)avc.setH265(false);return avc;}
        public Address getPlayAddrH265(){typedReads++;if(hevc!=null){hevc.setH265(true);hevc.setGearName("playAddrH265");hevc.setBitrate(-1);}return hevc;}
    }
    static Rate rate(int w,int h,boolean hevc,String hash){return new Rate(new Address(w,h,hash),hevc,700000);}
    static Address select(Video video,int target,boolean preferred,QualityPolicy.DecoderSupport support){return (Address)QualityPolicy.selectAddress(video,target,preferred,support);}
    static void concreteGap(){
        Rate low=rate(1024,576,true,"hevc-low"),lower=rate(1024,576,true,"hevc-lower");
        Address primary=new Address(1280,720,"avc-primary"),hevcCopy=new Address(1024,576,"hevc-low");
        Video video=new Video(primary,hevcCopy,low,lower);video.selected.set(low);
        List<String> originalUrls=primary.urls;String originalUrl=originalUrls.get(0);
        eq(select(video,1080,true,ALL),primary,"observed primary720 beats list576 despite HEVC preference");
        eq(primary.hevc,false,"typed primary AVC carries real codec");eq(video.selected.get(),null,"unlisted primary clears previous selected BitRate");
        eq(primary.bitrate,-1,"unlisted primary uses native unknown-bitrate sentinel");eq(primary.gear,"","AVC gear stays native default");
        eq(primary.cdnUrlExpired,4102444800L,"native video expiry copied");eq(primary.hash,"avc-primary","original file hash retained");
        eq(primary.urls==originalUrls,true,"original URL list retained by identity");eq(primary.urls.get(0),originalUrl,"signed source string not rewritten");
        eq(video.rates.size(),2,"server bitrate list not mutated");
        QualityPolicy.SelectionDiagnostics d=QualityPolicy.diagnosticsFor(video);
        eq(d.result,"selected_primary","primary source explicitly identified");eq(d.returnedCount,2,"legacy list count remains list only");
        eq(d.primaryCount,2,"typed primary count separate");eq(d.maxReturnedAvc,0,"list-only AVC maximum remains honest");
        eq(d.maxReturnedHevc,576,"list-only HEVC maximum retained");eq(d.maxPrimaryAvc,720,"primary AVC maximum separate");
        eq(d.maxPrimaryHevc,576,"primary HEVC maximum separate");eq(d.supportedCount,3,"matching HEVC primary deduplicated");
        eq(d.selected.fps,0,"unlisted FPS unknown");eq(d.selected.frameRateKnown(),false,"unlisted FPS not claimed verified");
        eq(d.selected.bitsPerSecond,-1,"unlisted source bitrate unknown");eq(d.actual.width,0,"source selection never claims decoded pixels");
        QualityPolicy.onPlaybackStarted(video);eq(QualityPolicy.currentDiagnostics().selected.width,1280,"null Atomic does not erase primary diagnostics");
        QualityPolicy.onDecoded(1024,576);eq(QualityPolicy.currentDiagnostics().selected.width,1280,"source stats separate from decoder");
        eq(QualityPolicy.currentDiagnostics().actual.width,1024,"actual decode reflects callback only");eq(QualityPolicy.currentDiagnostics().maxPrimaryAvc,720,"primary maxima retained after decoder update");
        final List<String> calls=new ArrayList<>();
        eq(select(video,1080,true,(mime,w,h,fps)->{calls.add(mime+":"+w+":"+fps);return mime.equals("video/hevc");}),low.address,"unsupported primary falls back to supported list");
        eq(video.selected.get(),low,"real selected list BitRate replaces cleared Atomic");eq(low.address.hevc,true,"list codec restored");
        eq(calls.contains("video/avc:1280:0"),true,"primary uses ordinary capability check with unknown FPS");
        eq(QualityPolicy.diagnosticsFor(video).rejectedCapability,1,"primary capability rejection counted");
    }
    static void targetAndCodec(){
        Rate list720=rate(1280,720,false,"list720");Address primary1080=new Address(1920,1080,"primary1080");Video capped=new Video(primary1080,null,list720);
        eq(select(capped,720,true,ALL),list720.address,"720 target retains listed720 below primary1080");
        eq(capped.selected.get(),list720,"listed selection retains real Atomic");
        eq(select(capped,1080,true,ALL),primary1080,"1080 target allows primary1080");eq(capped.selected.get(),null,"switch from list to primary clears Atomic");
        Address primary4k=new Address(3840,2160,"primary4k");Video max=new Video(null,primary4k,list720);
        eq(select(max,Integer.MAX_VALUE,false,ALL),primary4k,"MAX considers typed HEVC primary");eq(primary4k.hevc,true,"HEVC primary codec explicit");
        eq(primary4k.gear,"playAddrH265","normal typed HEVC gear retained");eq(primary4k.bitrate,-1,"typed HEVC unknown bitrate");
        eq(select(max,Integer.MAX_VALUE,false,(mime,w,h,fps)->w<=1920),list720.address,"MAX cannot bypass primary hardware restriction");
        Rate list1080=rate(1920,1080,false,"list1080");Video over=new Video(new Address(3840,2160,"over4k"),null,list1080);
        eq(select(over,720,false,ALL),list1080.address,"only oversized choices choose smallest excess");
        Video same=new Video(new Address(1280,720,"same720"),null,list720);
        eq(select(same,720,false,ALL),list720.address,"equal resolution keeps richer known bitrate");
        Video mixed=new Video(new Address(1920,1080,"primary-avc"),new Address(1920,1080,"primary-hevc"));
        eq(select(mixed,1080,true,ALL),mixed.hevc,"equal resolution keeps native HEVC preference");
        eq(select(mixed,1080,false,ALL),mixed.avc,"equal resolution keeps native AVC preference");
        Video portrait=new Video(new Address(1080,1920,"portrait"),null,list720);
        eq(select(portrait,1080,true,ALL),portrait.avc,"portrait primary ranked by short edge");
    }
    static void dedupAndReject(){
        Rate rich=rate(1920,1080,false,"same-file");Address copy=new Address(1920,1080,"same-file");Video duplicate=new Video(copy,null,rich);
        eq(select(duplicate,1080,false,ALL),rich.address,"same file_hash primary uses actual listed representation");
        eq(duplicate.selected.get(),rich,"dedup retains actual BitRate");eq(QualityPolicy.diagnosticsFor(duplicate).supportedCount,1,"same hash not double counted");
        eq(QualityPolicy.diagnosticsFor(duplicate).selected.fps,30,"dedup retains known FPS");
        Rate sixty=rate(1920,1080,true,"same60");sixty.fps=60;Rate low=rate(1024,576,true,"fallback");
        Video fps=new Video(null,new Address(1920,1080,"same60"),sixty,low);final List<Integer> seenFps=new ArrayList<>();
        eq(select(fps,1080,true,(mime,w,h,frames)->{seenFps.add(frames);return frames<=30;}),low.address,"primary cannot reintroduce rejected60fps as unknown FPS");
        eq(seenFps.contains(0),false,"matched primary never reruns hardware check without FPS");
        Rate unknown=rate(1920,1080,true,"unknown-codec");unknown.isByteVc1=2;Video bytevc=new Video(null,new Address(1920,1080,"unknown-codec"),unknown,low);
        eq(select(bytevc,1080,true,ALL),low.address,"typed primary cannot relabel matching unknown ByteVC as HEVC");
        eq(QualityPolicy.diagnosticsFor(bytevc).rejectedCodec,1,"unknown codec rejection remains visible");
        Video inconsistent=new Video(new Address(3840,2160,"same-file"),null,rich);
        eq(select(inconsistent,Integer.MAX_VALUE,false,ALL),rich.address,"same hash with conflicting dimensions cannot inflate quality");
        // A typed getter can mutate a shared listed address; final selection must restore known metadata.
        Video shared=new Video(null,rich.address,rich);eq(select(shared,1080,true,ALL),rich.address,"shared list object stays native list source");
        eq(rich.address.hevc,false,"final listed codec restored after typed getter alias mutation");eq(rich.address.bitrate,rich.bits,"listed bitrate restored after getter reset");
        eq(rich.address.gear,rich.getGearName(),"listed gear restored after getter reset");
        Address alias=new Address(1920,1080,"ambiguous");Video aliases=new Video(alias,alias,low);
        eq(select(aliases,1080,true,ALL),low.address,"contradictory typed codec aliases rejected");eq(QualityPolicy.diagnosticsFor(aliases).rejectedCodec,2,"ambiguous primary codec diagnostics");
        Video sameHash=new Video(new Address(1920,1080,"contradiction"),new Address(1920,1080,"contradiction"),low);
        eq(select(sameHash,1080,true,ALL),low.address,"two typed codecs with same file hash rejected");
    }
    static void boundaries(){
        Address only=new Address(1280,720,"primary-only");Video nullList=new Video((List<Rate>)null,only,null);
        eq(select(nullList,1080,false,ALL),only,"null bitrate list still permits typed primary");
        eq(QualityPolicy.diagnosticsFor(nullList).returnedCount,0,"null list count zero");eq(nullList.selected.get(),null,"primary only needs no fake BitRate");
        Video emptyList=new Video(only,null);eq(select(emptyList,1080,false,ALL),only,"empty bitrate list still permits primary");
        Rate fallback=rate(1024,576,false,"valid-fallback");
        List<List<String>> badUrls=Arrays.asList(Collections.emptyList(),Collections.singletonList(""),Collections.singletonList("file:///tmp/not-media"),Collections.singletonList("javascript:alert(1)"),Collections.singletonList("https:///missing-host"),Collections.singletonList("https://user:secret@cdn.example.test/a"),Collections.singletonList((String)null));
        for(List<String> urls:badUrls){Video bad=new Video(new Address(1920,1080,"bad-url",urls),null,fallback);eq(select(bad,1080,false,ALL),fallback.address,"invalid primary URL rejected");eq(QualityPolicy.diagnosticsFor(bad).rejectedAddress,1,"invalid URL diagnostic");}
        Video malformed=new Video(new Address(0,1080,"bad-size"),null,fallback);eq(select(malformed,1080,false,ALL),fallback.address,"missing primary dimensions rejected");
        Video http=new Video(new Address(1280,720,"http",Collections.singletonList("http://cdn.example.test/returned.mp4")),null);
        eq(select(http,1080,false,ALL),http.avc,"ordinary returned HTTP address accepted unchanged");
        Video none=new Video(new Address(1920,1080,"unsupported"),null);none.selected.set(fallback);
        eq(select(none,1080,false,(mime,w,h,fps)->false),null,"no supported candidate delegates native selection");
        eq(none.selected.get(),fallback,"delegate path does not silently clear native state");
        Video auto=new Video(only,null,fallback);auto.selected.set(fallback);
        eq(select(auto,0,false,ALL),null,"AUTO delegates before primary inspection");eq(auto.typedReads,0,"AUTO leaves typed metadata alone");eq(auto.selected.get(),fallback,"AUTO selector leaves cache handling to existing reload");
        Video longVideo=new Video(only,null,fallback);longVideo.longVideo=true;
        eq(select(longVideo,1080,false,ALL),null,"long video follows original source path");eq(longVideo.typedReads,0,"long-video typed sources untouched");
    }
    public static void main(String[] args){concreteGap();targetAndCodec();dedupAndReject();boundaries();System.out.println("Primary fallback candidate: "+checks+" checks passed");}
}
