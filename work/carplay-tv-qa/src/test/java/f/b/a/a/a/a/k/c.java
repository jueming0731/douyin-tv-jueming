package f.b.a.a.a.a.k;
import android.app.Activity;import android.app.Dialog;import android.view.View;import android.widget.*;import java.util.*;
/** Original dialog's public adapter/state protocol, without real network/social requests. */
public class c {
 public final Dialog K;public final FrameLayout view;public final Recycler S;public final TextView Q;public final Loading R=new Loading();
 public final f.b.a.a.a.a.k.e.a b0=new f.b.a.a.a.a.k.e.a();public final f.b.a.a.a.f.d.a c0=new f.b.a.a.a.f.d.a(b0);public boolean a0,h0=true;public String key="video";public int moreCalls,retryCalls,hideCalls;
 public c(Activity app){K=new Dialog(app);view=new FrameLayout(app);S=new Recycler(app,c0);Q=new TextView(app);Q.setText("评论 3");view.addView(S,new FrameLayout.LayoutParams(-1,-1));K.setContentView(view);K.show();}
 public View getView(){return view;}public String Ac(){return key;}public void Ic(){moreCalls++;a0=true;}public void Dc(){retryCalls++;R.p=1;}public void hide(){hideCalls++;K.dismiss();}
 public static class Loading {public int p;}
 public static class Recycler extends FrameLayout {private final Object adapter;public final Map<Integer,Object> holders=new HashMap<>();public Recycler(Activity c,Object a){super(c);adapter=a;}public Object getAdapter(){return adapter;}public Object findViewHolderForAdapterPosition(int index){return holders.get(index);}}
}
