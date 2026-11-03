package org.tv.douyin.qa;
import org.junit.Test;
import org.tv.douyin.patch.AspectSizing;
import static org.junit.Assert.*;
/** Device-independent checks for the user-visible fit/crop contract. */
public class AspectSizingRegressionTest {
 @Test public void ordinaryLandscapeUsesAll1920By1080Pixels(){assertArrayEquals(new int[]{1920,1080},AspectSizing.size(1280,720,1920,1080,false));}
 @Test public void enteringFullscreenDropsTheOldTenPercentSidebarAllowance(){int[] normal=AspectSizing.size(1920,1080,1728,1080,false);int[] fullscreen=AspectSizing.size(1920,1080,1920,1080,false);assertEquals(1728,normal[0]);assertEquals(1920,fullscreen[0]);assertEquals(1080,fullscreen[1]);}
 @Test public void portraitFitKeepsWholeImageAndNeverStretchesIt(){int[] a=AspectSizing.size(720,1280,1920,1080,false);assertTrue(a[0]<1920);assertEquals(1080,a[1]);assertAspect(720,1280,a);}
 @Test public void cropCoversScreenInsteadOfChangingPeoplesProportions(){int[] a=AspectSizing.size(720,1280,1920,1080,true);assertEquals(1920,a[0]);assertTrue(a[1]>=1080);assertAspect(720,1280,a);}
 @Test public void ultraWideHasBarsOnlyInFitMode(){int[] fit=AspectSizing.size(3840,1600,1920,1080,false);int[] crop=AspectSizing.size(3840,1600,1920,1080,true);assertArrayEquals(new int[]{1920,800},fit);assertEquals(1080,crop[1]);assertTrue(crop[0]>1920);assertAspect(3840,1600,crop);}
 @Test public void unavailableDimensionsAreSafe(){assertArrayEquals(new int[]{0,0},AspectSizing.size(0,0,1920,1080,false));assertArrayEquals(new int[]{0,0},AspectSizing.size(1920,1080,0,0,true));}
 private static void assertAspect(int w,int h,int[] result){assertEquals((double)w/h,(double)result[0]/result[1],.002);}
}
