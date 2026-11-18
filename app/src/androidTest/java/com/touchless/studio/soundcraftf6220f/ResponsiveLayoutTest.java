package com.touchless.studio.soundcraftf6220f;

import android.app.Activity;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ResponsiveLayoutTest {
    private static View byDescription(View view,String label){
        if(view==null)return null;
        if(label.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View found=byDescription(group.getChildAt(i),label);
                if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void responsiveBreakpointsForCoverUltraAndInnerDisplay(){
        assertFalse("Narrow Fold cover should use compact workstation",MainActivity.isFoldExpandedWidthDp(360));
        assertFalse("S26 Ultra stays in portrait workstation mode",MainActivity.isFoldExpandedWidthDp(412));
        assertTrue("Fold inner screen should use expanded workstation",MainActivity.isFoldExpandedWidthDp(700));
        assertEquals("Fold cover needs two fixed transport rows",2,MainActivity.transportRowsForWidthDp(360));
        assertEquals(1,MainActivity.transportRowsForWidthDp(412));
        assertEquals(1,MainActivity.transportRowsForWidthDp(700));
        assertTrue(MainActivity.mixerDockWidthDp(700)<350);
        assertEquals(380,MainActivity.mixerDockWidthDp(900));
    }
    @Test public void configurationChangePreservesEditingControls()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View initial=activity.getWindow().getDecorView();
        View initialMenu=byDescription(initial,"SoundCraft menu");
        assertNotNull(byDescription(initial,"Play project"));
        assertNotNull(byDescription(initial,"Enable trim mode"));
        Configuration cfg=new Configuration(activity.getResources().getConfiguration());
        cfg.screenWidthDp=700;
        activity.runOnUiThread(()->((MainActivity)activity).onConfigurationChanged(cfg));
        StudioTest.waitFor(()->{
            View root=activity.getWindow().getDecorView();
            return byDescription(root,"SoundCraft menu")!=null
                && byDescription(root,"SoundCraft menu")!=initialMenu
                && byDescription(root,"Zoom to project")!=null;
        },2200);
        View after=activity.getWindow().getDecorView();
        assertNotNull(byDescription(after,"Zoom to project"));
        assertNotNull(byDescription(after,"Mute Track 1"));
        assertNotNull(byDescription(after,"Solo Track 1"));
        assertNotNull(byDescription(after,"Toggle mixer"));
        assertNotNull(byDescription(after,"Undo last edit"));
        assertNotNull(byDescription(after,"Redo last edit"));
        assertNotNull(byDescription(after,"Enable trim mode"));
        StudioTest.finish(activity);
    }
    @Test public void neonWorkstationControlsAndIntegratedDockAreAccessible()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        assertNotNull(StudioTest.byText(activity,"SoundCraft"));
        assertNotNull(byDescription(root,"SoundCraft audio logo"));
        assertNotNull(byDescription(root,"Undo last edit"));
        assertNotNull(byDescription(root,"Redo last edit"));
        assertNotNull(byDescription(root,"Stop playback"));
        assertNotNull(byDescription(root,"Play project"));
        assertNotNull(byDescription(root,"Toggle audio loop"));
        assertNotNull(byDescription(root,"Zoom to project"));
        assertNotNull(byDescription(root,"Toggle mixer"));
        assertNotNull(byDescription(root,"Open selected track equalizer"));
        assertNotNull(byDescription(root,"Track 1 mini volume vertical fader"));
        assertNotNull(byDescription(root,"MASTER dBFS output meter"));
        StudioTest.click(byDescription(root,"Open selected track equalizer"));
        assertNotNull(byDescription(root,"10-band EQ preview"));
        assertNotNull(byDescription(root,"31 Hz EQ vertical fader"));
        assertNotNull(byDescription(root,"Enable trim mode"));
        assertNull("No fixed lower bar share",byDescription(root,"Share exported audio"));
        assertNull("No fixed lower bar export",byDescription(root,"Export mix"));
        StudioTest.finish(activity);
    }
    @Test public void appShareAndProjectMediaOptionsInDrawer()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        StudioTest.click(byDescription(root,"SoundCraft menu"));
        assertNotNull(byDescription(activity.getWindow().getDecorView(),"Share SoundCraft app"));
        assertNotNull(byDescription(activity.getWindow().getDecorView(),"Project settings"));
        StudioTest.finish(activity);
    }
}
