package kr.myday.privatejournal;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.location.Location;
import android.net.Uri;
import android.provider.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;

/** Gathers a day's sources and turns them into a saved AI timeline; shared by the screen and the nightly job. */
public final class Daybook {
    private Daybook(){}
    static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    static String clock(long t){return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(CLOCK);}
    public record Photo(long id,Uri uri,long time){}

    static int windowHour(Context c){return JournalSession.prefs(c,"options").getInt("windowHour",6);}
    static long[] window(Context c,LocalDate d){
        // shortcut: preset 24 h windows (06/04/00 시작); free start/end like the original if presets prove too coarse.
        ZonedDateTime s=d.atTime(windowHour(c),0).atZone(ZoneId.systemDefault());return new long[]{s.toInstant().toEpochMilli(),s.plusDays(1).toInstant().toEpochMilli()};
    }
    /** The platform fused provider (Android 12+, no Play services library) when available, else network. */
    static String lowPowerProvider(android.location.LocationManager lm){
        if(lm.hasProvider(android.location.LocationManager.FUSED_PROVIDER)&&lm.isProviderEnabled(android.location.LocationManager.FUSED_PROVIDER))return android.location.LocationManager.FUSED_PROVIDER;
        return lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)?android.location.LocationManager.NETWORK_PROVIDER:android.location.LocationManager.GPS_PROVIDER;
    }
    static android.location.LocationRequest balanced(long intervalMs,float meters){
        return new android.location.LocationRequest.Builder(intervalMs).setQuality(android.location.LocationRequest.QUALITY_BALANCED_POWER_ACCURACY).setMinUpdateIntervalMillis(intervalMs/2).setMinUpdateDistanceMeters(meters).build();
    }
    static boolean granted(Context c,String p){return c.checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    static boolean photosAllowed(Context c){return granted(c,Manifest.permission.READ_MEDIA_IMAGES)||granted(c,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);}

    static List<Photo> photos(Context c,long start,long end){
        ArrayList<Photo> out=new ArrayList<>();if(!photosAllowed(c))return out;
        String[] cols={MediaStore.Images.Media._ID,MediaStore.Images.Media.DATE_TAKEN,MediaStore.Images.Media.DATE_ADDED};
        String where="("+cols[1]+">=? AND "+cols[1]+"<?) OR ("+cols[1]+" IS NULL AND "+cols[2]+">=? AND "+cols[2]+"<?)";
        String[] args={""+start,""+end,""+start/1000,""+end/1000};
        try(Cursor cur=c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cols,where,args,cols[1]+" ASC")){
            while(cur!=null&&cur.moveToNext()&&out.size()<300){long id=cur.getLong(0);long at=cur.isNull(1)?cur.getLong(2)*1000:cur.getLong(1);out.add(new Photo(id,ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,id),at));}
        }catch(Exception ignored){}
        return out;
    }
    static List<Entry> calendar(Context c,long start,long end,LocalDate d){
        return HaruPlugin.events(c,d,start);
    }
    private static final Pattern COORD=Pattern.compile("위도 (-?[\\d.]+) · 경도 (-?[\\d.]+)");
    static double[] coords(Entry p){Matcher m=COORD.matcher(p.memo);return m.find()?new double[]{Double.parseDouble(m.group(1)),Double.parseDouble(m.group(2))}:null;}
    /** Location points within 150 m of a stay's first point merge into one stay; the first named point names the stay. */
    static List<Entry> stays(List<Entry> points){
        List<Entry> out=new ArrayList<>();Entry stay=null;double[] origin=null;float[] dist=new float[1];
        for(Entry p:points){if(!p.kind.equals("위치"))continue;double[] at=coords(p);if(at==null)continue;
            if(origin!=null){Location.distanceBetween(origin[0],origin[1],at[0],at[1],dist);if(dist[0]<150){stay.end=Math.max(stay.end,p.time);if(stay.sub.isEmpty())stay.sub=p.sub;continue;}}
            try{stay=Entry.parse(p.json());}catch(Exception e){continue;}origin=at;out.add(stay);}
        for(Entry s:out){long min=(s.end-s.time)/60000;s.title=s.sub.isEmpty()?(min>=10?"머문 곳":"지나간 곳"):s.sub;String[] lines=s.memo.split("\n");
            s.memo=String.format(Locale.US,"%s%s%s\n%s ~ %s · 약 %d분",s.sub.isEmpty()?"":"장소: "+s.sub+"\n",lines[0],lines.length>1?" · "+lines[1]:"",clock(s.time),clock(s.end),min);}
        return out;
    }
    /** Names a location point through the platform Geocoder (sends the coordinates to the phone's geocoding service) and saves it on the point. */
    static void name(Context c,Entry point,Runnable done){
        double[] at=coords(point);if(at==null||!point.sub.isEmpty()||!JournalSession.prefs(c,"options").getBoolean("placeNames",true))return;
        if(!android.location.Geocoder.isPresent())return;
        new android.location.Geocoder(c,Locale.KOREAN).getFromLocation(at[0],at[1],1,new android.location.Geocoder.GeocodeListener(){
            @Override public void onGeocode(List<android.location.Address> found){if(found.isEmpty())return;String n=placeName(found.get(0));if(n.isEmpty())return;
                try(Store store=new Store(c)){point.sub=n;store.save(point);}catch(Exception ignored){}if(done!=null)done.run();}
            @Override public void onError(String message){}
        });
    }
    static String placeName(android.location.Address a){
        String premise=a.getPremises()!=null?a.getPremises():a.getFeatureName()!=null&&!a.getFeatureName().matches("[\\d\\-~ ]+")?a.getFeatureName():null;
        String area=a.getSubLocality()!=null?a.getSubLocality():a.getLocality()!=null?a.getLocality():a.getSubAdminArea();
        String road=a.getThoroughfare();List<String> parts=new ArrayList<>();
        if(premise!=null)parts.add(premise);if(area!=null)parts.add(area);if(premise==null&&road!=null)parts.add(road);
        String n=String.join(" · ",new LinkedHashSet<>(parts));return n.length()>200?n.substring(0,200):n;
    }
    /** Copy of a transcribed recording for the AI: summary and a transcript excerpt, never the audio. */
    static Entry heard(Entry rec){
        try{Entry e=Entry.parse(rec.json());e.text="";String excerpt=rec.text.length()>3000?rec.text.substring(0,3000)+"\n(이하 생략)":rec.text;
            e.memo=(rec.memo+"\n\n받아쓰기 일부:\n"+excerpt).trim();if(e.memo.length()>12000)e.memo=e.memo.substring(0,12000);e.photo="";return e;}
        catch(Exception x){throw new IllegalStateException(x);}
    }
    static boolean transcribed(Entry e){return e.kind.equals("녹음")&&!e.text.isEmpty();}

    /** Copies chosen gallery photos into app storage once; ids derive from the media id so rebuilding reuses them. */
    static List<Entry> copyPhotos(Context c,Store store,List<Photo> picked) throws Exception{
        List<Entry> out=new ArrayList<>();List<File> fresh=new ArrayList<>();boolean saved=false;
        try{for(Photo x:picked){String id=UUID.nameUUIDFromBytes(("media|"+x.id).getBytes(StandardCharsets.UTF_8)).toString();
                Entry e=new Entry(Instant.ofEpochMilli(x.time).atZone(ZoneId.systemDefault()).toLocalDate().toString(),x.time,"사진","사진으로 남긴 순간",true);e.id=id;e.photo=id+".jpg";e.memo="촬영 시각 "+clock(x.time);
                File f=Backup.photo(c,e.photo);
                if(!f.isFile()){fresh.add(f);
                    // shortcut: imported photos are resized to 1920 px; preserve full originals if archival fidelity is requested.
                    Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.getContentResolver(),x.uri),(decoder,info,source)->{int iw=info.getSize().getWidth(),ih=info.getSize().getHeight();double scale=Math.min(1,1920.0/Math.max(iw,ih));decoder.setTargetSize(Math.max(1,(int)(iw*scale)),Math.max(1,(int)(ih*scale)));decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
                    try(OutputStream o=new FileOutputStream(f)){if(!b.compress(Bitmap.CompressFormat.JPEG,90,o))throw new IOException("사진을 저장하지 못했어요.");}finally{b.recycle();}}
                store.save(e);out.add(e);}
            saved=true;return out;
        }finally{if(!saved)for(File f:fresh)java.nio.file.Files.deleteIfExists(f.toPath());}
    }

    /** Everything the AI may read for a day, already capped; photos are chosen separately. */
    static final class Sources {
        List<Entry> events,stays;
        final List<Entry> heard=new ArrayList<>();
    }
    static Sources sources(Context c,Store store,LocalDate day) throws Exception{
        long[] w=window(c,day);
        Sources s=new Sources();
        s.events=calendar(c,w[0],w[1],day);
        List<Entry> collected=store.range(w[0],w[1]);
        s.stays=stays(collected);
        for(Entry e:collected)if(transcribed(e))s.heard.add(heard(e));
        if(s.stays.size()>20)s.stays=new ArrayList<>(s.stays.subList(s.stays.size()-20,s.stays.size()));
        if(s.heard.size()>15)s.heard.subList(0,s.heard.size()-15).clear();
        return s;
    }
    static List<Entry> timeline(Store store,LocalDate d) throws Exception{List<Entry> out=new ArrayList<>();for(Entry e:store.list(d.toString()))if(!e.source)out.add(e);out.sort(Comparator.comparingLong(e->e.time));return out;}
    static boolean hasAi(Store store,LocalDate d) throws Exception{for(Entry e:timeline(store,d))if(e.kind.equals("AI"))return true;return false;}
    static List<Entry> build(Context c,Store store,LocalDate day,List<Photo> picked,List<Entry> extra,List<Entry> events) throws Exception{
        String key=KeyVault.get(c);if(key.isBlank())throw new IllegalStateException("Gemini API 키가 없어요.");
        List<Entry> selected=new ArrayList<>(copyPhotos(c,store,picked));for(Entry e:events)store.save(e);selected.addAll(extra);
        if(selected.isEmpty())return Collections.emptyList();
        if(selected.size()>60)throw new IllegalArgumentException("자료가 너무 많아요. 일부 자료를 제외하고 다시 시도해 주세요.");
        long[] w=window(c,day);return Gemini.generate(c,key,JournalSession.prefs(c,"options").getString("model",Gemini.DEFAULT_MODEL),day,w[0],w[1],selected);
    }
    static void save(Store store,LocalDate day,List<Entry> drafts) throws Exception{
        var db=store.getWritableDatabase();
        db.beginTransaction();
        try {
            for(Entry old:timeline(store,day))if(old.kind.equals("AI"))store.remove(old.id);
            store.merge(drafts,new JSONObject());
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }
    /** Up to n photos spread evenly over the day, for the unattended nightly run. */
    static List<Photo> spread(List<Photo> all,int n){if(all.size()<=n)return all;List<Photo> out=new ArrayList<>();for(int i=0;i<n;i++)out.add(all.get(i*all.size()/n));return out;}
}
