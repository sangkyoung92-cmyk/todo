package kr.myday.privatejournal;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.*;

public final class Backup {
    static final long MAX_TOTAL=4L*1024*1024*1024;
    // Transcripts live in records.json, so it is allowed to grow well past the old 4 MB.
    static final int MAX_RECORDS=96*1024*1024;
    public static File photos(Context c) {File dir=new File(JournalSession.directory(c),"photos");if(!dir.isDirectory()&&!dir.mkdirs())throw new IllegalStateException("사진 저장 공간을 열지 못했어요.");return dir;}
    public static File photo(Context c,String name) {Entry.photoName(name);return new File(photos(c),name);}
    public static void removePhotoIfUnused(Context c,Store store,String name) throws Exception {
        if(name.isEmpty())return;
        for(Entry e:store.list(null))if(e.photo.equals(name))return;
        Files.deleteIfExists(photo(c,name).toPath());
    }
    public static void exportTo(Context c,Store store,OutputStream stream) throws Exception {
        List<Entry> entries=store.list(null); if(entries.size()>10000)throw new IOException("한 번에 백업할 수 있는 기록 수를 넘었어요.");
        JSONArray rows=new JSONArray();Set<String> files=new LinkedHashSet<>();
        for(Entry e:entries){rows.put(e.json());if(!e.photo.isEmpty())files.add(e.photo);}
        JSONObject root=new JSONObject().put("format","oroti-backup").put("version",1).put("entries",rows).put("moods",store.moods());
        byte[] manifest=root.toString().getBytes(StandardCharsets.UTF_8);if(manifest.length>MAX_RECORDS)throw new IOException("백업 기록이 너무 커요.");
        long total=manifest.length;
        for(String name:files){File f=photo(c,name);if(!f.isFile())throw new IOException("백업할 사진을 찾을 수 없어요.");total+=f.length();}
        File[] videos=VideoRecorder.directory(c).listFiles(file->file.isFile()&&LegacyImport.videoName(file.getName()));
        if(videos==null)videos=new File[0];
        for(File video:videos)total+=video.length();
        if(total>MAX_TOTAL||videos.length>10000)throw new IOException("영상 1만 개와 전체 4GB까지 백업할 수 있어요.");
        try(ZipOutputStream zip=new ZipOutputStream(stream,StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("records.json"));zip.write(manifest);zip.closeEntry();
            for(File video:videos){
                zip.putNextEntry(new ZipEntry("videos/"+video.getName()));
                Files.copy(video.toPath(),zip);
                zip.closeEntry();
            }
            for(String name:files){zip.putNextEntry(new ZipEntry("photos/"+name));try(InputStream in=new FileInputStream(photo(c,name))){in.transferTo(zip);}zip.closeEntry();}
        }
    }
    public static int restore(Context c,Store store,InputStream stream) throws Exception {
        File staging=new File(c.getCacheDir(),"restore-"+UUID.randomUUID());if(!staging.mkdir())throw new IOException("임시 공간을 만들지 못했어요.");
        List<File> installed=new ArrayList<>();boolean committed=false;
        try {
            Set<String> names=new HashSet<>();long total=0;
            try(ZipInputStream zip=new ZipInputStream(stream,StandardCharsets.UTF_8)) {
                ZipEntry z;byte[] buf=new byte[8192];
                while((z=zip.getNextEntry())!=null){
                    String name=z.getName();
                    if(z.isDirectory()||!names.add(name)||names.size()>20001)throw new IOException("올바르지 않은 백업 파일이에요.");
                    boolean video=name.startsWith("videos/") && LegacyImport.videoName(name.substring(7));
                    if(!video&&!name.equals("records.json")) {if(!name.startsWith("photos/"))throw new IOException("알 수 없는 백업 항목이에요.");Entry.photoName(name.substring(7));}
                    File dest=new File(staging,name.equals("records.json")?"records.json":name.substring(7));long size=0;
                    try(OutputStream out=new FileOutputStream(dest)) {int n;while((n=zip.read(buf))!=-1){size+=n;total+=n;if(total>MAX_TOTAL||size>(video?MAX_TOTAL:name.equals("records.json")?MAX_RECORDS:Recorder.MAX_FILE))throw new IOException("백업 파일의 크기 제한을 넘었어요.");out.write(buf,0,n);}}
                    zip.closeEntry();
                }
            }
            File json=new File(staging,"records.json");if(!json.isFile())throw new IOException("기록 목록이 없는 백업이에요.");
            JSONObject root=new JSONObject(new String(Files.readAllBytes(json.toPath()),StandardCharsets.UTF_8));
            if(!root.getString("format").equals("oroti-backup")||root.getInt("version")!=1)throw new IOException("이 버전에서 읽을 수 없는 백업이에요.");
            JSONArray rows=root.getJSONArray("entries");if(rows.length()>10000)throw new IOException("기록이 너무 많아요.");
            List<Entry> entries=new ArrayList<>();Set<String> ids=new HashSet<>(),needed=new HashSet<>();
            for(int i=0;i<rows.length();i++){Entry e=Entry.parse(rows.getJSONObject(i));if(!ids.add(e.id))throw new IOException("중복된 기록이 있어요.");entries.add(e);if(!e.photo.isEmpty())needed.add(e.photo);}
            JSONObject moods=root.getJSONObject("moods");if(moods.length()>10000)throw new IOException("감정 기록이 너무 많아요.");
            for(Iterator<String> it=moods.keys();it.hasNext();){String day=it.next();LocalDate d=LocalDate.parse(day);if(!d.toString().equals(day)||d.getYear()<1970||d.getYear()>2200||moods.getString(day).length()>40)throw new IOException("감정 기록 형식이 잘못됐어요.");}
            for(String path:names) {
                if(!path.startsWith("videos/"))continue;
                File directory=VideoRecorder.directory(c);
                Files.createDirectories(directory.toPath());
                String name=path.substring(7);
                File from=new File(staging,name),to=new File(directory,name);
                if(from.length()==0)throw new IOException("빈 영상 파일이에요.");
                if(to.exists()){
                    if(!LegacyImport.sameContent(from,to))throw new IOException("현재 영상과 충돌하는 백업이에요.");
                }else{
                    Files.move(from.toPath(),to.toPath());
                    installed.add(to);
                }
            }
            for(String name:needed) {
                File from=new File(staging,name),to=photo(c,name);if(!from.isFile())throw new IOException("사진이 빠진 백업이에요.");
                if(to.exists()){if(!LegacyImport.sameContent(from,to))throw new IOException("현재 사진과 충돌하는 백업이에요.");}
                else {Files.move(from.toPath(),to.toPath());installed.add(to);}
            }
            if(!JournalSession.active(c))throw new IOException("계정이 바뀌었어요.");
            int count=store.merge(entries,moods);committed=true;return count;
        } finally {
            if(!committed)for(File f:installed)Files.deleteIfExists(f.toPath());
            File[] files=staging.listFiles();if(files!=null)for(File f:files)Files.deleteIfExists(f.toPath());Files.deleteIfExists(staging.toPath());
        }
    }
}
