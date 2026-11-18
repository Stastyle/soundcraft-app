package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;

public final class AudioMetersTest {
    private static File pcm(short sample,int frames)throws Exception{
        File out=File.createTempFile("meter_test_",".pcm",StudioTest.context().getCacheDir());
        try(FileOutputStream stream=new FileOutputStream(out)){
            for(int i=0;i<frames;i++){
                stream.write((byte)sample);
                stream.write((byte)(sample>>8));
            }
        }
        return out;
    }
    @Test public void dbfsUsesActualPostGainAndMasterPcm()throws Exception{
        File audio=pcm((short)8192,4096);
        try{
            ProjectModel project=new ProjectModel();
            ProjectModel.Track a=project.addTrack();
            ProjectModel.Track b=project.addTrack();
            project.addClip(a,audio.getAbsolutePath(),"A",4096,0);
            project.addClip(b,audio.getAbsolutePath(),"B",4096,0);
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(project)){
                byte[] samples=render.render(0,1024);
                assertEquals(2048,samples.length);
                AudioEngine.MeterSnapshot level=render.meters();
                assertEquals("Both constant 0.25 signals should have -12 dBFS peak",
                    -12.04f,level.track(a.id).peakDb(),.2f);
                assertEquals(-12.04f,level.track(b.id).rmsDb(),.2f);
                assertEquals("Master must include both 0.25 tracks = 0.5",
                    -6.02f,level.master.peakDb(),.2f);
                assertFalse(level.clippedBeforeLimiter);
            }
            b.mute=true;
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(project)){
                render.render(0,1024);
                AudioEngine.MeterSnapshot level=render.meters();
                assertEquals(-12.04f,level.master.peakDb(),.2f);
                assertEquals(0,level.track(b.id).rms,0f);
            }
            a.volume=.5f;
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(project)){
                render.render(0,1024);
                AudioEngine.MeterSnapshot level=render.meters();
                assertEquals("Track fader must affect output level",
                    -18.06f,level.track(a.id).peakDb(),.2f);
                assertEquals(-18.06f,level.master.peakDb(),.2f);
            }
        }finally{audio.delete();}
    }
    @Test public void masterClippingDetectedBeforeLimiter()throws Exception{
        File audio=pcm((short)30000,2048);
        try{
            ProjectModel project=new ProjectModel();
            ProjectModel.Track a=project.addTrack(),b=project.addTrack();
            project.addClip(a,audio.getAbsolutePath(),"A",2048,0);
            project.addClip(b,audio.getAbsolutePath(),"B",2048,0);
            try(AudioEngine.RenderSession render=new AudioEngine.RenderSession(project)){
                render.render(0,1024);
                assertTrue(render.meters().clippedBeforeLimiter);
                assertTrue(render.meters().master.peakDb()<=.0001f);
                assertTrue(render.meters().track(a.id).rmsDb() > -1f);
            }
        }finally{audio.delete();}
    }
    @Test public void meterUsesDbfsNotFrequencyBands(){
        assertEquals(-6.0206f,AudioEngine.dbfs(.5f),.01f);
        assertEquals(-20f,AudioEngine.dbfs(.1f),.01f);
        assertEquals(0f,AudioEngine.dbfs(1f),.001f);
        assertTrue(Float.isInfinite(AudioEngine.dbfs(0f)));
    }
}