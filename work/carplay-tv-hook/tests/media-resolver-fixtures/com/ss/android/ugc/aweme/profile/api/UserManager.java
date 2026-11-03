package com.ss.android.ugc.aweme.profile.api;
public final class UserManager {
 public static boolean logged;public static String uid="fixture-account";private static final UserManager INSTANCE=new UserManager();
 public static UserManager inst(){return INSTANCE;}public boolean isLogin(){return logged;}public User getCurUser(){return new User();}
 public static final class User {public String getUid(){return uid;}}
}
