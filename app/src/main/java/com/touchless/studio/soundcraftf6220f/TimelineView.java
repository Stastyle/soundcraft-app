package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.Locale;

public class TimelineView extends View {
    public interface Listener {
        void onClip(int id);
        void onSeek(double sec);
        void onMove(int id,double newStart);
        void onTrim(int id,boolean left,double seconds);
        void onScrub(double seconds,boolean commit);
        void onScrubCancel();
    }
    private final Paint paint=new Paint(3);
    private ProjectModel.Track track;
    private boolean ruler;
    private Listener listener;
    private int selected=-1;
    private ProjectModel.Clip grabbed;
    private int dragMode=0;
    private float downX,previewX;
    private boolean dragging=false;
    private boolean trimMode=false;
    public void setTrimMode(boolean enabled){
        if(trimMode==enabled)return;
        trimMode=enabled;
        cancelPendingMove();
        invalidate();
    }
    public boolean isTrimMode(){return trimMode;}
    private final Handler gestureHandler=new Handler(Looper.getMainLooper());
    private Runnable pendingMoveUnlock;
    private int moveHoldMs=AppSettings.DEFAULT_MOVE_HOLD_MS;
    private boolean moveHaptics=true,moveArmed=false,holdCanceled=false,gestureMoved=false;
    private float downY;
    public void setMoveGesture(int delayMillis,boolean hapticFeedback){
        moveHoldMs=Math.max(0,Math.min(4000,delayMillis));
        moveHaptics=hapticFeedback;
        cancelPendingMove();
    }
    public int getMoveHoldMs(){return moveHoldMs;}
    private void cancelPendingMove(){
        if(pendingMoveUnlock!=null){
            gestureHandler.removeCallbacks(pendingMoveUnlock);
            pendingMoveUnlock=null;
        }
    }
    private void armClipMove(){
        cancelPendingMove();
        if(grabbed==null||dragMode!=1)return;
        if(moveHoldMs==0){enableMove();return;}
        final ProjectModel.Clip target=grabbed;
        pendingMoveUnlock=()->{
            pendingMoveUnlock=null;
            if(grabbed==target && dragMode==1 && !holdCanceled && !scrubMode){
                enableMove();
            }
        };
        gestureHandler.postDelayed(pendingMoveUnlock,moveHoldMs);
    }
    private void enableMove(){
        moveArmed=true;
        if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
        if(moveHaptics)performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }
    @Override protected void onDetachedFromWindow(){
        cancelPendingMove();
        super.onDetachedFromWindow();
    }
    private boolean scrubMode=false;
    private double loopA=0,loopB=0;
    private boolean loopEnabled=false;
    public void setLoop(double a,double b,boolean on){loopA=a;loopB=b;loopEnabled=on;invalidate();}
    private double playhead=0;
    private boolean liveRecording=false,liveClipped=false;
    private double liveStart=0,liveLength=0;
    private float[] liveWaveform=new float[0];
    /** Ephemeral recording visualization; the saved clip is created only on Stop. */
    public void setLiveRecording(double start,AudioEngine.RecordingTelemetry.Snapshot snapshot){
        liveRecording=snapshot!=null;
        if(snapshot!=null){
            liveStart=start;liveLength=snapshot.elapsedSeconds();
            liveWaveform=snapshot.waveform;liveClipped=snapshot.clipped();
        }else{liveWaveform=new float[0];liveLength=0;liveClipped=false;}
        invalidate();
    }
    public boolean hasLiveRecording(){return liveRecording;}
    public double liveRecordingEnd(){return liveStart+liveLength;}
    private float pixelsPerSecond;
    private double bpm=120, beatOffset=0;
    private boolean showBeats=true;
    public void setGrid(double value, double phase,boolean enabled){
        bpm=value;beatOffset=phase;showBeats=enabled;invalidate();
    }
    public void setScale(float px){pixelsPerSecond=px;invalidate();}
    private final float density;
    private final int background,grid,foreground,muted,accent,stroke;
    private final int[] palette;
    public TimelineView(Context c,ProjectModel.Track t,float scale,Listener l) {
        super(c);
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        track=t;ruler=t==null;listener=l;pixelsPerSecond=scale;
        density=getResources().getDisplayMetrics().density;
        background=c.getColor(R.color.sc_night_timeline);
        grid=c.getColor(R.color.sc_night_grid);
        foreground=c.getColor(R.color.sc_night_text);
        muted=c.getColor(R.color.sc_night_subtext);
        accent=c.getColor(R.color.sc_night_playhead);
        stroke=c.getColor(R.color.on_surface);
        palette=new int[]{c.getColor(R.color.sc_neon_cyan),c.getColor(R.color.sc_neon_purple),
                c.getColor(R.color.sc_night_drum),c.getColor(R.color.sc_neon_orange),
                c.getColor(R.color.sc_neon_pink),c.getColor(R.color.sc_night_fx)};
        setMinimumHeight(dp(ruler?38:96));
        AppSettings settings=new AppSettings(c);
        setMoveGesture(settings.moveHoldMs(),settings.haptics());
    }
    private int dp(float f){return (int)(density*f+.5f);}
    public void setPosition(double s,int clip){playhead=s;selected=clip;invalidate();}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        paint.setStyle(Paint.Style.FILL);paint.setColor(background);
        c.drawRect(0,0,w,h,paint);
        float rawStep=dp(75)/Math.max(.05f,pixelsPerSecond);
        float decade=(float)Math.pow(10,Math.floor(Math.log10(Math.max(1,rawStep))));
        float gridStep=rawStep/decade>5?10*decade:rawStep/decade>2?5*decade:rawStep/decade>1?2*decade:decade;
        for(float sec=0;sec<w/pixelsPerSecond;sec+=gridStep){
            float x=sec*pixelsPerSecond;
            paint.setColor(grid);paint.setStrokeWidth(dp(1));
            c.drawLine(x,0,x,h,paint);
            if(ruler){
                paint.setColor(muted);paint.setTextSize(dp(12));
                c.drawText(format(sec),x+dp(6),dp(25),paint);
            }
        }
        if(showBeats && bpm>20){
            double beat=60.0/bpm;
            int first=(int)Math.ceil((-beatOffset)/beat);
            int skip=(int)Math.max(1,Math.ceil(dp(12)/(pixelsPerSecond*beat)));
            for(int k=Math.max(first,0);k<200000;k+=skip){
                float x=(float)((beatOffset+k*beat)*pixelsPerSecond);
                if(x>w)break;
                paint.setColor(k%4==0?accent:grid);
                paint.setAlpha(k%4==0?53:17);
                paint.setStrokeWidth(k%4==0?dp(1.3f):dp(.8f));
                c.drawLine(x,0,x,h,paint);
                paint.setAlpha(255);
                if(ruler&&k%4==0&&pixelsPerSecond*beat*4>dp(20)){
                    paint.setTextSize(dp(11));paint.setColor(accent);
                    c.drawText(String.valueOf(k/4+1),x+dp(4),dp(16),paint);
                }
            }
        }
        if(loopB>loopA+.05){
            float xA=(float)(loopA*pixelsPerSecond),xB=(float)(loopB*pixelsPerSecond);
            paint.setColor(accent);paint.setAlpha(loopEnabled?27:13);
            paint.setStyle(Paint.Style.FILL);
            c.drawRect(xA,0,xB,h,paint);paint.setAlpha(255);
            paint.setStrokeWidth(dp(1.4f));
            paint.setColor(getResources().getColor(R.color.sc_neon_cyan,null));
            c.drawLine(xA,0,xA,h,paint);
            paint.setColor(getResources().getColor(R.color.sc_neon_purple,null));
            c.drawLine(xB,0,xB,h,paint);
            if(ruler){
                paint.setTextSize(dp(11));paint.setTypeface(Typeface.DEFAULT_BOLD);
                paint.setColor(getResources().getColor(R.color.sc_neon_cyan,null));
                c.drawText("A",xA+dp(3),dp(12),paint);
                paint.setColor(getResources().getColor(R.color.sc_neon_purple,null));
                c.drawText("B",xB+dp(3),dp(12),paint);
            }
        }
        if(!ruler && track!=null){
            int color=TrackPalette.colorFor(track);
            for(ProjectModel.Clip clip:track.clips){
                float x=(float)(clip.start*pixelsPerSecond);
                float end=(float)(clip.end()*pixelsPerSecond);
                float ww=Math.max(dp(7),end-x);
                if(x>w||end<0)continue;
                RectF box=new RectF(x+dp(2),dp(3),x+ww-dp(2),h-dp(3));
                // Saturated colored glass under the audio waveform.
                paint.setColor((color&0x00FFFFFF)|0x37000000);
                paint.setShader(new LinearGradient(box.left,box.top,box.left,box.bottom,
                    new int[]{(color&0x00FFFFFF)|0x55000000,
                              (color&0x00FFFFFF)|0x21000000},
                    null,Shader.TileMode.CLAMP));
                c.drawRoundRect(box,dp(7),dp(7),paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(clip.id==selected?dp(1.5f):dp(.75f));
                paint.setColor(clip.id==selected?0xFFEEF8FF:color);
                c.drawRoundRect(box,dp(7),dp(7),paint);
                paint.setStyle(Paint.Style.FILL);
                c.save();c.clipRect(box);
                paint.setColor(foreground);paint.setTextSize(dp(9.5f));
                paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
                c.drawText(clip.name,x+dp(5),dp(14),paint);
                if(clip.peaks==null)clip.peaks=AudioEngine.peaks(clip.file);
                long total=Math.max(1,new File(clip.file).length()/2);
                float mid=h*.56f,amp=h*.41f;
                for(float cx=x+dp(3);cx<Math.min(end-dp(3),w);cx+=dp(3.5f)){
                    double local=(cx-x)/pixelsPerSecond;
                    long sf=clip.inFrame+(long)(local*ProjectModel.RATE);
                    int pi=(int)Math.max(0,Math.min(clip.peaks.length-1,sf*clip.peaks.length/total));
                    float level=Math.max(0,clip.peaks[pi]);
                    float top=amp*Math.max(.11f,Math.min(.88f,(float)Math.pow(level,.72f)*.98f));
                    // Separated SOUND BARS, each with a thin luminous core.
                    paint.setStrokeWidth(dp(2.8f));
                    paint.setColor((color&0x00FFFFFF)|0x51000000);
                    c.drawLine(cx,mid-top,cx,mid+top,paint);
                    paint.setStrokeWidth(dp(1.35f));
                    paint.setColor(color);
                    c.drawLine(cx,mid-top,cx,mid+top,paint);
                }
                if(trimMode && clip.id==selected){
                    paint.setColor(accent);
                    c.drawRoundRect(new RectF(x+dp(2),dp(30),x+dp(7),h-dp(13)),dp(2),dp(2),paint);
                    c.drawRoundRect(new RectF(end-dp(7),dp(30),end-dp(2),h-dp(13)),dp(2),dp(2),paint);
                }
                if(clip.fadeIn>0||clip.fadeOut>0){
                    paint.setColor(accent);paint.setStrokeWidth(dp(1.5f));
                    if(clip.fadeIn>0)c.drawLine(x,mid+amp,x+(float)(clip.fadeIn*pixelsPerSecond),mid-amp,paint);
                    if(clip.fadeOut>0)c.drawLine(end-(float)(clip.fadeOut*pixelsPerSecond),mid-amp,end,mid+amp,paint);
                }
                c.restore();
            }
            if(liveRecording){
                float startX=(float)(liveStart*pixelsPerSecond);
                float rightX=(float)((liveStart+liveLength)*pixelsPerSecond);
                if(startX<w && rightX>=0){
                    int alertRed=0xFFFF4E67;
                    int alertLight=0xFFFFA0A9;
                    float left=Math.max(0,startX+dp(2));
                    float right=Math.min(w,Math.max(startX+dp(22),rightX-dp(2)));
                    RectF panel=new RectF(left,dp(3),Math.max(left+dp(6),right),h-dp(3));
                    paint.setStyle(Paint.Style.FILL);
                    paint.setShader(new LinearGradient(left,0,right,h,
                        new int[]{0x8B611924,0x883A0E20,0x8B611924},
                        null,Shader.TileMode.CLAMP));
                    c.drawRoundRect(panel,dp(6),dp(6),paint);
                    paint.setShader(null);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(alertRed);paint.setStrokeWidth(dp(1.6f));
                    c.drawRoundRect(panel,dp(6),dp(6),paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.save();c.clipRect(panel);
                    float mid=h*.56f,amplitude=h*.39f;
                    // Only render columns visible in the scroll viewport, not the
                    // entire take (which can extend for tens of minutes).
                    Rect visible=c.getClipBounds();
                    float first=Math.max(startX+dp(2),visible.left);
                    float last=Math.min(rightX-dp(2),visible.right);
                    float step=Math.max(dp(2.7f),pixelsPerSecond*.015f);
                    for(float center=first;center<=last && liveWaveform.length>0;center+=step){
                        float progress=(center-startX)/Math.max(1f,rightX-startX);
                        int sampleIndex=(int)Math.max(0,Math.min(liveWaveform.length-1,
                            progress*liveWaveform.length));
                        float value=liveWaveform[sampleIndex];
                        float extent=amplitude*Math.max(.035f,Math.min(.98f,
                            (float)Math.pow(value,.69f)*1.07f));
                        paint.setStrokeWidth(dp(2.7f));
                        paint.setColor(0x88FF405C);
                        c.drawLine(center,mid-extent,center,mid+extent,paint);
                        paint.setStrokeWidth(dp(1.45f));
                        paint.setColor(alertLight);
                        c.drawLine(center,mid-extent,center,mid+extent,paint);
                    }
                    paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
                    paint.setTextSize(dp(10));
                    paint.setColor(0xFFFFC4CB);
                    c.drawText("● REC",startX+dp(7),dp(17),paint);
                    if(liveClipped){
                        paint.setColor(0xFFFFE4EA);
                        paint.setTextSize(dp(9));
                        c.drawText("CLIP!",startX+dp(7),dp(29),paint);
                    }
                    c.restore();
                    float tipX=Math.min(w,rightX);
                    paint.setStrokeWidth(dp(2.5f));paint.setColor(alertRed);
                    c.drawLine(tipX,0,tipX,h,paint);
                }
            }
            paint.setColor(grid);paint.setStrokeWidth(dp(1));
            c.drawLine(0,h-dp(1),w,h-dp(1),paint);
        }
        if(moveArmed && grabbed!=null && dragMode==1){
            paint.setColor(accent);paint.setTextSize(dp(11));
            paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            c.drawText("MOVE",Math.max(dp(3),(float)(grabbed.start*pixelsPerSecond)+dp(6)),h-dp(15),paint);
        }
        if(dragging&&grabbed!=null){
            float delta=previewX-downX;
            float marker=dragMode==3?(float)grabbed.end()*pixelsPerSecond+delta:
                (float)grabbed.start*pixelsPerSecond+delta;
            paint.setColor(accent);paint.setStrokeWidth(dp(2));
            c.drawLine(marker,0,marker,h,paint);
        }
        float cursor=(float)(playhead*pixelsPerSecond);
        paint.setColor(accent);paint.setStrokeWidth(dp(2));
        c.drawLine(cursor,0,cursor,h,paint);
        if(ruler){
            Path triangle=new Path();
            triangle.moveTo(cursor-dp(6),0);triangle.lineTo(cursor+dp(6),0);triangle.lineTo(cursor,dp(9));triangle.close();
            c.drawPath(triangle,paint);
        }
    }
    private String format(double sec){
        int s=(int)sec;
        return String.format(Locale.US,"%d:%02d",s/60,s%60);
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        float x=event.getX(),y=event.getY();
        int action=event.getActionMasked();
        if(liveRecording)return true; // Protect the in-progress take from trim/move gestures.
        if(action==MotionEvent.ACTION_DOWN){
            cancelPendingMove();
            grabbed=null;dragMode=0;dragging=false;
            moveArmed=false;holdCanceled=false;gestureMoved=false;
            downX=x;downY=y;previewX=x;
            scrubMode=ruler || Math.abs(x-playhead*pixelsPerSecond)<dp(15);
            if(scrubMode){
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                listener.onScrub(Math.max(0,x/pixelsPerSecond),false);
                return true;
            }
            if(track!=null){
                for(int i=track.clips.size()-1;i>=0;i--){
                    ProjectModel.Clip clip=track.clips.get(i);
                    float from=(float)(clip.start*pixelsPerSecond);
                    float to=(float)(clip.end()*pixelsPerSecond);
                    if(x>=from-dp(4)&&x<=to+dp(4)){
                        grabbed=clip;
                        // Trim handles are disabled unless the scissors tool is enabled,
                        // and only the selected clip can be trimmed.
                        boolean canTrim=trimMode && clip.id==selected;
                        dragMode=canTrim&&Math.abs(x-from)<dp(16)?2:
                            canTrim&&Math.abs(x-to)<dp(16)?3:1;
                        if(dragMode==1){
                            // Unarmed clip-body movement is ordinary timeline scrolling.
                            // Only a stationary long press can claim the gesture.
                            armClipMove();
                        }else if(getParent()!=null){
                            // Explicit scissors mode enables immediate Trim handles.
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        break;
                    }
                }
            }
            return true;
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN){
            cancelPendingMove();
            holdCanceled=true;
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            if(scrubMode){
                listener.onScrub(Math.max(0,x/pixelsPerSecond),false);
                return true;
            }
            if(grabbed!=null){
                float dx=x-downX,dy=y-downY;
                float movement=Math.max(Math.abs(dx),Math.abs(dy));
                if(dragMode==1&&!moveArmed){
                    if(movement>dp(8)){
                        // Cancel the pending move: let parent ScrollView own a swipe.
                        holdCanceled=true;gestureMoved=true;
                        cancelPendingMove();
                    }
                    return true;
                }
                previewX=x;
                dragging=Math.abs(dx)>dp(6);
                invalidate();
            }
            return true;
        }
        if(action==MotionEvent.ACTION_CANCEL){
            if(scrubMode)listener.onScrubCancel();
            cancelPendingMove();
            scrubMode=false;grabbed=null;dragMode=0;dragging=false;moveArmed=false;
            invalidate();
            return true;
        }
        if(action==MotionEvent.ACTION_UP){
            cancelPendingMove();
            if(scrubMode){
                listener.onScrub(Math.max(0,x/pixelsPerSecond),true);
            }else if(grabbed!=null){
                ProjectModel.Clip clip=grabbed;
                if(dragMode==1){
                    if(moveArmed&&dragging){
                        listener.onMove(clip.id,Math.max(0,clip.start+(x-downX)/pixelsPerSecond));
                    }else if(!holdCanceled && !gestureMoved){
                        listener.onClip(clip.id);
                    }else if(moveArmed&&!dragging){
                        listener.onClip(clip.id);
                    }
                    // A swipe before the hold threshold never moves a clip.
                }else if(dragging){
                    double seconds=(x-downX)/pixelsPerSecond;
                    if(dragMode==2)listener.onTrim(clip.id,true,clip.start+seconds);
                    else if(dragMode==3)listener.onTrim(clip.id,false,clip.end()+seconds);
                }else listener.onClip(clip.id);
            }else if(!gestureMoved)listener.onSeek(Math.max(0,x/pixelsPerSecond));
            scrubMode=false;grabbed=null;dragMode=0;dragging=false;moveArmed=false;
            invalidate();performClick();return true;
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
