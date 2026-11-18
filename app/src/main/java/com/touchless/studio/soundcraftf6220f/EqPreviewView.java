package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.view.View;

public class EqPreviewView extends View {
    private final Paint pen=new Paint(3);
    private final float density;
    private final int grid,purple,foreground;
    private ProjectModel.Track track;
    public EqPreviewView(Context context, ProjectModel.Track t){
        super(context);track=t;
        density=getResources().getDisplayMetrics().density;
        grid=context.getColor(R.color.sc_night_line);
        purple=TrackPalette.colorFor(t);
        foreground=context.getColor(R.color.sc_night_subtext);
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
        setContentDescription("10-band EQ preview");
    }
    private float d(float dp){return dp*density;}
    private int lighter(int color,float amount){
        return Color.rgb((int)(Color.red(color)+(255-Color.red(color))*amount),
            (int)(Color.green(color)+(255-Color.green(color))*amount),
            (int)(Color.blue(color)+(255-Color.blue(color))*amount));
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float left=d(20),right=getWidth()-d(6),top=d(10),bottom=getHeight()-d(24);
        if(right<=left||bottom<=top)return;
        float center=(top+bottom)/2f;
        pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(d(.7f));
        pen.setColor(grid);pen.setAlpha(130);
        for(int i=0;i<5;i++){
            float y=top+(bottom-top)*i/4f;
            canvas.drawLine(left,y,right,y,pen);
        }
        pen.setAlpha(255);pen.setStyle(Paint.Style.FILL);
        pen.setTextSize(d(8));pen.setColor(foreground);pen.setTypeface(Typeface.DEFAULT);
        canvas.drawText("+12",d(1),top+d(5),pen);
        canvas.drawText("0",d(9),center+d(3),pen);
        canvas.drawText("-12",d(1),bottom+d(4),pen);
        String[] labels={"31","62","125","250","500","1k","2k","4k","8k","16k"};
        Path path=new Path();
        float[] x=new float[10],y=new float[10];
        for(int i=0;i<10;i++){
            x[i]=left+(right-left)*(i+.2f)/9.4f;
            float value=track==null?0:track.eq[i];
            y[i]=center-(value/12f)*(center-top);
        }
        path.moveTo(x[0],y[0]);
        for(int i=1;i<10;i++){
            float half=(x[i]+x[i-1])/2f;
            path.cubicTo(half,y[i-1],half,y[i],x[i],y[i]);
        }
        Path area=new Path(path);
        area.lineTo(x[9],bottom);area.lineTo(x[0],bottom);area.close();
        pen.setStyle(Paint.Style.FILL);
        pen.setShader(new LinearGradient(0,top,0,bottom,
            new int[]{(purple&0x00FFFFFF)|0x66000000,(purple&0x00FFFFFF)|0x33000000,(purple&0x00FFFFFF)|0x04000000},
            new float[]{0,.42f,1},Shader.TileMode.CLAMP));
        canvas.drawPath(area,pen);pen.setShader(null);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(d(6.5f));
        pen.setColor((purple&0x00FFFFFF)|0x66000000);
        pen.setShadowLayer(d(6),0,0,(purple&0x00FFFFFF)|0x88000000);
        canvas.drawPath(path,pen);pen.clearShadowLayer();
        pen.setStrokeWidth(d(2.25f));
        pen.setShader(new LinearGradient(left,center,right,center,
            new int[]{purple,lighter(purple,.33f),purple},
            new float[]{0,.48f,1},Shader.TileMode.CLAMP));
        canvas.drawPath(path,pen);
        pen.setShader(null);pen.setStyle(Paint.Style.FILL);
        for(int i=0;i<10;i++){
            int halo=i<4?purple:i<7?lighter(purple,.25f):purple;
            pen.setColor((halo&0x00FFFFFF)|0x66000000);
            canvas.drawCircle(x[i],y[i],d(5.3f),pen);
            pen.setColor(halo);canvas.drawCircle(x[i],y[i],d(3.4f),pen);
            pen.setColor(0xFFF8F9FF);canvas.drawCircle(x[i],y[i],d(1.75f),pen);
            pen.setColor(foreground);pen.setTextSize(d(7));
            float tw=pen.measureText(labels[i]);
            canvas.drawText(labels[i],x[i]-tw/2,bottom+d(14),pen);
        }
    }
}