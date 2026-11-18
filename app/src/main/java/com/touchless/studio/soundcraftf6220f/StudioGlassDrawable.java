package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/**
 * Premium dark workstation treatment: three-layer graphite glass, controlled color bloom,
 * 1dp beveled light edge and subtle inner highlight. Pure rendering - no changes to UI events.
 */
public final class StudioGlassDrawable extends Drawable {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density,radius;
    private final int accent;
    private final boolean selected,solid;
    private int alpha=255;

    public StudioGlassDrawable(Context c,float radiusDp,int accentColor,boolean isSelected,boolean fillAccent){
        density=c.getResources().getDisplayMetrics().density;
        radius=radiusDp*density;
        accent=accentColor;
        selected=isSelected;
        solid=fillAccent;
    }
    private float dp(float n){return n*density;}
    private int tinted(int color,int a){return (color&0x00FFFFFF)|((a*alpha/255)<<24);}
    private static int blend(int from,int to,float fraction){
        int ar=(from>>>16)&255,ag=(from>>>8)&255,ab=from&255;
        int br=(to>>>16)&255,bg=(to>>>8)&255,bb=to&255;
        float k=Math.max(0,Math.min(1,fraction));
        return Color.rgb(Math.round(ar+(br-ar)*k),
                         Math.round(ag+(bg-ag)*k),
                         Math.round(ab+(bb-ab)*k));
    }
    @Override public void draw(Canvas canvas){
        android.graphics.Rect bb=getBounds();
        if(bb.width()<2||bb.height()<2)return;
        float l=bb.left+dp(.6f),t=bb.top+dp(.6f),r=bb.right-dp(.6f),b=bb.bottom-dp(.6f);
        RectF box=new RectF(l,t,r,b);
        float rad=Math.min(radius,Math.min(box.width(),box.height())*.48f);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(alpha);
        if(solid){
            int first=blend(accent,0xFFFFFFFF,.18f);
            int middle=blend(accent,0xFF6655EF,.32f);
            int last=blend(accent,0xFF10173C,.36f);
            p.setShader(new LinearGradient(l,t,r,b,new int[]{first,middle,last},
                new float[]{0,.47f,1},Shader.TileMode.CLAMP));
        }else{
            p.setShader(new LinearGradient(l,t,r,b,
                selected?new int[]{0xFF383A43,0xFF292B33,0xFF1E2027}:
                    new int[]{0xFF292B33,0xFF202229,0xFF171920},
                new float[]{0,.45f,1},Shader.TileMode.CLAMP));
        }
        canvas.drawRoundRect(box,rad,rad,p);
        p.setShader(null);
        canvas.save();
        Path clip=new Path();clip.addRoundRect(box,rad,rad,Path.Direction.CW);
        canvas.clipPath(clip);
        if(!solid){
            p.setShader(new RadialGradient(l+box.width()*.22f,t-box.height()*.12f,
                Math.max(dp(35),box.width()*.85f),
                new int[]{tinted(accent,selected?43:6),tinted(accent,3),tinted(accent,0)},
                new float[]{0,.48f,1},Shader.TileMode.CLAMP));
            canvas.drawRect(box,p);p.setShader(null);
        }
        // Fine glass reflection, deliberately limited to the upper quarter.
        p.setShader(new LinearGradient(l,t,l,t+Math.max(dp(16),box.height()*.4f),
            new int[]{0x15FFFFFF,0x06FFFFFF,0x00FFFFFF},null,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(box,rad,rad,p);
        p.setShader(null);
        canvas.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(selected?1.1f:.8f));
        p.setColor(solid?tinted(0xFFF4FDFF,200):
            selected?tinted(accent,200):0xFF454952);
        canvas.drawRoundRect(box,rad,rad,p);
        // Crisp interior specular highlight along the top edge.
        p.setStrokeWidth(dp(.62f));
        p.setColor(selected?tinted(accent,115):0x558C909A);
        Path sheen=new Path();
        sheen.moveTo(l+rad*.66f,t+dp(1.1f));
        sheen.lineTo(r-rad*.66f,t+dp(1.1f));
        canvas.drawPath(sheen,p);
        p.setStyle(Paint.Style.FILL);
        p.setAlpha(255);
    }
    @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
    @Override public void setColorFilter(android.graphics.ColorFilter filter){p.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
}