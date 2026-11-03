package com.ss.android.ugc.aweme.profile.api;
import com.ss.android.ugc.aweme.base.model.UrlModel;
/** Exact native account-read API, no real credentials or service calls. */
public class UserManager {
 private static final UserManager INSTANCE=new UserManager();public boolean logged;public User user;public int userReads;
 public static UserManager inst(){return INSTANCE;}public boolean isLogin(){return logged;}public User getCurUser(){userReads++;return user;}
 public static void reset(){INSTANCE.logged=false;INSTANCE.user=null;INSTANCE.userReads=0;}
 public static class User {public String uid="account-A",nickname="昵称";public UrlModel avatar=new UrlModel("https://example.invalid/avatar.jpg");public String getUid(){return uid;}public String getNickname(){return nickname;}public UrlModel getAvatarThumb(){return avatar;}}
}
