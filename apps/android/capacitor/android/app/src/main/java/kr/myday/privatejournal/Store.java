package kr.myday.privatejournal;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.util.*;

public final class Store extends SQLiteOpenHelper {
    public Store(Context c) { this(c, JournalSession.scope(c)+".db"); }
    Store(Context c, String name) { super(c, name, null, 2); }
    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE entries(id TEXT PRIMARY KEY,day TEXT NOT NULL,time INTEGER NOT NULL,json TEXT NOT NULL)");
        db.execSQL("CREATE INDEX entries_day ON entries(day,time)");
        db.execSQL("CREATE TABLE moods(day TEXT PRIMARY KEY,mood TEXT NOT NULL)");
        createUsage(db);
    }
    private static void createUsage(SQLiteDatabase db){db.execSQL("CREATE TABLE ai_usage(id INTEGER PRIMARY KEY,time INTEGER NOT NULL,label TEXT NOT NULL,model TEXT NOT NULL,millis INTEGER NOT NULL,metadata TEXT,cost REAL)");}
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { if(oldVersion<2)createUsage(db); }
    public synchronized List<Entry> list(String day) throws Exception {
        ArrayList<Entry> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("entries", new String[]{"json"}, day == null ? null : "day=?", day == null ? null : new String[]{day}, null,null,"day,time,id")) {
            while (c.moveToNext()) out.add(Entry.parse(new JSONObject(c.getString(0))));
        }
        return out;
    }
    /** Sources collected in [start,end), whatever day they were filed under. */
    public synchronized List<Entry> range(long start,long end) throws Exception {
        ArrayList<Entry> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("entries", new String[]{"json"}, "time>=? AND time<?", new String[]{""+start,""+end}, null,null,"time,id")) {
            while (c.moveToNext()) out.add(Entry.parse(new JSONObject(c.getString(0))));
        }
        return out;
    }
    public synchronized boolean has(String id) {
        try (Cursor c = getReadableDatabase().query("entries", new String[]{"id"}, "id=?", new String[]{id}, null,null,null)) { return c.moveToFirst(); }
    }
    public synchronized void save(Entry e) throws Exception {
        e.validate(); ContentValues v = new ContentValues();
        v.put("id",e.id); v.put("day",e.day); v.put("time",e.time); v.put("json",e.json().toString());
        if(getWritableDatabase().insertWithOnConflict("entries", null, v, SQLiteDatabase.CONFLICT_REPLACE)==-1) throw new SQLiteException("기록을 저장하지 못했어요. 저장 공간을 확인해 주세요.");
    }
    public synchronized void remove(String id) { getWritableDatabase().delete("entries","id=?",new String[]{id}); }
    public synchronized String mood(String day) {
        try (Cursor c = getReadableDatabase().query("moods",new String[]{"mood"},"day=?",new String[]{day},null,null,null)) { return c.moveToFirst()?c.getString(0):"아직 고르지 않았어요"; }
    }
    public synchronized void mood(String day,String mood) {
        ContentValues v = new ContentValues(); v.put("day",day); v.put("mood",mood);
        if(getWritableDatabase().insertWithOnConflict("moods",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new SQLiteException("감정을 저장하지 못했어요.");
    }
    public synchronized JSONObject moods() throws Exception {
        JSONObject j = new JSONObject(); try (Cursor c=getReadableDatabase().rawQuery("SELECT day,mood FROM moods",null)) { while(c.moveToNext()) j.put(c.getString(0),c.getString(1)); } return j;
    }
    public synchronized int merge(List<Entry> entries, JSONObject moods) throws Exception {
        SQLiteDatabase db=getWritableDatabase(); db.beginTransaction(); int added=0;
        try {
            for(Entry e:entries) {
                try(Cursor c=db.query("entries",new String[]{"json"},"id=?",new String[]{e.id},null,null,null)) {
                    if(c.moveToFirst()) {
                        if(!c.getString(0).equals(e.json().toString())) throw new IllegalArgumentException("현재 기록과 다른 내용의 같은 기록이 있어요. 복원을 취소했어요.");
                        continue;
                    }
                }
                save(e); added++;
            }
            Iterator<String> keys=moods.keys();
            while(keys.hasNext()) {
                String day=keys.next(), incoming=moods.getString(day);
                try(Cursor row=db.query("moods",new String[]{"mood"},"day=?",new String[]{day},null,null,null)){
                    if(row.moveToFirst()){
                        if(!row.getString(0).equals(incoming))
                            throw new IllegalArgumentException(day+"에 다른 마음 기록이 있어요. 원본을 보관하고 확인해 주세요.");
                        continue;
                    }
                }
                mood(day,incoming);
            }
            db.setTransactionSuccessful(); return added;
        } finally { db.endTransaction(); }
    }
}
