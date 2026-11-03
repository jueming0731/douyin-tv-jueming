package android.view;
public class ViewGroup extends View {
 public View child;
 public View getChildAt(int index){return index==0?child:null;}
}
