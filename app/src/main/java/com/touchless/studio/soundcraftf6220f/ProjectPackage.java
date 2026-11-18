package com.touchless.studio.soundcraftf6220f;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/**
 * Portable project bundle (.soundcraft): serialized track/clip arrangement with every
 * referenced PCM and original-format audio copy. No absolute source paths leave the app.
 * Import is isolated, validated, and assigned a NEW project ID, never replacing a project.
 */
public final class ProjectPackage {
    private ProjectPackage(){}
    public static final String MIME="application/zip";
    public static final String EXTENSION=".soundcraft";
    private static final long MAX_TOTAL=8L*1024*1024*1024;
    private static final int MAX_ENTRIES=5000;
    private static final int MAX_MANIFEST=3_000_000;
    private static final int BUFFER=65536;

    private static final class Asset {
        final File file;
        final String path;
        Asset(File f,String p){file=f;path=p;}
    }
    private static String hex(byte[] bytes){
        char[] digits="0123456789abcdef".toCharArray();
        StringBuilder out=new StringBuilder(bytes.length*2);
        for(byte b:bytes){out.append(digits[(b>>4)&15]);out.append(digits[b&15]);}
        return out.toString();
    }
    private static MessageDigest digest(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    private static String checkedRelativePath(String path)throws IOException{
        if(path==null||!path.matches("(media|sources)/[A-Za-z0-9_. -]{1,150}")
           ||path.contains("..")||path.endsWith(".partial"))
            throw new IOException("Unsafe or unsupported project media path");
        return path;
    }
    private static String ownAsset(Context context,ProjectModel p,String absolute,String subfolder,
        LinkedHashMap<String,Asset> files)throws IOException{
        if(absolute==null||absolute.isEmpty())return "";
        File base=ProjectMediaStore.folder(context,p).getCanonicalFile();
        File file=new File(absolute).getCanonicalFile();
        File dir=new File(base,subfolder).getCanonicalFile();
        if(!file.getParentFile().equals(dir)||!file.isFile())
            throw new FileNotFoundException("A required "+subfolder+" file is missing: "+file.getName());
        if(file.length()<0||file.length()>MAX_TOTAL)
            throw new IOException("Media file exceeds portable package limit");
        String relative=checkedRelativePath(subfolder+"/"+file.getName());
        files.putIfAbsent(relative,new Asset(file,relative));
        return relative;
    }
    public static String suggestedName(ProjectModel p){
        String simple=p.name.replaceAll("[^a-zA-Z0-9._ -]","_").trim();
        if(simple.isEmpty())simple="SoundCraft Project";
        if(simple.length()>70)simple=simple.substring(0,70);
        return simple.replace(' ','_')+EXTENSION;
    }
    /** Stream a complete, portable archive without building a giant memory buffer. */
    public static void exportProject(Context context,ProjectModel p,OutputStream target)throws Exception{
        JSONObject state=new JSONObject(ProjectHistory.capture(p));
        JSONArray tracks=state.getJSONArray("tracks");
        LinkedHashMap<String,Asset> files=new LinkedHashMap<>();
        for(int ti=0;ti<tracks.length();ti++){
            JSONArray clips=tracks.getJSONObject(ti).getJSONArray("clips");
            for(int ci=0;ci<clips.length();ci++){
                JSONObject clip=clips.getJSONObject(ci);
                clip.put("file",ownAsset(context,p,clip.getString("file"),"media",files));
                String original=clip.optString("sourceCopy","");
                clip.put("sourceCopy",original.isEmpty()?"":ownAsset(context,p,original,"sources",files));
            }
        }
        if(files.size()>MAX_ENTRIES)throw new IOException("Too many project audio files");
        long estimated=0;
        for(Asset asset:files.values()){
            estimated+=asset.file.length();
            if(estimated>MAX_TOTAL)throw new IOException("Project is too large for one bundle");
        }
        state.put("soundcraftFormat",1);
        state.put("packagedAt",System.currentTimeMillis());
        JSONObject integrity=new JSONObject();
        ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(target,BUFFER));
        zip.setLevel(Deflater.BEST_SPEED);
        byte[] buffer=new byte[BUFFER];
        for(Asset asset:files.values()){
            ZipEntry entry=new ZipEntry(asset.path);
            zip.putNextEntry(entry);
            MessageDigest sha=digest();
            long size=0;
            try(InputStream in=new BufferedInputStream(new FileInputStream(asset.file),BUFFER)){
                int n;
                while((n=in.read(buffer))!=-1){
                    zip.write(buffer,0,n);
                    sha.update(buffer,0,n);
                    size+=n;
                }
            }
            zip.closeEntry();
            JSONObject detail=new JSONObject();
            detail.put("bytes",size);detail.put("sha256",hex(sha.digest()));
            integrity.put(asset.path,detail);
        }
        state.put("assets",integrity);
        byte[] manifest=state.toString().getBytes(StandardCharsets.UTF_8);
        if(manifest.length>MAX_MANIFEST)throw new IOException("Project metadata too large");
        zip.putNextEntry(new ZipEntry("project.json"));
        zip.write(manifest);
        zip.closeEntry();
        zip.finish();
        zip.flush();
    }
    private static void deleteTree(File file){
        if(file.isDirectory()){
            File[] children=file.listFiles();
            if(children!=null)for(File child:children)deleteTree(child);
        }
        file.delete();
    }
    private static String verify(File root,String relative,JSONObject integrity)throws Exception{
        String safe=checkedRelativePath(relative);
        File expected=new File(root,safe).getCanonicalFile();
        if(!expected.getPath().startsWith(root.getCanonicalPath()+File.separator))
            throw new IOException("Unsafe project archive path");
        JSONObject expectedInfo=integrity.optJSONObject(safe);
        if(expectedInfo==null||!expected.isFile())
            throw new IOException("Missing required audio asset "+safe);
        long actual=0;
        MessageDigest sha=digest();
        byte[] bytes=new byte[BUFFER];
        try(InputStream in=new FileInputStream(expected)){
            int count;
            while((count=in.read(bytes))!=-1){sha.update(bytes,0,count);actual+=count;}
        }
        if(actual!=expectedInfo.optLong("bytes",-1)||
            !hex(sha.digest()).equals(expectedInfo.optString("sha256","")))
            throw new IOException("Project audio checksum mismatch: "+safe);
        return safe;
    }
    /**
     * Extract into private staging; validate every entry + reference before committing.
     * Failed imports leave all existing projects and original audio completely untouched.
     */
    public static ProjectModel importProject(Context context,InputStream source)throws Exception{
        String newId=UUID.randomUUID().toString();
        File stagingBase=new File(context.getFilesDir(),"project-import-staging");
        File staging=new File(stagingBase,newId);
        if(!staging.isDirectory()&&!staging.mkdirs())
            throw new IOException("Cannot allocate temporary project folder");
        File destination=new File(new File(context.getFilesDir(),"projects"),newId);
        boolean committed=false;
        boolean moved=false;
        try{
            JSONObject state=null;
            HashSet<String> entries=new HashSet<>();
            byte[] buffer=new byte[BUFFER];
            long sum=0;
            int count=0;
            try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(source,BUFFER))){
                ZipEntry entry;
                while((entry=zip.getNextEntry())!=null){
                    count++;
                    if(count>MAX_ENTRIES+1)throw new IOException("Too many archive entries");
                    String path=entry.getName();
                    if(entry.isDirectory()||!entries.add(path))
                        throw new IOException("Duplicate or directory archive entry");
                    boolean manifest="project.json".equals(path);
                    if(!manifest)checkedRelativePath(path);
                    File output=new File(staging,path).getCanonicalFile();
                    if(!output.getPath().startsWith(staging.getCanonicalPath()+File.separator))
                        throw new IOException("Unsafe archive entry");
                    File parent=output.getParentFile();
                    if(!parent.isDirectory()&&!parent.mkdirs())
                        throw new IOException("Cannot extract project files");
                    int limit=manifest?MAX_MANIFEST:Integer.MAX_VALUE;
                    long length=0;
                    try(FileOutputStream out=new FileOutputStream(output)){
                        int n;
                        while((n=zip.read(buffer))!=-1){
                            length+=n;sum+=n;
                            if(length>limit||sum>MAX_TOTAL)
                                throw new IOException("Portable project exceeds safe size limit");
                            out.write(buffer,0,n);
                        }
                        out.getFD().sync();
                    }
                    if(manifest){
                        byte[] data=new byte[(int)output.length()];
                        try(FileInputStream in=new FileInputStream(output)){
                            int total=0,part;
                            while(total<data.length&&(part=in.read(data,total,data.length-total))!=-1)
                                total+=part;
                            if(total!=data.length)throw new EOFException("Incomplete manifest");
                        }
                        state=new JSONObject(new String(data,StandardCharsets.UTF_8));
                    }
                    zip.closeEntry();
                }
            }
            if(state==null||state.optInt("soundcraftFormat",-1)!=1)
                throw new IOException("Not a supported SoundCraft project");
            JSONObject integrity=state.optJSONObject("assets");
            if(integrity==null)throw new IOException("Project asset index is missing");
            HashSet<String> referenced=new HashSet<>();
            JSONArray tracks=state.getJSONArray("tracks");
            if(tracks.length()>400)throw new IOException("Unreasonably many tracks");
            for(int ti=0;ti<tracks.length();ti++){
                JSONArray clips=tracks.getJSONObject(ti).getJSONArray("clips");
                if(clips.length()>5000)throw new IOException("Unreasonably many clips");
                for(int ci=0;ci<clips.length();ci++){
                    JSONObject clip=clips.getJSONObject(ci);
                    String media=checkedRelativePath(clip.getString("file"));
                    if(!media.startsWith("media/"))throw new IOException("Missing PCM media path");
                    referenced.add(media);
                    String sourcePath=clip.optString("sourceCopy","");
                    if(!sourcePath.isEmpty()){
                        String original=checkedRelativePath(sourcePath);
                        if(!original.startsWith("sources/"))throw new IOException("Source path is not valid");
                        referenced.add(original);
                    }
                    long outFrame=clip.optLong("out",-1),inFrame=clip.optLong("in",-1);
                    if(inFrame<0||outFrame<=inFrame)throw new IOException("Invalid clip frame range");
                    File audio=new File(staging,media);
                    if(!audio.isFile()||outFrame>audio.length()/2)
                        throw new IOException("Clip references missing or truncated PCM data");
                }
            }
            if(referenced.size()!=integrity.length()||count!=referenced.size()+1)
                throw new IOException("Unreferenced or missing archive entries");
            for(String ref:referenced)verify(staging,ref,integrity);
            for(int ti=0;ti<tracks.length();ti++){
                JSONArray clips=tracks.getJSONObject(ti).getJSONArray("clips");
                for(int ci=0;ci<clips.length();ci++){
                    JSONObject clip=clips.getJSONObject(ci);
                    clip.put("file",new File(destination,clip.getString("file")).getAbsolutePath());
                    String sourceCopy=clip.optString("sourceCopy","");
                    if(!sourceCopy.isEmpty())
                        clip.put("sourceCopy",new File(destination,sourceCopy).getAbsolutePath());
                }
            }
            state.put("projectId",newId);
            ProjectModel imported=ProjectHistory.restore(state.toString());
            if(destination.exists()||!staging.renameTo(destination))
                throw new IOException("Cannot place imported project in the library");
            moved=true;
            imported.save(context);
            ProjectModel checked=ProjectLibrary.load(context,newId);
            if(checked.tracks.size()!=imported.tracks.size())
                throw new IOException("Imported project metadata did not save correctly");
            committed=true;
            return imported;
        }finally{
            if(!committed&&moved)deleteTree(destination);
            if(staging.exists())deleteTree(staging);
        }
    }
}