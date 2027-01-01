package kr.myday.privatejournal;

import android.app.*;
import android.app.job.JobScheduler;
import android.content.*;
import android.util.Base64;
import com.google.firebase.auth.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.WeakHashMap;

/** Keep an activity or a running recorder bound to its original account through cleanup. */
public final class JournalSession {
    private static final WeakHashMap<Context,String> sessions=new WeakHashMap<>();
    public static String current(){
        FirebaseUser user=FirebaseAuth.getInstance().getCurrentUser();
        return user==null?"":user.getUid();
    }
    static String label(){
        FirebaseUser user=FirebaseAuth.getInstance().getCurrentUser();
        if(user==null)return "로그인 필요";
        String email=user.getEmail();
        return email==null||email.isBlank()?"계정 · "+user.getUid().substring(0,Math.min(6,user.getUid().length())):email;
    }
    static String name(String uid){
        return "day-"+Base64.encodeToString(uid.getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP|Base64.URL_SAFE|Base64.NO_PADDING);
    }
    static synchronized String scope(Context c){
        if(c instanceof Activity || c instanceof Service)
            return sessions.computeIfAbsent(c,x->name(current()));
        return name(current());
    }
    static boolean active(Context c){
        String uid=current();
        return !uid.isEmpty() && name(uid).equals(scope(c));
    }
    public static SharedPreferences prefs(Context c,String key){
        return c.getSharedPreferences(scope(c)+"-"+key,Context.MODE_PRIVATE);
    }
    static File directory(Context c){return new File(c.getFilesDir(),scope(c));}

    private static volatile String granted="";
    public static void grant(String uid){granted=uid;}
    public static void relock(){granted="";}
    public static boolean locked(Context c){
        return protectedTab(c)&&(granted.isEmpty()||!granted.equals(current()));
    }
    public static boolean protectedTab(Context c){
        return prefs(c.getApplicationContext(),"options").getBoolean("lock",false);
    }

    static void stop(Context c){
        relock();
        c.stopService(new Intent(c,com.sangkyoung.todo.companion.DayService.class));
        Recorder.cancelMeeting();
        for(Class<?> cls:new Class<?>[]{LocationRecorder.class,Recorder.class,VideoRecorder.class,Nightly.class})
            c.stopService(new Intent(c,cls));
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        jobs.cancel(Nightly.DAILY);jobs.cancel(Nightly.LISTEN);
        NotificationManager notifications=c.getSystemService(NotificationManager.class);
        notifications.cancel(9);notifications.cancel(10);
    }
}
