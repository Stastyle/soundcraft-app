package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Locale;

/** True output-level display. RMS bar and narrow peak-hold marker, in dBFS (not Hz). */
public final class DbMeterView extends View {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float scale;
    private final int accent;
    private final boolean master;
    private float rmsDb=-80f,peakDb=-80f;
    private boolean clipping=false;
    public DbMeterView(Context context,int color,boolean isMaster){
        super(context);
        accent=color;master=isMaster;
        scale=getResources().getDisplayMetrics().density;
        setContentDescription(master?"MASTER dBFS output meter":"Track dBFS output meter");
    }
    private float dp(float n){return n*scale;}
    private float position(float value,float top,float bottom){
        float bounded=Math.max(-60f,Math.min(0f,value));
        return bottom-(bounded+60f)/60f*(bottom-top);
    }
    public void update(AudioEngine.MeterLevel level,boolean active,boolean clip){
        if(!active||level==null){
            rmsDb=-80f;peakDb=-80f;clipping=false;
        }else{
            float newRms=level.rmsDb(),newPeak=level.peakDb();
            if(Float.isNaN(newRms))newRms=-80f;
            if(Float.isNaN(newPeak))newPeak=-80f;
            // Fast attack / gentle visual release; data is still measured PCM dBFS.
            rmsDb=newRms>rmsDb?newRms:Math.max(newRms,rmsDb-3.2f);
            peakDb=newPeak>peakDb?newPeak:Math.max(newPeak,peakDb-1.4f);
            clipping=clip;
        }
        invalidate();
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float width=getWidth(),height=getHeight();
        if(width<dp(8)||height<dp(28))return;
        float left=master?dp(8):dp(4);
        float right=width-dp(4);
        float top=dp(8),bottom=height-dp(24);
        if(right-left<dp(5))left=dp(1);
        RectF well=new RectF(left,top,right,bottom);
        pen.setStyle(Paint.Style.FILL);
        pen.setShader(new LinearGradient(left,top,right,bottom,
            new int[]{0xFF071020,0xFF101F38,0xFF071020},null,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(well,dp(3),dp(3),pen);
        pen.setShader(null);
        pen.setStyle(Paint.Style.STROKE);
        pen.setColor(0xFF304362);
        pen.setStrokeWidth(dp(.65f));
        canvas.drawRoundRect(well,dp(3),dp(3),pen);
        pen.setStyle(Paint.Style.FILL);
        float segment=dp(2.9f),gap=dp(1.45f);
        float space=segment+gap;
        float activeY=position(rmsDb,top,bottom);
        // LED VU ladder, actual signal only. Dark segments are inactive calibration marks.
        for(float y=bottom-dp(1);y-segment>top+dp(1);y-=space){
            float yTop=y-segment;
            boolean lit=yTop>=activeY && rmsDb>-60f;
            float dbAtSegment=-60f+(bottom-(yTop+y)/2f)/(bottom-top)*60f;
            if(lit){
                if(dbAtSegment>-6f)pen.setColor(0xFFFF598B);
                else if(dbAtSegment>-14f)pen.setColor(0xFFFFCD55);
                else pen.setColor(0xFF3EECAD);
            }else pen.setColor(0xFF20314B);
            canvas.drawRoundRect(left+dp(1.3f),yTop,right-dp(1.3f),y,
                dp(.9f),dp(.9f),pen);
            if(lit){
                pen.setColor(0x44FFFFFF);
                canvas.drawLine(left+dp(1.5f),yTop+dp(.45f),
                    right-dp(1.5f),yTop+dp(.45f),pen);
            }
        }
        if(peakDb>-60f){
            float py=position(peakDb,top,bottom);
            pen.setColor(clipping?0xFFFF5074:0xFFEDF7FF);
            canvas.drawRoundRect(left,py-dp(1),right,py+dp(1),dp(.8f),dp(.8f),pen);
        }
        if(clipping){
            pen.setColor(0xFFFF476D);
            canvas.drawRoundRect(left,top-dp(3),right,top,dp(1),dp(1),pen);
        }
        if(master){
            pen.setColor(0xFF9AAECA);pen.setTextSize(dp(7.5f));
            for(int dB:new int[]{0,-12,-36,-60}){
                float y=position(dB,top,bottom);
                canvas.drawText(dB==0?"0":String.valueOf(dB),dp(1),y+dp(2.6f),pen);
            }
        }
        String label=rmsDb<=-60f?"−∞":String.format(Locale.US,"%.0f",rmsDb);
        pen.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        pen.setColor(clipping?0xFFFF5D81:0xFFE6F2FF);
        pen.setTextSize(dp(9));
        float center=(left+right)/2;
        canvas.drawText(label,center-pen.measureText(label)/2,height-dp(6),pen);
    }
    public float displayedDb(){return rmsDb;}
}
