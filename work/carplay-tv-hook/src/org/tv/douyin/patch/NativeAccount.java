package org.tv.douyin.patch;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Original account state and entry points; never reads credentials or performs authentication itself. */
public final class NativeAccount {
    public static final String LOGIN_ACTIVITY="com.ss.android.ugc.aweme.carplay.account.common.FlowStepContainerActivity";
    public static final int QR_CLOSE=0x7f0a0dbc, CODE_CLOSE=0x7f0a03b9;
    private static final String USER_MANAGER="com.ss.android.ugc.aweme.profile.api.UserManager";
    private static final String AVATAR="com.ss.android.ugc.aweme.base.ui.AvatarImageView";
    private static final String REMOTE_IMAGE="com.ss.android.ugc.aweme.base.ui.RemoteImageView";
    private static final String IMAGE_UTILS="f.b.a.a.a.m.i";
    private static final Map<View,Binding> bindings=new WeakHashMap<>();
    private NativeAccount(){}

    public static final class State {
        public final boolean available,loggedIn,hasAvatar;
        public final String nickname,label,avatarUrl;
        private final String accountKey,avatarKey;
        private final Object avatar;
        private State(boolean available,boolean loggedIn,String nickname,String accountKey,Object avatar,String avatarUrl,String avatarKey){
            this.available=available;this.loggedIn=loggedIn;this.nickname=nickname;this.accountKey=accountKey;
            this.avatar=avatar;this.avatarUrl=avatarUrl;this.avatarKey=avatarKey;hasAvatar=loggedIn&&avatar!=null&&!avatarUrl.isEmpty();
            label=loggedIn?(nickname.isEmpty()?"我的账号":nickname):"点击登录";
        }
        /** UI equality without exposing the native account identifier or printing avatar URLs. */
        public boolean sameAs(State other){return other!=null&&available==other.available&&loggedIn==other.loggedIn&&nickname.equals(other.nickname)&&accountKey.equals(other.accountKey)&&avatarKey.equals(other.avatarKey);}
    }
    public static State read(Activity activity){
        if(activity==null||activity.isFinishing())return empty(false);
        try{
            Object manager=Class.forName(USER_MANAGER).getMethod("inst").invoke(null);
            boolean logged=Boolean.TRUE.equals(call(manager,"isLogin"));
            // UserManager may retain an old user after logout; never expose that user's nickname/avatar.
            if(!logged)return empty(true);
            Object user=call(manager,"getCurUser");if(user==null)return new State(true,true,"","",null,"","");
            String nickname=text(call(user,"getNickname")),accountKey=text(call(user,"getUid"));
            Object avatar=call(user,"getAvatarThumb");String url="",uri="";
            if(avatar!=null){
                Object values=call(avatar,"getUrlList");
                if(values instanceof List)for(Object value:(List<?>)values){String candidate=text(value);if(candidate.startsWith("https://")||candidate.startsWith("http://")){url=candidate;break;}}
                uri=text(call(avatar,"getUri"));
            }
            return new State(true,true,nickname,accountKey,avatar,url,uri+"\n"+url);
        }catch(ReflectiveOperationException|RuntimeException unavailable){return empty(false);}
    }
    private static State empty(boolean available){return new State(available,false,"","",null,"","");}

    /** Detached original circular Fresco avatar. UI owns its size, click target and focus treatment. */
    public static View createAvatarView(Context context){
        if(context==null||!main())return null;
        try{Object view=Class.forName(AVATAR).getConstructor(Context.class).newInstance(context);return view instanceof View?(View)view:null;}
        catch(ReflectiveOperationException|RuntimeException unavailable){return null;}
    }
    /** Asynchronous native image pipeline, deduplicated by account/image/size. No network I/O here. */
    public static boolean bindAvatar(View view,State state,int sizePx){
        if(!main()||view==null||state==null||!isClass(view,REMOTE_IMAGE))return false;
        int size=Math.max(1,Math.min(512,sizePx));Binding before=bindings.get(view);
        if(before!=null&&before.same(state,size))return true;
        try{
            Class<?> helpers=Class.forName(IMAGE_UTILS);boolean dispatched=false;
            if(state.hasAvatar){
                for(Method method:helpers.getMethods()){
                    Class<?>[] types=method.getParameterTypes();
                    if(method.getName().equals("d")&&Modifier.isStatic(method.getModifiers())&&types.length==5&&types[0].isInstance(view)&&types[1].isInstance(state.avatar)&&types[2]==int.class&&types[3]==int.class&&!types[4].isPrimitive()){
                        method.invoke(null,view,state.avatar,size,size,null);dispatched=true;break;
                    }
                }
            }else{
                // The shipped sidebar uses this normal-mode placeholder after logout. Its native
                // controller replacement also cancels a previous account's pending image request.
                for(Method method:helpers.getMethods()){
                    Class<?>[] types=method.getParameterTypes();
                    if(method.getName().equals("a")&&Modifier.isStatic(method.getModifiers())&&types.length==2&&types[0].isInstance(view)&&types[1]==int.class){method.invoke(null,view,0x7f08021a);dispatched=true;break;}
                }
            }
            if(dispatched)bindings.put(view,new Binding(state,size));return dispatched;
        }catch(ReflectiveOperationException|RuntimeException unavailable){return false;}
    }
    public static boolean bindAvatar(Activity activity,View view,int sizePx){return bindAvatar(view,read(activity),sizePx);}
    public static void releaseAvatar(View view){if(view!=null)bindings.remove(view);}

