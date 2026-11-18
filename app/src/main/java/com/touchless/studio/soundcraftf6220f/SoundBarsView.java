package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/**
 * Compact sound bars with real peak-driven levels when attached to a track.
 * The header variant is a static designed audio logo, not a claimed live meter.
 */
public final class SoundBarsView extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final ProjectModel.Track track;
    private final int color;
    private float level=.55f;
    private boolean active=false;
    public SoundBarsView(Context context,ProjectModel.Track forTrack,int tint){
        super(context);
        density=getResources().getDisplayMetrics().density;
        track=forTrack;
        color=tint;
        setContentDescription(forTrack==null?"SoundCraft audio logo":forTrack.name+" audio level bars");
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }
    public void setPosition(double seconds,boolean playing){
        active=playing;
        if(track==null){
            level=playing?.88f:.66f;invalidate();return;
        }
        float peak=0;
        if(!track.mute){
            for(ProjectModel.Clip c:track.clips){
                if(c.peaks==null||c.peaks.length==0)continue;
                if(playing){
                    if(seconds<c.start||seconds>=c.end())continue;
                    double relative=(seconds-c.start)/Math.max(.0001,c.length());
                    int index=(int)Math.min(c.peaks.length-1,Math.max(0,
                        Math.floor(relative*c.peaks.length)));
                    peak=Math.max(peak,c.peaks[index]);
                }else{
                    float sum=0;
                    for(int i=0;i<c.peaks.length;i+=8)sum+=c.peaks[i];
                    float average=sum/(float)Math.ceil(c.peaks.length/8.0);
                    peak=Math.max(peak,average*.85f);
                }
            }
        }
        level=Math.min(1,Math.max(0,peak*track.volume*1.8f));
        invalidate();
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        final int bars=track==null?9:9;
        float width=getWidth(),height=getHeight();
        if(width<4||height<4)return;
        float gap=density*1.7f;
        float slot=width/bars;
        float barWidth=Math.max(density*1.8f,Math.min(density*3.7f,slot-gap));
        float baseline=height-density*3;
        float maxHeight=Math.max(density*5,height-density*6);
        for(int i=0;i<bars;i++){
            float oscillation=(float)Math.abs(Math.sin(i*1.73+1.2)*Math.cos(i*.79+.6));
            float shaped=.19f+.81f*oscillation;
            float peakLevel=track==null?(.38f+.55f*shaped):
                Math.max(.05f,level*(.32f+.68f*shaped));
            float h=Math.max(density*2,Math.min(maxHeight,maxHeight*peakLevel));
            float cx=(i+.5f)*slot;
            p.setColor(color);p.setAlpha(track!=null&&level<.04f?75:215);
            p.setStyle(Paint.Style.FILL);
            p.setShadowLayer(density*3,0,0,(color&0x00FFFFFF)|0x78000000);
            c.drawRoundRect(cx-barWidth/2,baseline-h,cx+barWidth/2,baseline,
                barWidth/2,barWidth/2,p);
            p.clearShadowLayer();
        }
        p.setAlpha(255);
    }
}