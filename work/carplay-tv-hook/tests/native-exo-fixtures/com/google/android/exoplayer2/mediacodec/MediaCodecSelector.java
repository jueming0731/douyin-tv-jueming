package com.google.android.exoplayer2.mediacodec;
import java.util.*;
public interface MediaCodecSelector {
 List<MediaCodecInfo> getDecoderInfos(String mime,boolean secure,boolean tunnel);
 MediaCodecSelector DEFAULT=(m,s,t)->Arrays.asList(new MediaCodecInfo(true),new MediaCodecInfo(false));
}
