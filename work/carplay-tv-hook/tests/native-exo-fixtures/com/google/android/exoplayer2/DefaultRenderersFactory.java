package com.google.android.exoplayer2;
import android.content.Context;import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;
public final class DefaultRenderersFactory implements RenderersFactory {
 public MediaCodecSelector selector;public DefaultRenderersFactory(Context context){}
 public DefaultRenderersFactory setMediaCodecSelector(MediaCodecSelector selector){this.selector=selector;return this;}
}
