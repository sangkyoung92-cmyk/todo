package com.sangkyoung.todo.companion;

import android.content.Context;
import android.util.Base64;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

final class DayStore {
    final File root;
    final String owner;
    DayStore(Context context, String uid) {
        if(uid==null || uid.isEmpty()) throw new IllegalArgumentException();
        owner=uid;
        root=new File(context.getNoBackupFilesDir(),"days/"+Base64.encodeToString(
            uid.getBytes(java.nio.charset.StandardCharsets.UTF_8),Base64.NO_WRAP|Base64.URL_SAFE));
        root.mkdirs();
    }
    static String stamp(long ms) {
        SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        return fmt.format(new Date(ms));
    }
    File media(String key) {
        if(!key.matches("[0-9a-f-]{36}\\.(jpg|m4a)")) throw new IllegalArgumentException();
        return new File(root,key);
    }
    private File log(String date) {
        if(date==null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new IllegalArgumentException();
        return new File(root,date+".jsonl");
    }
    void add(long ms,String type,String label,String key) throws Exception {
        String when=stamp(ms);
        JSONObject item=new JSONObject().put("type",type).put("label",label).put("time",when.substring(11)).put("key",key);
        synchronized(DayStore.class) {
            try(FileOutputStream f=new FileOutputStream(log(when.substring(0,10)),true)){
                f.write((item.toString()+"\n").getBytes("UTF-8"));
            }
        }
    }
    JSONArray read(String date) throws Exception {
        synchronized(DayStore.class) {
            JSONArray out=new JSONArray();
            File f=log(date);
            if(f.exists())try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(f),"UTF-8"))){
                String line;
                while((line=r.readLine())!=null)try{out.put(new JSONObject(line));}catch(JSONException ignored){}
            }
            return out;
        }
    }
    void clear(String date) throws Exception {
        JSONArray rows=read(date);
        for(int i=0;i<rows.length();i++) {
            String k=rows.getJSONObject(i).optString("key");
            if(!k.isEmpty())remove(media(k));
        }
        remove(log(date));
    }
    private void remove(File f)throws IOException {
        if(f.exists()&&!f.delete())throw new IOException("삭제 실패");
    }
}
