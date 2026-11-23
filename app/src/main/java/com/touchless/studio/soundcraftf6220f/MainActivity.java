package com.touchless.studio.soundcraftf6220f;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.Spanned;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.io.*;
import java.util.*;

import com.touchless.studio.soundcraftf6220f.kit.EdgeToEdge;

public class MainActivity extends Activity {
    private static final int OPEN_AUDIO=701,CREATE_EXPORT=702,MIC_PERMISSION=703,
        OPEN_PROJECT_ARCHIVE=704,CREATE_PROJECT_ARCHIVE=705;
    private ProjectModel project;
    private AppSettings appSettings;
    private int savedEditorX=0,savedEditorY=0;
    private final AudioEngine audio=new AudioEngine();
    private AudioEngine.Recorder recorder;
    private boolean recording=false,busy=false;
    private int recordTrackId=-1,selectedTrackId=-1,selectedClipId=-1,tab=4;
    private double cursor=0,recordStart=0;
    private float pixelsPerSecond=32f,trackHeightDp=64f;
    private PinchTimelineScroll zoomScroll;
    private LinearLayout timelineCanvas;
    private final ArrayList<View> railRows=new ArrayList<>();
    private int editorRailWidth=106;
    private int editorWidth=0;
    private TextView headerProject,headerDetails,projectTempoBadge,projectMeterBadge;
    AlertDialog projectMenuDialog;
    private String exportFormat="WAV";
    private File latestExport;
    private ProjectModel pendingProjectExport;
    private LinearLayout root,body,tabRow,projectBarView;
    private LinearLayout fixedTransport;
    private LinearLayout bottomNavigation,studioDeck;
    private boolean compactStudioMode=true;
    private boolean balancingLayout=false;
    private TextView toolbarTrimToggle, toolbarMixerToggle, toolbarEqToggle;
    private View toolbarTrimAction,toolbarMixerAction,toolbarEqAction;
    private int activeDeckMode=0; // 0 = full-width mixer, 1 = full-width EQ.
    private LinearLayout studioDeckContainer;
    private LinearLayout studioToolbar;
    private EqPreviewView activeEqPreview;
    private ProjectHistory history;
    private ImageButton undoButton,redoButton;
    private boolean mixerOpen=false;
    private boolean trimMode=false;
    private ImageButton trimFab;
    private FrameLayout mixerOverlay;
    private ImageButton mixerFab;
    private int equalizerTrackId=-1;
    private FrameLayout screenFrame,workFrame;
    private LinearLayout inspectorPanel;
    private ImageButton inspectorFab;
    private boolean inspectorOpen=false, scrubbing=false;
    private int nudgeStepIndex=0;
    private FrameLayout menuOverlay;
    private boolean menuOpen=false;
    Dialog currentTrackDialog;
    private ScrollView workScroll;
    private TextView timeView,statusView,tempoView;
    private ImageButton recordButton,playButton;
    private LinearLayout recordingStrip;
    private TextView recordingState,recordingTime,recordingLevels,recordingClipWarning;
    private DbMeterView recordingInputMeter;
    private final Runnable recordingTicker=new Runnable(){
        @Override public void run(){
            if(!recording||recorder==null)return;
            AudioEngine.Recorder active=recorder;
            AudioEngine.RecordingTelemetry.Snapshot snapshot=active.snapshot();
            if(active.error()!=null){
                message("Microphone error · finalizing recording");
                toggleRecord();return;
            }
            updateLiveRecording(snapshot);
            main.postDelayed(this,95);
        }
    };
    private final ArrayList<TimelineView> timelines=new ArrayList<>();
    private final ArrayList<SoundBarsView> soundBars=new ArrayList<>();
    private final Map<Integer,ArrayList<DbMeterView>> dbChannelMeters=new HashMap<>();
    private final ArrayList<DbMeterView> dbMasterMeters=new ArrayList<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final int[] trackColors={R.color.item_blue,R.color.item_green,R.color.item_violet,
            R.color.item_orange,R.color.item_sky,R.color.item_amber};
    private int bg,surface,surfaceVariant,ink,subtle,primary,border;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        bg=getColor(R.color.sc_night_background);
        surface=getColor(R.color.sc_night_surface);
        surfaceVariant=getColor(R.color.sc_night_raised);
        ink=getColor(R.color.sc_night_text);
        subtle=getColor(R.color.sc_night_subtext);
        primary=getColor(R.color.sc_night_primary);
        border=getColor(R.color.sc_night_line);
        appSettings=new AppSettings(this);
        project=ProjectModel.load(this);
        // Migrate the old single-session layout into the project library if needed.
        File oldManifest=new File(ProjectMediaStore.folder(this,project),"project.json");
        if(!oldManifest.isFile())project.save(this);
        try{ProjectMediaStore.restoreReferences(this,project);}catch(IOException problem){
            android.util.Log.w("SoundCraft","Could not restore pending media",problem);
        }
        history=new ProjectHistory(this,project);
        selectedTrackId=project.tracks.get(0).id;
        pixelsPerSecond=getPreferences(0).getFloat("timelineScale",32f);
        trackHeightDp=getPreferences(0).getFloat("laneHeight",64f);
        if(!getPreferences(0).getBoolean("proStudioLayoutV1",false)){
            trackHeightDp=74f;
            pixelsPerSecond=Math.max(.55f,Math.min(9f,
                (getResources().getConfiguration().screenWidthDp-112f)
                /(float)Math.max(30,project.duration()+2)));
            getPreferences(0).edit().putBoolean("proStudioLayoutV1",true)
                .putFloat("laneHeight",trackHeightDp)
                .putFloat("timelineScale",pixelsPerSecond).apply();
        }
        if(!getPreferences(0).getBoolean("proStudioLayoutV2",false)){
            trackHeightDp=64f;
            getPreferences(0).edit().putBoolean("proStudioLayoutV2",true)
                .putFloat("laneHeight",trackHeightDp).apply();
        }
        // The revised workstation uses available screen height instead of the old fixed lanes.
        if(!getPreferences(0).getBoolean("autoFillViewportV1",false)){
            getPreferences(0).edit().putBoolean("autoFillViewportV1",true)
                .putBoolean("manualVerticalZoom",false).apply();
        }
        buildUI();
        // Upgrade pre-project-folder audio without modifying the original files.
        background("Organizing project audio",()->{
            boolean upgraded=ProjectMediaStore.migrateLegacy(this,project);
            main.post(()->{
                if(upgraded){
                    project.save(this);
                    history=new ProjectHistory(this,project);
                    updateUndoButtons();
                    if(tab==0)setTab(0);
                    else if(tab==4)setTab(4);
                }
                info("Ready · project audio stored independently");
            });
        });
    }
    static boolean isFoldExpandedWidthDp(int widthDp){return widthDp>=600;}
    static int transportRowsForWidthDp(int widthDp){return widthDp<400?2:1;}
    static int mixerDockWidthDp(int widthDp){
        return widthDp<600?widthDp:Math.min(380,Math.max(300,Math.round(widthDp*.45f)));
    }
    private boolean foldExpanded(){return isFoldExpandedWidthDp(getResources().getConfiguration().screenWidthDp);}
    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig){
        super.onConfigurationChanged(newConfig);
        int previousX=zoomScroll==null?0:zoomScroll.getScrollX();
        int previousY=workScroll==null?0:workScroll.getScrollY();
        // Re-layout only; do not destroy Recorder, playback, or active project.
        buildUI();
        if(tab==0 && zoomScroll!=null)workScroll.post(()->{
            workScroll.scrollTo(0,previousY);
            zoomScroll.scrollTo(previousX,0);
        });
    }
    private int d(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    private Drawable glass(int radius,int accent,boolean selected){
        return new StudioGlassDrawable(this,radius,accent,selected,false);
    }
    private Drawable jewel(int radius,int accent){
        return new StudioGlassDrawable(this,radius,accent,true,true);
    }
    private GradientDrawable neonGradient(int colorStart,int colorEnd,int radius,int outline){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{colorStart,0xFF1D9DE9,colorEnd});
        g.setCornerRadius(d(radius));
        if(outline!=0)g.setStroke(d(1),outline);
        return g;
    }
    private GradientDrawable rounded(int color,int radius){
        GradientDrawable b=new GradientDrawable();
        b.setColor(color);b.setCornerRadius(d(radius));return b;
    }
    private GradientDrawable outlined(int color,int radius,int outline){
        GradientDrawable b=rounded(color,radius);b.setStroke(d(1),outline);return b;
    }
    private LinearLayout vertical(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    private LinearLayout horizontal(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    private TextView text(String s,int sp,boolean bold,int color){
        TextView t=new TextView(this);
        t.setText(s);t.setTextSize(sp);t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return t;
    }
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:d(w),h<0?h:d(h));}
    private void space(LinearLayout parent,int height){View v=new View(this);parent.addView(v,lp(1,height));}
    private void separator(LinearLayout parent){
        View v=new View(this);v.setBackgroundColor(border);
        LinearLayout.LayoutParams p=lp(-1,1);p.topMargin=d(10);p.bottomMargin=d(10);parent.addView(v,p);
    }
    private Button button(String value,boolean filled,Runnable run){
        Button b=new Button(this);
        b.setText(value);b.setContentDescription(value);
        b.setAllCaps(false);b.setTextSize(13);
        b.setMinHeight(d(48));b.setMinimumHeight(d(48));
        b.setPadding(d(12),0,d(12),0);
        b.setBackground(filled?jewel(11,getColor(R.color.sc_neon_cyan)):
            glass(11,getColor(R.color.sc_night_primary),false));
        b.setTextColor(filled?getColor(R.color.sc_panel_deep):ink);
        b.setOnClickListener(v->run.run());
        return b;
    }
    private ImageButton iconButton(int image,String description,boolean primaryAction,Runnable callback){
        ImageButton icon=new ImageButton(this);
        icon.setImageResource(image);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setPadding(d(12),d(12),d(12),d(12));
        icon.setBackground(primaryAction?jewel(12,getColor(R.color.sc_neon_cyan)):
            new RippleDrawable(ColorStateList.valueOf(0x5545D9FF),
                new InsetDrawable(glass(10,getColor(R.color.sc_night_primary),false),
                    d(3),d(3),d(3),d(3)),null));
        icon.setImageTintList(ColorStateList.valueOf(
            primaryAction?getColor(R.color.sc_panel_deep):getColor(R.color.sc_night_text)));
        icon.setContentDescription(description);
        icon.setMinimumHeight(d(48));icon.setMinimumWidth(d(48));
        icon.setOnClickListener(v->callback.run());
        return icon;
    }
    private void updateTransportIcons(){
        refreshDbMeters();
        if(playButton!=null){
            playButton.setImageResource(audio.isPlaying()?R.drawable.sc_ic_pause:R.drawable.sc_ic_play);
            playButton.setContentDescription(audio.isPlaying()?"Pause playback":"Play project");
        }
        if(recordButton!=null){
            recordButton.setImageResource(recording?R.drawable.sc_ic_stop:R.drawable.sc_ic_rec);
            recordButton.setContentDescription(recording?"Stop recording":"Record to selected track");
            recordButton.setImageTintList(ColorStateList.valueOf(0xFFFFF6F7));
            recordButton.setBackground(jewel(12,recording?0xFFFF3853:0xFFE73550));
            recordButton.setAlpha(1f);
        }
        if(recordingStrip!=null)recordingStrip.setVisibility(recording?View.VISIBLE:View.GONE);
        if(timeView!=null)timeView.setTextColor(recording?0xFFFF8DA0:ink);
    }
    private void btnRow(LinearLayout parent,Button... btns){
        LinearLayout row=horizontal();row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for(Button b:btns){
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,d(48),1f);
            p.rightMargin=d(5);row.addView(b,p);
        }
        parent.addView(row,lp(-1,48));
    }
    private LinearLayout card(){
        LinearLayout c=vertical();
        c.setBackground(glass(13,getColor(R.color.sc_neon_cyan),false));
        c.setElevation(d(1));
        c.setPadding(d(7),d(6),d(7),d(6));
        return c;
    }
    private void addCard(LinearLayout parent,LinearLayout child){
        LinearLayout.LayoutParams p=lp(-1,-2);p.bottomMargin=d(5);parent.addView(child,p);
    }
    private String clock(double s){
        if(s<0)s=0;
        int minutes=(int)(s/60);
        return String.format(Locale.US,"%02d:%05.2f",minutes,s-minutes*60);
    }
    private String seconds(double s){return String.format(Locale.US,"%.2f s",s);}
    private void buildUI(){
        root=vertical();
        root.setBackgroundColor(bg);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        screenFrame=new FrameLayout(this);
        screenFrame.setBackgroundColor(bg);
        screenFrame.addView(root,new FrameLayout.LayoutParams(-1,-1));
        setContentView(screenFrame);
        EdgeToEdge.apply(root);
        createHeader();
        createTabs();
        createFixedTransport();
        workScroll=new ScrollView(this);
        workScroll.setFillViewport(true);
        workScroll.setClipToPadding(false);
        workFrame=new FrameLayout(this);
        workFrame.setClipChildren(false);
        workFrame.setClipToPadding(false);
        root.addView(workFrame,new LinearLayout.LayoutParams(-1,0,1));
        workFrame.addView(workScroll,new FrameLayout.LayoutParams(-1,-1));
        workFrame.addOnLayoutChangeListener((v,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            if(bottom-top>0 && (bottom-top!=oldBottom-oldTop || right-left!=oldRight-oldLeft))
                workFrame.post(this::balanceEditorHeight);
        });
        body=vertical();
        body.setPadding(d(6),d(4),d(6),d(9));
        workScroll.addView(body);
        // Fixed bottom bar removed: actions are in the side menu.
        statusView=text("Ready",10,false,subtle);
        statusView.setMaxLines(1);statusView.setEllipsize(TextUtils.TruncateAt.END);
        statusView.setPadding(d(10),0,d(8),0);
        root.addView(statusView,lp(-1,0));
        setTab(tab);
    }
    /**
     * Distributes unused portrait/Fold viewport space to track lanes rather than leaving
     * a large blank area below the mixer. Respects user-adjusted vertical pinch zoom.
     */
    static float balancedLaneDp(float current, float unusedViewportDp, int trackCount, boolean fold){
        if(trackCount<1)return current;
        float max=fold?310f:230f;
        return Math.max(64f,Math.min(max,
            current+unusedViewportDp/trackCount));
    }
    private void balanceEditorHeight(){
        if(balancingLayout || tab!=0 || workFrame==null || body==null || workScroll==null ||
            getPreferences(0).getBoolean("manualVerticalZoom",false))return;
        if(workFrame.getHeight()<d(270)||project.tracks.isEmpty()||timelines.size()<2||
            railRows.size()!=project.tracks.size()||body.getChildCount()==0)return;
        View last=body.getChildAt(body.getChildCount()-1);
        if(last.getBottom()==0)return; // first layout has not finished
        int used=last.getBottom()+body.getPaddingBottom();
        float spaceDp=(workFrame.getHeight()-used)/
            getResources().getDisplayMetrics().density;
        float target=balancedLaneDp(trackHeightDp,spaceDp,
            project.tracks.size(),foldExpanded());
        if(Math.abs(target-trackHeightDp)<1.4f)return;
        balancingLayout=true;
        trackHeightDp=target;
        for(View row:railRows){
            android.view.ViewGroup.LayoutParams p=row.getLayoutParams();
            p.height=d(target);row.setLayoutParams(p);
        }
        for(int i=1;i<timelines.size();i++){
            TimelineView wave=timelines.get(i);
            android.view.ViewGroup.LayoutParams p=wave.getLayoutParams();
            p.height=d(target);wave.setLayoutParams(p);
        }
        if(timelineCanvas!=null)timelineCanvas.requestLayout();
        body.requestLayout();
        balancingLayout=false;
    }

    private void createHeader(){
        LinearLayout brand=horizontal();
        brand.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        brand.setPadding(d(7),d(2),d(7),d(1));
        brand.setBackground(glass(15,getColor(R.color.sc_neon_cyan),false));
        WaveformLogoView mark=new WaveformLogoView(this);
        mark.setContentDescription("SoundCraft audio logo");
        brand.addView(mark,lp(47,44));
        mark.setOnClickListener(v->setTab(4));
        // Header branding is a waveform, independent of the audio meters.
        TextView word=text("SoundCraft",21,true,ink);
        word.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD_ITALIC));
        SpannableString brandText=new SpannableString("SoundCraft");
        brandText.setSpan(new ForegroundColorSpan(getColor(R.color.sc_neon_cyan)),
                5,brandText.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        word.setText(brandText);word.setLetterSpacing(-.058f);
        word.setContentDescription("SoundCraft brand italic waveform logo");
        word.setPadding(d(2),0,0,0);
        word.setOnClickListener(v->setTab(4));
        word.setContentDescription("Open projects");
        brand.addView(word,new LinearLayout.LayoutParams(0,d(48),1));
        undoButton=iconButton(R.drawable.sc_ic_undo,"Undo last edit",false,this::undoEdit);
        redoButton=iconButton(R.drawable.sc_ic_redo,"Redo last edit",false,this::redoEdit);
        brand.addView(undoButton,lp(42,44));brand.addView(redoButton,lp(42,44));
        ImageButton menu=iconButton(R.drawable.sc_ic_menu,"SoundCraft menu",false,this::showProjectMenu);
        brand.addView(menu,lp(42,44));
        root.addView(brand,lp(-1,51));

        LinearLayout projectBar=horizontal();
        projectBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        projectBar.setBackground(glass(12,getColor(R.color.sc_neon_purple),false));
        projectBar.setPadding(d(7),d(1),d(5),d(1));
        ImageView folder=new ImageView(this);
        folder.setImageResource(R.drawable.sc_ic_folder);
        folder.setImageTintList(ColorStateList.valueOf(getColor(R.color.sc_neon_cyan)));
        projectBar.addView(folder,lp(26,44));
        LinearLayout projectInfo=vertical();projectInfo.setPadding(d(6),0,d(2),0);
        projectInfo.setGravity(Gravity.CENTER_VERTICAL);
        headerProject=text(project.name,13,true,ink);
        headerProject.setMaxLines(1);headerProject.setEllipsize(TextUtils.TruncateAt.END);
        headerDetails=text("",9,false,subtle);
        projectInfo.addView(headerProject,lp(-1,-2));
        projectInfo.addView(headerDetails,lp(-1,-2));
        projectInfo.setContentDescription("Project "+project.name+". Long press to rename");
        projectInfo.setOnClickListener(v->projectSettings());
        projectInfo.setOnLongClickListener(v->{renameProject();return true;});
        headerProject.setOnLongClickListener(v->{renameProject();return true;});
        projectBar.addView(projectInfo,new LinearLayout.LayoutParams(0,d(48),1));
        LinearLayout bpmInTitle=vertical();
        bpmInTitle.setGravity(Gravity.CENTER);
        bpmInTitle.setPadding(d(5),0,d(4),0);
        bpmInTitle.setBackground(glass(9,getColor(R.color.sc_neon_cyan),false));
        projectTempoBadge=text("",11,true,getColor(R.color.sc_neon_cyan));
        projectTempoBadge.setGravity(Gravity.CENTER);
        projectTempoBadge.setSingleLine(true);
        projectMeterBadge=text("4/4",11,true,getColor(R.color.sc_night_text));
        projectMeterBadge.setGravity(Gravity.CENTER);
        bpmInTitle.addView(projectTempoBadge,lp(-1,20));
        bpmInTitle.addView(projectMeterBadge,lp(-1,18));
        bpmInTitle.setContentDescription("Edit project tempo");
        bpmInTitle.setOnClickListener(v->tempoDialog());
        projectBar.addView(bpmInTitle,lp(97,46));
        LinearLayout.LayoutParams projectParams=lp(-1,50);
        projectParams.leftMargin=d(5);projectParams.rightMargin=d(5);
        root.addView(projectBar,projectParams);
        projectBarView=projectBar;
        refreshProjectHeading();
    }
    private void refreshProjectHeading(){
        if(headerProject!=null)headerProject.setText(project.name);
        if(headerDetails!=null)headerDetails.setText(
             project.tracks.size()+" tracks  ·  44.1 kHz  ·  "+clock(project.duration()));
        if(projectTempoBadge!=null)projectTempoBadge.setText(
             String.format(Locale.US,"%.1f BPM",project.bpm));
        if(projectMeterBadge!=null)projectMeterBadge.setText("4/4");
    }

    private void showProjectMenu(){
        if(menuOpen){closeProjectMenu();return;}
        menuOpen=true;
        menuOverlay=new FrameLayout(this);
        menuOverlay.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        FrameLayout.LayoutParams overlayParams=new FrameLayout.LayoutParams(-1,-1);
        View backdrop=new View(this);
        backdrop.setBackgroundColor(0xB9000000);
        backdrop.setAlpha(0f);
        backdrop.setOnClickListener(v->closeProjectMenu());
        menuOverlay.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));

        ScrollView drawerScroll=new ScrollView(this);
        drawerScroll.setFillViewport(false);
        drawerScroll.setVerticalScrollBarEnabled(false);
        drawerScroll.setBackgroundColor(surface);
        LinearLayout drawer=vertical();
        drawer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        drawer.setPadding(d(15),d(34),d(15),d(20));
        drawerScroll.addView(drawer);
        FrameLayout.LayoutParams side=new FrameLayout.LayoutParams(
            d(foldExpanded()?322:288),-1,Gravity.LEFT|Gravity.TOP);
        menuOverlay.addView(drawerScroll,side);
        LinearLayout brand=horizontal();
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        brand.addView(logo,lp(50,50));
        LinearLayout heading=vertical();heading.setPadding(d(10),0,0,0);
        heading.addView(text("SoundCraft",21,true,ink));
        heading.addView(text("MULTITRACK AUDIO STUDIO",10,true,subtle));
        brand.addView(heading);
        drawer.addView(brand,lp(-1,60));
        TextView projectLabel=text(project.name+" · "+project.tracks.size()+" tracks",12,false,subtle);
        projectLabel.setPadding(d(4),d(7),0,d(10));
        drawer.addView(projectLabel,lp(-1,-2));
        separator(drawer);
        menuEntry(drawer,R.drawable.sc_ic_folder,"Projects",
           "Recent projects and project library",()->setTab(4));
        menuEntry(drawer,R.drawable.sc_ic_import,"Import project",
           "Restore a complete SoundCraft project",this::pickProjectArchive);
        menuEntry(drawer,R.drawable.sc_ic_export,"Export project",
           "All tracks, edits and audio files",()->showPackageActions(project));
        menuEntry(drawer,R.drawable.sc_ic_import,"Import audio",
           "Copy audio into the project",this::chooseImport);
        menuEntry(drawer,R.drawable.sc_ic_add,"Add track",
           "Create a new multitrack lane",this::addNewTrack);
        menuEntry(drawer,R.drawable.sc_ic_export,"Export mix",
           "WAV, M4A, AIFF and sharing",()->setTab(2));
        menuEntry(drawer,R.drawable.sc_ic_detect,"Detect tempo",
           "Analyze selected audio for BPM",this::detectTempo);
        menuEntry(drawer,R.drawable.sc_ic_settings,"Project settings",
           "Name, BPM, snap and project files",this::projectSettings);
        menuEntry(drawer,R.drawable.sc_ic_settings,"App settings",
           "Move gesture, haptics and display",()->setTab(3));
        menuEntry(drawer,R.drawable.sc_ic_mixer,"Snap to beat",
           project.snap?"Enabled · align to BPM grid":"Disabled · free clip positioning",
           ()->{project.snap=!project.snap;save();message("Snap "+(project.snap?"ON":"OFF"));});
        menuEntry(drawer,R.drawable.sc_ic_share,"Share SoundCraft app",
           "Send installer APK to another Android device",this::shareInstalledApp);
        menuEntry(drawer,R.drawable.sc_ic_menu,"About SoundCraft","App details",
           ()->new AlertDialog.Builder(this).setTitle("SoundCraft")
             .setMessage("Multitrack editing · Offline audio processing · BPM synchronized timeline")
             .setPositiveButton("Close",null).show());
        screenFrame.addView(menuOverlay,overlayParams);
        drawerScroll.setTranslationX(-d(325));
        drawerScroll.animate().translationX(0).setDuration(210).start();
        backdrop.animate().alpha(1f).setDuration(180).start();
    }
    private void menuEntry(LinearLayout drawer,int icon,String title,String summary,Runnable onTap){
        LinearLayout item=horizontal();
        item.setPadding(d(10),d(6),d(8),d(6));
        item.setBackground(rounded(surfaceVariant,12));
        ImageView img=new ImageView(this);
        img.setImageResource(icon);
        img.setImageTintList(ColorStateList.valueOf(primary));
        item.addView(img,lp(27,27));
        LinearLayout texts=vertical();texts.setPadding(d(12),0,0,0);
        texts.addView(text(title,15,true,ink));
        texts.addView(text(summary,11,false,subtle));
        item.addView(texts,new LinearLayout.LayoutParams(0,-2,1));
        item.setMinimumHeight(d(66));
        item.setContentDescription(title);
        item.setOnClickListener(v->{closeProjectMenu();onTap.run();});
        LinearLayout.LayoutParams params=lp(-1,-2);params.bottomMargin=d(7);
        drawer.addView(item,params);
    }
    private void closeProjectMenu(){
        if(menuOverlay!=null){
            screenFrame.removeView(menuOverlay);
            menuOverlay=null;
        }
        menuOpen=false;
    }
    @Override public void onBackPressed(){
        if(currentTrackDialog!=null&&currentTrackDialog.isShowing()){
            dismissTrackSettings();return;
        }
        if(menuOpen){closeProjectMenu();return;}
        if(tab==3 || tab==2){setTab(0);return;}
        if(inspectorOpen && tab==0){inspectorOpen=false;renderInspector();return;}
        if(tab==0){setTab(4);return;}
        super.onBackPressed();
    }

    private void dismissTrackSettings(){
        if(currentTrackDialog!=null){
            Dialog shown=currentTrackDialog;
            currentTrackDialog=null;
            if(shown.isShowing())shown.dismiss();
        }
    }
    private void addNewTrack(){
        ProjectModel.Track created=project.addTrack();
        selectedTrackId=created.id;
        selectedClipId=-1;
        save();setTab(0);
        message(created.name+" added");
    }
    private void shareInstalledApp(){
        Uri apkUri=new Uri.Builder().scheme("content")
            .authority(getPackageName()+".share").appendPath("app")
            .appendPath("SoundCraft.apk").build();
        Intent intent=new Intent(Intent.ACTION_SEND);
        intent.setType("application/vnd.android.package-archive");
        intent.putExtra(Intent.EXTRA_STREAM,apkUri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("SoundCraft installer",apkUri));
        startActivity(Intent.createChooser(intent,"Share SoundCraft installer"));
    }
    private void projectSettings(){
        String[] options={"Rename project","Tempo and first beat offset","Snap to beat (currently "+(project.snap?"ON":"OFF")+")","Project media storage"};
        new AlertDialog.Builder(this).setTitle("Project settings · "+project.name)
            .setItems(options,(d,idx)->{
                if(idx==0)renameProject();
                else if(idx==1)tempoDialog();
                else if(idx==2){project.snap=!project.snap;save();message("Snap "+(project.snap?"ON":"OFF"));}
                else showProjectMediaInfo();
            }).setNegativeButton("Close",null).show();
    }
    private void showProjectMediaInfo(){
        String folder=ProjectMediaStore.folder(this,project).getAbsolutePath();
        long number=ProjectMediaStore.mediaCount(this,project);
        new AlertDialog.Builder(this).setTitle("Project media")
            .setMessage("Project copies: "+number+" files.\n\nStored privately on this device:\n"+
                folder+"\n\nNew imports preserve both the original-format source copy and the decoded editing copy. Removing a track never changes its source file; unused project copies move into SoundCraft's private Undo recycle bin.")
            .setPositiveButton("Close",null).show();
    }
    // Fixed navigation removed to reclaim vertical editing space.
    private void refreshTempoRow(){refreshProjectHeading();}
    private void createTabs(){
        // No editor/mixer tabs. Tempo is part of scrolling content; transport is fixed.
        tabRow=horizontal();
    }
    private void createFixedTransport(){
        fixedTransport=horizontal();
        fixedTransport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        fixedTransport.setBackground(glass(12,getColor(R.color.sc_neon_cyan),false));
        fixedTransport.setPadding(d(3),d(2),d(3),d(2));
        ImageButton rewind=iconButton(R.drawable.sc_ic_rewind,"Rewind to start",false,()->{
            cursor=0;drawPositions();if(audio.isPlaying())audio.seek(0);
        });
        fixedTransport.addView(rewind,lp(46,46));
        playButton=iconButton(R.drawable.sc_ic_play,"Play project",true,this::togglePlay);
        fixedTransport.addView(playButton,lp(46,46));
        ImageButton stop=iconButton(R.drawable.sc_ic_stop,"Stop playback",false,()->{
            if(recording)toggleRecord();
            else{audio.stopPlayback();updateTransportIcons();}
        });
        fixedTransport.addView(stop,lp(46,46));
        recordButton=iconButton(R.drawable.sc_ic_rec,"Record to selected track",false,this::toggleRecord);
        recordButton.setBackground(jewel(12,0xFFEE3753));
        fixedTransport.addView(recordButton,lp(46,46));
        timeView=text(clock(cursor),14,true,ink);
        timeView.setGravity(Gravity.CENTER);timeView.setTypeface(Typeface.create("monospace",Typeface.BOLD));
        timeView.setBackground(glass(8,getColor(R.color.sc_neon_purple),false));
        timeView.setTextColor(getColor(R.color.sc_night_text));
        timeView.setLetterSpacing(.04f);
        timeView.setContentDescription("Playback timestamp");
        fixedTransport.addView(timeView,new LinearLayout.LayoutParams(0,d(45),1));
        loopToggle=text(project.loopEnabled?"LOOP":"↻",17,true,
                getColor(R.color.sc_neon_cyan));
        loopToggle.setGravity(Gravity.CENTER);
        loopToggle.setMinHeight(d(46));
        loopToggle.setContentDescription("Toggle audio loop");
        loopToggle.setOnClickListener(v->toggleLoop());
        fixedTransport.addView(loopToggle,lp(46,46));
        LinearLayout ab=horizontal();ab.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView a=text("A",12,true,getColor(R.color.sc_neon_cyan));
        a.setGravity(Gravity.CENTER);a.setContentDescription("Set loop start at playhead");
        a.setOnClickListener(v->setLoopPoint(true));
        TextView b=text("B",12,true,getColor(R.color.sc_neon_purple));
        b.setGravity(Gravity.CENTER);b.setContentDescription("Set loop end at playhead");
        b.setOnClickListener(v->setLoopPoint(false));
        ab.addView(a,new LinearLayout.LayoutParams(0,d(46),1));
        ab.addView(b,new LinearLayout.LayoutParams(0,d(46),1));
        ab.setBackground(outlined(getColor(R.color.sc_panel_deep),9,
            getColor(R.color.sc_night_line)));
        fixedTransport.addView(ab,lp(45,46));
        boolean cover=transportRowsForWidthDp(getResources().getConfiguration().screenWidthDp)==2;
        if(cover){
            // Fold cover: distribute the playback controls over two non-scrolling rows.
            fixedTransport.removeView(loopToggle);
            fixedTransport.removeView(ab);
            LinearLayout mainControls=fixedTransport;
            LinearLayout wrapper=vertical();wrapper.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            wrapper.setBackground(outlined(getColor(R.color.sc_panel_lift),12,
                    getColor(R.color.sc_track_border)));
            wrapper.addView(mainControls,lp(-1,46));
            LinearLayout loops=horizontal();
            TextView label=text("LOOP / A - B",11,true,subtle);
            label.setPadding(d(10),0,0,0);
            loops.addView(label,new LinearLayout.LayoutParams(0,d(42),1));
            loops.addView(loopToggle,lp(46,42));
            loops.addView(ab,lp(57,42));
            wrapper.addView(loops,lp(-1,42));
            fixedTransport=wrapper;
        }
        LinearLayout.LayoutParams fp=lp(-1,cover?91:52);
        fp.leftMargin=d(5);fp.rightMargin=d(5);fp.topMargin=d(4);
        root.addView(fixedTransport,fp);
        createRecordingStrip();
        updateTransportIcons();updateUndoButtons();updateLoopControls();
    }

    private void createRecordingStrip(){
        recordingStrip=horizontal();
        recordingStrip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        recordingStrip.setGravity(Gravity.CENTER_VERTICAL);
        recordingStrip.setBackground(glass(12,0xFFFF536D,true));
        recordingStrip.setPadding(d(8),d(4),d(8),d(4));
        recordingStrip.setContentDescription("Live microphone recording and input dBFS meter");
        LinearLayout label=vertical();
        label.setGravity(Gravity.CENTER_VERTICAL);
        recordingState=text("● REC",13,true,0xFFFF6981);
        recordingState.setContentDescription("Recording in progress");
        recordingTime=text("00:00.00",13,true,ink);
        recordingTime.setTypeface(Typeface.create("monospace",Typeface.BOLD));
        label.addView(recordingState,lp(-1,23));
        label.addView(recordingTime,lp(-1,25));
        recordingStrip.addView(label,lp(91,-1));
        LinearLayout stats=vertical();
        stats.setGravity(Gravity.CENTER_VERTICAL);
        recordingLevels=text("RMS −∞ dBFS  ·  PEAK −∞ dBFS",11,true,ink);
        recordingLevels.setContentDescription("Recording input RMS and peak dBFS");
        recordingLevels.setSingleLine();recordingLevels.setEllipsize(TextUtils.TruncateAt.END);
        stats.addView(recordingLevels,lp(-1,24));
        recordingClipWarning=text("NO CLIP",12,true,0xFF67E5AE);
        recordingClipWarning.setContentDescription("No input clipping");
        stats.addView(recordingClipWarning,lp(-1,24));
        recordingStrip.addView(stats,new LinearLayout.LayoutParams(0,-1,1));
        recordingInputMeter=new DbMeterView(this,0xFFFF586E,false);
        recordingInputMeter.setContentDescription("Recording input vertical dBFS meter");
        recordingStrip.addView(recordingInputMeter,lp(34,70));
        LinearLayout.LayoutParams panel=lp(-1,78);
        panel.leftMargin=d(5);panel.rightMargin=d(5);panel.topMargin=d(3);
        root.addView(recordingStrip,panel);
        recordingStrip.setVisibility(recording?View.VISIBLE:View.GONE);
    }
    private static String dbLabel(float linear){
        float db=AudioEngine.dbfs(linear);
        return Float.isInfinite(db)?"−∞":String.format(Locale.US,"%+.1f",db);
    }
    private void updateLiveRecording(AudioEngine.RecordingTelemetry.Snapshot snapshot){
        if(!recording||snapshot==null||tab!=0)return;
        double progress=snapshot.elapsedSeconds();
        cursor=recordStart+progress;
        if(recordingStrip!=null)recordingStrip.setVisibility(View.VISIBLE);
        if(recordingTime!=null)recordingTime.setText(clock(progress));
        if(recordingState!=null){
            boolean bright=(SystemClock.uptimeMillis()/480)%2==0;
            recordingState.setText(bright?"● RECORDING":"● REC");
            recordingState.setTextColor(bright?0xFFFF6A82:0xFFE23D56);
        }
        if(recordButton!=null)recordButton.setAlpha((SystemClock.uptimeMillis()/480)%2==0?1f:.78f);
        if(recordingLevels!=null)recordingLevels.setText(
            "RMS "+dbLabel(snapshot.rms)+" dBFS  ·  PEAK "+dbLabel(snapshot.peak)+" dBFS");
        if(recordingClipWarning!=null){
            boolean clipped=snapshot.clipped();
            recordingClipWarning.setText(clipped?
                "CLIPPING! · "+snapshot.clippedSamples+" overloaded samples":"NO CLIP · INPUT OK");
            recordingClipWarning.setTextColor(clipped?0xFFFF5571:0xFF5EF2B3);
            recordingClipWarning.setContentDescription(clipped?
                "Input clipping detected":"No input clipping");
        }
        if(recordingInputMeter!=null){
            recordingInputMeter.update(new AudioEngine.MeterLevel(snapshot.rms,snapshot.peak),
                true,snapshot.clipped());
        }
        for(int i=1;i<timelines.size()&&i<=project.tracks.size();i++){
            ProjectModel.Track target=project.tracks.get(i-1);
            timelines.get(i).setLiveRecording(recordStart,
                target.id==recordTrackId?snapshot:null);
        }
        extendTimelineForRecording(cursor);
        drawPositions();
        if(timeView!=null)timeView.setText(clock(cursor));
    }
    private void extendTimelineForRecording(double endSeconds){
        if(zoomScroll==null||timelineCanvas==null||endSeconds<0)return;
        int required=(int)Math.ceil((endSeconds+2.5)*pixelsPerSecond*
            getResources().getDisplayMetrics().density);
        if(required>editorWidth){
            editorWidth=Math.min(d(48000),required+d(30));
            android.view.ViewGroup.LayoutParams canvasParams=timelineCanvas.getLayoutParams();
            canvasParams.width=editorWidth;timelineCanvas.setLayoutParams(canvasParams);
            for(TimelineView t:timelines){
                android.view.ViewGroup.LayoutParams params=t.getLayoutParams();
                params.width=editorWidth;t.setLayoutParams(params);
            }
        }
        int playheadPx=(int)(endSeconds*pixelsPerSecond*
            getResources().getDisplayMetrics().density);
        int viewport=zoomScroll.getWidth();
        if(viewport>0){
            int expected=Math.max(0,playheadPx-viewport+d(54));
            if(zoomScroll.getScrollX()<expected)zoomScroll.scrollTo(expected,0);
        }
    }

    private void updateUndoButtons(){
        if(history==null)return;
        if(undoButton!=null){
            undoButton.setEnabled(history.canUndo());
            undoButton.setAlpha(history.canUndo()?1f:.32f);
        }
        if(redoButton!=null){
            redoButton.setEnabled(history.canRedo());
            redoButton.setAlpha(history.canRedo()?1f:.32f);
        }
    }
    private void undoEdit(){restoreEdit(true);}
    private void redoEdit(){restoreEdit(false);}
    private void restoreEdit(boolean isUndo){
        if(history==null)return;
        boolean wasPlaying=audio.isPlaying();
        audio.stopPlayback();
        ProjectModel restored=isUndo?history.undo():history.redo();
        if(restored==null){
            if(wasPlaying)startPlayback();
            message(isUndo?"Nothing to undo":"Nothing to redo");return;
        }
        project=restored;
        try{
            ProjectMediaStore.restoreReferences(this,project);
            ProjectMediaStore.reconcile(this,project);
        }catch(IOException error){
            android.util.Log.e("SoundCraft","Undo media restoration failed",error);
            info("Could not restore some audio: "+error.getMessage());
        }
        if(project.track(selectedTrackId)==null)selectedTrackId=project.tracks.get(0).id;
        if(project.clip(selectedClipId)==null)selectedClipId=-1;
        project.save(this);
        updateUndoButtons();
        setTab(0);
        if(wasPlaying)startPlayback();
        info(isUndo?"Undo completed":"Redo completed");
    }
    private void setTab(int requested){
        int n=requested;
        if(n==1){switchDeck(0);return;}
        int previous=tab;
        if(previous==0 && n!=0 && zoomScroll!=null){
            savedEditorX=zoomScroll.getScrollX();
            savedEditorY=workScroll==null?0:workScroll.getScrollY();
        }
        boolean preserve=(previous==0 && n==0 && zoomScroll!=null);
        int savedX=preserve?zoomScroll.getScrollX():0;
        int savedY=preserve&&workScroll!=null?workScroll.getScrollY():0;
        if(recording&&n!=0){message("Stop recording before leaving the editor");return;}
        tab=n;
        if(n==4)audio.stopPlayback();
        if(n==2 && n!=previous)audio.stopPlayback();
        if(body==null)return;
        body.removeAllViews();timelines.clear();railRows.clear();
        studioDeckContainer=null;studioDeck=null;activeEqPreview=null;
        toolbarMixerAction=null;toolbarEqAction=null;
        dbChannelMeters.clear();dbMasterMeters.clear();
        inspectorPanel=null;inspectorFab=null;mixerFab=null;mixerOverlay=null;trimFab=null;
        workFrame.removeAllViews();
        workFrame.addView(workScroll,new FrameLayout.LayoutParams(-1,-1));
        zoomScroll=null;timelineCanvas=null;
        if(projectBarView!=null)projectBarView.setVisibility(tab==4?View.GONE:View.VISIBLE);
        if(fixedTransport!=null)fixedTransport.setVisibility(tab==4?View.GONE:View.VISIBLE);
        if(recordingStrip!=null)recordingStrip.setVisibility(recording&&tab==0?View.VISIBLE:View.GONE);
        if(undoButton!=null)undoButton.setVisibility(tab==4?View.GONE:View.VISIBLE);
        if(redoButton!=null)redoButton.setVisibility(tab==4?View.GONE:View.VISIBLE);
        if(tab==4){
            renderProjectHome();
        }else if(tab==0){
            renderEditor();
            renderInspector();
            renderMixerFloating();
            renderTrimShortcut();
            workFrame.post(this::balanceEditorHeight);
        }else{
            LinearLayout header=horizontal();
            ImageButton back=iconButton(R.drawable.sc_ic_back,"Back to editor",false,()->setTab(0));
            header.addView(back,lp(48,48));
            header.addView(text(tab==3?"APP SETTINGS":"EXPORT",17,true,ink));
            body.addView(header,lp(-1,52));
            if(tab==3)renderAppSettings();
            else renderExport();
        }
        refreshProjectHeading();refreshTempoRow();
        if(preserve && zoomScroll!=null){
            final int x=savedX,y=savedY;
            workScroll.post(()->{
                workScroll.scrollTo(0,y);
                if(zoomScroll!=null)zoomScroll.scrollTo(x,0);
            });
        }else if(tab==0 && previous!=0 && zoomScroll!=null){
            final int x=savedEditorX,y=savedEditorY;
            workScroll.post(()->{
                workScroll.scrollTo(0,y);
                if(zoomScroll!=null)zoomScroll.scrollTo(x,0);
            });
        }else if(workScroll!=null)workScroll.post(()->workScroll.scrollTo(0,0));
    }

    private void info(String value){if(statusView!=null)statusView.setText(value);}
    private void message(String value){Toast.makeText(this,value,Toast.LENGTH_SHORT).show();info(value);}
    private void save(){
        if(history!=null)history.committed(project);
        project.save(this);
        try{
            ProjectMediaStore.restoreReferences(this,project);
            ProjectMediaStore.reconcile(this,project);
        }catch(IOException error){
            android.util.Log.e("SoundCraft","Project copy maintenance failed",error);
            info("Project audio maintenance error: "+error.getMessage());
        }
        updateUndoButtons();
    }
    private ProjectModel.Track track(){
        ProjectModel.Track t=project.track(selectedTrackId);
        if(t==null&&!project.tracks.isEmpty()){t=project.tracks.get(0);selectedTrackId=t.id;}
        return t;
    }
    private ProjectModel.Clip clip(){return project.clip(selectedClipId);}
    private void renameProject(){
        EditText edit=new EditText(this);edit.setSingleLine(true);edit.setText(project.name);
        new AlertDialog.Builder(this).setTitle("Project name").setView(edit)
                .setPositiveButton("Save",(d,w)->{
                    String name=edit.getText().toString().trim();
                    if(!name.isEmpty()){project.name=name;save();refreshProjectHeading();setTab(tab);}
                }).setNegativeButton("Cancel",null).show();
    }
    /** Home is the project library. No audio is touched until a project is opened. */
    private void renderProjectHome(){
        LinearLayout hero=vertical();
        hero.setPadding(d(15),d(13),d(15),d(11));
        hero.setBackground(glass(16,getColor(R.color.sc_neon_cyan),false));
        TextView kicker=text("YOUR STUDIO",11,true,getColor(R.color.sc_neon_cyan));
        kicker.setLetterSpacing(.12f);
        hero.addView(kicker,lp(-1,23));
        TextView name=text("Projects",29,true,ink);
        name.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        hero.addView(name,lp(-1,42));
        TextView description=text("Pick up where you left off, or start a new session.",12,false,subtle);
        hero.addView(description,lp(-1,35));
        addCard(body,hero);
        LinearLayout actions=horizontal();
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        Button create=button("+  New project",true,this::promptNewProject);
        create.setContentDescription("New project");
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,d(50),1f);
        left.rightMargin=d(6);
        actions.addView(create,left);
        Button importButton=button("Import project",false,this::pickProjectArchive);
        importButton.setContentDescription("Import project");
        actions.addView(importButton,new LinearLayout.LayoutParams(0,d(50),1f));
        LinearLayout.LayoutParams actionsParam=lp(-1,53);
        actionsParam.leftMargin=d(6);actionsParam.rightMargin=d(6);
        actionsParam.bottomMargin=d(18);
        body.addView(actions,actionsParam);

        List<ProjectLibrary.Item> recent=ProjectLibrary.recent(this);
        LinearLayout sectionTitle=horizontal();
        TextView heading=text("RECENT PROJECTS",12,true,subtle);
        heading.setLetterSpacing(.08f);
        sectionTitle.addView(heading,new LinearLayout.LayoutParams(0,d(38),1));
        TextView count=text(recent.size()+" project"+(recent.size()==1?"":"s"),11,false,subtle);
        sectionTitle.addView(count,lp(-2,38));
        LinearLayout.LayoutParams titleParams=lp(-1,38);
        titleParams.leftMargin=d(12);titleParams.rightMargin=d(12);
        body.addView(sectionTitle,titleParams);
        if(recent.isEmpty()){
            LinearLayout empty=card();
            TextView icon=text("◇",34,true,getColor(R.color.sc_neon_cyan));
            icon.setGravity(Gravity.CENTER);
            empty.addView(icon,lp(-1,48));
            TextView text=text("No saved projects yet",17,true,ink);
            text.setGravity(Gravity.CENTER);empty.addView(text,lp(-1,36));
            TextView note=text("Create a project or import a complete .soundcraft archive.",12,false,subtle);
            note.setGravity(Gravity.CENTER);empty.addView(note,lp(-1,48));
            addCard(body,empty);
            return;
        }
        for(ProjectLibrary.Item item:recent)renderProjectRow(item);
        TextView note=text("Sorted by last modified · Projects and audio remain private on this device",
            10,false,subtle);
        note.setPadding(d(12),d(13),d(7),d(18));
        body.addView(note);
    }
    private void renderProjectRow(ProjectLibrary.Item item){
        LinearLayout panel=vertical();
        panel.setBackground(glass(14,getColor(R.color.sc_neon_cyan),
            item.id.equals(project.projectId)));
        panel.setPadding(d(10),d(8),d(9),d(8));
        LinearLayout line=horizontal();
        line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        WaveformLogoView artwork=new WaveformLogoView(this);
        artwork.setContentDescription("Project waveform "+item.name);
        line.addView(artwork,lp(43,49));
        LinearLayout details=vertical();details.setPadding(d(8),0,d(3),0);
        TextView name=text(item.name,16,true,ink);
        name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(name,lp(-1,26));
        String summary=item.trackCount+" tracks  ·  "+item.clipCount+
            " clips  ·  "+clock(item.duration);
        details.addView(text(summary,11,false,subtle),lp(-1,23));
        line.addView(details,new LinearLayout.LayoutParams(0,d(53),1));
        ImageButton export=iconButton(R.drawable.sc_ic_export,
            "Export project "+item.name,false,()->{
                try{showPackageActions(ProjectLibrary.load(this,item.id));}
                catch(Exception error){message("Cannot open project: "+error.getMessage());}
            });
        line.addView(export,lp(48,48));
        panel.addView(line,lp(-1,56));
        LinearLayout bottom=horizontal();
        TextView modified=text("Modified  "+new java.text.SimpleDateFormat(
            "dd MMM yyyy · HH:mm",Locale.US).format(new Date(item.modifiedAt)),11,false,subtle);
        bottom.addView(modified,new LinearLayout.LayoutParams(0,d(43),1));
        Button open=button("OPEN",true,()->openProjectFromLibrary(item.id));
        open.setContentDescription("Open project "+item.name);
        bottom.addView(open,lp(85,48));
        panel.addView(bottom,lp(-1,48));
        panel.setContentDescription("Recent project "+item.name);
        panel.setTag(item.id);
        panel.setOnClickListener(v->openProjectFromLibrary(item.id));
        LinearLayout.LayoutParams params=lp(-1,-2);
        params.leftMargin=d(5);params.rightMargin=d(5);params.bottomMargin=d(9);
        body.addView(panel,params);
    }
    private void promptNewProject(){
        if(busy||recording){message("Finish the current operation first");return;}
        EditText nameInput=new EditText(this);
        nameInput.setSingleLine(true);nameInput.setText("Untitled session");
        nameInput.setTextColor(ink);nameInput.setTextSize(17);
        new AlertDialog.Builder(this).setTitle("New SoundCraft project")
            .setMessage("Every project has its own audio and edit history.")
            .setView(nameInput)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Create",(dialog,which)->{
                try{
                    ProjectModel created=ProjectLibrary.create(this,
                        nameInput.getText().toString());
                    openPreparedProject(created);
                }catch(Exception problem){
                    message("Could not create project: "+problem.getMessage());
                }
            }).show();
    }
    private void openProjectFromLibrary(String id){
        if(busy||recording){message("Finish the current operation first");return;}
        try{
            ProjectModel loaded=ProjectLibrary.load(this,id);
            ProjectMediaStore.restoreReferences(this,loaded);
            ProjectLibrary.activate(this,loaded);
            openPreparedProject(loaded);
        }catch(Exception problem){
            message("Cannot open project: "+problem.getMessage());
        }
    }
    private void openPreparedProject(ProjectModel next){
        audio.stopPlayback();
        dismissTrackSettings();
        if(menuOpen)closeProjectMenu();
        project=next;
        history=new ProjectHistory(this,project);
        selectedTrackId=project.tracks.isEmpty()?-1:project.tracks.get(0).id;
        selectedClipId=-1;cursor=0;
        savedEditorX=0;savedEditorY=0;
        latestExport=null;
        trimMode=false;
        inspectorOpen=false;
        activeDeckMode=0;
        updateUndoButtons();
        setTab(0);
    }
    private void pickProjectArchive(){
        if(busy||recording){message("Finish the current operation first");return;}
        Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("*/*");
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(picker,OPEN_PROJECT_ARCHIVE);
    }
    private void showPackageActions(ProjectModel selected){
        if(busy||recording){message("Finish the current operation first");return;}
        new AlertDialog.Builder(this)
            .setTitle("Export complete project · "+selected.name)
            .setItems(new String[]{"Save .soundcraft to Files","Share .soundcraft archive"},
                (dialog,index)->{
                    if(index==0)saveCompleteProject(selected);
                    else shareCompleteProject(selected);
                })
            .setNegativeButton("Cancel",null).show();
    }
    private void saveCompleteProject(ProjectModel selected){
        pendingProjectExport=selected;
        Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType(ProjectPackage.MIME);
        create.putExtra(Intent.EXTRA_TITLE,ProjectPackage.suggestedName(selected));
        startActivityForResult(create,CREATE_PROJECT_ARCHIVE);
    }
    private void shareCompleteProject(ProjectModel selected){
        final ProjectModel snapshot=ProjectHistory.restore(ProjectHistory.capture(selected));
        background("Preparing portable project",()->{
            File base=getExternalFilesDir(Environment.DIRECTORY_MUSIC);
            if(base==null)throw new IOException("App export folder is unavailable");
            File exportDir=new File(base,"SoundCraft");
            if(!exportDir.isDirectory()&&!exportDir.mkdirs())
                throw new IOException("Could not create project export folder");
            String stem=ProjectPackage.suggestedName(snapshot);
            String unique=stem.substring(0,stem.length()-ProjectPackage.EXTENSION.length())+
                "_"+System.currentTimeMillis()+ProjectPackage.EXTENSION;
            File destination=new File(exportDir,unique);
            File partial=new File(exportDir,unique+".partial");
            boolean success=false;
            try(FileOutputStream output=new FileOutputStream(partial)){
                ProjectPackage.exportProject(this,snapshot,output);
                output.getFD().sync();
                if(!partial.renameTo(destination))throw new IOException("Could not finish project export");
                success=true;
            }finally{
                if(!success){partial.delete();destination.delete();}
            }
            main.post(()->{
                Uri uri=new Uri.Builder().scheme("content")
                    .authority(getPackageName()+".share")
                    .appendPath(destination.getName()).build();
                Intent send=new Intent(Intent.ACTION_SEND);
                send.setType(ProjectPackage.MIME);
                send.putExtra(Intent.EXTRA_STREAM,uri);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri("SoundCraft project",uri));
                startActivity(Intent.createChooser(send,"Share full SoundCraft project"));
            });
        });
    }

    private void renderEditor(){
        if(!getPreferences(0).getBoolean("manualVerticalZoom",false)){
            trackHeightDp=Math.max(62f,Math.min(72f,
                216f/Math.max(1,project.tracks.size())));
        }
        LinearLayout timelineCard=card();
        timelineCard.setPadding(d(3),d(2),d(3),d(3));
        createLoopControls(timelineCard);
        LinearLayout row=horizontal();
        TextView timelineHeading=text("TIMELINE",11,true,subtle);
        timelineHeading.setContentDescription("Timeline editor");
        row.addView(timelineHeading,new LinearLayout.LayoutParams(0,d(34),1));
        ImageButton zoomOut=iconButton(R.drawable.sc_ic_rewind,"Zoom out",false,()->{
            if(zoomScroll!=null)applyTimelineZoom(pixelsPerSecond*.7f,trackHeightDp,zoomScroll.getWidth()/2f,false);
        });
        row.addView(zoomOut,lp(36,34));
        ImageButton zoomIn=iconButton(R.drawable.sc_ic_add,"Zoom in",false,()->{
            if(zoomScroll!=null)applyTimelineZoom(pixelsPerSecond*1.4f,trackHeightDp,zoomScroll.getWidth()/2f,false);
        });
        row.addView(zoomIn,lp(36,34));
        ImageButton fit=iconButton(R.drawable.sc_ic_fit,"Zoom to project",false,this::zoomToProject);
        row.addView(fit,lp(36,34));
        timelineCard.addView(row,lp(-1,34));
        int screenWidth=Math.round(getResources().getConfiguration().screenWidthDp
                *getResources().getDisplayMetrics().density);
        editorRailWidth=foldExpanded()?118:100;
        int visible=Math.max(d(150),screenWidth-d(25)-d(editorRailWidth));
        int trackWidth=timelineWidth(visible);
        editorWidth=trackWidth;

        LinearLayout grid=horizontal();
        grid.setGravity(Gravity.TOP);
        grid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout rail=vertical();rail.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView railTitle=text("TRACKS",10,true,subtle);
        railTitle.setGravity(Gravity.CENTER_VERTICAL);
        railTitle.setPadding(d(4),0,0,0);
        rail.addView(railTitle,lp(-1,24));

        timelineCanvas=vertical();
        timelineCanvas.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        final float px=pixelsPerSecond*getResources().getDisplayMetrics().density;
        TimelineView.Listener listener=new TimelineView.Listener(){
            @Override public void onClip(int id){
                dismissTrackSettings();
                selectedClipId=id;
                ProjectModel.Clip c=clip();
                ProjectModel.Track owner=c==null?null:project.owner(c);
                if(owner!=null)selectedTrackId=owner.id;
                drawPositions();
                updateRailAppearance();
                styleDeckAction(toolbarEqAction,activeDeckMode==1,TrackPalette.colorFor(track()));
                updateTrimShortcut();
                if(activeDeckMode==1)renderDeckContent();
                inspectorOpen=appSettings.autoInspector();renderInspector();
                if(trimMode)info("TRIM ON · Drag the highlighted edge of "+c.name);
            }
            @Override public void onSeek(double time){
                dismissTrackSettings();
                cursor=Math.max(0,time);
                if(audio.isPlaying())audio.seek(cursor);
                drawPositions();
            }
            @Override public void onScrub(double time,boolean commit){
                if(commit)dismissTrackSettings();
                scrubbing=!commit;
                cursor=Math.max(0,Math.min(time,project.duration()+.5));
                drawPositions();
                if(commit&&audio.isPlaying())audio.seek(cursor);
            }
            @Override public void onScrubCancel(){scrubbing=false;}
            @Override public void onMove(int id,double position){
                dismissTrackSettings();
                ProjectModel.Clip c=project.clip(id);if(c==null)return;
                c.start=project.snapTime(position);
                selectedClipId=id;
                ProjectModel.Track owner=project.owner(c);
                if(owner!=null)selectedTrackId=owner.id;
                save();drawPositions();refreshProjectHeading();updateInspector();
                message("Clip moved"+(project.snap?" · snapped to beat":""));
            }
            @Override public void onTrim(int id,boolean left,double time){
                dismissTrackSettings();
                if(!trimMode)return;
                ProjectModel.Clip c=project.clip(id);if(c==null || c.id!=selectedClipId)return;
                double target=project.snap?project.snapTime(time):time;
                if(left){
                    double minimum=c.start-c.inFrame/(double)ProjectModel.RATE;
                    double next=Math.min(c.end()-.05,Math.max(minimum,target));
                    long delta=Math.round((next-c.start)*ProjectModel.RATE);
                    c.inFrame=Math.max(0,c.inFrame+delta);
                    c.start=next;
                }else{
                    long total=new File(c.file).length()/2;
                    double maximum=c.end()+(total-c.outFrame)/(double)ProjectModel.RATE;
                    double end=Math.max(c.start+.05,Math.min(maximum,target));
                    c.outFrame=Math.min(total,c.inFrame+Math.round((end-c.start)*ProjectModel.RATE));
                }
                c.fadeIn=Math.min(c.fadeIn,c.length());c.fadeOut=Math.min(c.fadeOut,c.length());
                selectedClipId=id;save();drawPositions();refreshProjectHeading();updateInspector();message("Trim updated");
            }
        };
        TimelineView ruler=new TimelineView(this,null,px,listener);
        ruler.setGrid(project.bpm,project.beatOffset,appSettings.showBeatGrid());ruler.setPosition(cursor,selectedClipId);
        ruler.setLoop(project.loopStart,project.loopEnd,project.loopEnabled);
        timelines.add(ruler);timelineCanvas.addView(ruler,new LinearLayout.LayoutParams(trackWidth,d(24)));
        for(ProjectModel.Track t:project.tracks){
            LinearLayout railLane=createRailLane(t);
            railRows.add(railLane);
            rail.addView(railLane,new LinearLayout.LayoutParams(-1,d(trackHeightDp)));
            TimelineView wave=new TimelineView(this,t,px,listener);
            wave.setGrid(project.bpm,project.beatOffset,appSettings.showBeatGrid());
            wave.setPosition(cursor,selectedClipId);
            wave.setTrimMode(trimMode);
            wave.setLoop(project.loopStart,project.loopEnd,project.loopEnabled);
            timelines.add(wave);
            timelineCanvas.addView(wave,new LinearLayout.LayoutParams(trackWidth,d(trackHeightDp)));
            View rGap=new View(this),wGap=new View(this);
            rail.addView(rGap,lp(1,2));timelineCanvas.addView(wGap,lp(1,2));
        }
        zoomScroll=new PinchTimelineScroll(this);
        zoomScroll.setOnZoom((factorX,factorY,focusX,focusY)->{
            applyTimelineZoom(pixelsPerSecond*factorX,trackHeightDp*factorY,focusX,false);
        });
        zoomScroll.addView(timelineCanvas,new android.widget.FrameLayout.LayoutParams(trackWidth,-2));
        grid.addView(rail,lp(editorRailWidth,-2));
        grid.addView(zoomScroll,new LinearLayout.LayoutParams(0,-2,1));
        timelineCard.addView(grid,new LinearLayout.LayoutParams(-1,-2));
        if(project.duration()<.01&&!recording){
            space(timelineCard,9);
            TextView empty=text("Import a file or record on a track to get started.",13,false,subtle);
            empty.setGravity(Gravity.CENTER);empty.setPadding(d(6),d(12),d(6),d(12));
            timelineCard.addView(empty);
        }
        addCard(body,timelineCard);
        createStudioToolbar(body);
        createStudioDeck(body);
        if(appSettings.showHints()){
            String delay=appSettings.moveHoldMs()==0?"Drag clips to move":
                String.format(Locale.US,"Hold a clip %.2f s to move",appSettings.moveHoldMs()/1000f);
            TextView tip=text(delay+" · Scissors enable edge Trim · Pinch to zoom.",10,false,subtle);
            tip.setPadding(d(5),d(2),d(5),d(2));body.addView(tip);
        }
    }
    private LinearLayout studioAction(int icon,String label,String description,boolean selected,Runnable action){
        LinearLayout item=vertical();
        item.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        item.setGravity(Gravity.CENTER);
        item.setContentDescription(description);
        ImageView image=new ImageView(this);
        image.setImageResource(icon);
        image.setImageTintList(ColorStateList.valueOf(selected?
                getColor(R.color.sc_neon_cyan):getColor(R.color.sc_night_text)));
        item.addView(image,lp(20,22));
        TextView caption=text(label,10,true,selected?getColor(R.color.sc_neon_cyan):subtle);
        caption.setGravity(Gravity.CENTER);
        item.addView(caption,lp(-1,19));
        item.setBackground(glass(11,getColor(R.color.sc_neon_cyan),selected));
        item.setSelected(selected);
        item.setOnClickListener(v->action.run());
        return item;
    }
    private void styleDeckAction(View target,boolean selected,int hue){
        if(target==null)return;
        target.setSelected(selected);
        target.setBackground(glass(11,hue,selected));
        target.setElevation(selected?d(3):d(.5f));
        if(target instanceof LinearLayout){
            LinearLayout item=(LinearLayout)target;
            if(item.getChildCount()>0 && item.getChildAt(0) instanceof ImageView)
                ((ImageView)item.getChildAt(0)).setImageTintList(
                    ColorStateList.valueOf(selected?hue:ink));
            if(item.getChildCount()>1 && item.getChildAt(1) instanceof TextView)
                ((TextView)item.getChildAt(1)).setTextColor(selected?hue:subtle);
        }
    }
    private void switchDeck(int next){
        if(next!=0 && next!=1)return;
        activeDeckMode=next;
        if(mixerOverlay!=null){workFrame.removeView(mixerOverlay);mixerOverlay=null;}
        mixerOpen=false;
        styleDeckAction(toolbarMixerAction,next==0,getColor(R.color.sc_neon_cyan));
        styleDeckAction(toolbarEqAction,next==1,TrackPalette.colorFor(track()));
        if(studioDeckContainer!=null && tab==0)renderDeckContent();
        if(workFrame!=null)workFrame.post(this::balanceEditorHeight);
    }
    private void createStudioToolbar(LinearLayout parent){
        studioToolbar=horizontal();
        studioToolbar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        studioToolbar.setPadding(d(2),d(2),d(2),d(2));
        studioToolbar.setBackground(glass(12,getColor(R.color.sc_neon_purple),false));
        LinearLayout mixer=studioAction(R.drawable.sc_ic_mixer,"MIXER","Toggle mixer",
            activeDeckMode==0,()->switchDeck(0));
        toolbarMixerAction=mixer;
        studioToolbar.addView(mixer,new LinearLayout.LayoutParams(0,d(52),1));
        LinearLayout eq=studioAction(R.drawable.sc_ic_eq,"EQ",
            "Open selected track equalizer",activeDeckMode==1,()->switchDeck(1));
        toolbarEqAction=eq;
        studioToolbar.addView(eq,new LinearLayout.LayoutParams(0,d(52),1));
        LinearLayout trim=studioAction(R.drawable.sc_ic_scissors,"TRIM",
            trimMode?"Disable trim mode":"Enable trim mode",trimMode,this::toggleTrimMode);
        toolbarTrimAction=trim;
        studioToolbar.addView(trim,new LinearLayout.LayoutParams(0,d(52),1));
        LinearLayout.LayoutParams toolParams=lp(-1,56);toolParams.bottomMargin=d(4);
        parent.addView(studioToolbar,toolParams);
        styleDeckAction(toolbarMixerAction,activeDeckMode==0,getColor(R.color.sc_neon_cyan));
        styleDeckAction(toolbarEqAction,activeDeckMode==1,TrackPalette.colorFor(track()));
        updateTrimShortcut();
    }
    private void createStudioDeck(LinearLayout parent){
        studioDeckContainer=vertical();
        studioDeckContainer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams params=lp(-1,-2);
        params.bottomMargin=d(5);
        parent.addView(studioDeckContainer,params);
        renderDeckContent();
    }
    private void renderDeckContent(){
        if(studioDeckContainer==null)return;
        studioDeckContainer.removeAllViews();
        activeEqPreview=null;
        dbChannelMeters.clear();
        dbMasterMeters.clear();
        if(activeDeckMode==0)renderFullMixer(studioDeckContainer);
        else renderFullEq(studioDeckContainer);
        refreshDbMeters();
        if(workFrame!=null)workFrame.post(this::balanceEditorHeight);
    }
    private void renderFullMixer(LinearLayout parent){
        LinearLayout shell=vertical();
        shell.setBackground(glass(13,getColor(R.color.sc_neon_cyan),false));
        shell.setPadding(d(7),d(5),d(7),d(7));
        LinearLayout heading=horizontal();
        ImageView icon=new ImageView(this);
        icon.setImageResource(R.drawable.sc_ic_mixer);
        icon.setImageTintList(ColorStateList.valueOf(getColor(R.color.sc_neon_cyan)));
        heading.addView(icon,lp(24,28));
        TextView title=text("MIXER · OUTPUT LEVELS (dBFS)",12,true,ink);
        title.setPadding(d(7),0,0,0);
        heading.addView(title,new LinearLayout.LayoutParams(0,d(28),1));
        shell.addView(heading,lp(-1,32));
        LinearLayout channelsAndMaster=horizontal();
        channelsAndMaster.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        boolean spreadTracks=project.tracks.size()<=4;
        scroll.setFillViewport(spreadTracks);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout channels=horizontal();channels.setGravity(Gravity.BOTTOM);
        channels.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for(ProjectModel.Track track:project.tracks){
            LinearLayout strip=miniStrip(track);
            LinearLayout.LayoutParams stripParams=spreadTracks?
                new LinearLayout.LayoutParams(0,d(160),1f):lp(66,160);
            stripParams.rightMargin=d(3);
            channels.addView(strip,stripParams);
        }
        scroll.addView(channels,new FrameLayout.LayoutParams(-2,-1));
        channelsAndMaster.addView(scroll,new LinearLayout.LayoutParams(0,d(160),1));
        LinearLayout master=vertical();
        master.setGravity(Gravity.CENTER_HORIZONTAL);
        master.setBackground(glass(9,getColor(R.color.sc_neon_orange),false));
        TextView name=text("MASTER",10,true,getColor(R.color.sc_neon_orange));
        name.setGravity(Gravity.CENTER);
        master.addView(name,lp(-1,26));
        DbMeterView masterDb=new DbMeterView(this,getColor(R.color.sc_neon_cyan),true);
        masterDb.setContentDescription("MASTER dBFS output meter");
        master.addView(masterDb,new LinearLayout.LayoutParams(-1,0,1));
        dbMasterMeters.add(masterDb);
        channelsAndMaster.addView(master,lp(55,160));
        shell.addView(channelsAndMaster,lp(-1,162));
        parent.addView(shell,lp(-1,208));
        studioDeck=shell;
    }
    private void renderFullEq(LinearLayout parent){
        ProjectModel.Track selected=track();
        if(selected==null&&!project.tracks.isEmpty())selected=project.tracks.get(0);
        if(selected==null)return;
        final ProjectModel.Track eqTrack=selected;
        LinearLayout shell=vertical();
        shell.setBackground(glass(13,TrackPalette.colorFor(eqTrack),false));
        shell.setPadding(d(7),d(5),d(7),d(7));
        LinearLayout head=horizontal();
        ImageView icon=new ImageView(this);
        icon.setImageResource(R.drawable.sc_ic_eq);
        icon.setImageTintList(ColorStateList.valueOf(TrackPalette.colorFor(eqTrack)));
        head.addView(icon,lp(23,32));
        TextView title=text("10-BAND EQ · "+eqTrack.name,12,true,ink);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(d(8),0,0,0);
        head.addView(title,new LinearLayout.LayoutParams(0,d(36),1));
        Button flat=button("FLAT",false,()->{
            Arrays.fill(eqTrack.eq,0);
            save();restartAudioForEffect();renderDeckContent();
        });
        head.addView(flat,lp(62,40));
        shell.addView(head,lp(-1,36));
        EqPreviewView graph=new EqPreviewView(this,eqTrack);
        activeEqPreview=graph;
        graph.setContentDescription("10-band EQ preview");
        shell.addView(graph,lp(-1,75));
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout strips=horizontal();strips.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        strips.setGravity(Gravity.CENTER_VERTICAL);
        String[] labels={"31","62","125","250","500","1k","2k","4k","8k","16k"};
        for(int i=0;i<10;i++){
            LinearLayout strip=equalizerStrip(eqTrack,i,labels[i]);
            strips.addView(strip,lp(52,145));
        }
        scroll.addView(strips,new FrameLayout.LayoutParams(-2,-1));
        shell.addView(scroll,lp(-1,147));
        TextView hint=text("Drag a vertical EQ fader · −12 to +12 dB · swipe sideways for all bands",
            10,false,subtle);
        hint.setPadding(d(5),d(2),0,0);
        shell.addView(hint,lp(-1,15));
        parent.addView(shell,lp(-1,288));
        studioDeck=shell;
    }
    private LinearLayout miniStrip(ProjectModel.Track track){
        LinearLayout strip=vertical();
        strip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        strip.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView name=text(track.name,9,true,ink);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);name.setEllipsize(TextUtils.TruncateAt.END);
        name.setContentDescription("Track settings "+track.name);
        name.setOnClickListener(v->selectOrOpenTrack(track));
        strip.addView(name,lp(-1,18));
        LinearLayout columns=horizontal();
        columns.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        columns.setGravity(Gravity.CENTER);
        VerticalFader fader=new VerticalFader(this,Math.min(1,track.volume/2f),(normalized,done)->{
            track.volume=2f*normalized;
            if(done)save();
        },TrackPalette.colorFor(track));
        fader.setContentDescription(track.name+" mini volume vertical fader");
        columns.addView(fader,lp(38,110));
        DbMeterView meter=new DbMeterView(this,TrackPalette.colorFor(track),false);
        meter.setContentDescription(track.name+" dBFS output meter");
        columns.addView(meter,lp(19,110));
        registerDbMeter(track,meter);
        strip.addView(columns,lp(-1,115));
        TextView caption=text(String.format(Locale.US,"%.0f%%",track.volume*100),9,true,
            TrackPalette.colorFor(track));
        caption.setGravity(Gravity.CENTER);
        strip.addView(caption,lp(-1,18));
        return strip;
    }
    private TextView loopSummary;
    private TextView loopToggle;
    private void renderInspector(){
        if(workFrame==null)return;
        if(inspectorPanel!=null)workFrame.removeView(inspectorPanel);
        if(inspectorFab!=null)workFrame.removeView(inspectorFab);
        inspectorPanel=null;inspectorFab=null;
        if(tab!=0)return;
        if(inspectorOpen){
            LinearLayout panel=vertical();
            panel.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            panel.setBackground(outlined(getColor(R.color.sc_night_raised),16,border));
            panel.setPadding(d(11),d(9),d(11),d(11));
            panel.setElevation(d(12));
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(
                    Math.min(d(238),getResources().getDisplayMetrics().widthPixels-d(36)),
                    -2,Gravity.BOTTOM|Gravity.RIGHT);
            p.rightMargin=d(13);p.bottomMargin=d(78);
            workFrame.addView(panel,p);
            inspectorPanel=panel;
            ProjectModel.Clip selected=clip();
            TextView title=text("CLIP INSPECTOR",11,true,primary);
            panel.addView(title,lp(-1,25));
            if(selected==null){
                TextView helper=text("Select a waveform to fine-tune timing while listening.",13,false,subtle);
                helper.setPadding(0,d(6),0,d(8));panel.addView(helper);
            }else{
                TextView clipName=text(selected.name,13,true,ink);
                clipName.setMaxLines(1);clipName.setEllipsize(TextUtils.TruncateAt.END);
                panel.addView(clipName,lp(-1,24));
                panel.addView(text(clock(selected.start)+"  ·  Position",11,false,subtle),lp(-1,22));
                LinearLayout steps=horizontal();
                String[] names={"1 BEAT","¼ BEAT","10 ms"};
                for(int i=0;i<3;i++){
                    final int index=i;
                    TextView chip=text(names[i],11,true,i==nudgeStepIndex?getColor(R.color.on_primary_container):subtle);
                    chip.setGravity(Gravity.CENTER);chip.setMinHeight(d(48));
                    chip.setBackground(rounded(i==nudgeStepIndex?getColor(R.color.primary_container):surfaceVariant,9));
                    chip.setOnClickListener(v->{nudgeStepIndex=index;renderInspector();});
                    LinearLayout.LayoutParams param=new LinearLayout.LayoutParams(0,d(48),1);
                    param.rightMargin=d(2);steps.addView(chip,param);
                }
                panel.addView(steps,lp(-1,48));
                LinearLayout move=horizontal();
                double amount=nudgeStepIndex==0?60.0/project.bpm:
                        nudgeStepIndex==1?15.0/project.bpm:.01;
                Button backward=button("−",false,()->nudgeClip(selected,-amount));
                backward.setTextSize(22);backward.setContentDescription("Move selected clip backward by chosen step");
                Button forward=button("+",true,()->nudgeClip(selected,amount));
                forward.setTextSize(22);forward.setContentDescription("Move selected clip forward by chosen step");
                move.addView(backward,new LinearLayout.LayoutParams(0,d(48),1));
                move.addView(forward,new LinearLayout.LayoutParams(0,d(48),1));
                panel.addView(move,lp(-1,48));
                LinearLayout bottom=horizontal();
                Button split=button("Split",false,()->{doSplit(selected);updateInspector();});
                Button more=button("More…",false,()->showClipEditor(selected));
                bottom.addView(split,new LinearLayout.LayoutParams(0,d(48),1));
                bottom.addView(more,new LinearLayout.LayoutParams(0,d(48),1));
                panel.addView(bottom,lp(-1,48));
                if(project.hasValidLoop()){
                    TextView note=text("LOOP: edits replay from A",10,true,primary);
                    note.setPadding(0,d(3),0,0);panel.addView(note,lp(-1,17));
                }
            }
        }
        // Clip inspector opens from EDITOR in the studio toolbar.
    }
    private void setTrimMode(boolean enabled){
        trimMode=enabled;
        for(TimelineView wave:timelines)wave.setTrimMode(trimMode);
        updateTrimShortcut();
        info(trimMode?
            "TRIM ON · Select a clip, then drag its highlighted left or right edge":
            "TRIM OFF · Clip edges are protected");
    }
    private void toggleTrimMode(){
        setTrimMode(!trimMode);
    }
    private void updateTrimShortcut(){
        if(toolbarTrimAction!=null){
            toolbarTrimAction.setSelected(trimMode);
            toolbarTrimAction.setContentDescription(trimMode?"Disable trim mode":"Enable trim mode");
            int violet=TrackPalette.colorFor(track());
            toolbarTrimAction.setBackground(outlined(
                trimMode?getColor(R.color.sc_night_high):getColor(R.color.sc_panel_deep),
                10,trimMode?violet:((violet&0x00FFFFFF)|0x88000000)));
            if(toolbarTrimAction instanceof LinearLayout){
                LinearLayout panel=(LinearLayout)toolbarTrimAction;
                if(panel.getChildCount()>0&&panel.getChildAt(0) instanceof ImageView)
                    ((ImageView)panel.getChildAt(0)).setImageTintList(ColorStateList.valueOf(violet));
                if(panel.getChildCount()>1&&panel.getChildAt(1) instanceof TextView)
                    ((TextView)panel.getChildAt(1)).setTextColor(violet);
            }
        }
        if(trimFab==null)return;
        trimFab.setBackground(rounded(trimMode?getColor(R.color.primary_container):surface,14));
        trimFab.setImageTintList(ColorStateList.valueOf(trimMode?primary:subtle));
        trimFab.setContentDescription(trimMode?"Disable trim mode":"Enable trim mode");
        trimFab.setSelected(trimMode);
    }
    private void renderTrimShortcut(){
        // Scissors is in the integrated studio tool strip; no view obscures the timeline.
        updateTrimShortcut();
    }
    private void toggleMixer(){switchDeck(0);}
    private void openEqualizer(ProjectModel.Track selectedTrack){
        if(selectedTrack==null)return;
        selectedTrackId=selectedTrack.id;
        switchDeck(1);
        updateRailAppearance();
    }
    private void renderMixerFloating(){
        // Deliberately no floating popup. The toolbar switches full-width panels.
        if(mixerOverlay!=null&&workFrame!=null){
            workFrame.removeView(mixerOverlay);mixerOverlay=null;
        }
        mixerOpen=false;
    }
    private LinearLayout mixerStrip(ProjectModel.Track t){
        LinearLayout strip=vertical();strip.setGravity(Gravity.CENTER_HORIZONTAL);
        strip.setPadding(d(2),d(2),d(2),d(2));
        strip.setBackground(rounded(surfaceVariant,10));
        TextView name=text(t.name,11,true,ink);
        name.setGravity(Gravity.CENTER);name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        strip.addView(name,lp(-1,22));
        TextView value=text(Math.round(t.volume*100)+"%",11,true,primary);
        value.setGravity(Gravity.CENTER);strip.addView(value,lp(-1,22));
        VerticalFader slider=new VerticalFader(this,Math.min(1,t.volume/2f),(normalized,finished)->{
            t.volume=normalized*2;
            value.setText(Math.round(t.volume*100)+"%");
            if(finished)save();
        },TrackPalette.colorFor(t));
        slider.setContentDescription(t.name+" volume vertical fader");
        strip.addView(slider,new LinearLayout.LayoutParams(-1,0,1));
        Button eq=button("EQ",false,()->openEqualizer(t));
        eq.setContentDescription("Open EQ for "+t.name);
        strip.addView(eq,lp(-1,48));
        return strip;
    }
    private LinearLayout equalizerStrip(ProjectModel.Track t,int band,String name){
        LinearLayout strip=vertical();strip.setGravity(Gravity.CENTER_HORIZONTAL);
        strip.setPadding(d(1),d(1),d(1),d(1));
        TextView label=text(name,11,true,ink);label.setGravity(Gravity.CENTER);
        strip.addView(label,lp(-1,19));
        TextView value=text(String.format(Locale.US,"%+.0f",t.eq[band]),11,true,
             TrackPalette.colorFor(t));
        value.setGravity(Gravity.CENTER);
        strip.addView(value,lp(-1,17));
        VerticalFader slider=new VerticalFader(this,(t.eq[band]+12f)/24f,(normalized,finished)->{
            t.eq[band]=-12f+normalized*24f;
            value.setText(String.format(Locale.US,"%+.1f",t.eq[band]));
            if(activeEqPreview!=null)activeEqPreview.invalidate();
            if(finished){save();restartAudioForEffect();}
        },TrackPalette.colorFor(t));
        slider.setContentDescription(name+" Hz EQ vertical fader");
        strip.addView(slider,new LinearLayout.LayoutParams(-1,0,1));
        TextView unit=text("dB",10,false,subtle);unit.setGravity(Gravity.CENTER);
        strip.addView(unit,lp(-1,13));
        return strip;
    }
    private void restartAudioForEffect(){
        if(audio.isPlaying()){
            if(project.hasValidLoop())audio.restartLoop(project);
            else audio.seek(cursor);
        }
    }
    private void updateInspector(){
        if(inspectorOpen)renderInspector();
    }
    private void nudgeClip(ProjectModel.Clip c,double seconds){
        if(c==null)return;
        c.start=Math.max(0,c.start+seconds);
        selectedClipId=c.id;
        ProjectModel.Track t=project.owner(c);
        if(t!=null)selectedTrackId=t.id;
        save();drawPositions();refreshProjectHeading();
        if(zoomScroll!=null && editorWidth<timelineWidth(zoomScroll.getWidth()))
            applyTimelineZoom(pixelsPerSecond,trackHeightDp,0,false);
        updateInspector();
        if(audio.isPlaying()){
            if(project.hasValidLoop())audio.restartLoop(project);
            else audio.seek(cursor);
        }
    }
    private void createLoopControls(LinearLayout parent){
        loopSummary=text("",10,false,subtle);
        loopSummary.setMaxLines(1);
        loopSummary.setEllipsize(TextUtils.TruncateAt.END);
        loopSummary.setPadding(d(4),0,d(4),0);
        parent.addView(loopSummary,lp(-1,15));
        updateLoopControls();
    }

    private void setLoopPoint(boolean beginning){
        double point=Math.max(0,Math.min(cursor,Math.max(project.duration(),cursor)));
        if(beginning){
            project.loopStart=point;
            if(project.loopEnd<=point+.05){
                project.loopEnd=0;
                project.loopEnabled=false;
            }
        }else{
            if(point<=project.loopStart+.05){
                message("Place playhead after A before setting B");return;
            }
            project.loopEnd=point;
            project.loopEnabled=true;
        }
        save();updateLoopControls();
        if(audio.isPlaying())audio.restartLoop(project);
    }
    private void toggleLoop(){
        if(!project.hasValidLoop() && !project.loopEnabled){
            if(project.loopEnd<=project.loopStart+.05){
                project.loopStart=0;
                project.loopEnd=Math.min(project.duration(),Math.max(1,4*60.0/project.bpm));
            }
            if(project.loopEnd<=project.loopStart+.05){
                message("Add audio and set loop points A and B");return;
            }
        }
        project.loopEnabled=!project.loopEnabled;
        save();updateLoopControls();
        if(project.loopEnabled && audio.isPlaying())audio.seek(project.loopStart);
    }
    private void updateLoopControls(){
        if(loopSummary!=null){
            String range=String.format(Locale.US,"LOOP  A %s     B %s",clock(project.loopStart),clock(project.loopEnd));
            loopSummary.setText(range);
        }
        if(loopToggle!=null){
            loopToggle.setText("↻");
            loopToggle.setTextColor(project.loopEnabled?getColor(R.color.sc_neon_cyan):subtle);
            loopToggle.setBackground(outlined(
                project.loopEnabled?getColor(R.color.sc_panel_lift):getColor(R.color.sc_panel_deep),
                9,project.loopEnabled?getColor(R.color.sc_neon_cyan):getColor(R.color.sc_track_border)));
        }
        for(TimelineView t:timelines)t.setLoop(project.loopStart,project.loopEnd,project.loopEnabled);
    }
    private void selectOrOpenTrack(ProjectModel.Track t){
        if(t==null)return;
        if(selectedTrackId!=t.id){
            dismissTrackSettings();
            selectedTrackId=t.id;
            selectedClipId=-1;
            setTab(0);
            info(t.name+" selected");
        }else{
            showTrackSettings(t);
        }
    }
    private LinearLayout createRailLane(ProjectModel.Track t){
        LinearLayout lane=vertical();lane.setGravity(Gravity.CENTER_VERTICAL);
        lane.setPadding(d(2),d(1),d(2),d(1));
        lane.setBackground(outlined(getColor(R.color.sc_panel_deep),8,
            getColor(R.color.sc_track_border)));
        TextView name=text(t.name,11,true,ink);
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setMaxLines(1);name.setEllipsize(TextUtils.TruncateAt.END);
        name.setContentDescription("Track settings "+t.name);
        name.setPadding(d(4),0,d(2),0);
        name.setOnClickListener(v->selectOrOpenTrack(t));
        name.setOnLongClickListener(v->{selectOrOpenTrack(t);return true;});
        lane.addView(name,new LinearLayout.LayoutParams(-1,0,1f));
        LinearLayout toggles=horizontal();
        toggles.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        for(int slot=0;slot<2;slot++){
            final boolean isMute=slot==0;
            TextView toggle=text(isMute?"M":"S",12,true,subtle);
            toggle.setGravity(Gravity.CENTER);
            toggle.setContentDescription((isMute?"Mute ":"Solo ")+t.name);
            toggle.setOnClickListener(v->{
                if(isMute)t.mute=!t.mute;
                else t.solo=!t.solo;
                save();updateRailAppearance();
            });
            toggles.addView(toggle,new LinearLayout.LayoutParams(0,d(44),1));
        }
        lane.addView(toggles,lp(-1,44));
        styleRailLane(lane,t);
        return lane;
    }
    private void styleRailLane(LinearLayout lane,ProjectModel.Track t){
        int color=TrackPalette.colorFor(t);
        boolean activeCapture=recording&&t.id==recordTrackId;
        lane.setBackground(glass(9,activeCapture?0xFFFF536C:color,
            activeCapture||t.id==selectedTrackId));
        lane.setElevation(t.id==selectedTrackId?d(2):d(.5f));
        if(lane.getChildCount()<2)return;
        TextView name=(TextView)lane.getChildAt(0);
        String title=(activeCapture?"● REC · ":
            project.armedTrackId==t.id?"● ":"▏")+t.name;
        SpannableString sp=new SpannableString(title);
        sp.setSpan(new ForegroundColorSpan(activeCapture?0xFFFF617B:color),
            0,title.indexOf(t.name),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        name.setText(sp);name.setTextColor(ink);
        LinearLayout controls=(LinearLayout)lane.getChildAt(1);
        for(int i=0;i<2;i++){
            TextView chip=(TextView)controls.getChildAt(i);
            boolean active=i==0?t.mute:t.solo;
            int activeColor=i==0?getColor(R.color.sc_neon_pink):getColor(R.color.sc_neon_orange);
            chip.setTextColor(active?activeColor:ink);
            chip.setBackground(new InsetDrawable(
                glass(8,active?activeColor:color,active),
                d(4),d(5),d(4),d(5)));
            chip.setTextSize(12);
            chip.setLetterSpacing(.05f);
        }
    }

    private void showTrackSettings(ProjectModel.Track t){
        if(t==null||t.id!=selectedTrackId)return;
        Dialog dialog=new Dialog(this);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(ignored->{
            if(currentTrackDialog==dialog)currentTrackDialog=null;
        });
        currentTrackDialog=dialog;
        LinearLayout box=vertical();
        box.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.setPadding(d(18),d(13),d(18),d(16));
        box.setBackground(outlined(getColor(R.color.sc_panel_lift),20,
                getColor(R.color.sc_night_line)));
        LinearLayout titleRow=horizontal();
        titleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView title=text("TRACK SETTINGS",19,true,ink);
        titleRow.addView(title,new LinearLayout.LayoutParams(0,d(48),1));
        ImageButton dismiss=iconButton(R.drawable.sc_ic_close,
            "Close track settings",false,dialog::dismiss);
        dismiss.setImageTintList(ColorStateList.valueOf(subtle));
        titleRow.addView(dismiss,lp(48,48));
        ImageButton delete=iconButton(R.drawable.sc_ic_trash,"Delete track",false,()->{
            dialog.dismiss();
            new AlertDialog.Builder(this)
                .setTitle("Delete "+t.name+"?")
                .setMessage("Remove this track and its unused project copies? Your original audio files remain untouched. You can Undo this action.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Delete",(confirmation,which)->{
                    audio.stopPlayback();
                    project.tracks.remove(t);
                    if(project.tracks.isEmpty())project.addTrack();
                    if(project.armedTrackId==t.id)project.armedTrackId=project.tracks.get(0).id;
                    selectedTrackId=project.armedTrackId;
                    selectedClipId=-1;save();setTab(0);
                }).show();
        });
        delete.setImageTintList(ColorStateList.valueOf(getColor(R.color.sc_neon_pink)));
        titleRow.addView(delete,lp(48,48));
        box.addView(titleRow,lp(-1,48));
        TextView helper=text("Name, color, recording and effects",12,false,subtle);
        helper.setPadding(0,0,0,d(9));box.addView(helper);
        box.addView(text("TRACK NAME",11,true,getColor(R.color.sc_neon_cyan)),lp(-1,24));
        EditText nameInput=new EditText(this);
        nameInput.setSingleLine(true);nameInput.setText(t.name);
        nameInput.setTextColor(ink);nameInput.setTextSize(16);
        nameInput.setHint("e.g. Guitar, Vocals, Drums");
        nameInput.setHintTextColor(subtle);
        box.addView(nameInput,lp(-1,50));
        space(box,10);
        box.addView(text("TRACK COLOR",11,true,getColor(R.color.sc_neon_cyan)),lp(-1,24));
        final int[] chosenColor={TrackPalette.colorFor(t)};
        final ArrayList<View> colorViews=new ArrayList<>();
        final Runnable[] refresh=new Runnable[1];
        refresh[0]=()->{
            for(int i=0;i<colorViews.size();i++){
                boolean selected=TrackPalette.COLORS[i]==chosenColor[0];
                GradientDrawable bg=new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(TrackPalette.COLORS[i]);
                bg.setStroke(d(selected?4:2),selected?0xFFF6F8FF:
                    getColor(R.color.sc_panel_deep));
                colorViews.get(i).setBackground(bg);
                colorViews.get(i).setSelected(selected);
            }
        };
        for(int row=0;row<2;row++){
            LinearLayout swatchRow=horizontal();
            swatchRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for(int column=0;column<4;column++){
                final int index=row*4+column;
                LinearLayout holder=horizontal();holder.setGravity(Gravity.CENTER);
                View circle=new View(this);
                circle.setContentDescription("Track color "+TrackPalette.LABELS[index]);
                colorViews.add(circle);
                circle.setOnClickListener(v->{
                    chosenColor[0]=TrackPalette.COLORS[index];
                    refresh[0].run();
                });
                holder.addView(circle,lp(32,32));
                LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,d(48),1f);
                swatchRow.addView(holder,hp);
            }
            box.addView(swatchRow,lp(-1,48));
        }
        refresh[0].run();
        space(box,6);
        CheckBox arm=new CheckBox(this);
        arm.setText("Record to this track");arm.setTextSize(14);
        arm.setTextColor(ink);arm.setMinHeight(d(48));
        arm.setChecked(project.armedTrackId==t.id);
        arm.setOnClickListener(v->{
            project.armedTrackId=t.id;selectedTrackId=t.id;save();
            arm.setChecked(true);updateRailAppearance();
        });
        box.addView(arm,lp(-1,48));
        space(box,9);
        LinearLayout actions=horizontal();
        Button effects=button("EQ / Mixer",false,()->{
            dialog.dismiss();setTab(1);
        });
        actions.addView(effects,new LinearLayout.LayoutParams(0,d(48),1));
        Button saveButton=button("Save",true,()->{
            String newName=nameInput.getText().toString().trim();
            if(newName.isEmpty()){message("Enter a track name");return;}
            t.name=newName;
            t.color=chosenColor[0];
            save();dialog.dismiss();setTab(0);
        });
        actions.addView(saveButton,new LinearLayout.LayoutParams(0,d(48),1));
        box.addView(actions);
        Button close=button("CLOSE",false,dialog::dismiss);
        close.setContentDescription("Close track settings");
        box.addView(close,lp(-1,48));
        FrameLayout wrapper=new FrameLayout(this);
        wrapper.setPadding(d(10),0,d(10),d(9));
        wrapper.addView(box,new FrameLayout.LayoutParams(-1,-2));
        dialog.setContentView(wrapper);
        dialog.show();
        Window window=dialog.getWindow();
        if(window!=null){
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setDimAmount(.45f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setLayout(-1,-2);
            window.setGravity(Gravity.BOTTOM);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            // Outside taps are allowed to reach timeline clips; close settings on outside touch.
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
                            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
            window.getDecorView().setOnTouchListener((view,event)->{
                if(event.getActionMasked()==MotionEvent.ACTION_OUTSIDE){
                    dismissTrackSettings();
                    return true;
                }
                return false;
            });
        }
    }
    private void updateRailAppearance(){
        if(tab!=0)return;
        for(int i=0;i<railRows.size()&&i<project.tracks.size();i++)
            styleRailLane((LinearLayout)railRows.get(i),project.tracks.get(i));
    }
    private TextView railToggle(String label,String desc,boolean active,Runnable action){
        TextView b=text(label,13,true,active?getColor(R.color.on_primary_container):subtle);
        b.setGravity(Gravity.CENTER);b.setMinHeight(d(48));b.setContentDescription(desc);
        b.setBackground(rounded(active?getColor(R.color.primary_container):surface,9));
        b.setOnClickListener(v->action.run());
        return b;
    }
    private int timelineWidth(int minViewport){
        double duration=Math.max(10,project.duration()+2);
        double w=duration*pixelsPerSecond*getResources().getDisplayMetrics().density;
        return (int)Math.min(d(48000),Math.max(minViewport,Math.ceil(w)));
    }
    private boolean zoomUpdatePending=false;
    private int requestedScrollX=-1;
    private void applyTimelineZoom(float requestedPps,float requestedHeight,float focusX,boolean resetLeft){
        if(zoomScroll==null||timelineCanvas==null)return;
        float newScale=Math.max(.30f,Math.min(260f,requestedPps));
        float newHeight=Math.max(58f,Math.min(255f,requestedHeight));
        float density=getResources().getDisplayMetrics().density;
        float oldPx=pixelsPerSecond*density;
        int oldScroll=requestedScrollX>=0?requestedScrollX:zoomScroll.getScrollX();
        float atTime=(oldScroll+Math.max(0,focusX))/Math.max(.01f,oldPx);
        if(Math.abs(newHeight-trackHeightDp)>1.5f)
            getPreferences(0).edit().putBoolean("manualVerticalZoom",true).apply();
        pixelsPerSecond=newScale;trackHeightDp=newHeight;
        int width=timelineWidth(zoomScroll.getWidth());
        editorWidth=width;
        android.view.ViewGroup.LayoutParams canvasParams=timelineCanvas.getLayoutParams();
        canvasParams.width=width;timelineCanvas.setLayoutParams(canvasParams);
        for(int i=0;i<timelines.size();i++){
            TimelineView view=timelines.get(i);
            view.setScale(newScale*density);
            android.view.ViewGroup.LayoutParams params=view.getLayoutParams();
            params.width=width;params.height=i==0?d(24):d(newHeight);
            view.setLayoutParams(params);
        }
        for(View header:railRows){
            android.view.ViewGroup.LayoutParams params=header.getLayoutParams();
            params.height=d(newHeight);header.setLayoutParams(params);
        }
        int target=resetLeft?0:Math.max(0,Math.round(atTime*newScale*density-focusX));
        requestedScrollX=target;
        if(!zoomUpdatePending){
            zoomUpdatePending=true;
            zoomScroll.post(()->{
                zoomUpdatePending=false;
                if(zoomScroll!=null&&requestedScrollX>=0){
                    zoomScroll.scrollTo(requestedScrollX,0);
                    requestedScrollX=-1;
                }
            });
        }
    }
    private void zoomToProject(){
        if(tab!=0){
            setTab(0);
            if(zoomScroll!=null)zoomScroll.post(this::zoomToProject);
            return;
        }
        if(zoomScroll==null)return;
        float scale=Math.max(.30f,Math.min(260f,
            (zoomScroll.getWidth()-d(20))/
             (getResources().getDisplayMetrics().density*(float)Math.max(2,project.duration()+.5))));
        applyTimelineZoom(scale,trackHeightDp,0,true);
        info("Project fitted to timeline");
    }
    private void drawPositions(){
        if(timeView!=null)timeView.setText(clock(cursor));
        for(TimelineView t:timelines)t.setPosition(cursor,selectedClipId);
        for(SoundBarsView meter:soundBars)meter.setPosition(cursor,audio.isPlaying());
        refreshDbMeters();
    }
    private void registerDbMeter(ProjectModel.Track t,DbMeterView meter){
        dbChannelMeters.computeIfAbsent(t.id,key->new ArrayList<>()).add(meter);
    }
    private void refreshDbMeters(){
        AudioEngine.MeterSnapshot levels=audio.meters();
        boolean playback=audio.isPlaying();
        for(Map.Entry<Integer,ArrayList<DbMeterView>> entry:dbChannelMeters.entrySet()){
            AudioEngine.MeterLevel measure=levels.track(entry.getKey());
            for(DbMeterView view:entry.getValue())view.update(measure,playback,false);
        }
        for(DbMeterView master:dbMasterMeters)
            master.update(levels.master,playback,levels.clippedBeforeLimiter);
    }
    private void zoomDialog(){
        String[] options={"Compact","Normal","Detailed"};
        new AlertDialog.Builder(this).setTitle("Timeline zoom").setSingleChoiceItems(options,
                pixelsPerSecond<25?0:pixelsPerSecond<60?1:2,(d,index)->{
            pixelsPerSecond=index==0?18:index==1?32:70;
            d.dismiss();setTab(0);
        }).setNegativeButton("Cancel",null).show();
    }
    private void togglePlay(){
        if(recording){message("Stop recording before playback");return;}
        if(audio.isPlaying()){audio.stopPlayback();updateTransportIcons();return;}
        startPlayback();
    }
    private void startPlayback(){
        if(project.duration()<.01){message("Import or record audio first");return;}
        if(project.hasValidLoop()&&!project.inLoop(cursor))cursor=project.loopStart;
        else if(cursor>=project.duration())cursor=0;
        audio.play(project,cursor,(position,done)->main.post(()->{
            if(tab!=0)return;
            if(position>=0){
                if(!scrubbing){cursor=position;drawPositions();}
            }else message("Playback failed");
            if(done)updateTransportIcons();
        }));
        updateTransportIcons();
    }
    private void chooseImport(){
        if(busy||recording){message("Finish current operation first");return;}
        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        open.addCategory(Intent.CATEGORY_OPENABLE);
        open.setType("audio/*");
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(open,OPEN_AUDIO);
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(result!=RESULT_OK||data==null)return;
        if(req==OPEN_AUDIO && data.getData()!=null){
            Uri u=data.getData();String name=getDisplayName(u);
            final int target=track()==null?-1:track().id;
            final double at=project.snapTime(cursor);
            background("Importing "+name,()->{
                // Preserve original bytes under sources/, then render an independent PCM copy.
                File originalCopy=ProjectMediaStore.copyOriginal(this,project,u,name);
                AudioEngine.AudioData decoded=AudioEngine.decode(this,Uri.fromFile(originalCopy));
                File projectAudio=ProjectMediaStore.adoptAudio(this,project,decoded.file,name);
                main.post(()->{
                    ProjectModel.Track t=project.track(target);
                    if(t==null)t=project.addTrack();
                    ProjectModel.Clip c=project.addClip(t,projectAudio.getAbsolutePath(),name,decoded.frames,at);
                    c.sourceCopy=originalCopy.getAbsolutePath();
                    selectedTrackId=t.id;selectedClipId=c.id;
                    save();setTab(0);message("Imported and copied into project: "+name);
                });
            });
        } else if(req==OPEN_PROJECT_ARCHIVE&&data.getData()!=null){
            Uri uri=data.getData();
            background("Importing full SoundCraft project",()->{
                ProjectModel imported;
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null)throw new FileNotFoundException("Selected archive could not be opened");
                    imported=ProjectPackage.importProject(this,in);
                }
                main.post(()->{
                    openPreparedProject(imported);
                    message("Project imported with all tracks and audio");
                });
            });
        } else if(req==CREATE_PROJECT_ARCHIVE&&data.getData()!=null){
            Uri uri=data.getData();
            final ProjectModel exported=pendingProjectExport;
            pendingProjectExport=null;
            if(exported!=null){
                final ProjectModel snapshot=ProjectHistory.restore(ProjectHistory.capture(exported));
                background("Exporting full SoundCraft project",()->{
                    try(OutputStream output=getContentResolver().openOutputStream(uri,"w")){
                        if(output==null)throw new IOException("Selected destination cannot be written");
                        ProjectPackage.exportProject(this,snapshot,output);
                        output.flush();
                    }
                    main.post(()->message("Portable SoundCraft project saved"));
                });
            }
        } else if(req==CREATE_EXPORT&&data.getData()!=null&&latestExport!=null){
            Uri u=data.getData();File src=latestExport;
            background("Saving file",()->{
                try(InputStream in=new FileInputStream(src);
                    OutputStream out=getContentResolver().openOutputStream(u)){
                    if(out==null)throw new IOException("Cannot write selected destination");
                    byte[] buffer=new byte[32768];int count;
                    while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
                }
                main.post(()->message("Saved file successfully"));
            });
        }
    }
    private String getDisplayName(Uri uri){
        String fallback=uri.getLastPathSegment()==null?"Recording":uri.getLastPathSegment();
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return c.getString(0);
        }catch(Exception ignored){}
        return fallback;
    }
    private void toggleRecord(){
        if(recording){
            main.removeCallbacks(recordingTicker);
            AudioEngine.Recorder capture=recorder;
            recording=false;
            recorder=null;
            double end=cursor;
            try{
                if(capture==null)throw new IOException("Recording device disappeared");
                AudioEngine.RecordingTelemetry.Snapshot finalStats=capture.snapshot();
                end=recordStart+finalStats.elapsedSeconds();
                AudioEngine.AudioData data=capture.stop();
                File projectRecording=ProjectMediaStore.adoptAudio(this,project,data.file,"Recording");
                ProjectModel.Track dest=project.track(recordTrackId);
                if(dest==null)dest=project.addTrack();
                ProjectModel.Clip clip=project.addClip(dest,projectRecording.getAbsolutePath(),
                    "Recording "+(dest.clips.size()+1),data.frames,recordStart);
                selectedTrackId=dest.id;selectedClipId=clip.id;
                cursor=recordStart+data.frames/(double)ProjectModel.RATE;
                save();setTab(0);
                String outcome="Recording saved · "+clock(data.frames/(double)ProjectModel.RATE);
                if(finalStats.clipped())outcome+=" · INPUT CLIPPED!";
                message(outcome);
            }catch(Exception ex){
                cursor=end;
                setTab(0);
                message("Recording error: "+ex.getMessage());
            }finally{
                if(recordingInputMeter!=null)recordingInputMeter.update(null,false,false);
                updateTransportIcons();
                updateRailAppearance();
                drawPositions();
            }
            return;
        }
        if(busy){message("Finish current operation first");return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_PERMISSION);return;
        }
        try{
            audio.stopPlayback();
            ProjectModel.Track target=project.track(project.armedTrackId);
            if(target==null)target=track();
            recordTrackId=target==null?project.addTrack().id:target.id;
            recordStart=project.snapTime(cursor);
            cursor=recordStart;
            recorder=new AudioEngine.Recorder(this);
            recorder.start();
            recording=true;
            selectedTrackId=recordTrackId;
            selectedClipId=-1;
            setTab(0);
            updateTransportIcons();
            updateRailAppearance();
            updateLiveRecording(recorder.snapshot());
            main.removeCallbacks(recordingTicker);
            main.postDelayed(recordingTicker,95);
            info("● RECORDING · Live input dBFS and waveform · tap REC or STOP to finish");
        }catch(Exception ex){
            main.removeCallbacks(recordingTicker);
            recording=false;recorder=null;
            updateTransportIcons();
            message("Cannot record: "+ex.getMessage());
        }
    }
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(req,permissions,grants);
        if(req==MIC_PERMISSION){
            if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)toggleRecord();
            else message("Microphone permission is required for recording");
        }
    }
    private void tempoDialog(){
        LinearLayout form=vertical();form.setPadding(d(22),d(8),d(22),0);
        form.addView(text("Tempo (BPM)",13,true,ink));
        EditText bpm=new EditText(this);bpm.setSingleLine();bpm.setText(String.format(Locale.US,"%.2f",project.bpm));
        bpm.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        form.addView(bpm);
        form.addView(text("First beat offset in seconds",13,true,ink));
        EditText offset=new EditText(this);offset.setSingleLine();
        offset.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);
        offset.setText(String.format(Locale.US,"%.3f",project.beatOffset));
        form.addView(offset);
        new AlertDialog.Builder(this).setTitle("Beat grid").setView(form)
                .setPositiveButton("Apply",(dialog,which)->{
                    try{
                        double value=Double.parseDouble(bpm.getText().toString());
                        double phase=Double.parseDouble(offset.getText().toString());
                        if(value<35||value>300)throw new IllegalArgumentException();
                        project.bpm=value;project.beatOffset=phase;
                        save();setTab(tab);
                    }catch(Exception ex){message("Enter a BPM between 35 and 300 and a valid offset");}
                }).setNegativeButton("Cancel",null).show();
    }
    private void detectTempo(){
        if(busy||recording){message("Finish current operation first");return;}
        ProjectModel.Clip c=clip();
        if(c==null){
            ProjectModel.Track t=track();if(t!=null&&!t.clips.isEmpty())c=t.clips.get(0);
        }
        if(c==null){message("Import or record a rhythmic clip first");return;}
        ProjectModel.Clip source=c;
        background("Analyzing beats",()->{
            BeatDetector.Result result=BeatDetector.detect(source);
            main.post(()->{
                new AlertDialog.Builder(this)
                    .setTitle(String.format(Locale.US,"Detected %.1f BPM",result.bpm))
                    .setMessage("Use this tempo and align the shared beat grid for every track?\n\nAutomatic detection may identify half-time or double-time. You can adjust it afterward.")
                    .setPositiveButton("Use tempo",(d,w)->{
                        project.bpm=Math.round(result.bpm*10)/10.0;
                        project.beatOffset=result.offset;
                        project.snap=true;save();setTab(0);
                        message("Beat grid aligned across tracks");
                    }).setNegativeButton("Cancel",null).show();
            });
        });
    }

    private void doSplit(ProjectModel.Clip c){
        if(c==null)return;
        if(project.split(c,cursor)){
            save();drawPositions();refreshProjectHeading();updateInspector();
            if(audio.isPlaying()&&project.hasValidLoop())audio.restartLoop(project);
            message("Clip split · Undo is available");
        }else message("Position playhead inside the clip before splitting");
    }
    private void rejoinOldSplit(ProjectModel.Clip c){
        if(c==null)return;
        ProjectModel.Track track=project.owner(c);
        if(track==null||!project.rejoinSplit(c)){
            message("No adjacent matching split found");return;
        }
        if(project.clip(selectedClipId)==null){
            for(ProjectModel.Clip one:track.clips)
                if(one.file.equals(c.file)&&one.inFrame<=c.inFrame&&one.outFrame>=c.outFrame){
                    selectedClipId=one.id;break;
                }
        }
        save();drawPositions();refreshProjectHeading();updateInspector();
        if(audio.isPlaying()&&project.hasValidLoop())audio.restartLoop(project);
        message("Adjacent split rejoined");
    }
    private void nudge(ProjectModel.Clip c,int direction){
        nudgeClip(c,direction*60.0/Math.max(35,project.bpm));
    }
    private void trimTo(ProjectModel.Clip c,boolean fromStart){
        if(c==null||cursor<=c.start+.02||cursor>=c.end()-.02){
            message("Playhead must be inside the clip");return;
        }
        if(fromStart){
            long frames=Math.round((cursor-c.start)*ProjectModel.RATE);
            c.inFrame+=frames;c.start=cursor;
        }else{
            c.outFrame-=Math.round((c.end()-cursor)*ProjectModel.RATE);
        }
        c.fadeIn=Math.min(c.fadeIn,c.length());c.fadeOut=Math.min(c.fadeOut,c.length());
        save();setTab(0);message("Trim applied");
    }
    private void showClipEditor(ProjectModel.Clip c){
        if(c==null)return;
        selectedClipId=c.id;
        LinearLayout panel=vertical();panel.setPadding(d(16),d(4),d(16),d(4));
        panel.addView(text(c.name,15,true,ink));
        panel.addView(text("Start "+clock(c.start)+"  •  Length "+seconds(c.length()),12,false,subtle));
        space(panel,10);
        btnRow(panel,button("Split here",true,()->doSplit(c)),
                button("Rejoin split",false,()->rejoinOldSplit(c)));
        btnRow(panel,button("Move to playhead",false,()->{
            c.start=project.snapTime(cursor);save();setTab(0);
        }));
        space(panel,8);
        btnRow(panel,button("Trim left to playhead",false,()->trimTo(c,true)),
                button("Trim right to playhead",false,()->trimTo(c,false)));
        space(panel,8);
        btnRow(panel,button("− 1 beat",false,()->nudge(c,-1)),
                button("+ 1 beat",false,()->nudge(c,1)));
        space(panel,8);
        btnRow(panel,button("Align to grid",true,()->alignClip(c)),
                button("Change track",false,()->moveClipTrack(c)));
        space(panel,10);
        addFadeControl(panel,c,true);
        addFadeControl(panel,c,false);
        space(panel,6);
        Button remove=button("Delete clip",false,()->{
            new AlertDialog.Builder(this).setTitle("Delete clip?")
                .setMessage("This removes the clip from the project, not its source audio.")
                .setPositiveButton("Delete",(d,w)->{
                    ProjectModel.Track t=project.owner(c);if(t!=null)t.clips.remove(c);
                    selectedClipId=-1;save();setTab(0);
                }).setNegativeButton("Cancel",null).show();
        });
        panel.addView(remove,lp(-1,48));
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        new AlertDialog.Builder(this).setTitle("Clip editor").setView(scroll)
            .setPositiveButton("Done",(d,w)->{save();setTab(0);}).show();
    }
    private void moveClipTrack(ProjectModel.Clip c){
        if(c==null||project.tracks.isEmpty())return;
        String[] choices=new String[project.tracks.size()];
        for(int i=0;i<choices.length;i++)choices[i]=project.tracks.get(i).name;
        new AlertDialog.Builder(this).setTitle("Move clip to track")
            .setItems(choices,(d,which)->{
                ProjectModel.Track original=project.owner(c);
                ProjectModel.Track dest=project.tracks.get(which);
                if(original!=null&&original!=dest){
                    original.clips.remove(c);dest.clips.add(c);
                    selectedTrackId=dest.id;save();setTab(0);message("Moved to "+dest.name);
                }
            }).show();
    }
    private void alignClip(ProjectModel.Clip c){
        if(c==null||busy)return;
        background("Detecting clip timing",()->{
            BeatDetector.Result result=BeatDetector.detect(c);
            main.post(()->{
                double ratio=result.bpm/project.bpm;
                boolean matches=Math.abs(ratio-1)<.09||Math.abs(ratio-2)<.09||Math.abs(ratio-.5)<.09;
                if(!matches){
                    message(String.format(Locale.US,"Detected %.1f BPM, project is %.1f. Check BPM first.",result.bpm,project.bpm));
                    return;
                }
                double beat=60.0/project.bpm;
                double adjustment=project.beatOffset-result.offset;
                adjustment-=Math.round(adjustment/beat)*beat;
                if(c.start+adjustment<0)adjustment+=beat;
                final double shift=adjustment;
                new AlertDialog.Builder(this).setTitle("Align this clip")
                    .setMessage(String.format(Locale.US,
                        "Move the clip by %+.0f milliseconds to align its detected transients with the project's beat grid?\n\nCheck the result by listening. This works best when the clip includes audible metronome clicks.",shift*1000))
                    .setPositiveButton("Align",(d,w)->{
                        c.start=Math.max(0,c.start+shift);
                        selectedClipId=c.id;
                        save();setTab(0);message("Clip aligned to beat grid");
                    }).setNegativeButton("Cancel",null).show();
            });
        });
    }
    private void addFadeControl(LinearLayout panel,ProjectModel.Clip c,boolean first){
        String name=first?"Fade in":"Fade out";
        double value=first?c.fadeIn:c.fadeOut;
        TextView text=text(name+"   "+seconds(value),12,true,ink);
        panel.addView(text);
        SeekBar bar=new SeekBar(this);bar.setMax(100);
        double max=Math.min(10,c.length());
        bar.setProgress(max>0?(int)Math.round(value/max*100):0);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar v,int progress,boolean user){
                double seconds=max*progress/100.0;
                if(first)c.fadeIn=seconds;else c.fadeOut=seconds;
                text.setText(name+"   "+MainActivity.this.seconds(seconds));
            }
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){save();drawPositions();}
        });
        panel.addView(bar,lp(-1,48));
    }
    private void renderMixer(){switchDeck(0);}
    private void eqDialog(ProjectModel.Track t){openEqualizer(t);}
    private void settingsToggle(LinearLayout parent,String title,String description,
                                boolean checked,CompoundButton.OnCheckedChangeListener changed){
        LinearLayout row=horizontal();
        row.setBackground(rounded(surfaceVariant,10));
        row.setPadding(d(12),d(4),d(9),d(4));
        LinearLayout info=vertical();
        TextView heading=text(title,14,true,ink);
        TextView detail=text(description,11,false,subtle);
        detail.setMaxLines(2);
        info.addView(heading);
        info.addView(detail);
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        Switch toggle=new Switch(this);
        toggle.setContentDescription(title);
        toggle.setMinWidth(d(56));
        toggle.setMinHeight(d(56));
        toggle.setChecked(checked);
        toggle.setThumbTintList(ColorStateList.valueOf(primary));
        toggle.setOnCheckedChangeListener(changed);
        row.addView(toggle,lp(64,58));
        row.setOnClickListener(v->toggle.setChecked(!toggle.isChecked()));
        LinearLayout.LayoutParams params=lp(-1,-2);
        params.bottomMargin=d(8);
        parent.addView(row,params);
    }
    private void renderAppSettings(){
        body.addView(text("App settings",23,true,ink));
        space(body,4);
        body.addView(text("Your preferences apply across all projects in SoundCraft.",12,false,subtle));
        space(body,16);

        LinearLayout gestures=card();
        gestures.addView(text("CLIP MOVEMENT",12,true,primary));
        space(gestures,7);
        gestures.addView(text("Press and hold to move a clip",16,true,ink));
        TextView seconds=text("",15,true,primary);
        seconds.setGravity(Gravity.CENTER_VERTICAL);
        seconds.setContentDescription("Move delay value");
        gestures.addView(seconds,lp(-1,34));
        SeekBar delay=new SeekBar(this);
        delay.setMax(16);
        delay.setProgress(appSettings.moveHoldMs()/250);
        delay.setContentDescription("Clip move hold duration");
        seconds.setText(String.format(Locale.US,"%.2f seconds",appSettings.moveHoldMs()/1000.0));
        delay.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int progress,boolean user){
                seconds.setText(progress==0?"Instant drag (no hold)":
                    String.format(Locale.US,"%.2f seconds",progress*.25));
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){
                appSettings.setMoveHoldMs(bar.getProgress()*250);
                info(String.format(Locale.US,"Clip move delay: %.2f s",appSettings.moveHoldMs()/1000.0));
            }
        });
        gestures.addView(delay,lp(-1,56));
        TextView explanation=text(
            "Default: 2 seconds. A quick swipe scrolls the timeline; keep a finger still on a clip until it unlocks, then drag. Edge trim and playhead scrubbing stay immediate.",
            12,false,subtle);
        explanation.setPadding(d(2),d(5),d(2),d(2));
        gestures.addView(explanation,lp(-1,-2));
        addCard(body,gestures);

        LinearLayout interaction=card();
        interaction.addView(text("INTERACTION",12,true,primary));
        space(interaction,10);
        settingsToggle(interaction,"Haptic feedback",
            "Vibrate briefly when a clip is unlocked for movement.",
            appSettings.haptics(),(button,enabled)->appSettings.setHaptics(enabled));
        settingsToggle(interaction,"Open clip inspector on tap",
            "Open fine timing controls automatically after selecting a clip.",
            appSettings.autoInspector(),(button,enabled)->appSettings.setAutoInspector(enabled));
        addCard(body,interaction);

        LinearLayout display=card();
        display.addView(text("TIMELINE DISPLAY",12,true,primary));
        space(display,10);
        settingsToggle(display,"Show beat grid",
            "Display BPM subdivisions on all project timelines.",
            appSettings.showBeatGrid(),(button,enabled)->appSettings.setShowBeatGrid(enabled));
        settingsToggle(display,"Show editing hints",
            "Show brief touch instructions below the timeline.",
            appSettings.showHints(),(button,enabled)->appSettings.setShowHints(enabled));
        addCard(body,display);

        LinearLayout reset=card();
        reset.addView(text("PREFERENCES",12,true,primary));
        space(reset,5);
        reset.addView(text("Project BPM, snap, loop, gain and EQ remain stored in each project. These settings control only SoundCraft's interface and gestures.",
            12,false,subtle));
        space(reset,11);
        Button defaults=button("Restore app defaults",false,()->{
            new AlertDialog.Builder(this).setTitle("Restore app preferences?")
                .setMessage("Reset movement hold to 2 seconds, and re-enable haptics, clip inspector, beat grid and hints. Your audio projects will not change.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Restore",(dialog,which)->{
                    appSettings.restoreDefaults();
                    setTab(3);
                    info("App preferences reset");
                }).show();
        });
        reset.addView(defaults,lp(-1,48));
        addCard(body,reset);
    }
    private void renderExport(){
        body.addView(text("Export mix",23,true,ink));
        body.addView(text("Render all audible tracks with fades, gain and EQ.",12,false,subtle));
        space(body,16);
        LinearLayout card=card();
        card.addView(text("OUTPUT FORMAT",12,true,subtle));
        space(card,8);
        RadioGroup format=new RadioGroup(this);
        format.setOrientation(RadioGroup.VERTICAL);
        String[] opts={"WAV • 16-bit PCM • lossless","M4A • AAC 192 kbps • compressed","AIFF • 16-bit PCM • lossless"};
        String[] formats={"WAV","M4A","AIFF"};
        for(int i=0;i<opts.length;i++){
            RadioButton b=new RadioButton(this);
            b.setId(100+i);b.setText(opts[i]);b.setTextSize(14);b.setTextColor(ink);
            b.setMinHeight(d(50));b.setChecked(exportFormat.equals(formats[i]));
            format.addView(b,lp(-1,52));
            final String value=formats[i];b.setOnClickListener(v->exportFormat=value);
        }
        card.addView(format);
        space(card,10);
        Button export=button("Render audio",true,this::doExport);card.addView(export,lp(-1,52));
        addCard(body,card);
        LinearLayout summary=card();summary.addView(text("SESSION",12,true,subtle));space(summary,5);
        summary.addView(text(project.tracks.size()+" tracks • "+clock(project.duration()),18,true,ink));
        summary.addView(text("Audio is rendered on-device. No files are uploaded.",12,false,subtle));
        addCard(body,summary);
        if(latestExport!=null&&latestExport.isFile()){
            LinearLayout result=card();
            result.addView(text("READY TO SHARE",12,true,primary));
            result.addView(text(latestExport.getName(),15,true,ink));
            result.addView(text(String.format(Locale.US,"%.1f MB",latestExport.length()/1048576f),12,false,subtle));
            space(result,12);
            btnRow(result,button("Share",true,this::shareExport),
                    button("Save to files",false,this::saveExportToDocuments));
            addCard(body,result);
        }
    }
    private void doExport(){
        if(busy||recording){message("Finish recording or another task first");return;}
        if(project.duration()<.01){message("There is no audio to export");return;}
        String format=exportFormat;
        background("Rendering "+format,()->{
            File f=AudioEngine.export(this,project,format);
            main.post(()->{latestExport=f;setTab(2);message("Export completed");});
        });
    }
    private String exportMime(){
        if(latestExport==null)return "audio/*";
        String n=latestExport.getName();
        if(n.endsWith(".m4a"))return "audio/mp4";
        if(n.endsWith(".aiff"))return "audio/aiff";
        return "audio/wav";
    }
    private void shareExport(){
        if(latestExport==null||!latestExport.exists()){message("Export audio first");return;}
        Uri uri=new Uri.Builder().scheme("content")
            .authority(getPackageName()+".share").appendPath(latestExport.getName()).build();
        Intent intent=new Intent(Intent.ACTION_SEND);
        intent.setType(exportMime());intent.putExtra(Intent.EXTRA_STREAM,uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("Audio file",uri));
        startActivity(Intent.createChooser(intent,"Share SoundCraft audio"));
    }
    private void saveExportToDocuments(){
        if(latestExport==null||!latestExport.exists()){message("Export audio first");return;}
        Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        save.addCategory(Intent.CATEGORY_OPENABLE);
        save.setType(exportMime());
        save.putExtra(Intent.EXTRA_TITLE,latestExport.getName());
        startActivityForResult(save,CREATE_EXPORT);
    }
    private interface Work {void run() throws Exception;}
    private void background(String label,Work work){
        if(busy){message("Already processing audio");return;}
        busy=true;info(label+"...");
        new Thread(()->{
            try{work.run();}
            catch(Exception error){main.post(()->message(label+" failed: "+error.getMessage()));}
            finally{main.post(()->busy=false);}
        },"SoundCraft worker").start();
    }
    @Override protected void onPause(){
        super.onPause();
        getPreferences(0).edit().putFloat("timelineScale",pixelsPerSecond)
                .putFloat("laneHeight",trackHeightDp).apply();
        // Individual edits are persisted immediately. Do not modify the project
        // timestamp merely because the user opened the library or the file picker.
        audio.stopPlayback();
    }
    @Override protected void onDestroy(){
        main.removeCallbacks(recordingTicker);
        audio.stopPlayback();
        if(recording&&recorder!=null){
            try{
                AudioEngine.AudioData data=recorder.stop();
                ProjectModel.Track t=project.track(recordTrackId);
                if(t!=null&&data.frames>0){
                    File stored=ProjectMediaStore.adoptAudio(this,project,data.file,"Recording");
                    project.addClip(t,stored.getAbsolutePath(),"Recovered take",data.frames,recordStart);
                    project.save(this);
                }
            }catch(Exception problem){
                android.util.Log.e("SoundCraft","Recording recovery on Activity destroy",problem);
            }
            recording=false;recorder=null;
        }
        super.onDestroy();
    }
}