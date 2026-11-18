package com.touchless.studio.soundcraftf6220f;

import org.junit.Test;
import static org.junit.Assert.*;
import android.app.Activity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Regression coverage for accidental moves, settings, and immediate trim. */
public final class HoldGestureTest {
    private static View byDescription(View root,String value){
        if(root==null)return null;
        CharSequence description=root.getContentDescription();
        if(description!=null&&value.contentEquals(description))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=byDescription(group.getChildAt(i),value);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private static class Events implements TimelineView.Listener{
        int clips=0,moves=0,trims=0;
        double lastMove=-1;
        @Override public void onClip(int id){clips++;}
        @Override public void onSeek(double sec){}
        @Override public void onMove(int id,double at){moves++;lastMove=at;}
        @Override public void onTrim(int id,boolean left,double at){trims++;}
        @Override public void onScrub(double sec,boolean committed){}
        @Override public void onScrubCancel(){}
    }
    private static void gesture(TimelineView view,int action,float x,float y,long down,long at){
        MotionEvent event=MotionEvent.obtain(down,at,action,x,y,0);
        try{view.dispatchTouchEvent(event);}finally{event.recycle();}
    }
    @Test public void movementRequiresHoldAndQuickSwipeCannotMove()throws Exception{
        ProjectModel model=new ProjectModel();
        ProjectModel.Track t=model.addTrack();
        model.addClip(t,"/temporary/file","Guitar",441000,0);
        Events events=new Events();
        TimelineView view=new TimelineView(StudioTest.context(),t,80,events);
        view.setMoveGesture(200,false);
        view.setPosition(0,-1);
        view.layout(0,0,920,160);
        long t0=android.os.SystemClock.uptimeMillis();
        gesture(view,MotionEvent.ACTION_DOWN,220,80,t0,t0);
        gesture(view,MotionEvent.ACTION_MOVE,295,80,t0,t0+40);
        gesture(view,MotionEvent.ACTION_UP,295,80,t0,t0+80);
        assertEquals("Moving immediately must not relocate a clip",0,events.moves);
        assertEquals("Quick swipe should not open clip editor",0,events.clips);
        Thread.sleep(260); // old pending hold must have been cancelled
        assertEquals(0,events.moves);

        long second=android.os.SystemClock.uptimeMillis();
        gesture(view,MotionEvent.ACTION_DOWN,220,80,second,second);
        Thread.sleep(265);
        gesture(view,MotionEvent.ACTION_MOVE,300,80,second,android.os.SystemClock.uptimeMillis());
        gesture(view,MotionEvent.ACTION_UP,300,80,second,android.os.SystemClock.uptimeMillis());
        assertEquals("Long press then drag must move the clip",1,events.moves);
        assertEquals(1.0,events.lastMove,.05);
    }
    @Test public void trimDisabledByDefaultOnSelectedClip()throws Exception{
        ProjectModel model=new ProjectModel();
        ProjectModel.Track track=model.addTrack();
        ProjectModel.Clip clip=model.addClip(track,"/temporary/file","Drum",441000,0);
        Events events=new Events();
        TimelineView view=new TimelineView(StudioTest.context(),track,80,events);
        view.setMoveGesture(2000,false);
        view.setPosition(3,clip.id);
        view.layout(0,0,920,160);
        assertFalse("Trim must not be armed by selecting a clip",view.isTrimMode());
        long now=android.os.SystemClock.uptimeMillis();
        gesture(view,MotionEvent.ACTION_DOWN,9,80,now,now);
        gesture(view,MotionEvent.ACTION_MOVE,40,80,now,now+50);
        gesture(view,MotionEvent.ACTION_UP,40,80,now,now+80);
        assertEquals("Dragging clip edges should do nothing unless scissors enabled",0,events.trims);
        assertEquals(0,events.moves);
    }
    @Test public void scissorsUnlockImmediateTrimForSelectedClipOnly()throws Exception{
        ProjectModel model=new ProjectModel();
        ProjectModel.Track track=model.addTrack();
        ProjectModel.Clip clip=model.addClip(track,"/temporary/file","Drum",441000,0);
        Events events=new Events();
        TimelineView view=new TimelineView(StudioTest.context(),track,80,events);
        view.setMoveGesture(2000,false);
        view.setPosition(3,clip.id);
        view.layout(0,0,920,160);
        view.setTrimMode(true);
        assertTrue(view.isTrimMode());
        long now=android.os.SystemClock.uptimeMillis();
        gesture(view,MotionEvent.ACTION_DOWN,9,80,now,now);
        gesture(view,MotionEvent.ACTION_MOVE,40,80,now,now+50);
        gesture(view,MotionEvent.ACTION_UP,40,80,now,now+80);
        assertEquals("Selected clip can trim without long press while scissors enabled",1,events.trims);
        assertEquals(0,events.moves);
        view.setTrimMode(false);
        now=android.os.SystemClock.uptimeMillis();
        gesture(view,MotionEvent.ACTION_DOWN,9,80,now,now);
        gesture(view,MotionEvent.ACTION_MOVE,40,80,now,now+50);
        gesture(view,MotionEvent.ACTION_UP,40,80,now,now+80);
        assertEquals("Toggling scissors off re-locks trim edges",1,events.trims);
        view.setPosition(3,-1);
        view.setTrimMode(true);
        now=android.os.SystemClock.uptimeMillis();
        gesture(view,MotionEvent.ACTION_DOWN,9,80,now,now);
        gesture(view,MotionEvent.ACTION_MOVE,40,80,now,now+50);
        gesture(view,MotionEvent.ACTION_UP,40,80,now,now+80);
        assertEquals("An unselected clip cannot be trimmed accidentally",1,events.trims);
    }
    @Test public void scissorsShortcutIsTogglableInEditor()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View root=activity.getWindow().getDecorView();
        View scissors=byDescription(root,"Enable trim mode");
        assertNotNull("Editor must provide bottom scissors shortcut",scissors);
        assertFalse(scissors.isSelected());
        StudioTest.click(scissors);
        View active=byDescription(root,"Disable trim mode");
        assertNotNull("Scissors shortcut switches to active state",active);
        assertTrue(active.isSelected());
        StudioTest.click(active);
        View restored=byDescription(root,"Enable trim mode");
        assertNotNull("Pressing again must protect edges",restored);
        assertFalse(restored.isSelected());
        StudioTest.finish(activity);
    }
    @Test public void globalPreferencePersistsAndRestoresWithoutEditingProject(){
        AppSettings prefs=new AppSettings(StudioTest.context());
        int before=prefs.moveHoldMs();
        boolean originalHaptic=prefs.haptics();
        try {
            prefs.setMoveHoldMs(1250);
            prefs.setHaptics(!originalHaptic);
            AppSettings reloaded=new AppSettings(StudioTest.context());
            assertEquals(1250,reloaded.moveHoldMs());
            assertEquals(!originalHaptic,reloaded.haptics());
            assertEquals(2000,AppSettings.DEFAULT_MOVE_HOLD_MS);
        }finally{
            prefs.setMoveHoldMs(before);
            prefs.setHaptics(originalHaptic);
        }
    }
    @Test public void appSettingsAccessibleFromDesignedDrawer()throws Exception{
        Activity activity=ProjectTestUi.launchEditor();
        View menu=byDescription(activity.getWindow().getDecorView(),"SoundCraft menu");
        assertNotNull(menu);StudioTest.click(menu);
        View app=byDescription(activity.getWindow().getDecorView(),"App settings");
        assertNotNull("App-wide preferences must be separate from project settings",app);
        StudioTest.click(app);
        View root=activity.getWindow().getDecorView();
        assertNotNull(byDescription(root,"Clip move hold duration"));
        assertNotNull(byDescription(root,"Haptic feedback"));
        assertNotNull(byDescription(root,"Show beat grid"));
        assertNotNull(byDescription(root,"Open clip inspector on tap"));
        assertNotNull(byDescription(root,"Show editing hints"));
        assertNotNull(byDescription(root,"Back to editor"));
        StudioTest.finish(activity);
    }
}
