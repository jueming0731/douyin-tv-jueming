import org.tv.douyin.patch.AutoAdvance;
import com.ss.android.ugc.aweme.carplay.autoplay.AutoPlayManager;
public final class AutoAdvanceInteractionTest {
 static int checks;static void check(boolean v,String why){if(!v)throw new AssertionError(why);checks++;}
 public static void main(String[]args){AutoPlayManager.state=0;AutoPlayManager.persisted=0;
 check(AutoAdvance.isEnabled(),"original preference enabled");check(AutoAdvance.allowedForCurrentScene(),"original eligible scene");
 AutoAdvance.setInteractionBlocked(true);check(AutoAdvance.isInteractionBlocked(),"overlay block on");check(!AutoAdvance.allowedForCurrentScene(),"overlay suppresses next-video completion");check(AutoAdvance.isEnabled(),"temporary overlay cannot change saved setting");check(AutoPlayManager.state==0&&AutoPlayManager.persisted==0,"no native bits or preferences mutated by overlay");
 AutoAdvance.setEnabled(null,false);check(!AutoAdvance.isEnabled()&&AutoAdvance.isInteractionBlocked(),"confirmed setting persists without unblocking overlay");AutoAdvance.setInteractionBlocked(false);check(!AutoAdvance.allowedForCurrentScene(),"closing overlay cannot override user disabled auto-next");
 AutoAdvance.setEnabled(null,true);check(AutoAdvance.allowedForCurrentScene(),"native completion eligibility restored after explicit enabled setting");AutoPlayManager.state=4;AutoAdvance.setInteractionBlocked(true);AutoAdvance.setInteractionBlocked(false);check(!AutoAdvance.allowedForCurrentScene(),"original seek/background blockers still respected");
 System.out.println("Auto-next interaction: "+checks+" checks passed (no persistent mutation by focus)");}
}
