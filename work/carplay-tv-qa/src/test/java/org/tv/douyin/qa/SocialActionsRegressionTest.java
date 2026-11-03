package org.tv.douyin.qa;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;
import androidx.viewpager2.widget.ViewPager2;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.tv.douyin.patch.SocialActions;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w1920dp-h1080dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class SocialActionsRegressionTest {
    private ActivityController<FixtureActivity> controller;
    private FixtureActivity app;
    @Before public void start() { f.b.a.a.a.b.e0.a.teen=false;controller=Robolectric.buildActivity(FixtureActivity.class).setup().windowFocusChanged(true);app=controller.get();layout(); }
    @After public void stop() { controller.pause().stop().destroy(); }
    private void layout() { View root=app.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));root.layout(0,0,1920,1080); }
    @Test public void readingMenuStateNeverClicksOrChangesTheNativeModel() { app.first.model.digg=1;app.first.model.normal=1;SocialActions.State state=SocialActions.read(app.scene);assertTrue(state.available);assertTrue(state.likeKnown);assertTrue(state.liked);assertTrue(state.favoriteKnown);assertTrue(state.favorited);assertEquals("取消点赞",state.likeLabel());assertEquals("取消收藏",state.favoriteLabel());for(int n=0;n<10;n++)SocialActions.read(app.scene);assertEquals(0,app.first.likeCalls+app.first.favoriteCalls);assertEquals(1,app.first.model.digg); }
    @Test public void explicitLikeDelegatesExactlyOnceToCurrentNativeListener() { SocialActions.State before=SocialActions.read(app.scene);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleLike(app.scene,before));assertEquals(1,app.first.likeCalls);assertEquals(0,app.second.likeCalls);assertTrue("State is reread from the native model, not painted by the helper",SocialActions.read(app.scene).liked);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleLike(app.scene));assertEquals(2,app.first.likeCalls);assertFalse(SocialActions.read(app.scene).liked); }
    @Test public void nativeRefusalDoesNotInventSuccessfulState() { app.first.refuse=true;assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleLike(app.scene));assertEquals(1,app.first.likeCalls);assertFalse("Listener dispatch is not proof of server acceptance",SocialActions.read(app.scene).liked); }
    @Test public void favoriteUsesOriginalNormalOrMinorStateAndOriginalListener() { app.first.model.normal=1;app.first.model.minor=0;assertTrue(SocialActions.read(app.scene).favorited);f.b.a.a.a.b.e0.a.teen=true;assertFalse(SocialActions.read(app.scene).favorited);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleFavorite(app.scene));assertEquals(1,app.first.favoriteCalls);assertEquals(1,app.first.model.minor);assertEquals("Normal mode state is unchanged",1,app.first.model.normal);assertTrue(SocialActions.read(app.scene).favorited); }
    @Test public void menuSnapshotCannotApplyToANewlyAdvancedVideo() { SocialActions.State before=SocialActions.read(app.scene);app.pager.f(1,true);assertEquals(SocialActions.Result.ITEM_CHANGED,SocialActions.toggleFavorite(app.scene,before));assertEquals(0,app.first.favoriteCalls+app.second.favoriteCalls);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleLike(app.scene));assertEquals(0,app.first.likeCalls);assertEquals(1,app.second.likeCalls); }
    @Test public void hiddenMetadataInCleanModeStillUsesThatItemsNativeActions() { app.first.metadata.setVisibility(View.GONE);assertTrue(SocialActions.read(app.scene).canFavorite);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleFavorite(app.scene));assertEquals(1,app.first.favoriteCalls); }
    @Test public void disabledOrUnboundActionNeverPretendsToSubmit() { app.first.like.setEnabled(false);assertFalse(SocialActions.read(app.scene).canLike);assertEquals(SocialActions.Result.UNAVAILABLE,SocialActions.toggleLike(app.scene));app.first.favorite.setOnClickListener(null);assertFalse(SocialActions.read(app.scene).canFavorite);assertEquals(SocialActions.Result.UNAVAILABLE,SocialActions.toggleFavorite(app.scene));assertEquals(0,app.first.likeCalls+app.first.favoriteCalls); }
    @Test public void retainedOffscreenPagerCannotReceiveSocialCommands() { app.pager.setTranslationX(1920);ViewPager2 visible=new ViewPager2(app);RecyclerBoundary recycler=new RecyclerBoundary(app);Holder active=new Holder(app,"visible");recycler.items.put(0,active);recycler.addView(active.itemView,new FrameLayout.LayoutParams(-1,-1));visible.addView(recycler,new FrameLayout.LayoutParams(-1,-1));app.scene.addView(visible,new FrameLayout.LayoutParams(-1,-1));layout();assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleFavorite(app.scene));assertEquals(1,active.favoriteCalls);assertEquals(0,app.first.favoriteCalls+app.second.favoriteCalls); }
    @Test public void detachedHolderCannotReceiveAnyAction() { app.recycler.removeView(app.first.itemView);assertFalse(SocialActions.read(app.scene).available);assertEquals(SocialActions.Result.NO_CURRENT_ITEM,SocialActions.toggleLike(app.scene));assertEquals(0,app.first.likeCalls); }
    @Test public void itemInTransitionCannotReceiveAnActionForTheWrongFrame() { SocialActions.State before=SocialActions.read(app.scene);app.pager.setTestScrollState(2);assertFalse(SocialActions.read(app.scene).available);assertEquals(SocialActions.Result.NO_CURRENT_ITEM,SocialActions.toggleLike(app.scene,before));assertEquals(0,app.first.likeCalls+app.second.likeCalls);app.pager.setTestScrollState(0);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.toggleLike(app.scene,before));assertEquals(1,app.first.likeCalls); }
    @Test public void workerThreadCannotDispatchNativeSocialActions() throws Exception { AtomicReference<SocialActions.Result> result=new AtomicReference<>();Thread worker=new Thread(()->result.set(SocialActions.toggleFavorite(app.scene)));worker.start();worker.join(5000);assertFalse(worker.isAlive());assertEquals(SocialActions.Result.WRONG_THREAD,result.get());assertEquals(0,app.first.favoriteCalls+app.second.favoriteCalls); }

    @Test public void authorUsesNativeListenerAndStaleMenuCannotOpenDifferentAuthor(){SocialActions.State before=SocialActions.read(app.scene);assertTrue(before.canAuthor);assertEquals(0,app.first.authorCalls);app.first.metadata.setVisibility(View.GONE);assertEquals(SocialActions.Result.DISPATCHED,SocialActions.openAuthor(app.scene,before));assertEquals(1,app.first.authorCalls);app.pager.f(1,true);assertEquals(SocialActions.Result.ITEM_CHANGED,SocialActions.openAuthor(app.scene,before));assertEquals(0,app.second.authorCalls);}
    @Test public void unavailableAuthorDoesNotGuessAnotherRoute(){app.first.author.setOnClickListener(null);assertFalse(SocialActions.read(app.scene).canAuthor);assertEquals(SocialActions.Result.UNAVAILABLE,SocialActions.openAuthor(app.scene,null));}
    public static final class Model {
        final String aid;public int digg,normal,minor;
        Model(String aid){this.aid=aid;}
        public String getAid(){return aid;}public int getUserDigg(){return digg;}public int getNormalCollectStatus(){return normal;}public int getMinorCollectStatus(){return minor;}
    }
    public static final class Holder {
        public final FrameLayout itemView,metadata;public final View like,favorite,author;final Model model;int likeCalls,favoriteCalls,authorCalls;boolean refuse;
        Holder(Activity app,String key){model=new Model(key);itemView=new FrameLayout(app);metadata=new FrameLayout(app);itemView.addView(metadata,new FrameLayout.LayoutParams(-1,-1));like=new View(app);like.setId(SocialActions.LIKE_CONTAINER);like.setOnClickListener(v->{likeCalls++;if(!refuse)model.digg=model.digg==1?0:1;});metadata.addView(like,new FrameLayout.LayoutParams(100,100));favorite=new View(app);favorite.setId(SocialActions.FAVORITE_CONTAINER);favorite.setOnClickListener(v->{favoriteCalls++;if(!refuse){if(f.b.a.a.a.b.e0.a.teen)model.minor=model.minor==1?0:1;else model.normal=model.normal==1?0:1;}});metadata.addView(favorite,new FrameLayout.LayoutParams(100,100));author=new View(app);author.setId(SocialActions.AUTHOR_NAME);author.setOnClickListener(v->authorCalls++);metadata.addView(author,new FrameLayout.LayoutParams(100,100));}
        public Model v(){return model;}
    }
    public static final class RecyclerBoundary extends FrameLayout {
        final Map<Integer,Holder> items=new HashMap<>();RecyclerBoundary(Activity a){super(a);}public Holder findViewHolderForAdapterPosition(int index){return items.get(index);}
    }
    public static class FixtureActivity extends com.ss.android.ugc.aweme.carplay.main.CarPlayMainActivity {
        FrameLayout scene;ViewPager2 pager;RecyclerBoundary recycler;Holder first,second;
        @Override public void onCreate(Bundle state){super.onCreate(state);scene=new FrameLayout(this);setContentView(scene);pager=new ViewPager2(this);recycler=new RecyclerBoundary(this);first=new Holder(this,"first");second=new Holder(this,"second");recycler.items.put(0,first);recycler.items.put(1,second);recycler.addView(first.itemView,new FrameLayout.LayoutParams(-1,-1));recycler.addView(second.itemView,new FrameLayout.LayoutParams(-1,-1));second.itemView.setTranslationY(1080);pager.addView(recycler,new FrameLayout.LayoutParams(-1,-1));scene.addView(pager,new FrameLayout.LayoutParams(-1,-1));}
    }
}
