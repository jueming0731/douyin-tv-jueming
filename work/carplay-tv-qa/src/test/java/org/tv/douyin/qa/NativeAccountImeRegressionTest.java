package org.tv.douyin.qa;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import com.ss.android.ugc.aweme.carplay.account.common.FlowStepContainerActivity;
import java.lang.reflect.Method;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.tv.douyin.patch.NativeAccount;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class NativeAccountImeRegressionTest {
    /** Real View dimensions/focus; controlled platform observations avoid requiring a live IME. */
    private static final class ImeRoot extends FrameLayout {
        WindowInsets insets;
        final Rect visible=new Rect(0,0,1920,1080);
        View focused;
        ImeRoot(Activity activity){super(activity);layout(0,0,1920,1080);}
        @Override public WindowInsets getRootWindowInsets(){return insets;}
        @Override public void getWindowVisibleDisplayFrame(Rect out){out.set(visible);}
        @Override public View findFocus(){return focused;}
    }
    private static boolean visible(Activity activity,View root)throws Exception{
        Method method=NativeAccount.class.getDeclaredMethod("imeVisible",Activity.class,View.class);
        method.setAccessible(true);return (Boolean)method.invoke(null,activity,root);
    }
    @Test public void currentPlatformUsesActualImeVisibilityEvenIfEditorFocusOrFrameIsStale()throws Exception{
        ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
        try{
            Activity activity=controller.get();ImeRoot root=new ImeRoot(activity);
            root.insets=new WindowInsets.Builder().setVisible(WindowInsets.Type.ime(),true).build();
            assertTrue(visible(activity,root));
            root.focused=new EditText(activity);root.visible.bottom=640;
            root.insets=new WindowInsets.Builder().setVisible(WindowInsets.Type.ime(),false).build();
            assertFalse(visible(activity,root));
        }finally{controller.pause().stop().destroy();}
    }
    @Test @Config(sdk=28) public void legacyFallbackNeedsEditorAndLargeOcclusionAndClearsAfterKeyboardHides()throws Exception{
        ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
        try{
            Activity activity=controller.get();ImeRoot root=new ImeRoot(activity);root.focused=new EditText(activity);
            root.visible.bottom=640;assertTrue(visible(activity,root));
            root.visible.bottom=1040;assertFalse(visible(activity,root));
            root.visible.bottom=640;root.focused=null;assertFalse(visible(activity,root));
            root.focused=new EditText(activity);root.visible.setEmpty();assertFalse(visible(activity,root));
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void absentModernInsetsUseConservativeLegacyEvidence()throws Exception{
        ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
        try{
            Activity activity=controller.get();ImeRoot root=new ImeRoot(activity);root.focused=new EditText(activity);
            root.visible.bottom=640;assertTrue(visible(activity,root));
            root.visible.bottom=1080;assertFalse(visible(activity,root));
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void focusedEditorWithoutVisibleKeyboardStillAllowsOriginalLoginCancellation(){
        ActivityController<FlowStepContainerActivity> controller=Robolectric.buildActivity(FlowStepContainerActivity.class).setup().windowFocusChanged(true);
        try{
            FlowStepContainerActivity activity=controller.get();FrameLayout root=new FrameLayout(activity);activity.setContentView(root);
            EditText editor=new EditText(activity);root.addView(editor,new FrameLayout.LayoutParams(300,100));editor.requestFocus();
            int[] calls={0};View close=new View(activity);close.setId(NativeAccount.CODE_CLOSE);close.setOnClickListener(v->calls[0]++);
            FrameLayout.LayoutParams position=new FrameLayout.LayoutParams(100,100);position.leftMargin=500;root.addView(close,position);
            View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));decor.layout(0,0,1920,1080);
            assertTrue(editor.hasFocus());assertTrue(NativeAccount.cancelLogin(activity));assertEquals(1,calls[0]);
        }finally{controller.pause().stop().destroy();}
    }
}
