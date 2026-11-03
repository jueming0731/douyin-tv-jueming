package com.ss.android.ugc.aweme.base.model;
import java.util.*;
public class UrlModel {public String uri="avatar";public List<String> urls=new ArrayList<>();public UrlModel(){}public void setUrlList(List<String> values){urls=new ArrayList<>(values);}public UrlModel(String url){urls.add(url);}public String getUri(){return uri;}public List<String> getUrlList(){return urls;}}
