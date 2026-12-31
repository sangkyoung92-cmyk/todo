package kr.myday.privatejournal;

import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class LegacyImport {
    static final String SOURCE="kr.myday.privatejournal";
    static boolean supported(Context c){
        try{
            PackageManager pm=c.getPackageManager();
            return pm.checkSignatures(c.getPackageName(),SOURCE)==PackageManager.SIGNATURE_MATCH
                &&pm.getPackageInfo(SOURCE,0).getLongVersionCode()>=14
                &&SOURCE.equals(pm.resolveContentProvider(SOURCE+".inbox",0).packageName);
        }catch(Exception e){return false;}
    }
    static String receive(Context c,Store store,Uri uri)throws Exception{
        if(!supported(c)||!"content".equals(uri.getScheme())||!(SOURCE+".inbox").equals(uri.getAuthority())||!JournalSession.active(c))
            throw new IOException("이전용 오롯이 앱을 확인하세요.");
        InputStream raw=c.getContentResolver().openInputStream(uri);
        if(raw==null)throw new IOException("이전 기록을 열 수 없어요.");
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(raw))){
            if(!"journal-move-1".equals(in.readUTF()))throw new IOException("이전 형식을 확인해 주세요.");
            String gemini=in.readUTF();
            in.readUTF(); // Reserved field in the original transfer format.
            List<File> installed=new ArrayList<>();
            int added;
            try {
                videos(c,in,installed);
                added=Backup.restore(c,store,in);
            }catch(Exception e){
                for(File file:installed) Files.deleteIfExists(file.toPath());
                throw e;
            }
            int count=installed.size();
            if(!JournalSession.active(c))throw new IOException("계정이 바뀌었어요. 원래 계정에서 다시 시도하세요.");
            if(!gemini.isBlank()&&KeyVault.get(c).isBlank())KeyVault.set(c,gemini);
            return "기록 "+added+"개와 영상 "+count+"개를 추가했어요. 기존 기록과 등록된 키는 유지했어요.";
        }
    }
    static boolean videoName(String name){
        return name.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}-\\d{2}-\\d{2}-\\d{3}\\.mp4");
    }
    static void videos(Context c,DataInputStream in,List<File> installed)throws IOException{
        int n=in.readInt();
        if(n<0||n>10000)throw new IOException("영상 수를 확인하세요.");
        File dir=VideoRecorder.directory(c);
        if(n>0)Files.createDirectories(dir.toPath());
        byte[] buffer=new byte[65536];
        for(int i=0;i<n;i++){
            String name=in.readUTF();long left=in.readLong();
            if(!videoName(name)||left<1)throw new IOException("영상 정보를 확인하세요.");
            File dest=new File(dir,name),tmp=File.createTempFile("import-",".part",dir);
            try{
                try(OutputStream out=new FileOutputStream(tmp)){
                    while(left>0){int size=(int)Math.min(buffer.length,left);in.readFully(buffer,0,size);out.write(buffer,0,size);left-=size;}
                }
                if(dest.exists()){
                    if(!sameContent(tmp,dest))throw new IOException("같은 이름의 다른 영상이 있어요. 원본을 유지합니다.");
                }else{Files.move(tmp.toPath(),dest.toPath());installed.add(dest);}
            }finally{Files.deleteIfExists(tmp.toPath());}
        }
    }
    static boolean sameContent(File a,File b)throws IOException{
        if(a.length()!=b.length())return false;
        try(InputStream one=new FileInputStream(a);InputStream two=new FileInputStream(b)){
            byte[] x=new byte[65536],y=new byte[65536];
            for(int n;(n=one.read(x))!=-1;){
                if(two.readNBytes(y,0,n)!=n||!Arrays.equals(x,0,n,y,0,n))return false;
            }
            return true;
        }
    }
}
