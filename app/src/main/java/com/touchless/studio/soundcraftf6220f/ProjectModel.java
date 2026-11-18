package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class ProjectModel {
    public static final int RATE=44100;
    public String name="Untitled session";
    public String projectId=java.util.UUID.randomUUID().toString();
    public final ArrayList<Track> tracks=new ArrayList<>();
    public int nextId=1;
    public double bpm=120, beatOffset=0;
    public boolean snap=true;
    public boolean loopEnabled=false;
    public double loopStart=0,loopEnd=0;
    public int armedTrackId=-1;
    public boolean hasValidLoop(){return loopEnabled&&loopEnd>loopStart+.05&&loopStart<duration();}
    public boolean inLoop(double seconds){return hasValidLoop()&&seconds>=loopStart&&seconds<loopEnd;}
    public double snapTime(double time){
        if(!snap||bpm<20)return Math.max(0,time);
        double beat=60.0/bpm;
        return Math.max(0,beatOffset+Math.round((time-beatOffset)/beat)*beat);
    }

    public static class Track {
        public int id;
        public String name;
        public float volume=1f;
        public int color=0; // 0 means per-track vivid default palette.
        public boolean mute=false;
        public boolean solo=false;
        public final float[] eq=new float[10];
        public final ArrayList<Clip> clips=new ArrayList<>();
        Track(int i, String n){id=i;name=n;}
    }
    public static class Clip {
        public int id;
        public String file, name;
        public String sourceCopy="";
        public long inFrame, outFrame;
        public double start=0, fadeIn=0, fadeOut=0;
        transient float[] peaks;
        Clip(int i,String f,String n,long total,double s){
            id=i; file=f; name=n; inFrame=0;outFrame=total;start=s;
        }
        public double length(){return Math.max(0,outFrame-inFrame)/(double)RATE;}
        public double end(){return start+length();}
    }
    public Track addTrack(){
        Track t=new Track(nextId++,"Track "+(tracks.size()+1));
        tracks.add(t);if(armedTrackId<0)armedTrackId=t.id;return t;
    }
    public Clip addClip(Track t,String file,String name,long total,double start){
        Clip c=new Clip(nextId++,file,name,total,Math.max(0,start));
        t.clips.add(c); return c;
    }
    public Track track(int id){for(Track t:tracks)if(t.id==id)return t;return null;}
    public Clip clip(int id){for(Track t:tracks)for(Clip c:t.clips)if(c.id==id)return c;return null;}
    public Track owner(Clip c){for(Track t:tracks)if(t.clips.contains(c))return t;return null;}
    public double duration(){
        double d=0;for(Track t:tracks)for(Clip c:t.clips)d=Math.max(d,c.end());
        return d;
    }
    public boolean split(Clip c,double seconds) {
        if(c==null || seconds<=c.start+.05 || seconds>=c.end()-.05)return false;
        Track t=owner(c);if(t==null)return false;
        long cut=c.inFrame+Math.round((seconds-c.start)*RATE);
        if(cut<=c.inFrame || cut>=c.outFrame)return false;
        Clip tail=new Clip(nextId++,c.file,c.name,0,seconds);
        tail.inFrame=cut;tail.outFrame=c.outFrame;tail.fadeOut=c.fadeOut;
        tail.peaks=c.peaks;
        tail.sourceCopy=c.sourceCopy;
        c.outFrame=cut;c.fadeOut=0;
        t.clips.add(t.clips.indexOf(c)+1,tail);
        c.fadeIn=Math.min(c.fadeIn,c.length());tail.fadeOut=Math.min(tail.fadeOut,tail.length());
        return true;
    }
    /** Rejoin an old split that predates Undo history, only when source frames align. */
    public boolean rejoinSplit(Clip selected){
        Track owner=owner(selected);
        if(owner==null)return false;
        for(int i=0;i<owner.clips.size()-1;i++){
            Clip a=owner.clips.get(i),b=owner.clips.get(i+1);
            if(a!=selected && b!=selected)continue;
            if(!a.file.equals(b.file)||a.outFrame!=b.inFrame)continue;
            if(Math.abs(a.end()-b.start)>.002)continue;
            if(a.fadeOut>.0001||b.fadeIn>.0001)continue;
            a.outFrame=b.outFrame;
            a.fadeOut=b.fadeOut;
            owner.clips.remove(i+1);
            return true;
        }
        return false;
    }
    public void save(Context context){
        try{
            JSONObject root=new JSONObject();
            root.put("name",name);root.put("projectId",projectId);root.put("nextId",nextId);
            root.put("bpm",bpm);root.put("beatOffset",beatOffset);root.put("snap",snap);
            root.put("loopEnabled",loopEnabled);root.put("loopStart",loopStart);root.put("loopEnd",loopEnd);
            root.put("armedTrackId",armedTrackId);
            JSONArray ts=new JSONArray();
            for(Track t:tracks){
                JSONObject tj=new JSONObject();
                tj.put("id",t.id);tj.put("name",t.name);tj.put("volume",t.volume);tj.put("color",t.color);tj.put("mute",t.mute);tj.put("solo",t.solo);
                JSONArray eq=new JSONArray();for(float f:t.eq)eq.put(f);tj.put("eq",eq);
                JSONArray cs=new JSONArray();
                for(Clip c:t.clips){
                    JSONObject cj=new JSONObject();
                    cj.put("id",c.id);cj.put("file",c.file);cj.put("sourceCopy",c.sourceCopy);cj.put("name",c.name);
                    cj.put("in",c.inFrame);cj.put("out",c.outFrame);
                    cj.put("start",c.start);cj.put("fadeIn",c.fadeIn);cj.put("fadeOut",c.fadeOut);
                    cs.put(cj);
                }
                tj.put("clips",cs);ts.put(tj);
            }
            root.put("tracks",ts);
            File projectFolder=ProjectMediaStore.folder(context,this);
            if(!projectFolder.isDirectory()&&!projectFolder.mkdirs())throw new java.io.IOException("Could not create project folder");
            File projectPart=new File(projectFolder,"project.json.partial");
            try(FileOutputStream archive=new FileOutputStream(projectPart)){
                archive.write(root.toString().getBytes(StandardCharsets.UTF_8));
                archive.getFD().sync();
            }
            File projectManifest=new File(projectFolder,"project.json");
            if(!projectPart.renameTo(projectManifest))throw new java.io.IOException("Cannot write project metadata");
            File tmp=new File(context.getFilesDir(),"session.tmp");
            try(FileOutputStream s=new FileOutputStream(tmp)){s.write(root.toString().getBytes(StandardCharsets.UTF_8));s.getFD().sync();}
            File target=new File(context.getFilesDir(),"session.json");
            if(!tmp.renameTo(target)){
                try(FileOutputStream s=new FileOutputStream(target)){s.write(root.toString().getBytes(StandardCharsets.UTF_8));}
                tmp.delete();
            }
        } catch(Exception ignored){}
    }
    public static ProjectModel load(Context context){
        ProjectModel p=new ProjectModel();
        try{
            File f=new File(context.getFilesDir(),"session.json");
            if(!f.isFile()){p.addTrack();return p;}
            byte[] data=new byte[(int)Math.min(f.length(),1000000)];
            try(java.io.FileInputStream s=new java.io.FileInputStream(f)){
                int got=0,n;while(got<data.length && (n=s.read(data,got,data.length-got))>0)got+=n;
            }
            JSONObject root=new JSONObject(new String(data,StandardCharsets.UTF_8));
            p.name=root.optString("name","Untitled session");
            p.projectId=root.optString("projectId",p.projectId);
            p.nextId=root.optInt("nextId",1);
            p.bpm=root.optDouble("bpm",120);p.beatOffset=root.optDouble("beatOffset",0);
            p.snap=root.optBoolean("snap",true);
            p.loopEnabled=root.optBoolean("loopEnabled",false);
            p.loopStart=root.optDouble("loopStart",0);
            p.loopEnd=root.optDouble("loopEnd",0);
            p.armedTrackId=root.optInt("armedTrackId",-1);
            JSONArray ts=root.optJSONArray("tracks");
            if(ts!=null)for(int i=0;i<ts.length();i++){
                JSONObject tj=ts.getJSONObject(i);
                Track t=new Track(tj.getInt("id"),tj.optString("name","Track"));
                t.volume=(float)tj.optDouble("volume",1);
                t.color=tj.optInt("color",0);
                t.mute=tj.optBoolean("mute",false);
                t.solo=tj.optBoolean("solo",false);
                JSONArray eq=tj.optJSONArray("eq");
                if(eq!=null)for(int j=0;j<10 && j<eq.length();j++)t.eq[j]=(float)eq.optDouble(j,0);
                JSONArray cs=tj.optJSONArray("clips");
                if(cs!=null)for(int j=0;j<cs.length();j++){
                    JSONObject cj=cs.getJSONObject(j);
                    Clip c=new Clip(cj.getInt("id"),cj.getString("file"),
                        cj.optString("name","Audio"),0,cj.optDouble("start",0));
                    c.inFrame=cj.getLong("in");c.outFrame=cj.getLong("out");
                    c.sourceCopy=cj.optString("sourceCopy","");
                    c.fadeIn=cj.optDouble("fadeIn",0);c.fadeOut=cj.optDouble("fadeOut",0);
                    t.clips.add(c); // Keep metadata for temporarily recycled assets; restored by ProjectMediaStore
                }
                p.tracks.add(t);
            }
        }catch(Exception ex){p=new ProjectModel();}
        if(p.tracks.isEmpty())p.addTrack();
        int max=p.nextId;
        for(Track t:p.tracks){max=Math.max(max,t.id+1);for(Clip c:t.clips)max=Math.max(max,c.id+1);}
        p.nextId=max;
        if(p.track(p.armedTrackId)==null && !p.tracks.isEmpty())p.armedTrackId=p.tracks.get(0).id;
        return p;
    }
}