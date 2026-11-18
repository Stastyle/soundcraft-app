package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.HorizontalScrollView;

/**
 * Physical timeline: two-finger horizontal separation changes time zoom;
 * vertical separation changes track height. A second finger cancels clip dragging.
 * Touch coordinates and geometry are always LTR, even on Hebrew devices.
 */
public class PinchTimelineScroll extends HorizontalScrollView {
    public interface OnZoom {
        void onZoom(float xFactor,float yFactor,float focusX,float focusY);
    }
    private OnZoom listener;
    private boolean pinch=false, ignoreRelease=false;
    private float lastDx,lastDy;
    private final float density;

    public PinchTimelineScroll(Context context) {
        super(context);
        density=getResources().getDisplayMetrics().density;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setFillViewport(true);
        setHorizontalScrollBarEnabled(true);
        setSmoothScrollingEnabled(false);
    }
    public void setOnZoom(OnZoom callback){listener=callback;}
    private void cancelExistingChildGesture(MotionEvent reference){
        MotionEvent cancel=MotionEvent.obtain(reference);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount()>=2){
            cancelExistingChildGesture(event);
            pinch=true;
            ignoreRelease=true;
            lastDx=Math.abs(event.getX(1)-event.getX(0));
            lastDy=Math.abs(event.getY(1)-event.getY(0));
            requestDisallowInterceptTouchEvent(true);
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if(pinch){
            if(action==MotionEvent.ACTION_MOVE && event.getPointerCount()>=2){
                float dx=Math.abs(event.getX(1)-event.getX(0));
                float dy=Math.abs(event.getY(1)-event.getY(0));
                float fx=1f,fy=1f;
                if(lastDx>density*18 && dx>density*18)fx=dx/lastDx;
                if(lastDy>density*18 && dy>density*18)fy=dy/lastDy;
                fx=Math.max(.75f,Math.min(1.33f,fx));
                fy=Math.max(.75f,Math.min(1.33f,fy));
                if(listener!=null && (Math.abs(fx-1)>.008f||Math.abs(fy-1)>.008f)){
                    listener.onZoom(fx,fy,(event.getX(0)+event.getX(1))/2f,
                            (event.getY(0)+event.getY(1))/2f);
                }
                lastDx=dx;lastDy=dy;
            }else if(action==MotionEvent.ACTION_POINTER_UP){
                // Wait until both fingers release to avoid tapping the underlying clip.
            }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                pinch=false;
                requestDisallowInterceptTouchEvent(false);
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            return true;
        }
        if(ignoreRelease){
            if(action==MotionEvent.ACTION_DOWN){ignoreRelease=false;}
            else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                ignoreRelease=false;return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }
}