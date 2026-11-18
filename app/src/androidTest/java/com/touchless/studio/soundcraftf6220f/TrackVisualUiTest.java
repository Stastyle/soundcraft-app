package com.touchless.studio.soundcraftf6220f;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.File;
import java.lang.reflect.Field;
import java.util.UUID;

public final class TrackVisualUiTest {
    private static View findDescription(View view,String text){
        if(view==null)return null;
        if(view.getContentDescription()!=null &&
            view.getContentDescription().toString().equals(text))return view;
        if(view instanceof ViewGroup){
            ViewGroup g=(ViewGroup)view;
            for(int i=0;i<g.getChildCount();i++){
                View match=findDescription(g.getChildAt(i),text);
                if(match!=null)return match;
            }
        }
        return null;
    }
    private static boolean hasText(View view,String text){
        if(view instanceof TextView&&text.equals(((TextView)view).getText().toString()))
            return true;
        if(view instanceof ViewGroup){
            ViewGroup g=(ViewGroup)view;
            for(int i=0;i<g.getChildCount();i++)
                if(hasText(g.getChildAt(i),text))return true;
        }
        return false;
    }
    @Test public void editorHasNoDuplicateBottomActionsAndMenuHasUniqueActions()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        for(String label:new String[]{"IMPORT","TRACK","BPM","EXPORT","SHARE"})
            assertFalse("Bottom fixed action bar must be removed: "+label,hasText(root,label));
        assertNotNull(findDescription(root,"SoundCraft audio logo"));
        assertNotNull("Measured dBFS meter still in mixer",
            findDescription(root,"Track 1 dBFS output meter"));
        assertNotNull(findDescription(root,"MASTER dBFS output meter"));
        assertNotNull(findDescription(root,"Edit project tempo"));
        assertNull("Remove redundant add track button from project header",
            findDescription(root,"Add audio track"));
        StudioTest.click(findDescription(root,"SoundCraft menu"));
        View menuRoot=activity.getWindow().getDecorView();
        for(String item:new String[]{"Import audio","Add track","Export mix",
            "Detect tempo","Project settings","App settings","Snap to beat",
            "Share SoundCraft app"})
            assertNotNull("Missing unique drawer action "+item,findDescription(menuRoot,item));
        assertNull("No duplicate Mixer menu action",findDescription(menuRoot,"Mixer & equalizer"));
        StudioTest.finish(activity);
    }
    @Test public void selectingOtherTrackNeverOpensSettingsOnFirstTap()throws Exception {
        MainActivity activity=(MainActivity)ProjectTestUi.launchEditor();
        Field f=MainActivity.class.getDeclaredField("selectedTrackId");
        f.setAccessible(true);
        int initial=f.getInt(activity);
        Field model=MainActivity.class.getDeclaredField("project");
        model.setAccessible(true);
        ProjectModel project=(ProjectModel)model.get(activity);
        ProjectModel.Track other=null;
        for(ProjectModel.Track t:project.tracks)if(t.id!=initial){other=t;break;}
        if(other!=null){
            String desc="Track settings "+other.name;
            View label=findDescription(activity.getWindow().getDecorView(),desc);
            assertNotNull("Track header should be selectable",label);
            StudioTest.click(label);
            assertEquals("First tap should select only",other.id,f.getInt(activity));
            assertTrue("First tap must not show settings",
                activity.currentTrackDialog==null||!activity.currentTrackDialog.isShowing());
            View again=findDescription(activity.getWindow().getDecorView(),desc);
            assertNotNull(again);StudioTest.click(again);
            assertNotNull(activity.currentTrackDialog);
            assertTrue("Second tap opens settings",activity.currentTrackDialog.isShowing());
            View dialog=activity.currentTrackDialog.getWindow().getDecorView();
            assertNotNull(findDescription(dialog,"Delete track"));
            View dismiss=findDescription(dialog,"Close track settings");
            assertNotNull("Track settings needs a visible dismiss control",dismiss);
            assertTrue(hasText(dialog,"CLOSE"));
            assertTrue(hasText(dialog,"TRACK SETTINGS"));
            assertTrue("Name field should be present",hasText(dialog,"TRACK NAME"));
            assertTrue(hasText(dialog,"TRACK COLOR"));
            assertFalse("Mute belongs in the main editor, not settings",
                hasText(dialog,"Mute this track (M)"));
            assertFalse("Solo belongs in the main editor, not settings",
                hasText(dialog,"Solo this track (S)"));
            assertNotNull(findDescription(dialog,"Track color Electric Violet"));
            StudioTest.click(dismiss);
            assertTrue("X must dismiss the track settings dialog",
                activity.currentTrackDialog==null || !activity.currentTrackDialog.isShowing());
        }
        StudioTest.finish(activity);
    }
    @Test public void trackColorsSaveLoadUndoAndRedo()throws Exception{
        File folder=new File(StudioTest.context().getCacheDir(),"color_project_"+UUID.randomUUID());
        folder.mkdirs();
        android.content.Context context=new android.content.ContextWrapper(StudioTest.context()){
            @Override public File getFilesDir(){return folder;}
        };
        ProjectModel project=new ProjectModel();
        ProjectModel.Track lead=project.addTrack();
        ProjectModel.Track drums=project.addTrack();
        assertEquals("First track should default to electric cyan",
            TrackPalette.COLORS[0],TrackPalette.colorFor(lead));
        assertEquals(TrackPalette.COLORS[1],TrackPalette.colorFor(drums));
        ProjectHistory history=new ProjectHistory(context,project);
        lead.color=TrackPalette.COLORS[5];
        history.committed(project);
        project.save(context);
        ProjectModel loaded=ProjectModel.load(context);
        assertEquals(TrackPalette.COLORS[5],TrackPalette.colorFor(loaded.track(lead.id)));
        ProjectModel undone=history.undo();
        assertEquals(0,undone.track(lead.id).color);
        assertEquals(TrackPalette.COLORS[0],TrackPalette.colorFor(undone.track(lead.id)));
        ProjectModel redone=history.redo();
        assertEquals(TrackPalette.COLORS[5],redone.track(lead.id).color);
        assertEquals(8,TrackPalette.COLORS.length);
        assertEquals(8,TrackPalette.LABELS.length);
    }
}