    /** One explicit click into the original My entry; original login gate and success callback stay intact. */
    public static boolean open(Activity activity){try{return main()&&activity!=null&&!activity.isFinishing()&&NativeActions.isMainActivity(activity)&&NativeActions.selectSection(activity,"我的");}catch(RuntimeException unavailable){return false;}}
    public static boolean isLoginActivity(Activity activity){return isClass(activity,LOGIN_ACTIVITY);}
    /** Optional BACK routing: use a visible original close control so native cancellation callbacks run.
     * Return false for native fallback (including IME, protocol dialogs and unsupported login steps). */
    public static boolean cancelLogin(Activity activity){
        if(!main()||!isLoginActivity(activity)||activity.isFinishing()||activity.getWindow()==null||ModalNavigation.hasBlockingWindow(activity))return false;
        View root=activity.getWindow().getDecorView();if(!root.hasWindowFocus()||imeVisible(activity,root))return false;
        View close=findClose(root);try{return close!=null&&close.performClick();}catch(RuntimeException unavailable){return false;}
    }
    /** Let the IME consume the first BACK. A focused editor alone must not trap the login flow. */
    private static boolean imeVisible(Activity activity,View root){
        if(Build.VERSION.SDK_INT>=30){
            try{WindowInsets insets=root.getRootWindowInsets();if(insets!=null)return insets.isVisible(WindowInsets.Type.ime());}
            catch(RuntimeException unavailable){}
        }
        // Older Android does not expose IME visibility. Require both an active text editor and
        // substantial display occlusion; status/navigation bars or lingering editor focus alone
        // are not evidence of an open keyboard. Use display height if adjustResize shrank decor.
        View focus=root.findFocus();if(focus==null||!focus.onCheckIsTextEditor())return false;
        Rect visible=new Rect();root.getWindowVisibleDisplayFrame(visible);
        int fullHeight=Math.max(root.getRootView().getHeight(),activity.getResources().getDisplayMetrics().heightPixels);
        int threshold=Math.max(Math.round(160*activity.getResources().getDisplayMetrics().density),fullHeight/4);
        return visible.width()>0&&visible.height()>0&&fullHeight>0&&fullHeight-visible.bottom>threshold;
    }
    private static View findClose(View view){
        if(view==null||view.getVisibility()!=View.VISIBLE||view.getAlpha()==0||"carplay-tv-overlay".equals(view.getTag()))return null;
        int id=view.getId();
        if((id==QR_CLOSE||id==CODE_CLOSE)&&view.isEnabled()&&view.hasOnClickListeners()&&view.isShown()&&view.getGlobalVisibleRect(new Rect()))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View result=findClose(group.getChildAt(i));if(result!=null)return result;}}
        return null;
    }
    private static final class Binding {
        final String account,image;final boolean logged,avatar;final int size;
        Binding(State state,int size){account=state.accountKey;image=state.avatarKey;logged=state.loggedIn;avatar=state.hasAvatar;this.size=size;}
        boolean same(State state,int size){return this.size==size&&logged==state.loggedIn&&avatar==state.hasAvatar&&account.equals(state.accountKey)&&image.equals(state.avatarKey);}
    }
    private static Object call(Object value,String method)throws ReflectiveOperationException{return value.getClass().getMethod(method).invoke(value);}
    private static String text(Object value){return value instanceof CharSequence?value.toString():"";}
    private static boolean isClass(Object value,String name){if(value==null)return false;for(Class<?> type=value.getClass();type!=null;type=type.getSuperclass())if(name.equals(type.getName()))return true;return false;}
    private static boolean main(){return Looper.myLooper()==Looper.getMainLooper();}
}
