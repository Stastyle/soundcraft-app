package com.touchless.studio.soundcraftf6220f;

import android.content.*;
import android.net.Uri;
import android.database.Cursor;
import android.provider.OpenableColumns;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.Arrays;
import java.util.UUID;

public final class ProjectMediaStoreTest {
    private static void write(File f,byte[] bytes)throws Exception{
        if(!f.getParentFile().isDirectory())assertTrue(f.getParentFile().mkdirs());
        try(FileOutputStream stream=new FileOutputStream(f)){stream.write(bytes);}
    }
    private static byte[] bytes(File f)throws Exception{
        try(FileInputStream in=new FileInputStream(f);
            ByteArrayOutputStream output=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1)output.write(buf,0,n);
            return output.toByteArray();
        }
    }
    private static Context isolated(String id){
        File dir=new File(StudioTest.context().getCacheDir(),id);
        dir.mkdirs();
        return new ContextWrapper(StudioTest.context()){
            @Override public File getFilesDir(){return dir;}
        };
    }
    @Test public void copiedImportsSurviveRenamedOriginalAndReconcileSafely()throws Exception{
        Context ctx=isolated("media_store_"+UUID.randomUUID());
        ProjectModel p=new ProjectModel();ProjectModel.Track t=p.addTrack();
        byte[] expected="untouched ORIGINAL source contents - MP3 simulation".getBytes("UTF-8");
        File original=new File(ctx.getCacheDir(),"source_"+UUID.randomUUID()+".mp3");
        write(original,expected);
        File copy=ProjectMediaStore.copyOriginal(ctx,p,Uri.fromFile(original),"guitar.mp3");
        assertArrayEquals(expected,bytes(copy));
        assertTrue(copy.getAbsolutePath().contains("/projects/"+p.projectId+"/sources/"));
        assertNotEquals(original.getAbsolutePath(),copy.getAbsolutePath());
        File scratch=new File(ctx.getFilesDir(),"audio/audio_temp.pcm");
        write(scratch,new byte[]{1,2,3,4,5,6,7,8});
        File working=ProjectMediaStore.adoptAudio(ctx,p,scratch.getAbsolutePath(),"Guitar");
        assertFalse("Only app-generated PCM cache is moved",scratch.exists());
        assertTrue(working.isFile());
        ProjectModel.Clip clip=p.addClip(t,working.getAbsolutePath(),"Guitar",4,0);
        clip.sourceCopy=copy.getAbsolutePath();
        p.save(ctx);
        File renamed=new File(original.getParentFile(),original.getName()+".deleted");
        assertTrue(original.renameTo(renamed));
        assertTrue(copy.exists());
        assertTrue(working.exists());
        assertArrayEquals(expected,bytes(copy));
        assertArrayEquals(expected,bytes(renamed));

        ProjectModel.Clip tail=new ProjectModel.Clip(p.nextId++,clip.file,clip.name,0,1);
        tail.inFrame=2;tail.outFrame=4;tail.sourceCopy=clip.sourceCopy;
        t.clips.add(tail);
        t.clips.remove(clip);
        ProjectMediaStore.reconcile(ctx,p);
        assertTrue("Shared source copy must survive deleting one split clip",copy.exists());
        assertTrue("Shared PCM copy must survive deleting one split clip",working.exists());

        String snapshot=ProjectHistory.capture(p);
        t.clips.clear();
        ProjectMediaStore.reconcile(ctx,p);
        assertFalse("Unused source leaves project folder",copy.exists());
        assertFalse("Unused PCM leaves project folder",working.exists());
        assertArrayEquals("User source must never be altered",expected,bytes(renamed));
        ProjectModel restored=ProjectHistory.restore(snapshot);
        ProjectMediaStore.restoreReferences(ctx,restored);
        assertTrue(copy.exists());
        assertTrue(working.exists());
        assertArrayEquals(expected,bytes(copy));
        assertArrayEquals(expected,bytes(renamed));
        assertEquals(p.projectId,restored.projectId);
    }
    @Test public void legacyImportMigrationCreatesIndependentProjectCopy()throws Exception{
        Context ctx=isolated("legacy_"+UUID.randomUUID());
        ProjectModel p=new ProjectModel();ProjectModel.Track t=p.addTrack();
        File old=new File(ctx.getFilesDir(),"audio/legacy_take.pcm");
        write(old,new byte[]{4,5,6,7,8,9});
        p.addClip(t,old.getAbsolutePath(),"Drums",3,0);
        assertTrue(ProjectMediaStore.migrateLegacy(ctx,p));
        assertTrue("Never remove older files during migration",old.exists());
        String migrated=p.tracks.get(0).clips.get(0).file;
        assertNotEquals(old.getAbsolutePath(),migrated);
        assertTrue(new File(migrated).isFile());
        assertFalse(ProjectMediaStore.migrateLegacy(ctx,p));
        assertArrayEquals(bytes(old),bytes(new File(migrated)));
    }
    @Test public void decodedM4aImportUsesPrivateSourceAndPcmCopies()throws Exception {
        Context ctx=isolated("m4a_import_"+UUID.randomUUID());
        ProjectModel p=new ProjectModel();
        ProjectModel.Track track=p.addTrack();
        File scratch=new File(ctx.getCacheDir(),"tone_"+UUID.randomUUID()+".pcm");
        byte[] samples=new byte[ProjectModel.RATE*2];
        for(int i=0;i<samples.length/2;i++){
            short wave=(short)(Math.sin(i*2*Math.PI*440/ProjectModel.RATE)*13000);
            samples[i*2]=(byte)wave;samples[i*2+1]=(byte)(wave>>8);
        }
        write(scratch,samples);
        p.addClip(track,scratch.getAbsolutePath(),"Tone",samples.length/2,0);
        File source=AudioEngine.export(StudioTest.context(),p,"M4A");
        File copiedSource=ProjectMediaStore.copyOriginal(ctx,p,Uri.fromFile(source),"tone.m4a");
        assertArrayEquals(bytes(source),bytes(copiedSource));
        AudioEngine.AudioData decoded=AudioEngine.decode(ctx,Uri.fromFile(copiedSource));
        File pcm=ProjectMediaStore.adoptAudio(ctx,p,decoded.file,"Tone");
        assertTrue(pcm.exists());assertTrue(decoded.frames>10000);
        track.clips.clear();
        ProjectModel.Clip imported=p.addClip(track,pcm.getAbsolutePath(),"Tone",decoded.frames,0);
        imported.sourceCopy=copiedSource.getAbsolutePath();
        assertTrue(copiedSource.exists());assertTrue(pcm.exists());
        ProjectMediaStore.reconcile(ctx,p);
        assertTrue(copiedSource.exists());
        source.delete();scratch.delete();
        try(AudioEngine.RenderSession session=new AudioEngine.RenderSession(p)){
            byte[] output=session.render(0,2048);
            assertEquals(4096,output.length);
            boolean audible=false;for(byte b:output)if(b!=0){audible=true;break;}
            assertTrue("Project PCM must render after original is removed",audible);
        }
    }
    @Test public void installedAppApkCanBeSharedReadOnly()throws Exception{
        String authority="com.touchless.studio.soundcraftf6220f.share";
        Uri apk=new Uri.Builder().scheme("content").authority(authority)
            .appendPath("app").appendPath("SoundCraft.apk").build();
        ContentResolver resolver=StudioTest.context().getContentResolver();
        assertEquals("application/vnd.android.package-archive",resolver.getType(apk));
        try(Cursor metadata=resolver.query(apk,
            new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            assertNotNull(metadata);
            assertTrue(metadata.moveToFirst());
            assertEquals("SoundCraft.apk",metadata.getString(0));
            assertTrue(metadata.getLong(1)>10000);
        }
        try(InputStream stream=resolver.openInputStream(apk)){
            assertNotNull(stream);
            assertEquals('P',stream.read());assertEquals('K',stream.read()); // APK is ZIP
        }
    }
}
