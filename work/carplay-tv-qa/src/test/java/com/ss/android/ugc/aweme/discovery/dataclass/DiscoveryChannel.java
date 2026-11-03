package com.ss.android.ugc.aweme.discovery.dataclass;
/** Shipped DiscoveryChannel public protocol fixture. */
public final class DiscoveryChannel {
 private final String id,name;private final int custom;
 public DiscoveryChannel(String id,String name,int custom){this.id=id;this.name=name;this.custom=custom;}
 public String getChannelId(){return id;}public String getChannelName(){return name;}public int getCustomChannel(){return custom;}
}
