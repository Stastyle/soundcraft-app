package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Indexes independent project folders; modified order comes from on-disk project.json. */
public final class ProjectLibrary {
    private ProjectLibrary(){}
    public static final class Item {
        public final String id,name;
        public final long modifiedAt;
        public final int trackCount,clipCount;
        public final double duration,bpm;
        Item(ProjectModel p,long modified){
            id=p.projectId;name=p.name;modifiedAt=modified;
            trackCount=p.tracks.size();duration=p.duration();bpm=p.bpm;
            int clips=0;for(ProjectModel.Track t:p.tracks)clips+=t.clips.size();
            clipCount=clips;
        }
    }
    private static File root(Context context){
        return new File(context.getFilesDir(),"projects");
    }
    private static boolean validId(String id){
        return id!=null&&id.matches("[a-zA-Z0-9-]{8,80}");
    }
    public static ProjectModel load(Context ctx,String id)throws IOException{
        if(!validId(id))throw new IOException("Invalid project ID");
        File directory=new File(root(ctx),id).getCanonicalFile();
        if(!directory.getParentFile().equals(root(ctx).getCanonicalFile()))
            throw new IOException("Unsafe project folder");
        File file=new File(directory,"project.json");
        if(!file.isFile()||file.length()<=0||file.length()>3_000_000)
            throw new FileNotFoundException("Project metadata is missing or too large");
        byte[] bytes=new byte[(int)file.length()];
        try(InputStream input=new FileInputStream(file)){
            int offset=0,n;
            while(offset<bytes.length&&(n=input.read(bytes,offset,bytes.length-offset))!=-1)
                offset+=n;
            if(offset!=bytes.length)throw new EOFException("Incomplete project metadata");
        }
        try{
            ProjectModel model=ProjectHistory.restore(new String(bytes,StandardCharsets.UTF_8));
            if(!id.equals(model.projectId))throw new IOException("Project ID mismatch");
            return model;
        }catch(RuntimeException error){
            throw new IOException("Invalid project metadata",error);
        }
    }
    public static List<Item> recent(Context context){
        ArrayList<Item> result=new ArrayList<>();
        File[] directories=root(context).listFiles();
        if(directories==null)return result;
        for(File dir:directories){
            if(!dir.isDirectory()||!validId(dir.getName()))continue;
            File manifest=new File(dir,"project.json");
            if(!manifest.isFile())continue;
            try{result.add(new Item(load(context,dir.getName()),manifest.lastModified()));}
            catch(Exception ignored){} // A damaged project must not prevent loading the library.
        }
        result.sort((a,b)->{
            int cmp=Long.compare(b.modifiedAt,a.modifiedAt);
            return cmp!=0?cmp:a.id.compareTo(b.id);
        });
        return result;
    }
    /** Updates only last-opened project state; does not mark its edits as modified. */
    public static void activate(Context context,ProjectModel p)throws IOException{
        File projectFile=new File(ProjectMediaStore.folder(context,p),"project.json");
        if(!projectFile.isFile())throw new FileNotFoundException("Project does not exist");
        File destination=new File(context.getFilesDir(),"session.json");
        File temporary=new File(context.getFilesDir(),"session.json.active.tmp");
        boolean ok=false;
        try(InputStream in=new FileInputStream(projectFile);
            FileOutputStream out=new FileOutputStream(temporary)){
            byte[] buffer=new byte[32768];int count;
            while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
            out.getFD().sync();
            if(!temporary.renameTo(destination))throw new IOException("Cannot activate project");
            ok=true;
        }finally{if(!ok)temporary.delete();}
    }
    public static ProjectModel create(Context ctx,String name)throws IOException{
        ProjectModel p=new ProjectModel();
        String value=name==null?"":name.trim();
        p.name=value.isEmpty()?"Untitled session":value;
        p.addTrack();
        p.save(ctx);
        File metadata=new File(ProjectMediaStore.folder(ctx,p),"project.json");
        if(!metadata.isFile())throw new IOException("Could not save new project");
        return p;
    }
}