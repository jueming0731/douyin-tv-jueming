package org.tv.douyin.patch;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One already-selected anonymous representation. No credentials, URL rewriting or refresh authority. */
public final class PublicPlaybackSource {
    public final String id, mime;
    public final List<String> urls;
    public final long expiresSeconds;
    public final int width,height,fps;
    public PublicPlaybackSource(String id,List<String> urls,long expires,String mime,int width,int height,int fps) {
        if(id==null||!id.matches("[0-9]{1,32}")||expires<=0||urls==null||urls.isEmpty()||urls.size()>2)
            throw new IllegalArgumentException("invalid public selection");
        ArrayList<String> exact=new ArrayList<>();
        for(String url:urls){
            if(url==null||url.length()>8192)throw new IllegalArgumentException("invalid media address");
            URI u=URI.create(url);
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getFragment()!=null)
                throw new IllegalArgumentException("HTTPS media required");
            // Redirect-based play endpoints are not direct media, just as in CandidateReadiness.
            if(u.getPath()!=null&&u.getPath().matches("(?i).*/aweme/v[0-9]+/play(?:/.*)?"))throw new IllegalArgumentException("direct media required");
            if(!exact.contains(url))exact.add(url);
        }
        this.id=id;this.urls=Collections.unmodifiableList(exact);expiresSeconds=expires;
        this.mime=mime==null?"":mime;this.width=width;this.height=height;this.fps=fps;
    }
    public boolean expired(long nowSeconds){return nowSeconds>=expiresSeconds;}
    public boolean knownAvc(){return "video/avc".equals(mime)&&width>0&&height>0&&fps>0&&fps<=120;}
}
