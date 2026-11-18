package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/**
 * A flowing, hand-drawn-style sound wave logo, not equalizer columns.
 * Transparent background, neon cyan signal and a subtle violet echo.
 */
public final class WaveformLogoView extends View {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    public WaveformLogoView(Context context){
        super(context);
        density=getResources().getDisplayMetrics().density;
        setContentDescription("SoundCraft audio logo");
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }
    private float d(float n){return n*density;}
    private Path wave(float left,float right,float middle,float amplitude,float phase){
        Path path=new Path();
        for(int i=0;i<=160;i++){
            float t=i/160f;
            // Short high-energy passage with clearly legible rounded waveform lobes.
            float envelope=.14f+.86f*(float)Math.exp(-Math.pow((t-.48f)/.30f,2));
            float harmonics=(float)(Math.sin(t*Math.PI*13.3f+phase)*.78f
                +Math.sin(t*Math.PI*27.2f+phase*.6f)*.22f);
            float y=middle-amplitude*envelope*harmonics;
            float x=left+(right-left)*t;
            if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
        }
        return path;
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float w=getWidth(),h=getHeight();
        if(w<d(8)||h<d(8))return;
        float l=d(2),r=w-d(2),cy=h*.5f,amp=Math.min(h*.43f,(r-l)*.28f);
        // Faint center pulse trace gives the icon a sound-monitor identity.
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeWidth(d(.75f));
        pen.setColor(0x6548C8FF);
        canvas.drawLine(l,cy,r,cy,pen);
        Path echo=wave(l,r,cy,amp*.58f,.8f);
        pen.setColor(0x884F89F6);
        pen.setStrokeWidth(d(1.2f));
        canvas.drawPath(echo,pen);
        Path main=wave(l,r,cy,amp,0f);
        pen.setStrokeWidth(d(5.2f));
        pen.setColor(0x4300EFFF);
        pen.setShadowLayer(d(3),0,0,0xAA00E8FF);
        canvas.drawPath(main,pen);
        pen.clearShadowLayer();
        pen.setShader(new LinearGradient(l,cy,r,cy,
                new int[]{0xFF42FBFF,0xFF04DFFF,0xFF9FFAFF},
                new float[]{0,.65f,1},Shader.TileMode.CLAMP));
        pen.setStrokeWidth(d(2.35f));
        canvas.drawPath(main,pen);
        pen.setShader(null);
        pen.setColor(0xC8EDFFFF);pen.setStrokeWidth(d(.7f));
        canvas.drawPath(main,pen);
    }
}