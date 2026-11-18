package com.touchless.studio.soundcraftf6220f;

import org.junit.Test;
import static org.junit.Assert.*;
import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import java.io.*;
import java.util.Locale;

public class AudioProjectTest {
    private File metronome(double seconds,double bpm)throws Exception{
        File f=File.createTempFile("click_test_",".pcm",StudioTest.context().getCacheDir());
        int frames=(int)Math.round(seconds*ProjectModel.RATE);
        int period=(int)Math.round(ProjectModel.RATE*60.0/bpm);
        try(BufferedOutputStream out=new BufferedOutputStream(new FileOutputStream(f))){
            for(int i=0;i<frames;i++){
                int t=i%period;
                double decay=t<2200?Math.exp(-t/220.0):0;
                short sample=(short)Math.round(22000*decay*Math.sin(2*Math.PI*t*750/ProjectModel.RATE));
                out.write(sample&255);out.write(sample>>8&255);
            }
        }
        return f;
    }
    @Test public void splitAndSnapAreConsistent(){
        ProjectModel p=new ProjectModel();
        ProjectModel.Track t=p.addTrack();
        p.bpm=120;p.beatOffset=.1;p.snap=true;
        assertEquals(1.1,p.snapTime(1.04),.0001);
        ProjectModel.Clip c=p.addClip(t,"/fake/file","Intro",441000,1.1);
        assertTrue(p.split(c,3.1));
        assertEquals(2,t.clips.size());
        ProjectModel.Clip b=t.clips.get(1);
        assertEquals(3.1,b.start,.0001);
        assertEquals(c.outFrame,b.inFrame);
        assertEquals(11.1,b.end(),.001);
    }
    @Test public void undoRedoRecoverSplitAndPersistAcrossRestart()throws Exception{
        File testDir=new File(StudioTest.context().getCacheDir(),"soundcraft_history_test");
        if(!testDir.exists())assertTrue(testDir.mkdirs());
        android.content.Context isolated=new android.content.ContextWrapper(StudioTest.context()){
            @Override public File getFilesDir(){return testDir;}
        };
        File existing=metronome(4,120);
        try{
            new File(testDir,"soundcraft_history.json").delete();
            ProjectModel p=new ProjectModel();
            ProjectModel.Track t=p.addTrack();
            ProjectModel.Clip clip=p.addClip(t,existing.getAbsolutePath(),"Guitar",existing.length()/2,0);
            ProjectHistory history=new ProjectHistory(isolated,p);
            assertFalse(history.canUndo());
            assertTrue(p.split(clip,2));
            history.committed(p);
            assertTrue(history.canUndo());
            assertFalse(history.canRedo());
            ProjectModel original=history.undo();
            assertEquals("Split must undo to one clip",1,original.tracks.get(0).clips.size());
            assertTrue(history.canRedo());
            ProjectHistory restoredHistory=new ProjectHistory(isolated,original);
            assertTrue("Undo history must survive reload",restoredHistory.canRedo());
            ProjectModel redone=restoredHistory.redo();
            assertEquals(2,redone.tracks.get(0).clips.size());
            assertEquals(2.,redone.tracks.get(0).clips.get(1).start,.0001);
        }finally{
            existing.delete();
            new File(testDir,"soundcraft_history.json").delete();
        }
    }
    @Test public void olderAdjacentSplitCanBeRejoined()throws Exception{
        ProjectModel p=new ProjectModel();
        ProjectModel.Track t=p.addTrack();
        ProjectModel.Clip c=p.addClip(t,"/tmp/example.raw","Guitar",441000,0);
        assertTrue(p.split(c,5));
        assertEquals(2,t.clips.size());
        assertTrue("Rejoin should recover an old accidental split",p.rejoinSplit(t.clips.get(1)));
        assertEquals(1,t.clips.size());
        assertEquals(10.,t.clips.get(0).end(),.001);
    }
    @Test public void metronomeDetectionEstimates120Bpm()throws Exception {
        File f=metronome(8,120);
        try {
            ProjectModel p=new ProjectModel();ProjectModel.Track t=p.addTrack();
            ProjectModel.Clip c=p.addClip(t,f.getAbsolutePath(),"Click",f.length()/2,0);
            BeatDetector.Result result=BeatDetector.detect(c);
            assertTrue("BPM "+result.bpm,Math.abs(result.bpm-120)<3 || Math.abs(result.bpm-60)<3);
            assertTrue(result.confidence>.07);
        }finally{f.delete();}
    }
    @Test public void multitrackRendersWavAndAiff()throws Exception{
        File f=metronome(2,120);
        try{
            ProjectModel p=new ProjectModel();
            ProjectModel.Track a=p.addTrack(),b=p.addTrack();
            a.volume=.7f;b.volume=.2f;
            a.eq[4]=3.5f;b.eq[3]=-2f;
            p.addClip(a,f.getAbsolutePath(),"Drum",f.length()/2,0);
            ProjectModel.Clip other=p.addClip(b,f.getAbsolutePath(),"Backing",f.length()/2,.25);
            other.fadeIn=.1;other.fadeOut=.3;
            File wav=AudioEngine.export(StudioTest.context(),p,"WAV");
            File aiff=AudioEngine.export(StudioTest.context(),p,"AIFF");
            assertTrue(wav.isFile()&&wav.length()>40000);
            assertTrue(aiff.isFile()&&aiff.length()>40000);
            try(RandomAccessFile input=new RandomAccessFile(wav,"r")){
                byte[] sign=new byte[4];input.readFully(sign);
                assertEquals("RIFF",new String(sign,"US-ASCII"));
            }
            wav.delete();aiff.delete();
        }finally{f.delete();}
    }
    @Test public void compressedM4AEncodes()throws Exception{
        File f=metronome(1.2,120);
        try{
            ProjectModel p=new ProjectModel();ProjectModel.Track t=p.addTrack();
            p.addClip(t,f.getAbsolutePath(),"Drum",f.length()/2,0);
            File result=AudioEngine.export(StudioTest.context(),p,"M4A");
            assertTrue(result.exists());
            assertTrue(result.length()>1024);
            result.delete();
        }finally{f.delete();}
    }
    @Test public void soloAndMuteControlMixedAudio()throws Exception {
        File f=metronome(2,120);
        try{
            ProjectModel p=new ProjectModel();
            ProjectModel.Track lead=p.addTrack(),backing=p.addTrack();
            lead.volume=1;backing.volume=.25f;
            p.addClip(lead,f.getAbsolutePath(),"Lead",f.length()/2,0);
            p.addClip(backing,f.getAbsolutePath(),"Backing",f.length()/2,0);
            lead.solo=true;backing.solo=false;
            int soloEnergy=0;
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(p)){
                for(byte b:render.render(0,2048))soloEnergy+=Math.abs((int)b);
            }
            assertTrue(soloEnergy>100);
            lead.mute=true;
            int mutedEnergy=0;
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(p)){
                for(byte b:render.render(0,2048))mutedEnergy+=Math.abs((int)b);
            }
            assertEquals("A soloed but muted track must not render",0,mutedEnergy);
            lead.solo=false;backing.solo=true;lead.mute=false;
            int backingEnergy=0;
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(p)){
                for(byte b:render.render(0,2048))backingEnergy+=Math.abs((int)b);
            }
            assertTrue(backingEnergy>0&&backingEnergy<soloEnergy);
        }finally{f.delete();}
    }
    private static View byDescription(View root,String description){
        if(root==null)return null;
        CharSequence desc=root.getContentDescription();
        if(desc!=null&&description.equals(desc.toString()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View v=byDescription(group.getChildAt(i),description);
                if(v!=null)return v;
            }
        }
        return null;
    }
    private static boolean insideScroll(View target){
        android.view.ViewParent parent=target.getParent();
        while(parent!=null){
            if(parent instanceof android.widget.ScrollView)return true;
            parent=parent.getParent();
        }
        return false;
    }
    @Test public void uiShowsCompactTransportAndTrackControls()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        assertNotNull(byDescription(activity.getWindow().getDecorView(),"Timeline editor"));
        View root=activity.getWindow().getDecorView();
        View play=byDescription(root,"Play project");
        assertNotNull(play);
        assertFalse("Transport must be fixed outside scrolling content",insideScroll(play));
        assertNotNull(byDescription(root,"Undo last edit"));
        assertNotNull(byDescription(root,"Redo last edit"));
        assertNull("Import moved to hamburger menu",byDescription(root,"Import audio file"));
        assertNotNull(byDescription(root,"Record to selected track"));
        assertNotNull(byDescription(root,"SoundCraft menu"));
        assertNotNull(byDescription(root,"Mute Track 1"));
        assertNotNull(byDescription(root,"Solo Track 1"));
        assertNotNull(byDescription(root,"Toggle mixer"));
        View tempo=byDescription(root,"Edit project tempo");
        assertNotNull("BPM and time signature must be beside project name",tempo);
        assertFalse("BPM must be in fixed project header",insideScroll(tempo));
        assertNull("No BPM toolbar inside editor",byDescription(root,"Detect tempo from selected clip"));
        StudioTest.finish(activity);
    }
    @Test public void mixerAndEqSwitchFullWidthWithoutPopup()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        assertNull("EDITOR shortcut has been removed",byDescription(root,"Toggle clip inspector"));
        View mixer=byDescription(root,"Toggle mixer");
        View eq=byDescription(root,"Open selected track equalizer");
        assertNotNull(mixer);assertNotNull(eq);
        assertTrue("Mixer selected by default",mixer.isSelected());
        View fader=byDescription(root,"Track 1 mini volume vertical fader");
        assertNotNull("Each track needs a separate gain fader",fader);
        assertTrue(fader instanceof VerticalFader);
        assertNotNull("Each track needs measured dBFS",byDescription(root,"Track 1 dBFS output meter"));
        assertNotNull("Mixer must have MASTER output dB meter",
            byDescription(root,"MASTER dBFS output meter"));
        assertNull("No EQ editor while mixer active",byDescription(root,"31 Hz EQ vertical fader"));
        StudioTest.click(eq);
        assertTrue("EQ must be the selected full-width panel",eq.isSelected());
        assertFalse(mixer.isSelected());
        assertNull("Mixer meters hidden when EQ shown",
            byDescription(root,"MASTER dBFS output meter"));
        View eqFader=byDescription(root,"31 Hz EQ vertical fader");
        assertNotNull("EQ faders should be embedded, not in a popup",eqFader);
        assertTrue(eqFader instanceof VerticalFader);
        assertNotNull(byDescription(root,"10-band EQ preview"));
        assertNotNull("10 bands should exist",byDescription(root,"16k Hz EQ vertical fader"));
        StudioTest.click(mixer);
        assertTrue("Returning to mixer restores meters",mixer.isSelected());
        assertNotNull(byDescription(root,"MASTER dBFS output meter"));
        StudioTest.finish(activity);
    }
    private static PinchTimelineScroll findTimeline(View view){
        if(view instanceof PinchTimelineScroll)return (PinchTimelineScroll)view;
        if(view instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)view;
            for(int i=0;i<parent.getChildCount();i++){
                PinchTimelineScroll found=findTimeline(parent.getChildAt(i));
                if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void editorRebuildPreservesHorizontalViewport()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        PinchTimelineScroll first=findTimeline(activity.getWindow().getDecorView());
        assertNotNull(first);
        activity.runOnUiThread(()->first.scrollTo(210,0));
        StudioTest.waitFor(()->first.getScrollX()>0,1600);
        final int before=first.getScrollX();
        activity.runOnUiThread(()->{
            try{
                java.lang.reflect.Method rebuild=MainActivity.class.getDeclaredMethod("setTab",int.class);
                rebuild.setAccessible(true);
                rebuild.invoke(activity,0);
            }catch(Exception ex){throw new RuntimeException(ex);}
        });
        StudioTest.waitFor(()->{
            PinchTimelineScroll second=findTimeline(activity.getWindow().getDecorView());
            return second!=null && second!=first && Math.abs(second.getScrollX()-before)<4;
        },2200);
        StudioTest.finish(activity);
    }
    @Test public void projectMenuProvidesExportAndSettings()throws Exception {
        Activity activity=ProjectTestUi.launchEditor();
        View menu=byDescription(activity.getWindow().getDecorView(),"SoundCraft menu");
        assertNotNull(menu);
        StudioTest.click(menu);
        View root=activity.getWindow().getDecorView();
        assertNotNull(byDescription(root,"Project settings"));
        assertNotNull(byDescription(root,"Export mix"));
        assertNotNull(byDescription(root,"Detect tempo"));
        assertNotNull(byDescription(root,"Import audio"));
        assertNotNull(byDescription(root,"Add track"));
        assertNotNull(byDescription(root,"Snap to beat"));
        assertNull("Mixer shortcut already in editor",byDescription(root,"Mixer & equalizer"));
        StudioTest.click(byDescription(root,"Export mix"));
        assertNotNull(byDescription(activity.getWindow().getDecorView(),"Render audio"));
        StudioTest.finish(activity);
    }
    @Test public void liveLoopPlaybackAndSeekWorkWithoutStopping()throws Exception{
        File silent=File.createTempFile("loop_silence_",".pcm",StudioTest.context().getCacheDir());
        try{
            byte[] zeros=new byte[8192];
            try(FileOutputStream out=new FileOutputStream(silent)){
                for(int i=0;i<9;i++)out.write(zeros);
            }
            ProjectModel p=new ProjectModel();
            ProjectModel.Track t=p.addTrack();
            p.addClip(t,silent.getAbsolutePath(),"Silent test",silent.length()/2,0);
            p.loopStart=.10;p.loopEnd=.42;p.loopEnabled=true;
            assertTrue(p.hasValidLoop());
            AudioEngine engine=new AudioEngine();
            java.util.concurrent.atomic.AtomicInteger updates=new java.util.concurrent.atomic.AtomicInteger();
            try{
                engine.play(p,.12,(position,done)->{
                    if(position>=0)updates.incrementAndGet();
                });
                Thread.sleep(1200);
                assertTrue("Loop must continue after its natural duration",engine.isPlaying());
                assertTrue("Playback callback should keep running",updates.get()>5);
                engine.seek(.33);
                engine.restartLoop(p);
                Thread.sleep(300);
                assertTrue("Seeking and restarting the loop should not stop playback",engine.isPlaying());
            }finally{engine.stopPlayback();}
        }finally{silent.delete();}
    }
    @Test public void loopBoundsAndRecordArmingPersist()throws Exception{
        File dir=new File(StudioTest.context().getCacheDir(),"soundcraft_model_test");
        assertTrue(dir.isDirectory()||dir.mkdirs());
        android.content.Context context=new android.content.ContextWrapper(StudioTest.context()){
            @Override public File getFilesDir(){return dir;}
        };
        ProjectModel p=new ProjectModel();
        ProjectModel.Track guitar=p.addTrack(),drums=p.addTrack();
        guitar.name="Guitar";drums.name="Drums";
        p.armedTrackId=drums.id;
        p.loopStart=1.25;p.loopEnd=3.75;p.loopEnabled=true;
        assertTrue(p.hasValidLoop()==false); // No audio clips yet
        File f=metronome(6,120);
        try{
            p.addClip(guitar,f.getAbsolutePath(),"Click",f.length()/2,0);
            assertTrue(p.hasValidLoop());
            assertTrue(p.inLoop(2.0));
            assertFalse(p.inLoop(4.0));
            p.save(context);
            ProjectModel reload=ProjectModel.load(context);
            assertEquals(drums.id,reload.armedTrackId);
            assertTrue(reload.loopEnabled);
            assertEquals(1.25,reload.loopStart,.0001);
            assertEquals(3.75,reload.loopEnd,.0001);
            assertEquals("Guitar",reload.track(guitar.id).name);
        }finally{
            f.delete();
            new File(dir,"session.json").delete();
        }
    }
    @Test public void rulerScrubDragsPlayheadToNewPosition(){
        final double[] position={-1};
        final boolean[] committed={false};
        TimelineView view=new TimelineView(StudioTest.context(),null,80,new TimelineView.Listener(){
            @Override public void onClip(int id){}
            @Override public void onSeek(double sec){position[0]=sec;}
            @Override public void onMove(int id,double pos){}
            @Override public void onTrim(int id,boolean left,double s){}
            @Override public void onScrub(double sec,boolean commit){position[0]=sec;committed[0]=commit;}
            @Override public void onScrubCancel(){}
        });
        view.layout(0,0,500,48);
        long now=android.os.SystemClock.uptimeMillis();
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(now,now,android.view.MotionEvent.ACTION_DOWN,40,20,0));
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(now,now+80,android.view.MotionEvent.ACTION_MOVE,160,20,0));
        assertEquals(2.0,position[0],.05);
        assertFalse(committed[0]);
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(now,now+120,android.view.MotionEvent.ACTION_UP,160,20,0));
        assertTrue(committed[0]);
        assertEquals(2.0,position[0],.05);
    }
    @Test public void trackSettingsUsesCompactRailAndArmedSelector()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        View settings=byDescription(root,"Track settings Track 1");
        // Tracks might have been renamed by owner; choose first clickable track label if needed.
        if(settings==null)settings=byDescription(root,"Track settings Guitar");
        assertNotNull("At least one track label should open its settings",settings);
        StudioTest.click(settings);
        MainActivity app=(MainActivity)activity;
        assertNotNull(app.currentTrackDialog);
        assertTrue(app.currentTrackDialog.isShowing());
        View dialogRoot=app.currentTrackDialog.getWindow().getDecorView();
        assertNotNull(dialogRoot);
        activity.runOnUiThread(()->app.currentTrackDialog.dismiss());
        StudioTest.finish(activity);
    }
}
