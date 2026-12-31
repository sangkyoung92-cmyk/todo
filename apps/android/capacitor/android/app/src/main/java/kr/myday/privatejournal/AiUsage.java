package kr.myday.privatejournal;

import android.content.*;
import android.database.Cursor;
import org.json.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Stores counts only, never API keys, prompts, transcripts or answers. */
final class AiUsage {
    static final double WON_PER_USD=1400;
    // Standard paid prices checked 2026-10-26: https://ai.google.dev/gemini-api/docs/pricing
    // shortcut: other models/service tiers show no estimate; add verified prices when needed.
    static Double dollars(String model,JSONObject u,LocalDate date){
        if(u==null||!u.has("promptTokenCount")||!u.has("totalTokenCount"))return null;
        if(u.optLong("toolUsePromptTokenCount")>0)return null;
        String tier=u.optString("serviceTier");if(!tier.isEmpty()&&!tier.equalsIgnoreCase("standard")&&!tier.equalsIgnoreCase("unspecified"))return null;
        double in,out,cache;
        if(model.equals(Gemini.LISTEN_MODEL)){in=.30;out=2.50;cache=.03;}
        else if(model.equals(Gemini.DEFAULT_MODEL)){double scale=date.isBefore(LocalDate.of(2027,1,1))?1:2;in=.75*scale;out=3.75*scale;cache=.075*scale;}
        else return null;
        long prompt=u.optLong("promptTokenCount"),cached=u.optLong("cachedContentTokenCount");
        long output=u.optLong("candidatesTokenCount")+u.optLong("thoughtsTokenCount");
        if(prompt<0||cached<0||cached>prompt||output<0)return null;
        return ((prompt-cached)*in+cached*cache+output*out)/1_000_000;
    }
    static void record(Store store,long time,String label,String model,long millis,JSONObject metadata){
        ContentValues v=new ContentValues();v.put("time",time);v.put("label",label);v.put("model",model);v.put("millis",millis);
        if(metadata!=null)v.put("metadata",metadata.toString());
        Double cost=dollars(model,metadata,Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate());if(cost!=null)v.put("cost",cost);
        store.getWritableDatabase().insertOrThrow("ai_usage",null,v);
    }
    static void record(Context c,String label,String model,long millis,JSONObject metadata){try(Store store=new Store(c)){record(store,System.currentTimeMillis(),label,model,millis,metadata);}}
    static String money(double usd){return String.format(Locale.KOREAN,"약 %,.2f원",usd*WON_PER_USD);}
    static String report(Context c,boolean details)throws Exception{try(Store store=new Store(c)){return report(store,LocalDate.now(),details);}}
    static String report(Store store,LocalDate day,boolean details)throws Exception{
        long[] window=Gemini.midnight(day);long input=0,output=0,thought=0,total=0,count=0,unknown=0,unpriced=0;double usd=0;
        try(Cursor rows=store.getReadableDatabase().rawQuery("SELECT metadata,cost FROM ai_usage WHERE time>=? AND time<?",new String[]{""+window[0],""+window[1]})){
            while(rows.moveToNext()){count++;JSONObject u=rows.isNull(0)?null:new JSONObject(rows.getString(0));
                if(u==null||!u.has("totalTokenCount")){unknown++;}else{input+=u.optLong("promptTokenCount");output+=u.optLong("candidatesTokenCount");thought+=u.optLong("thoughtsTokenCount");total+=u.optLong("totalTokenCount");}
                if(rows.isNull(1))unpriced++;else usd+=rows.getDouble(1);
            }
        }
        StringBuilder b=new StringBuilder(String.format(Locale.KOREAN,"오늘 %,d회 · %,d토큰\n입력 %,d · 출력 %,d · AI 생각 %,d\n유료 기준 예상 %s",count,total,input,output,thought,money(usd)));
        if(unknown>0)b.append("\n사용량 미확인 ").append(unknown).append("회 (합계에서 제외)");
        if(unpriced>0)b.append("\n비용 미확인 ").append(unpriced).append("회 (금액에서 제외)");
        if(!details)return b.toString();
        b.append("\n\n최근 작업 (최대 50회)\n");
        try(Cursor rows=store.getReadableDatabase().rawQuery("SELECT time,label,model,millis,metadata,cost FROM ai_usage ORDER BY id DESC LIMIT 50",null)){
            while(rows.moveToNext()){
                b.append("\n").append(Instant.ofEpochMilli(rows.getLong(0)).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M/d HH:mm:ss"))).append(" · ").append(rows.getString(1));
                if(rows.getLong(3)>0)b.append(String.format(Locale.KOREAN," · %.1f분",rows.getLong(3)/60000.0));
                b.append("\n").append(rows.getString(2)).append("\n");
                JSONObject u=rows.isNull(4)?null:new JSONObject(rows.getString(4));
                if(u==null||!u.has("totalTokenCount"))b.append("사용량 확인 불가");
                else b.append(String.format(Locale.KOREAN,"입력 %,d · 출력 %,d · AI 생각 %,d\n총 %,d토큰",u.optLong("promptTokenCount"),u.optLong("candidatesTokenCount"),u.optLong("thoughtsTokenCount"),u.optLong("totalTokenCount")));
                b.append(" · ").append(rows.isNull(5)?"비용 확인 불가":money(rows.getDouble(5))).append("\n");
            }
        }
        return b.toString();
    }
}
