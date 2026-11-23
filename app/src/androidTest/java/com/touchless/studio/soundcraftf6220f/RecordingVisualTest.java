package com.touchless.studio.soundcraftf6220f;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import static org.junit.Assert.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/** Real PCM metering, continuously growing waveform and UI recording cue regression. */
public final class RecordingVisualTest {
    private static View find(View root,String description){
        if(root==null)return null;
        if(root.getContentDescription()!=null &&
                description.contentEquals(root.getContentDescription()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=find(group.getChildAt(i),description);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private static void set(Object source,String name,Object value)throws Exception{
        Field field=source.getClass().getDeclaredField(name);
        field.setAccessible(true);field.set(source,value);
    }
    private static Object get(Object source,String name)throws Exception{
        Field field=source.getClass().getDeclaredField(name);
        field.setAccessible(true);return field.get(source);
    }
    private static void onUi(Activity activity,Runnable action)throws Exception{
        AtomicReference<Throwable> problem=new AtomicReference<>();
        activity.runOnUiThread(()->{
            try{action.run();}catch(Throwable error){problem.set(error);}
        });
        StudioTest.waitFor(()->problem.get()!=null||activity.getWindow()!=null,400);
        // Stage an explicit barrier on the main thread (without touching the microphone).
        final boolean[] finished={false};
        activity.runOnUiThread(()->finished[0]=true);
        StudioTest.waitFor(()->finished[0],1200);
        if(problem.get()!=null)throw new AssertionError(problem.get());
    }
    @Test public void meteringUsesRealPcmRmsAndPeakDbfs(){
        AudioEngine.RecordingTelemetry telemetry=new AudioEngine.RecordingTelemetry();
        short[] samples=new short[2048];
        Arrays.fill(samples,(short)8192);
        telemetry.accept(samples,2048);
        AudioEngine.RecordingTelemetry.Snapshot capture=telemetry.snapshot();
        assertEquals(2048,capture.frames);
        assertEquals(2048.0/ProjectModel.RATE,capture.elapsedSeconds(),1e-7);
        assertEquals(-12.04f,capture.rmsDb(),.12f);
        assertEquals(-12.04f,capture.peakDb(),.12f);
        assertFalse(capture.clipped());
        assertEquals(2,capture.waveform.length);
        assertTrue(capture.waveform[0]>.24f);
        samples[0]=(short)32767;
        samples[1]=(short)-32768;
        telemetry.accept(samples,2048);
        AudioEngine.RecordingTelemetry.Snapshot overloaded=telemetry.snapshot();
        assertTrue(overloaded.clipped());
        assertEquals(2,overloaded.clippedSamples);
        assertTrue(overloaded.peakDb()>-.03f);
        assertEquals(4096,overloaded.frames);
        assertEquals(4,overloaded.waveform.length);
        assertEquals(0f,overloaded.highestPeak-1f,0.001f);
    }
    @Test public void waveformGrowsAndIsNonPersistentUntilStopped()throws Exception{
        AudioEngine.RecordingTelemetry telemetry=new AudioEngine.RecordingTelemetry();
        ProjectModel.Track track=new ProjectModel.Track(42,"Vocal");
        TimelineView view=new TimelineView(StudioTest.context(),track,120f,null);
        assertFalse(view.hasLiveRecording());
        short[] pcm=new short[2048];
        for(int i=0;i<pcm.length;i++)pcm[i]=(short)(Math.sin(i*.19)*12000);
        for(int i=0;i<24;i++)telemetry.accept(pcm,pcm.length);
        AudioEngine.RecordingTelemetry.Snapshot first=telemetry.snapshot();
        view.setLiveRecording(3.25,first);
        assertTrue(view.hasLiveRecording());
        double firstEnd=view.liveRecordingEnd();
        assertEquals(3.25+24.0*2048/ProjectModel.RATE,firstEnd,.0001);
        for(int i=0;i<24;i++)telemetry.accept(pcm,pcm.length);
        view.setLiveRecording(3.25,telemetry.snapshot());
        assertTrue(view.liveRecordingEnd()>firstEnd);
        assertTrue("Live take is not added to saved tracks prematurely",track.clips.isEmpty());
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(130,View.MeasureSpec.EXACTLY));
        view.layout(0,0,720,130);
        Bitmap bmp=Bitmap.createBitmap(720,130,Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bmp));
        assertNotNull(bmp);
        view.setLiveRecording(3.25,null);
        assertFalse(view.hasLiveRecording());
        assertEquals(0,track.clips.size());
        bmp.recycle();
    }
    @Test public void waveformTelemetryHasBoundedMemoryOnLongTake(){
        AudioEngine.RecordingTelemetry telemetry=new AudioEngine.RecordingTelemetry();
        short[] samples=new short[2048];
        Arrays.fill(samples,(short)9300);
        for(int i=0;i<4200;i++)telemetry.accept(samples,samples.length);
        AudioEngine.RecordingTelemetry.Snapshot state=telemetry.snapshot();
        assertEquals(4200L*2048,state.frames);
        assertTrue(state.waveform.length<=8192);
        assertTrue(state.waveform.length>=4000);
        assertFalse(state.clipped());
    }
    @Test public void recordingControlsShowMeasuredLevelsAndLiveTimeline()throws Exception{
        MainActivity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        assertNotNull(find(root,"Record to selected track"));
        View strip=find(root,"Live microphone recording and input dBFS meter");
        assertNotNull("Recording strip must be prepared in editor",strip);
        assertFalse("Input strip must be hidden while not recording",strip.isShown());
        assertNotNull(find(root,"Recording input vertical dBFS meter"));
        ProjectModel project=(ProjectModel)get(activity,"project");
        assertFalse(project.tracks.isEmpty());
        int id=project.tracks.get(0).id;
        AudioEngine.RecordingTelemetry telemetry=new AudioEngine.RecordingTelemetry();
        short[] fake=new short[2048];
        Arrays.fill(fake,(short)16384);
        telemetry.accept(fake,fake.length);
        AudioEngine.RecordingTelemetry.Snapshot sample=telemetry.snapshot();
        set(activity,"recordTrackId",id);
        set(activity,"recordStart",2.0);
        set(activity,"recording",true);
        Method refresh=MainActivity.class.getDeclaredMethod("updateTransportIcons");
        refresh.setAccessible(true);
        Method display=MainActivity.class.getDeclaredMethod("updateLiveRecording",
            AudioEngine.RecordingTelemetry.Snapshot.class);
        display.setAccessible(true);
        onUi(activity,()->{
            try{refresh.invoke(activity);display.invoke(activity,sample);}
            catch(Exception error){throw new RuntimeException(error);}
        });
        assertTrue("REC strip should appear while active",strip.isShown());
        assertNotNull(find(root,"Stop recording"));
        assertTrue(find(root,"Recording in progress").isShown());
        assertNotNull(find(root,"Recording input RMS and peak dBFS"));
        assertNotNull(find(root,"No input clipping"));
        assertTrue("Waveform view must be armed with live recording",
            findLiveWaveform(root));
        set(activity,"recording",false);
        onUi(activity,()->{
            try{refresh.invoke(activity);}catch(Exception error){throw new RuntimeException(error);}
        });
        assertFalse(strip.isShown());
        StudioTest.finish(activity);
    }
    private static boolean findLiveWaveform(View view){
        if(view instanceof TimelineView && ((TimelineView)view).hasLiveRecording())return true;
        if(view instanceof ViewGroup){
            ViewGroup g=(ViewGroup)view;
            for(int i=0;i<g.getChildCount();i++)if(findLiveWaveform(g.getChildAt(i)))return true;
        }
        return false;
    }
}