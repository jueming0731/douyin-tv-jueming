package com.google.android.exoplayer2.upstream;
public final class ResolvingDataSource {
 public interface Resolver {DataSpec resolveDataSpec(DataSpec spec)throws java.io.IOException; Object resolveReportedUri(Object uri);}
 public static final class Factory implements DataSource.Factory {
  public final DataSource.Factory upstream;public final Resolver resolver;
  public Factory(DataSource.Factory upstream,Resolver resolver){this.upstream=upstream;this.resolver=resolver;}
  public DataSource createDataSource(){return upstream.createDataSource();}
 }
}
