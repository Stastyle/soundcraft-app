package com.touchless.studio.soundcraftf6220f;
import android.content.*;
import android.database.*;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

public class ShareProvider extends ContentProvider {
    @Override public boolean onCreate(){return true;}
    private boolean isOwnApk(Uri uri){
        return uri.getPathSegments().size()==2
           && "app".equals(uri.getPathSegments().get(0))
           && "SoundCraft.apk".equals(uri.getLastPathSegment());
    }
    private File resolve(Uri uri)throws FileNotFoundException{
        if(isOwnApk(uri)){
            File apk=new File(getContext().getApplicationInfo().sourceDir);
            if(!apk.isFile())throw new FileNotFoundException("Installed SoundCraft package is unavailable");
            return apk;
        }
        String name=uri.getLastPathSegment();
        if(name==null||!name.matches("[A-Za-z0-9_.-]+"))throw new FileNotFoundException("Invalid file");
        File root=getContext().getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC);
        if(root==null)root=getContext().getFilesDir();
        File f=new File(new File(root,"SoundCraft"),name);
        if(!f.isFile())throw new FileNotFoundException(name);
        return f;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException {
        if(!"r".equals(mode))throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri){
        String p=uri.getLastPathSegment();
        if(p==null)return "application/octet-stream";
        if(isOwnApk(uri))return "application/vnd.android.package-archive";
        if(p.endsWith(ProjectPackage.EXTENSION))return ProjectPackage.MIME;
        if(p.endsWith(".m4a"))return "audio/mp4";
        if(p.endsWith(".aiff"))return "audio/aiff";
        return "audio/wav";
    }
    @Override public Cursor query(Uri uri,String[] projection,String sel,String[] args,String sort){
        try{
            File f=resolve(uri);
            String[] cols=projection!=null?projection:new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
            MatrixCursor c=new MatrixCursor(cols);
            Object[] row=new Object[cols.length];
            for(int i=0;i<cols.length;i++){
                if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))row[i]=isOwnApk(uri)?"SoundCraft.apk":f.getName();
                else if(OpenableColumns.SIZE.equals(cols[i]))row[i]=f.length();
            }
            c.addRow(row);return c;
        }catch(Exception ex){return null;}
    }
    @Override public Uri insert(Uri uri,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){return 0;}
    @Override public int delete(Uri u,String s,String[] a){return 0;}
}