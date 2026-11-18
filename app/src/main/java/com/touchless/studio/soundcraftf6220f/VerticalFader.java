package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.view.*;

/** Finger-sized vertical slider: bottom = min, top = max, always physical LTR. */
public final class VerticalFader extends View {
    public interface Listener {void onValue(float normalized,boolean finished);}
    private final Paint pen=new Paint(3);
    private final int accent,outline,fill;
    private final float density;
    private float value=.5f;
    private Listener listener;
    private boolean touching=false;

    public VerticalFader(Context context,float initial,Listener change){
        this(context,initial,change,context.getColor(R.color.sc_night_primary));
    }
    public VerticalFader(Context context,float initial,Listener change,int accentColor){
        super(context);
        density=getResources().getDisplayMetrics().density;
        accent=accentColor;
        outline=context.getColor(R.color.sc_night_line);
        fill=context.getColor(R.color.sc_night_surface);
        listener=change;
        value=clamp(initial);
        setMinimumWidth((int)dp(48));setMinimumHeight((int)dp(130));
        setFocusable(true);setClickable(true);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    }
    private float clamp(float n){return Math.max(0,Math.min(1,n));}
    private float dp(float f){return f*density;}
    public float getNormalized(){return value;}
    public void setNormalized(float n){value=clamp(n);invalidate();}
    @Override protected void onMeasure(int width,int height){
        int w=resolveSize((int)dp(48),width);
        int h=resolveSize((int)dp(154),height);
        setMeasuredDimension(w,h);
    }
    private int mixWithWhite(int c,float k){
        int r=(c>>16)&255,g=(c>>8)&255,b=c&255;
        return Color.rgb((int)(r+(255-r)*k),(int)(g+(255-g)*k),(int)(b+(255-b)*k));
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float cx=getWidth()/2f,upper=dp(12),lower=getHeight()-dp(14);
        float travel=Math.max(dp(16),lower-upper);
        float y=lower-value*travel;
        pen.setStyle(Paint.Style.FILL);
        // Deep machined-metal slot with a fine bevel and an inset center rail.
        RectF slot=new RectF(cx-dp(6.5f),upper,cx+dp(6.5f),lower);
        pen.setShader(new LinearGradient(slot.left,upper,slot.right,lower,
            new int[]{0xFF0B1021,0xFF1A2A47,0xFF080F20},null,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(slot,dp(5),dp(5),pen);
        pen.setShader(null);
        pen.setStyle(Paint.Style.STROKE);pen.setColor(0xFF2A3C5B);
        pen.setStrokeWidth(dp(.75f));canvas.drawRoundRect(slot,dp(5),dp(5),pen);
        pen.setStyle(Paint.Style.FILL);
        // Precise calibrated markers, not extra controls.
        pen.setStrokeWidth(dp(.65f));pen.setColor(0x556E81A9);
        for(int i=0;i<=4;i++){
            float tick=upper+i*travel/4;
            canvas.drawLine(cx+dp(8),tick,cx+dp(12),tick,pen);
        }
        pen.setColor(0xFF233451);
        canvas.drawRoundRect(cx-dp(1.7f),upper+dp(2),cx+dp(1.7f),lower-dp(2),
            dp(1.7f),dp(1.7f),pen);
        if(y<lower-dp(1)){
            pen.setShader(new LinearGradient(cx-dp(2),y,cx+dp(2),lower,
                new int[]{mixWithWhite(accent,.25f),accent},null,Shader.TileMode.CLAMP));
            canvas.drawRoundRect(cx-dp(2.2f),y,cx+dp(2.2f),lower,dp(2),dp(2),pen);
            pen.setShader(null);
        }
        // Thin, jewel-finish slider thumb: independent finger-sized hit area.
        RectF shadow=new RectF(cx-dp(16),y-dp(5),cx+dp(16),y+dp(9));
        pen.setColor(0xA4000714);canvas.drawRoundRect(shadow,dp(5),dp(5),pen);
        RectF knob=new RectF(cx-dp(16),y-dp(8),cx+dp(16),y+dp(6));
        pen.setShader(new LinearGradient(knob.left,knob.top,knob.right,knob.bottom,
            new int[]{mixWithWhite(accent,.36f),mixWithWhite(accent,.14f),accent},
            new float[]{0,.45f,1},Shader.TileMode.CLAMP));
        canvas.drawRoundRect(knob,dp(5),dp(5),pen);pen.setShader(null);
        pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(dp(.8f));
        pen.setColor(mixWithWhite(accent,.66f));canvas.drawRoundRect(knob,dp(5),dp(5),pen);
        pen.setStyle(Paint.Style.FILL);
        pen.setColor(0x85FFFFFF);
        canvas.drawRoundRect(cx-dp(12),y-dp(6),cx+dp(12),y-dp(4.8f),
            dp(1),dp(1),pen);
        pen.setColor(0xAA111B33);
        canvas.drawRoundRect(cx-dp(5),y-dp(1.1f),cx+dp(5),y+dp(.8f),
            dp(1),dp(1),pen);
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            touching=true;
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
            valueFromY(event.getY(),false);
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE&&touching){valueFromY(event.getY(),false);return true;}
        if(action==MotionEvent.ACTION_UP&&touching){
            valueFromY(event.getY(),true);
            touching=false;
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
            performClick();
            return true;
        }
        if(action==MotionEvent.ACTION_CANCEL){
            touching=false;
            if(listener!=null)listener.onValue(value,true);
            return true;
        }
        return true;
    }
    private void valueFromY(float y,boolean done){
        float maxY=getHeight()-dp(17),minY=dp(16);
        value=clamp((maxY-y)/Math.max(1,maxY-minY));
        invalidate();
        if(listener!=null)listener.onValue(value,done);
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
