package org.tv.douyin.qa;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import org.tv.douyin.patch.TvStyle;
import org.tv.douyin.patch.TvUi;

/**
 * Minimal {@link TvUi.Host} for testing one layer in isolation: a layer stack on a full-window
 * overlay that records every host request. It deliberately has none of TvControls' routing, so
 * a test of a layer only proves that layer's own contract.
 */
final class FakeHost implements TvUi.Host {
 final Activity activity;final FrameLayout overlay;final Handler ui=new Handler(Looper.getMainLooper());
 final ArrayList<TvUi.Layer> stack=new ArrayList<>();
 final List<String> hints=new ArrayList<>(),pages=new ArrayList<>();
 View pager;int videoPanels,channelOpens,loginRequests;boolean loginAvailable;
 FakeHost(Activity activity){
  this.activity=activity;overlay=new FrameLayout(activity);
  ((ViewGroup)activity.findViewById(android.R.id.content)).addView(overlay,new FrameLayout.LayoutParams(-1,-1));
 }
 @Override public Activity activity(){return activity;}
 @Override public FrameLayout overlay(){return overlay;}
 @Override public View root(){return activity.findViewById(android.R.id.content);}
 @Override public View feedPager(){return pager;}
 @Override public int tint(){return TvStyle.DEFAULT_TINT;}
 @Override public Handler ui(){return ui;}
 @Override public void hint(String text){hints.add(text);}
 @Override public void open(TvUi.Layer layer){
  if(stack.contains(layer))return;View v=layer.view();
  if(v.getParent()!=overlay){if(v.getParent()instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);overlay.addView(v,new FrameLayout.LayoutParams(-1,-1));}
  v.setVisibility(View.VISIBLE);v.bringToFront();stack.add(layer);layer.onOpen();
 }
 @Override public void close(TvUi.Layer layer){if(stack.remove(layer)){layer.onClose();layer.view().setVisibility(View.GONE);}}
 @Override public boolean isOpen(TvUi.Layer layer){return stack.contains(layer);}
 @Override public void openVideoPanel(){videoPanels++;}
 @Override public void openChannels(){channelOpens++;}
 @Override public void openPage(String key){pages.add(key);}
 @Override public boolean requireLogin(){loginRequests++;return loginAvailable;}
 TvUi.Layer top(){return stack.isEmpty()?null:stack.get(stack.size()-1);}
 /**
  * DOWN (repeat 0) to the current top layer; like TvControls, the paired UP of a consumed DOWN is
  * swallowed, otherwise it goes to the (possibly new) top layer. Returns whether DOWN was consumed.
  */
 boolean press(int code){
  TvUi.Layer layer=top();if(layer==null)return false;
  boolean used=layer.key(new KeyEvent(KeyEvent.ACTION_DOWN,code));
  TvUi.Layer after=top();if(!used&&after!=null)after.key(new KeyEvent(KeyEvent.ACTION_UP,code));
  return used;
 }
}
