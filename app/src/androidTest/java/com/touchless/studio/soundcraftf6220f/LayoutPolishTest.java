package com.touchless.studio.soundcraftf6220f;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import static org.junit.Assert.*;
import java.lang.reflect.Field;

public final class LayoutPolishTest {
    private static View find(View root,String description){
        if(root==null)return null;
        if(root.getContentDescription()!=null
            && description.contentEquals(root.getContentDescription()))return root;
        if(root instanceof ViewGroup){
            ViewGroup g=(ViewGroup)root;
            for(int i=0;i<g.getChildCount();i++){
                View result=find(g.getChildAt(i),description);
                if(result!=null)return result;
            }
        }
        return null;
    }
    private static TextView text(View root,String label){
        if(root instanceof TextView && label.equals(((TextView)root).getText().toString()))
            return (TextView)root;
        if(root instanceof ViewGroup){
            ViewGroup g=(ViewGroup)root;
            for(int i=0;i<g.getChildCount();i++){
                TextView candidate=text(g.getChildAt(i),label);
                if(candidate!=null)return candidate;
            }
        }
        return null;
    }
    @Test public void brandUsesContinuousWaveformAndSlantedTypography()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View decor=activity.getWindow().getDecorView();
        View logo=find(decor,"SoundCraft audio logo");
        assertNotNull(logo);
        assertTrue("Logo must be a continuous wave, never EQ bars",
            logo instanceof WaveformLogoView);
        TextView name=text(decor,"SoundCraft");
        assertNotNull(name);
        assertTrue("SoundCraft wordmark is italic",name.getTypeface().isItalic());
        assertTrue("SoundCraft wordmark remains bold",name.getTypeface().isBold());
        assertNotNull(find(decor,"Undo last edit"));
        assertNotNull(find(decor,"Redo last edit"));
        StudioTest.finish(activity);
    }
    @Test public void adaptiveLanesRespondToUnusedViewportSpace(){
        assertEquals(145f,MainActivity.balancedLaneDp(72f,146f,2,false),.01f);
        assertEquals(64f,MainActivity.balancedLaneDp(72f,-150f,2,false),.01f);
        assertEquals(230f,MainActivity.balancedLaneDp(72f,1000f,2,false),.01f);
        assertEquals(310f,MainActivity.balancedLaneDp(72f,1000f,2,true),.01f);
        assertEquals(95f,MainActivity.balancedLaneDp(72f,92f,4,false),.01f);
    }
    @Test public void editorFitsPhoneHeightAndMixerStillAccessible()throws Exception{
        MainActivity a=(MainActivity)ProjectTestUi.launchEditor();
        Field viewportField=MainActivity.class.getDeclaredField("workFrame");
        Field laneField=MainActivity.class.getDeclaredField("trackHeightDp");
        Field projectField=MainActivity.class.getDeclaredField("project");
        Field scrollField=MainActivity.class.getDeclaredField("workScroll");
        Field bodyField=MainActivity.class.getDeclaredField("body");
        viewportField.setAccessible(true);
        laneField.setAccessible(true);
        projectField.setAccessible(true);
        scrollField.setAccessible(true);
        bodyField.setAccessible(true);
        View viewport=(View)viewportField.get(a);
        ProjectModel project=(ProjectModel)projectField.get(a);
        final int tracks=project.tracks.size();
        StudioTest.waitFor(()->viewport.getHeight()>250,2000);
        if(!a.getPreferences(0).getBoolean("manualVerticalZoom",false) && tracks==2 &&
            viewport.getHeight()/a.getResources().getDisplayMetrics().density>600){
            StudioTest.waitFor(()->{
                try{return laneField.getFloat(a)>77f;}
                catch(Exception error){return false;}
            },2000);
            assertTrue("A two-track session should expand its lanes on a tall phone",
                laneField.getFloat(a)>77f);
        }
        assertNotNull(find(a.getWindow().getDecorView(),"MASTER dBFS output meter"));
        assertNotNull(find(a.getWindow().getDecorView(),"Zoom to project"));
        assertNotNull(find(a.getWindow().getDecorView(),"Mute Track 1"));
        assertNotNull(find(a.getWindow().getDecorView(),"Solo Track 1"));
        StudioTest.finish(a);
    }
}