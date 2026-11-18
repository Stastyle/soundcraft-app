package com.touchless.studio.soundcraftf6220f;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import org.junit.Test;
import static org.junit.Assert.*;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

public final class NavigationUiRegressionTest {
    private View find(View root,String desc){
        if(root==null)return null;
        if(root.getContentDescription()!=null&&desc.equals(root.getContentDescription().toString()))
            return root;
        if(root instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)root;
            for(int i=0;i<parent.getChildCount();i++){
                View result=find(parent.getChildAt(i),desc);
                if(result!=null)return result;
            }
        }
        return null;
    }
    private int count(View root,String desc){
        if(root==null)return 0;
        int value=root.getContentDescription()!=null&&
            desc.equals(root.getContentDescription().toString())?1:0;
        if(root instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)root;
            for(int i=0;i<parent.getChildCount();i++)value+=count(parent.getChildAt(i),desc);
        }
        return value;
    }
    private TimelineView waveform(View root){
        if(root instanceof TimelineView)return (TimelineView)root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                TimelineView result=waveform(group.getChildAt(i));
                if(result!=null)return result;
            }
        }
        return null;
    }
    @Test public void selectedTrackControlsUseExactlyItsColor()throws Exception {
        MainActivity a=(MainActivity)ProjectTestUi.launchEditor();
        Field selectedId=MainActivity.class.getDeclaredField("selectedTrackId");
        selectedId.setAccessible(true);
        Field model=MainActivity.class.getDeclaredField("project");
        model.setAccessible(true);
        ProjectModel p=(ProjectModel)model.get(a);
        ProjectModel.Track t=p.track(selectedId.getInt(a));
        assertNotNull(t);
        int selectedColor=TrackPalette.colorFor(t);
        View root=a.getWindow().getDecorView();
        View trim=find(root,"Enable trim mode");
        assertNotNull(trim);
        assertEquals("Inactive TRIM is also color-matched",
            selectedColor,((ImageView)((ViewGroup)trim).getChildAt(0)).getImageTintList()
                .getDefaultColor());
        View eq=find(root,"Open selected track equalizer");
        assertNotNull(eq);
        StudioTest.click(eq);
        assertTrue(eq.isSelected());
        assertEquals("Active EQ uses selected track color",selectedColor,
            ((ImageView)((ViewGroup)eq).getChildAt(0)).getImageTintList().getDefaultColor());
        View eqGraph=find(root,"10-band EQ preview");
        assertNotNull(eqGraph);
        View fader=find(root,"31 Hz EQ vertical fader");
        assertNotNull(fader);
        StudioTest.finish(a);
    }
    @Test public void clickingClipCallbackClosesExistingTrackSettings()throws Exception{
        MainActivity a=(MainActivity)ProjectTestUi.launchEditor();
        Field selectedId=MainActivity.class.getDeclaredField("selectedTrackId");
        selectedId.setAccessible(true);
        Field model=MainActivity.class.getDeclaredField("project");
        model.setAccessible(true);
        ProjectModel p=(ProjectModel)model.get(a);
        ProjectModel.Track t=p.track(selectedId.getInt(a));
        assertNotNull(t);
        View root=a.getWindow().getDecorView();
        View settings=find(root,"Track settings "+t.name);
        assertNotNull(settings);
        StudioTest.click(settings);
        assertNotNull(a.currentTrackDialog);
        assertTrue(a.currentTrackDialog.isShowing());
        assertNotNull(find(a.currentTrackDialog.getWindow().getDecorView(),
            "Close track settings"));
        int flags=a.currentTrackDialog.getWindow().getAttributes().flags;
        assertTrue("Touches outside settings must reach clips",
            (flags&WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)!=0);
        TimelineView wave=waveform(root);
        assertNotNull(wave);
        Field listener=TimelineView.class.getDeclaredField("listener");
        listener.setAccessible(true);
        TimelineView.Listener handler=(TimelineView.Listener)listener.get(wave);
        AtomicReference<Throwable> problem=new AtomicReference<>();
        a.runOnUiThread(()->{
            try{handler.onClip(-987654);}catch(Throwable error){problem.set(error);}
        });
        StudioTest.waitFor(()->a.currentTrackDialog==null||
            !a.currentTrackDialog.isShowing(),1200);
        if(problem.get()!=null)throw new AssertionError("Clip callback failed",problem.get());
        assertTrue("Selecting a clip closes Track Settings",
            a.currentTrackDialog==null||!a.currentTrackDialog.isShowing());
        StudioTest.finish(a);
    }
    @Test public void eachDrawerActionAppearsOnce()throws Exception {
        MainActivity a=(MainActivity)ProjectTestUi.launchEditor();
        View screen=a.getWindow().getDecorView();
        assertEquals(0,count(screen,"Add audio track"));
        assertEquals(0,count(screen,"Import audio file"));
        assertEquals(1,count(screen,"Edit project tempo"));
        assertEquals(0,count(screen,"Detect tempo from selected clip"));
        StudioTest.click(find(screen,"SoundCraft menu"));
        View drawer=a.getWindow().getDecorView();
        for(String name:new String[]{"Import audio","Add track","Export mix",
            "Detect tempo","Project settings","App settings","Snap to beat",
            "Share SoundCraft app"}){
            assertEquals("Drawer action must not be duplicated: "+name,1,count(drawer,name));
        }
        assertEquals(0,count(drawer,"Mixer & equalizer"));
        StudioTest.finish(a);
    }
}
