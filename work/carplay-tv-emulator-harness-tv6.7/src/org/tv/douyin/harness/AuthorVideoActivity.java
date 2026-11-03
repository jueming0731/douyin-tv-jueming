package org.tv.douyin.harness;
/** Local back-stack fixture, not another real media player. */
public final class AuthorVideoActivity extends android.app.Activity {
 @Override public void onCreate(android.os.Bundle state){super.onCreate(state);android.widget.TextView text=new android.widget.TextView(this);text.setText("作品详情 · 本地交互测试\n按返回恢复作者列表选中位置");text.setTextSize(28);setContentView(text);}
}
