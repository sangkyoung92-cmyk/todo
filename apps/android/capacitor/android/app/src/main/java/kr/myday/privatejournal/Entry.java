package kr.myday.privatejournal;

import org.json.*;
import java.time.*;
import java.util.*;

public final class Entry {
    public String id = UUID.randomUUID().toString(), day, kind, title, memo = "", question = "", photo = "", icon = "", sub = "", text = "";
    public final List<String> tasks = new ArrayList<>();
    public long time, end;
    public boolean source, star;
    public List<String> refs = new ArrayList<>();
    public Entry(String day, long time, String kind, String title, boolean source) {
        this.day = day; this.time = time; this.end = time; this.kind = kind; this.title = title; this.source = source;
    }
    public static final Map<String, String> ICONS = Map.ofEntries(Map.entry("meal", "🍽"), Map.entry("cafe", "☕"), Map.entry("work", "💼"), Map.entry("meeting", "👥"),
        Map.entry("talk", "💬"), Map.entry("move", "🚗"), Map.entry("walk", "🚶"), Map.entry("exercise", "🏃"), Map.entry("shopping", "🛍"), Map.entry("rest", "🛋"),
        Map.entry("home", "🏠"), Map.entry("culture", "🎬"), Map.entry("other", "✨"));
    public JSONObject json() throws JSONException {
        // icon/sub/star/text are written only when set so older rows and backups keep byte-identical JSON.
        JSONObject j = new JSONObject().put("id", id).put("day", day).put("time", time).put("end", end)
            .put("kind", kind).put("title", title).put("memo", memo).put("question", question)
            .put("photo", photo).put("source", source).put("refs", new JSONArray(refs));
        if (!tasks.isEmpty()) j.put("tasks",new JSONArray(tasks));
        if (!icon.isEmpty()) j.put("icon", icon);
        if (!sub.isEmpty()) j.put("sub", sub);
        if (star) j.put("star", true);
        if (!text.isEmpty()) j.put("text", text);
        return j;
    }
    public static Entry parse(JSONObject j) throws Exception {
        Entry e = new Entry(j.getString("day"), j.getLong("time"), j.getString("kind"), j.getString("title"), j.getBoolean("source"));
        e.id = j.getString("id"); e.end = j.getLong("end"); e.memo = j.getString("memo");
        e.question = j.getString("question"); e.photo = j.getString("photo");
        e.icon = j.optString("icon", ""); e.sub = j.optString("sub", ""); e.star = j.optBoolean("star", false); e.text = j.optString("text", "");
        JSONArray tasks=j.optJSONArray("tasks");
        if(tasks!=null)for(int i=0;i<Math.min(20,tasks.length());i++)e.tasks.add(tasks.getString(i));
        JSONArray refs = j.getJSONArray("refs");
        if (refs.length() > 100) throw new IllegalArgumentException("연결 자료가 너무 많아요.");
        for (int i = 0; i < refs.length(); i++) { String id = refs.getString(i); uuid(id); e.refs.add(id); }
        e.validate(); return e;
    }
    public void validate() {
        uuid(id); LocalDate d = LocalDate.parse(day);
        if (!d.toString().equals(day) || d.getYear() < 1970 || d.getYear() > 2200) throw new IllegalArgumentException("날짜를 확인해 주세요.");
        if (time < 0 || end < time || end - time > 172800000L || time > 7308115200000L) throw new IllegalArgumentException("시간을 확인해 주세요.");
        if (!Set.of("메모", "사진", "일정", "위치", "알림", "미디어", "걸음", "수면", "AI", "녹음", "회고").contains(kind)) throw new IllegalArgumentException("알 수 없는 기록 유형이에요.");
        if (title.isBlank() || title.length() > 200 || memo.length() > 12000 || question.length() > 1000) throw new IllegalArgumentException("제목이나 내용의 길이를 확인해 주세요.");
        if (!photo.isEmpty()) photoName(photo);
        if (!icon.isEmpty() && !ICONS.containsKey(icon) || sub.length() > 200 || text.length() > 400000) throw new IllegalArgumentException("기록 분류를 확인해 주세요.");
    }
    /** The media slot holds a photo (.jpg) or a recording (.m4a). */
    public boolean hasImage() { return photo.endsWith(".jpg"); }
    public static void uuid(String s) { if (!UUID.fromString(s).toString().equals(s)) throw new IllegalArgumentException("올바르지 않은 식별자예요."); }
    public static void photoName(String s) { if (!s.matches("[a-f0-9-]{36}\\.(jpg|m4a)")) throw new IllegalArgumentException("올바르지 않은 사진 이름이에요."); uuid(s.substring(0,36)); }
}
