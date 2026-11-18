package com.touchless.studio.soundcraftf6220f;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ProjectBundleTest {
    private Context context(){
        File root=new File(StudioTest.context().getCacheDir(),"project_test_"+UUID.randomUUID());
        root.mkdirs();
        return new ContextWrapper(StudioTest.context()){
            @Override public File getFilesDir(){return root;}
        };
    }
    private static void write(File file,byte[] contents)throws Exception{
        File folder=file.getParentFile();
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("mkdir failed");
        try(FileOutputStream out=new FileOutputStream(file)){out.write(contents);}
    }
    private static byte[] read(File file)throws Exception{
        try(FileInputStream in=new FileInputStream(file);
            ByteArrayOutputStream output=new ByteArrayOutputStream()){
            byte[] chunk=new byte[32768];int n;
            while((n=in.read(chunk))!=-1)output.write(chunk,0,n);
            return output.toByteArray();
        }
    }
    private static byte[] pcm(int frames){
        byte[] data=new byte[frames*2];
        for(int i=0;i<frames;i++){
            short s=(short)(Math.sin(i*.18)*15000);
            data[i*2]=(byte)s;data[i*2+1]=(byte)(s>>8);
        }
        return data;
    }
    @Test public void completeProjectRoundTripIsPortableAndNeverOverwrites()throws Exception{
        Context ctx=context();
        ProjectModel p=ProjectLibrary.create(ctx,"Guitar & bass");
        ProjectModel.Track guitar=p.tracks.get(0);
        ProjectModel.Track bass=p.addTrack();
        guitar.volume=.75f;
        guitar.eq[0]=6.5f;guitar.eq[9]=-4f;
        guitar.color=TrackPalette.COLORS[5];
        bass.mute=true;bass.solo=false;bass.volume=.44f;
        p.bpm=137.5;p.beatOffset=.125;p.snap=true;
        p.loopStart=.25;p.loopEnd=1.75;p.loopEnabled=true;
        p.armedTrackId=bass.id;
        File media=new File(ProjectMediaStore.folder(ctx,p),"media/recorded.pcm");
        byte[] payload=pcm(1200);
        write(media,payload);
        File source=new File(ProjectMediaStore.folder(ctx,p),"sources/guitar.mp3");
        byte[] raw="Original audio source bytes".getBytes("UTF-8");
        write(source,raw);
        ProjectModel.Clip clip=p.addClip(guitar,media.getAbsolutePath(),"Guitar take",1200,.16);
        clip.sourceCopy=source.getAbsolutePath();
        clip.inFrame=120;clip.outFrame=980;
        clip.fadeIn=.001;clip.fadeOut=.002;
        p.save(ctx);
        long sourceTimestamp=source.lastModified();
        ByteArrayOutputStream memory=new ByteArrayOutputStream();
        ProjectPackage.exportProject(ctx,p,memory);
        byte[] archive=memory.toByteArray();
        assertTrue(archive.length>150);
        assertEquals('P',archive[0]);assertEquals('K',archive[1]);
        // Portable JSON must not contain device-private absolute paths.
        try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(archive))){
            ZipEntry item;
            boolean found=false;
            while((item=zip.getNextEntry())!=null){
                if("project.json".equals(item.getName())){
                    ByteArrayOutputStream data=new ByteArrayOutputStream();
                    byte[] buf=new byte[2048];int n;
                    while((n=zip.read(buf))!=-1)data.write(buf,0,n);
                    String json=data.toString("UTF-8");
                    assertFalse(json.contains(ctx.getFilesDir().getAbsolutePath()));
                    org.json.JSONObject manifest=new org.json.JSONObject(json);
                    org.json.JSONObject mediaClip=manifest.getJSONArray("tracks")
                        .getJSONObject(0).getJSONArray("clips").getJSONObject(0);
                    assertEquals("media/recorded.pcm",mediaClip.getString("file"));
                    assertEquals("sources/guitar.mp3",mediaClip.getString("sourceCopy"));
                    found=true;
                }
            }
            assertTrue(found);
        }
        ProjectModel restored=ProjectPackage.importProject(ctx,new ByteArrayInputStream(archive));
        assertNotEquals(p.projectId,restored.projectId);
        assertEquals("Import must not remove or rename the original",p.name,restored.name);
        assertEquals(2,ProjectLibrary.recent(ctx).size());
        ProjectModel.Track importedGuitar=restored.tracks.get(0);
        ProjectModel.Track importedBass=restored.tracks.get(1);
        assertEquals(.75f,importedGuitar.volume,.0001);
        assertEquals(6.5f,importedGuitar.eq[0],.0001);
        assertEquals(-4f,importedGuitar.eq[9],.0001);
        assertEquals(TrackPalette.COLORS[5],importedGuitar.color);
        assertTrue(importedBass.mute);
        assertEquals(.44f,importedBass.volume,.0001);
        assertEquals(bass.id,restored.armedTrackId);
        assertEquals(137.5,restored.bpm,.0001);
        assertEquals(.125,restored.beatOffset,.0001);
        assertEquals(.25,restored.loopStart,.0001);
        assertEquals(1.75,restored.loopEnd,.0001);
        assertTrue(restored.loopEnabled);
        assertTrue(restored.snap);
        ProjectModel.Clip c=importedGuitar.clips.get(0);
        assertEquals(.16,c.start,.0001);
        assertEquals(120,c.inFrame);assertEquals(980,c.outFrame);
        assertEquals(.001,c.fadeIn,.0001);assertEquals(.002,c.fadeOut,.0001);
        assertArrayEquals(payload,read(new File(c.file)));
        assertArrayEquals(raw,read(new File(c.sourceCopy)));
        assertArrayEquals(payload,read(media));
        assertArrayEquals(raw,read(source));
        assertEquals(sourceTimestamp,source.lastModified());
        assertTrue(new File(c.file).getAbsolutePath().contains(restored.projectId));
    }
    @Test public void recentProjectsSortedByModifiedNotAlphabetical()throws Exception{
        Context ctx=context();
        ProjectModel first=ProjectLibrary.create(ctx,"Zeta");
        ProjectModel second=ProjectLibrary.create(ctx,"Alpha");
        ProjectModel third=ProjectLibrary.create(ctx,"Middle");
        long now=System.currentTimeMillis()-250000;
        new File(ProjectMediaStore.folder(ctx,first),"project.json").setLastModified(now);
        new File(ProjectMediaStore.folder(ctx,second),"project.json").setLastModified(now+8000);
        new File(ProjectMediaStore.folder(ctx,third),"project.json").setLastModified(now+4000);
        List<ProjectLibrary.Item> items=ProjectLibrary.recent(ctx);
        assertEquals(3,items.size());
        assertEquals("Alpha",items.get(0).name);
        assertEquals("Middle",items.get(1).name);
        assertEquals("Zeta",items.get(2).name);
        long before=new File(ProjectMediaStore.folder(ctx,first),"project.json").lastModified();
        ProjectLibrary.activate(ctx,ProjectLibrary.load(ctx,first.projectId));
        assertEquals("Opening must not alter modified time",before,
            new File(ProjectMediaStore.folder(ctx,first),"project.json").lastModified());
    }
    @Test public void corruptBundleIsRejectedWithoutDamagingExistingProjects()throws Exception{
        Context ctx=context();
        ProjectModel p=ProjectLibrary.create(ctx,"Important original");
        File media=new File(ProjectMediaStore.folder(ctx,p),"media/test.pcm");
        write(media,pcm(128));
        p.addClip(p.tracks.get(0),media.getAbsolutePath(),"Take",128,0);
        p.save(ctx);
        ByteArrayOutputStream normal=new ByteArrayOutputStream();
        ProjectPackage.exportProject(ctx,p,normal);
        byte[] bytes=normal.toByteArray();
        // Flip the media payload while keeping the original integrity manifest unchanged.
        ByteArrayOutputStream tampered=new ByteArrayOutputStream();
        try(ZipInputStream zin=new ZipInputStream(new ByteArrayInputStream(bytes));
            ZipOutputStream zout=new ZipOutputStream(tampered)){
            ZipEntry entry;
            while((entry=zin.getNextEntry())!=null){
                zout.putNextEntry(new ZipEntry(entry.getName()));
                byte[] block=new byte[8192];int n;
                while((n=zin.read(block))!=-1){
                    if(entry.getName().startsWith("media/")&&n>0)block[0]^=1;
                    zout.write(block,0,n);
                }
                zout.closeEntry();
            }
        }
        try{
            ProjectPackage.importProject(ctx,new ByteArrayInputStream(tampered.toByteArray()));
            fail("Damaged audio must fail integrity verification");
        }catch(IOException expected){
            assertTrue(expected.getMessage().contains("checksum"));
        }
        assertEquals(1,ProjectLibrary.recent(ctx).size());
        assertArrayEquals(pcm(128),read(media));
        assertEquals(p.projectId,ProjectModel.load(ctx).projectId);
        ByteArrayOutputStream traversal=new ByteArrayOutputStream();
        try(ZipOutputStream zout=new ZipOutputStream(traversal)){
            zout.putNextEntry(new ZipEntry("../danger.txt"));
            zout.write("danger".getBytes("UTF-8"));
            zout.closeEntry();
        }
        try{
            ProjectPackage.importProject(ctx,new ByteArrayInputStream(traversal.toByteArray()));
            fail("Zip slip entry must be rejected");
        }catch(IOException expected){
            assertNotNull("Malicious archive must be rejected",expected.getMessage());
        }
        assertEquals(1,ProjectLibrary.recent(ctx).size());
    }
    @Test public void landingPageShowsRecentProjectsAndFullExportOptions()throws Exception{
        MainActivity activity=(MainActivity)StudioTest.launchMain();
        View root=activity.getWindow().getDecorView();
        assertNotNull(ProjectTestUi.described(root,"New project"));
        assertNotNull(ProjectTestUi.described(root,"Import project"));
        assertNotNull("Saved project is listed",ProjectTestUi.described(root,
            "Recent project "+ProjectModel.load(StudioTest.context()).name));
        String name=ProjectModel.load(StudioTest.context()).name;
        assertNotNull(ProjectTestUi.described(root,"Export project "+name));
        View hidden=ProjectTestUi.described(root,"Play project");
        assertTrue("Timeline and playback must be hidden on landing",
            hidden==null||!hidden.isShown());
        StudioTest.finish(activity);
    }
}