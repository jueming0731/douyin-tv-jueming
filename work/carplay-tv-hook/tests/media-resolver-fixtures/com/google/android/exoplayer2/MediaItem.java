package com.google.android.exoplayer2;
public final class MediaItem {public final String uri;private MediaItem(String uri){this.uri=uri;}public static MediaItem fromUri(String uri){return new MediaItem(uri);}}
