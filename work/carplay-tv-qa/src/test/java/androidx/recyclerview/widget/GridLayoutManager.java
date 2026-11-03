package androidx.recyclerview.widget;
/** Native layout-manager boundary; tests do not replace production adapters. */
public class GridLayoutManager {public int spans=3,changes;public int getSpanCount(){return spans;}public void setSpanCount(int value){spans=value;changes++;}}
