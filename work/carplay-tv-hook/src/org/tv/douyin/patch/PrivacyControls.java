package org.tv.douyin.patch;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.*;
import java.lang.ref.WeakReference;
/** Makes the original consent choices operable; never chooses or accepts on the user's behalf. */
public final class PrivacyControls {
 public static final int ACCEPT=0x7f0a009a, DECLINE=0x7f0a120c, BODY=0x7f0a150e;
 private static final Map<Dialog,State> states=new WeakHashMap<>();
 private PrivacyControls(){}
 public static void bind(Dialog dialog){
  if(dialog==null||states.containsKey(dialog))return;
  View yes=dialog.findViewById(ACCEPT),no=dialog.findViewById(DECLINE);
  if(yes==null||no==null)return;
  State state=new State(yes,no);states.put(dialog,state);
  for(View v:new View[]{yes,no}){v.setFocusable(true);v.setFocusableInTouchMode(true);v.setClickable(true);final Drawable original=v.getBackground();v.setOnFocusChangeListener((button,focused)->{if(focused){GradientDrawable outline=new GradientDrawable();outline.setColor(Color.TRANSPARENT);outline.setCornerRadius(12);outline.setStroke(3,0xff161823);button.setBackground(original==null?outline:new LayerDrawable(new Drawable[]{original,outline}));}else button.setBackground(original);});}
  yes.setNextFocusRightId(DECLINE);no.setNextFocusLeftId(ACCEPT);
  // There is no default consent; focus starts on the refusal choice until the remote explicitly moves it.
  state.selected=1;no.requestFocus();
  dialog.setOnKeyListener((d,key,event)->PrivacyControls.key(dialog,event));
 }
 public static boolean key(Dialog dialog,KeyEvent e){State s=states.get(dialog);if(s==null){bind(dialog);s=states.get(dialog);}if(s==null)return false;
  int k=e.getKeyCode();if(k!=19&&k!=20&&k!=21&&k!=22&&k!=23&&k!=66)return false;
  if(e.getAction()!=KeyEvent.ACTION_DOWN)return true;if(e.getRepeatCount()!=0&&k!=19&&k!=20)return true;
  if(k==21||k==22){s.selected=k==21?0:1;View choice=s.at(s.selected);if(choice!=null)choice.requestFocus();return true;}
  if(k==19||k==20){View body=dialog.findViewById(BODY);if(body instanceof ScrollView)((ScrollView)body).smoothScrollBy(0,k==19?-160:160);return true;}
  View choice=s.at(s.selected);if(choice!=null)choice.performClick();return true;
 }
 private static final Map<View,State> overlays=new WeakHashMap<>();
 public static boolean hasOverlay(View root){return overlay(root)!=null;}
 public static boolean keyOverlay(View root,KeyEvent e){State s=overlay(root);if(s==null)return false;int k=e.getKeyCode();if(k!=19&&k!=20&&k!=21&&k!=22&&k!=23&&k!=66)return false;if(e.getAction()!=0)return true;if(e.getRepeatCount()!=0)return true;if(k==21||k==19)s.selected=0;else if(k==22||k==20)s.selected=1;else{View choice=s.at(s.selected);if(choice!=null)choice.performClick();return true;}View choice=s.at(s.selected);if(choice!=null){choice.setFocusableInTouchMode(true);choice.requestFocus();}return true;}
 private static State overlay(View root){View[] choices=new View[2];findChoices(root,choices);if(choices[0]==null||choices[1]==null){overlays.remove(root);return null;}State cached=overlays.get(root);if(cached==null||cached.at(0)!=choices[0]||cached.at(1)!=choices[1]){cached=new State(choices[0],choices[1]);cached.selected=1;overlays.put(root,cached);}return cached;}
 private static void findChoices(View v,View[] out){if(v==null||v.getVisibility()!=View.VISIBLE||v.getAlpha()==0f)return;if("carplay-tv-overlay".equals(v.getTag()))return;if(v.getClass().getName().equals("androidx.viewpager2.widget.ViewPager2"))return;if(v instanceof TextView){String label=((TextView)v).getText().toString().trim();if(label.equals("同意")||label.equals("我同意"))out[0]=v;if(label.equals("不同意")||label.equals("暂不"))out[1]=v;}if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)findChoices(g.getChildAt(i),out);}}
 public static void releaseRoot(View root){overlays.remove(root);}
 private static final class State{final WeakReference<View> yes,no;int selected;State(View y,View n){yes=new WeakReference<>(y);no=new WeakReference<>(n);}View at(int i){return i==0?yes.get():no.get();}}
}
