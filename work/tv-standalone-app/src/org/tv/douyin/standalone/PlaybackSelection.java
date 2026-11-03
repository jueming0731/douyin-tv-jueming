package org.tv.douyin.standalone;
/** User intent can advance faster than decoder presentation; do not base new presses on old frames. */
final class PlaybackSelection {
 private final int count;private int target;
 PlaybackSelection(int count,int initial){this.count=Math.max(0,count);reset(initial);}
 void reset(int value){target=count==0?-1:Math.max(0,Math.min(count-1,value));}
 int target(){return target;}
 int step(int direction){if(target<0||direction!=1&&direction!=-1)return -1;int next=target+direction;if(next<0||next>=count)return -1;target=next;return next;}
}
