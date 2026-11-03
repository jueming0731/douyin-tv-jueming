package f.b.a.a.a.m;
import com.ss.android.ugc.aweme.base.ui.RemoteImageView;import com.ss.android.ugc.aweme.base.model.UrlModel;
/** Test boundary for native asynchronous image-loader dispatch; never downloads anything. */
public class i {public static int remoteCalls,placeholderCalls,size;public static void d(RemoteImageView view,UrlModel url,int width,int height,Object processor){remoteCalls++;size=width;view.nativeImage=url;}public static void a(RemoteImageView view,int resource){placeholderCalls++;view.nativeImage=resource;}public static void reset(){remoteCalls=0;placeholderCalls=0;size=0;}}
