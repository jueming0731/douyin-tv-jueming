import org.tv.douyin.patch.QualityPolicy;import java.util.*;
public final class QualityPolicyTest{
 static int count;static QualityPolicy.Variant v(int w,int h,int bitrate){return new QualityPolicy.Variant(new Object(),new Object(),w,h,bitrate);}
 static void eq(Object actual,Object wanted,String title){if(!Objects.equals(actual,wanted))throw new AssertionError(title+": "+actual+" != "+wanted);count++;}
 public static final class Size {public int width=1920,height=1080,unappliedRotationDegrees=90;public float pixelWidthHeightRatio=1.25f;}
 public static void main(String[] args){
  QualityPolicy.Variant sd=v(960,540,600_000),hd=v(1280,720,1_200_000),fhd=v(1920,1080,3_000_000),uhd=v(3840,2160,9_000_000),hdRich=v(1280,720,2_000_000);
  List<QualityPolicy.Variant> all=Arrays.asList(uhd,sd,hd,fhd,hdRich);
  eq(QualityPolicy.chooseVariant(all,720),hdRich,"720 picks actual HD, richer stream");
  eq(QualityPolicy.chooseVariant(all,1080),fhd,"1080 picks actual Full HD");
  eq(QualityPolicy.chooseVariant(all,Integer.MAX_VALUE),uhd,"maximum picks largest available");
  QualityPolicy.Variant qhd=v(2560,1440,5_000_000),portraitQhd=v(1440,2560,5_000_000);
  eq(QualityPolicy.chooseVariant(Arrays.asList(uhd,qhd,fhd),QualityPolicy.QHD),qhd,"2K selects exact 1440 instead of 4K");
  eq(QualityPolicy.chooseVariant(Arrays.asList(uhd,portraitQhd,fhd),QualityPolicy.QHD),portraitQhd,"portrait 2K uses short edge");
  eq(QualityPolicy.chooseVariant(Arrays.asList(uhd,fhd),QualityPolicy.QHD),fhd,"missing 2K keeps nearest supported lower source");
  eq(QualityPolicy.chooseVariant(Arrays.asList(uhd,qhd,fhd),QualityPolicy.MAX),uhd,"highest remains uncapped at 2K");
  eq(QualityPolicy.chooseVariant(Arrays.asList(sd,hd),1080),hd,"missing Full HD falls back honestly");
  eq(QualityPolicy.chooseVariant(Arrays.asList(fhd,uhd),720),fhd,"only larger variants picks smallest excess");
  QualityPolicy.Variant portrait=v(1080,1920,3_000_000);eq(QualityPolicy.chooseVariant(Arrays.asList(hd,portrait),1080),portrait,"portrait uses short edge");
  eq(QualityPolicy.chooseVariant(Arrays.asList(v(0,0,0),null),1080),null,"invalid dimensions cannot be labelled HD");
  eq(QualityPolicy.chooseVariant(Collections.emptyList(),1080),null,"missing streams delegates original");
  QualityPolicy.onPlaybackStarted();eq(QualityPolicy.dimensions(),"等待解码信息","new media clears previous dimensions");
  QualityPolicy.onDecoded(1280,720);eq(QualityPolicy.dimensions(),"1280×720","actual 720 differs from requested 1080");
  eq(QualityPolicy.status(),"1080P · 实际 1280×720","preference never replaces real dimensions");
  QualityPolicy.onDecodedObject(new Size());eq(QualityPolicy.width(),1920,"new Exo callback width");eq(QualityPolicy.height(),1080,"new Exo callback height");eq(QualityPolicy.rotation(),90,"rotation metadata retained");eq(QualityPolicy.pixelRatio(),1.25f,"pixel ratio metadata retained");
  QualityPolicy.onDecoded(0,0);eq(QualityPolicy.dimensions(),"1920×1080","unknown decoder events do not erase valid dimensions");
  eq(QualityPolicy.selectAddress(null),null,"null model delegates safely");
  System.out.println("QualityPolicy: "+count+" checks passed");
 }
}
