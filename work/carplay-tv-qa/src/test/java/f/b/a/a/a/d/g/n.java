package f.b.a.a.a.d.g;
import androidx.viewpager2.widget.ViewPager2;
/**
 * Native short-video feed adapter identity. Shipped smali (smali_classes4/f/b/a/a/a/d/g/n.smali):
 * {@code .class public Lf/b/a/a/a/d/g/n; .super RecyclerView$Adapter; .field public b:ViewPager2}
 * and {@code getItemCount()I}. The fixture extends the ViewPager2 fixture adapter instead.
 */
public class n extends ViewPager2.Adapter {
 public ViewPager2 b;
 public n(ViewPager2 pager){b=pager;}
 /** Installs this adapter on {@code pager} exactly as the native feed binds it. */
 public static n bind(ViewPager2 pager){n adapter=new n(pager);pager.setAdapter(adapter);return adapter;}
}
