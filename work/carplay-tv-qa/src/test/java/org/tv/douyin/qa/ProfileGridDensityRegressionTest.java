package org.tv.douyin.qa;
import android.app.Activity;import android.widget.FrameLayout;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.tv.douyin.patch.ProfileGridDensity;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=30,manifest=Config.NONE)
public class ProfileGridDensityRegressionTest {
 public static class Grid extends FrameLayout {public final androidx.recyclerview.widget.GridLayoutManager manager=new androidx.recyclerview.widget.GridLayoutManager();public Grid(Activity a){super(a);setId(0x7f0a0699);}public Object getLayoutManager(){return manager;}}
 @Test public void sixColumnsKeepNativeManagerAndRestoreOwnedState(){Activity a=Robolectric.buildActivity(Activity.class).setup().get();Grid grid=new Grid(a);ProfileGridDensity density=new ProfileGridDensity();density.apply(grid);assertEquals(6,grid.manager.spans);assertEquals(1,grid.manager.changes);density.apply(grid);assertEquals(1,grid.manager.changes);density.release();assertEquals(3,grid.manager.spans);}
 @Test public void externalNewSpanIsNeverClobberedOnRelease(){Activity a=Robolectric.buildActivity(Activity.class).setup().get();Grid grid=new Grid(a);ProfileGridDensity density=new ProfileGridDensity();density.apply(grid);grid.manager.setSpanCount(8);density.release();assertEquals(8,grid.manager.spans);}
 @Test public void unrelatedListIsNotModified(){Activity a=Robolectric.buildActivity(Activity.class).setup().get();Grid grid=new Grid(a);grid.setId(55);ProfileGridDensity density=new ProfileGridDensity();density.apply(grid);assertEquals(3,grid.manager.spans);density.release();}
}
