package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/** Bounded persistent edit history. Snapshots contain arrangement metadata, never copies of audio. */
public final class ProjectHistory {
    private static final int LIMIT=40;
    private final ArrayDeque<String> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private final File target;
    private String current;

    public ProjectHistory(Context context,ProjectModel model){
        File folder=ProjectMediaStore.folder(context,model);
        if(!folder.isDirectory())folder.mkdirs();
        target=new File(folder,"history.json");
        current=capture(model);
        try{
            // Preserve valid legacy edit history for the active project on first use.
            File prior=new File(context.getFilesDir(),"soundcraft_history.json");
            if(!target.isFile()&&prior.isFile()&&prior.length()<4_000_000){
                byte[] old=readFully(prior);
                JSONObject legacy=new JSONObject(new String(old,StandardCharsets.UTF_8));
                if(current.equals(legacy.optString("current"))){
                    try(FileOutputStream out=new FileOutputStream(target)){out.write(old);}
                }
            }
            if(!target.isFile()||target.length()>4_000_000)return;
            byte[] bytes=new byte[(int)target.length()];
            try(FileInputStream in=new FileInputStream(target)){
                int n=0,r;
                while(n<bytes.length&&(r=in.read(bytes,n,bytes.length-n))>0)n+=r;
                if(n!=bytes.length)return;
            }
            JSONObject root=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            if(!current.equals(root.optString("current")))return;
            JSONArray a=root.optJSONArray("undo"),b=root.optJSONArray("redo");
            if(a!=null)for(int i=Math.max(0,a.length()-LIMIT);i<a.length();i++)undo.addLast(a.getString(i));
            if(b!=null)for(int i=Math.max(0,b.length()-LIMIT);i<b.length();i++)redo.addLast(b.getString(i));
        }catch(Exception ignored){}
    }
    private static byte[] readFully(File file)throws IOException{
        byte[] data=new byte[(int)file.length()];
        try(FileInputStream in=new FileInputStream(file)){
            int off=0,n;
            while(off<data.length&&(n=in.read(data,off,data.length-off))>0)off+=n;
            if(off!=data.length)throw new EOFException("History is truncated");
        }
        return data;
    }
    public boolean canUndo(){return !undo.isEmpty();}
    public boolean canRedo(){return !redo.isEmpty();}
    public void committed(ProjectModel project){
        String after=capture(project);
        if(after.equals(current))return;
        undo.addLast(current);
        while(undo.size()>LIMIT)undo.removeFirst();
        redo.clear();
        current=after;
        persist();
    }
    public ProjectModel undo(){
        if(undo.isEmpty())return null;
        redo.addLast(current);
        current=undo.removeLast();
        persist();
        return restore(current);
    }
    public ProjectModel redo(){
        if(redo.isEmpty())return null;
        undo.addLast(current);
        while(undo.size()>LIMIT)undo.removeFirst();
        current=redo.removeLast();
        persist();
        return restore(current);
    }
    public static String capture(ProjectModel p){
        try{
            JSONObject root=new JSONObject();
            root.put("name",p.name);root.put("projectId",p.projectId);root.put("nextId",p.nextId);
            root.put("bpm",p.bpm);root.put("beatOffset",p.beatOffset);root.put("snap",p.snap);
            root.put("loopEnabled",p.loopEnabled);root.put("loopStart",p.loopStart);
            root.put("loopEnd",p.loopEnd);root.put("armedTrackId",p.armedTrackId);
            JSONArray tracks=new JSONArray();
            for(ProjectModel.Track t:p.tracks){
                JSONObject row=new JSONObject();
                row.put("id",t.id);row.put("name",t.name);row.put("volume",t.volume);row.put("color",t.color);
                row.put("mute",t.mute);row.put("solo",t.solo);
                JSONArray equalizer=new JSONArray();
                for(float f:t.eq)equalizer.put(f);
                row.put("eq",equalizer);
                JSONArray clips=new JSONArray();
                for(ProjectModel.Clip c:t.clips){
                    JSONObject item=new JSONObject();
                    item.put("id",c.id);item.put("name",c.name);item.put("file",c.file);item.put("sourceCopy",c.sourceCopy);
                    item.put("start",c.start);item.put("in",c.inFrame);item.put("out",c.outFrame);
                    item.put("fadeIn",c.fadeIn);item.put("fadeOut",c.fadeOut);
                    clips.put(item);
                }
                row.put("clips",clips);tracks.put(row);
            }
            root.put("tracks",tracks);
            return root.toString();
        }catch(Exception error){throw new IllegalStateException("Cannot serialize audio project",error);}
    }
    public static ProjectModel restore(String state){
        try{
            JSONObject root=new JSONObject(state);
            ProjectModel p=new ProjectModel();
            p.name=root.optString("name","Untitled session");
            p.projectId=root.optString("projectId",p.projectId);
            p.nextId=root.optInt("nextId",1);
            p.bpm=root.optDouble("bpm",120);
            p.beatOffset=root.optDouble("beatOffset",0);
            p.snap=root.optBoolean("snap",true);
            p.loopEnabled=root.optBoolean("loopEnabled",false);
            p.loopStart=root.optDouble("loopStart",0);
            p.loopEnd=root.optDouble("loopEnd",0);
            p.armedTrackId=root.optInt("armedTrackId",-1);
            JSONArray tracks=root.optJSONArray("tracks");
            if(tracks!=null)for(int i=0;i<tracks.length();i++){
                JSONObject row=tracks.getJSONObject(i);
                ProjectModel.Track t=new ProjectModel.Track(row.getInt("id"),row.optString("name","Track"));
                t.volume=(float)row.optDouble("volume",1);
                t.color=row.optInt("color",0);
                t.mute=row.optBoolean("mute",false);
                t.solo=row.optBoolean("solo",false);
                JSONArray eq=row.optJSONArray("eq");
                if(eq!=null)for(int k=0;k<10&&k<eq.length();k++)t.eq[k]=(float)eq.optDouble(k,0);
                JSONArray cs=row.optJSONArray("clips");
                if(cs!=null)for(int k=0;k<cs.length();k++){
                    JSONObject c=cs.getJSONObject(k);
                    ProjectModel.Clip clip=new ProjectModel.Clip(c.getInt("id"),
                            c.getString("file"),c.optString("name","Audio"),0,c.optDouble("start",0));
                    clip.inFrame=c.getLong("in");clip.outFrame=c.getLong("out");
                    clip.sourceCopy=c.optString("sourceCopy","");
                    clip.fadeIn=c.optDouble("fadeIn",0);
                    clip.fadeOut=c.optDouble("fadeOut",0);
                    t.clips.add(clip);
                }
                p.tracks.add(t);
            }
            if(p.tracks.isEmpty())p.addTrack();
            if(p.track(p.armedTrackId)==null)p.armedTrackId=p.tracks.get(0).id;
            return p;
        }catch(Exception error){throw new IllegalStateException("Cannot restore audio edit",error);}
    }
    private void persist(){
        try{
            JSONObject root=new JSONObject();
            root.put("current",current);
            JSONArray a=new JSONArray(),b=new JSONArray();
            for(String v:undo)a.put(v);
            for(String v:redo)b.put(v);
            root.put("undo",a);root.put("redo",b);
            File temp=new File(target.getParentFile(),target.getName()+".tmp");
            byte[] bytes=root.toString().getBytes(StandardCharsets.UTF_8);
            try(FileOutputStream out=new FileOutputStream(temp)){
                out.write(bytes);out.getFD().sync();
            }
            if(!temp.renameTo(target)){
                try(FileOutputStream out=new FileOutputStream(target)){out.write(bytes);}
                temp.delete();
            }
        }catch(Exception ignored){}
    }
}
