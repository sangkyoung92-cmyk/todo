package kr.myday.privatejournal;

import com.sangkyoung.todo.companion.R;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.res.ColorStateList;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.location.Location;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.InputType;
import android.util.LruCache;
import android.util.Size;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import kr.myday.privatejournal.Daybook.Photo;

public final class MainActivity extends Activity {
    private int BG,CARD,CARD2,INK,MUTED,ACCENT,ON_ACCENT,LINE,DANGER,ON_DANGER,FAVORITE;private boolean dark;
    private ScrollView contentScroll;private String renderedScreen="";private final Map<String,Integer> scrollPositions=new HashMap<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor(),thumbs=Executors.newFixedThreadPool(2);
    private final LruCache<Long,Bitmap> thumbCache=new LruCache<>(80);
    private Store store; private LinearLayout root,body;private LocalDate day=LocalDate.now();private YearMonth month=YearMonth.now();private int tab=0;private String page="";
    private Runnable afterGrant;private boolean busy=false,unlocked=false,prompting=false;private long stoppedAt=0;
    private final Handler ticker=new Handler(Looper.getMainLooper());private final MediaPlayerHolder player=new MediaPlayerHolder();private Entry exporting;
    private AlertDialog videoDialog;
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm"),TITLE=DateTimeFormatter.ofPattern("M월 d일 EEEE",Locale.KOREAN);
    private static final int[] WINDOW_HOURS={6,4,0};
    @Override public void onCreate(Bundle state){super.onCreate(state);
        if(!JournalSession.active(this)||!JournalSession.current().equals(getIntent().getStringExtra("uid")==null?JournalSession.current():getIntent().getStringExtra("uid"))){finish();return;}
        if(getIntent().getBooleanExtra("settings",false))tab=2;
        if(state==null && getIntent().hasExtra("day")) day=LocalDate.parse(getIntent().getStringExtra("day"));
        month=YearMonth.from(day);
        store=new Store(this);if(state!=null){homeTab=state.getInt("homeTab");day=LocalDate.parse(state.getString("day",LocalDate.now().toString()));tab=state.getInt("tab",0);page=state.getString("page","");month=YearMonth.from(day);Bundle savedScroll=state.getBundle("scrollPositions");if(savedScroll!=null)for(String key:savedScroll.keySet())scrollPositions.put(key,savedScroll.getInt(key));}getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,back);
        setRecentsScreenshotEnabled(!lockOn());openFrom(getIntent());Nightly.scheduleDaily(this);Nightly.queueListen(this);render();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);openFrom(i);render();}
    private void openFrom(Intent i){String d=i==null?null:i.getStringExtra("openDay");if(d!=null){try{day=LocalDate.parse(d);page="timeline";}catch(Exception ignored){}i.removeExtra("openDay");}}
    @Override public void onStop(){stoppedAt=android.os.SystemClock.elapsedRealtime();super.onStop();}
    @Override public void onSaveInstanceState(Bundle b){b.putInt("homeTab",homeTab);b.putString("day",day.toString());b.putInt("tab",tab);b.putString("page",page);rememberScroll();Bundle positions=new Bundle();for(var item:scrollPositions.entrySet())positions.putInt(item.getKey(),item.getValue());b.putBundle("scrollPositions",positions);super.onSaveInstanceState(b);}
    @Override public void onResume(){super.onResume();if(store==null||!JournalSession.active(this)){finish();return;}
        // Re-lock after 30 s away; permission dialogs and pickers shorter than that do not ask again.
        if(lockOn()&&stoppedAt>0&&android.os.SystemClock.elapsedRealtime()-stoppedAt>30000)unlocked=false;stoppedAt=0;
        // Re-arm scheduled recording while the app is visible; Android only allows starting the microphone from the foreground.
        if(Recorder.scheduleOn(this)&&!Recorder.armed&&granted(Manifest.permission.RECORD_AUDIO))try{startForegroundService(new Intent(this,Recorder.class).setAction("arm"));}catch(Exception ignored){}
        if(store!=null&&!busy){try{Recorder.prune(this,store);}catch(Exception ignored){}render();}}
    @Override public void onPause(){player.stop();if(videoDialog!=null)videoDialog.dismiss();ticker.removeCallbacksAndMessages(null);super.onPause();}
    @Override public void onDestroy(){player.stop();worker.shutdown();thumbs.shutdownNow();super.onDestroy();}
    // Android 16 routes back through OnBackInvokedDispatcher, so onBackPressed is not used.
    private final android.window.OnBackInvokedCallback back=()->{if(!page.isEmpty()){page="";render();}else finish();};
    private SharedPreferences options(){return JournalSession.prefs(this,"options");}

    // ---------- look ----------
    private void palette(){
        String theme=options().getString("theme","dark");
        dark=theme.equals("dark")||theme.equals("system")&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        JournalPalette colors=JournalPalette.of(options().getString("colorMood","forest"),dark);
        BG=colors.background();CARD=colors.surface();CARD2=colors.inset();INK=colors.ink();MUTED=colors.muted();ACCENT=colors.accent();ON_ACCENT=colors.onAccent();LINE=colors.border();DANGER=colors.danger();ON_DANGER=colors.onDanger();FAVORITE=colors.favorite();
    }
    private AlertDialog.Builder dialog(){
        return new AlertDialog.Builder(this,JournalPalette.nativeTheme(options().getString("colorMood","forest"),dark)){
            @Override public AlertDialog create(){AlertDialog d=super.create();d.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                public void onViewAttachedToWindow(View view){d.getWindow().setBackgroundDrawable(outline(CARD,LINE,24));tintDialog(view);view.post(()->tintDialog(view));}
                public void onViewDetachedFromWindow(View view){}
            });return d;}
        };
    }
    private void tintDialog(View view){
        if(view instanceof TextView t){if(!"journal-control".equals(t.getTag()))t.setTextColor(t instanceof Button?ACCENT:INK);t.setFontFeatureSettings("kern");if(t instanceof Button b){b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setMinHeight(dp(48));}}
        if(view instanceof EditText e){e.setTextColor(INK);e.setHintTextColor(MUTED);}
        if(view instanceof CompoundButton b)b.setButtonTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ACCENT,MUTED}));
        if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)tintDialog(group.getChildAt(i));
    }
    private int dp(float v){return (int)(getResources().getDisplayMetrics().density*v+.5f);}
    private LinearLayout col(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setBaselineAligned(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private GradientDrawable outline(int fill,int stroke,int radius){GradientDrawable d=shape(fill,radius);d.setStroke(dp(1),stroke);return d;}
    private CharSequence iconText(String value,int size,int color){
        String symbol=value.isEmpty()?"":new String(Character.toChars(value.codePointAt(0)));
        if(!JournalIcon.supports(symbol)||(!value.equals(symbol)&&!value.startsWith(symbol+" ")))return value;
        SpannableString styled=new SpannableString(value);styled.setSpan(new ImageSpan(new JournalIcon(symbol,color,dp(size)),ImageSpan.ALIGN_CENTER),0,symbol.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);return styled;
    }
    private TextView text(String value,int size,int color){TextView t=new TextView(this);t.setTag("journal-control");t.setText(iconText(value,size,color));t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setLineSpacing(0,1.22f);return t;}
    private TextView heading(String s,int size){TextView t=text(s,size,INK);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setAccessibilityHeading(true);return t;}
    private void gap(LinearLayout p,int h){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private Button button(String label,boolean primary,Runnable action){
        Button b=new Button(this);b.setTag("journal-control");b.setText(iconText(label,18,primary?ON_ACCENT:INK));b.setTextSize(15);b.setAllCaps(false);b.setStateListAnimator(null);b.setIncludeFontPadding(false);b.setGravity(Gravity.CENTER);b.setMinWidth(0);b.setMinimumWidth(0);b.setLineSpacing(dp(2),1.12f);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,primary?ON_ACCENT:INK}));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf((primary?ON_ACCENT:ACCENT)&0x00ffffff|0x22000000),outline(primary?ACCENT:CARD2,primary?ACCENT:LINE,16),null));
        b.setPadding(dp(16),dp(14),dp(16),dp(14));b.setMinHeight(dp(52));b.setMinimumHeight(dp(52));b.setOnClickListener(v->action.run());return b;
    }
    private void full(LinearLayout p,View v){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);if(v instanceof Button||v instanceof EditText)lp.bottomMargin=dp(12);if(v instanceof EditText)lp.topMargin=dp(8);p.addView(v,lp);}
    private LinearLayout card(LinearLayout parent){LinearLayout c=col();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(outline(CARD,LINE,22));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(16);parent.addView(c,lp);return c;}
    private <T extends View> T tappable(T v,String description,Runnable action){v.setClickable(true);v.setFocusable(true);v.setMinimumHeight(Math.max(v.getMinimumHeight(),dp(48)));if(v instanceof TextView t){t.setGravity(Gravity.CENTER);t.setMinWidth(dp(48));}v.setForeground(new RippleDrawable(ColorStateList.valueOf(ACCENT&0x00ffffff|0x22000000),null,shape(0xffffffff,16)));v.setContentDescription(description);v.setOnClickListener(x->action.run());return v;}
    private void error(Exception e){String message=e.getMessage();dialog().setTitle("완료하지 못했어요").setMessage(message==null?"잠시 후 다시 시도해 주세요.":message.substring(0,Math.min(250,message.length()))).setPositiveButton("확인",null).show();}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private String clock(long t){return Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(CLOCK);}

    private String screenKey(){return tab+"|"+page+"|"+day+(tab==0&&page.isEmpty()?"|"+homeTab:"")+(tab==1&&page.isEmpty()?"|"+month:"");}
    private void rememberScroll(){if(contentScroll!=null&&!renderedScreen.isEmpty())scrollPositions.put(renderedScreen,contentScroll.getScrollY());}
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);render();}
    private void render(){
        if(!JournalSession.active(this)){finish();return;}
        rememberScroll();renderedScreen=screenKey();int restoreY=scrollPositions.getOrDefault(renderedScreen,0);
        ticker.removeCallbacksAndMessages(null);palette();root=col();root.setFocusableInTouchMode(true);root.setBackgroundColor(BG);setContentView(root);root.requestFocus();
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(CARD);
        int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;getWindow().getInsetsController().setSystemBarsAppearance(dark?0:light,light);
        root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());root.setPadding(a.left,a.top,a.right,a.bottom);return insets;});root.requestApplyInsets();
        ScrollView sc=new ScrollView(this);contentScroll=sc;sc.setTag("page-scroll");sc.setFillViewport(true);sc.setSmoothScrollingEnabled(false);sc.setVerticalScrollBarEnabled(false);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        body=col();int gutter=getResources().getConfiguration().screenWidthDp>=600?48:20;body.setPadding(dp(gutter),dp(20),dp(gutter),dp(32));sc.addView(body);
        if(lockOn()&&!unlocked){lockScreen();return;}
        if(page.isEmpty()){
            TextView backToTodo=tappable(text("‹  정리노트로 돌아가기",14,ACCENT),"정리노트로 돌아가기",this::finish);
            backToTodo.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);full(body,backToTodo);
        }
        try {
            if(page.equals("usage"))usagePage();else if(page.equals("search"))searchPage();else if(page.equals("places"))placesPage();else if(page.equals("timeline"))timelinePage();else if(page.equals("history"))historyPage();else if(page.equals("recordings"))recordingsPage();
            else if(tab==1)calendarTab();else if(tab==2)settings();else home();
        }catch(Exception e){body.addView(text("기록을 열지 못했어요. 앱을 다시 열어 주세요.",16,INK));error(e);}
        if(page.isEmpty())nav();
        sc.post(()->{if(contentScroll==sc)sc.scrollTo(0,restoreY);});
    }
    private void nav(){
        LinearLayout nav=row();nav.setBackground(outline(CARD,LINE,0));nav.setPadding(0,dp(6),0,dp(6));
        String[] icons={"⌂","▦","⚙"},labels={"홈","캘린더","설정"};
        for(int i=0;i<3;i++){final int t=i;LinearLayout item=col();item.setGravity(Gravity.CENTER);item.setMinimumHeight(dp(64));item.setPadding(0,dp(8),0,dp(8));int color=tab==i?ACCENT:MUTED;item.setSelected(tab==i);item.setStateDescription(tab==i?"선택됨":"");
            TextView icon=text(icons[i],22,color);icon.setGravity(Gravity.CENTER);item.addView(icon);TextView label=text(labels[i],12,color);label.setGravity(Gravity.CENTER);item.addView(label);
            tappable(item,labels[i],()->{tab=t;if(t==1)month=YearMonth.from(day);render();});nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));}
        full(root,nav);
    }

    // ---------- record window ----------
    private int windowHour(){return Daybook.windowHour(this);}
    private String windowLabel(int h){return String.format(Locale.KOREAN,"%02d:00 ~ %s",h,h==0?"24:00":String.format(Locale.KOREAN,"익일 %02d:00",h));}
    private long[] window(LocalDate d){return Daybook.window(this,d);}
    private void chooseWindow(Runnable then){String[] labels=new String[WINDOW_HOURS.length];for(int i=0;i<labels.length;i++)labels[i]=windowLabel(WINDOW_HOURS[i]);
        dialog().setTitle("기록 범위").setItems(labels,(d,w)->{options().edit().putInt("windowHour",WINDOW_HOURS[w]).apply();then.run();}).show();}

    // ---------- permissions ----------
    private boolean granted(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private boolean photosAllowed(){return granted(Manifest.permission.READ_MEDIA_IMAGES)||granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);}
    private boolean locationAllowed(){return granted(Manifest.permission.ACCESS_FINE_LOCATION)||granted(Manifest.permission.ACCESS_COARSE_LOCATION);}
    private void permission(String[] permissions,Runnable then){boolean all=true;for(String s:permissions)if(!granted(s))all=false;if(all){then.run();return;}afterGrant=then;requestPermissions(permissions,88);}
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] results){super.onRequestPermissionsResult(request,names,results);if(request!=88)return;boolean ok=false;for(int r:results)if(r==PackageManager.PERMISSION_GRANTED)ok=true;Runnable then=afterGrant;afterGrant=null;if(ok&&then!=null)then.run();else{toast("권한을 허용하지 않아 연결하지 않았어요.");render();}}
    private void askPhotos(){dialog().setTitle("사진 정보 이용 안내").setMessage("정리노트는 사진의 촬영 시각을 읽어 그날의 순간을 타임라인에 놓아요.\n\n사진은 기기에 두고 촬영 시간만 정리에 사용해요.")
        .setNegativeButton("취소",null).setPositiveButton("계속",(d,w)->permission(new String[]{Manifest.permission.READ_MEDIA_IMAGES,Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED},this::render)).show();}
    private void locationAction(){
        if(LocationRecorder.active){stopService(new Intent(this,LocationRecorder.class));new Handler(Looper.getMainLooper()).postDelayed(this::render,200);return;}
        dialog().setTitle("위치 기록을 시작할까요?").setMessage("머문 곳과 오간 길을 폰에만 저장해요. 상단 알림에서 언제든 중지할 수 있어요. 배터리를 더 사용할 수 있어요.").setNegativeButton("취소",null)
            .setPositiveButton("시작",(d,w)->permission(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},()->{
                if(!granted(Manifest.permission.POST_NOTIFICATIONS))permission(new String[]{Manifest.permission.POST_NOTIFICATIONS},this::startLocation);else startLocation();})).show();
    }
    private void startLocation(){try{startForegroundService(new Intent(this,LocationRecorder.class));new Handler(Looper.getMainLooper()).postDelayed(this::render,500);}catch(Exception e){error(e);}}


    // ---------- device sources ----------
    private List<Photo> photos(long start,long end){return Daybook.photos(this,start,end);}
    private List<Entry> calendar(long start,long end,LocalDate d){return Daybook.calendar(this,start,end,d);}
    static List<Entry> stays(List<Entry> points){return Daybook.stays(points);}
    private void thumb(ImageView img,long id,Uri uri){
        Bitmap cached=thumbCache.get(id);if(cached!=null){img.setImageBitmap(cached);return;}img.setTag(id);
        thumbs.execute(()->{try{Bitmap b=getContentResolver().loadThumbnail(uri,new Size(320,320),null);thumbCache.put(id,b);runOnUiThread(()->{if(Long.valueOf(id).equals(img.getTag()))img.setImageBitmap(b);});}catch(Exception ignored){}});
    }
    private void fileThumb(ImageView img,String photo){
        long key=photo.hashCode()|0x100000000L;Bitmap cached=thumbCache.get(key);if(cached!=null){img.setImageBitmap(cached);return;}img.setTag(key);
        thumbs.execute(()->{try{File f=Backup.photo(this,photo);Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(f),(d,info,s)->d.setTargetSampleSize(Math.max(1,Math.max(info.getSize().getWidth(),info.getSize().getHeight())/480)));thumbCache.put(key,b);runOnUiThread(()->{if(Long.valueOf(key).equals(img.getTag()))img.setImageBitmap(b);});}catch(Exception ignored){}});
    }
    private ImageView tile(int radius){ImageView img=new ImageView(this);img.setScaleType(ImageView.ScaleType.CENTER_CROP);img.setBackground(shape(CARD2,radius));img.setClipToOutline(true);return img;}

    // ---------- 홈 ----------
    private List<Entry> timelineOf(LocalDate d) throws Exception{return Daybook.timeline(store,d);}
    private int homeTab;
    private void homeTabs(int count){
        LinearLayout bar=row();bar.setBackground(shape(CARD2,18));bar.setPadding(dp(4),dp(4),dp(4),dp(4));
        String[] labels={"하루",count==0?"할 일":"할 일 "+count,"수집 자료"};
        for(int i=0;i<labels.length;i++){
            int index=i;boolean active=i==homeTab;
            TextView t=text(labels[i],14,active?ON_ACCENT:INK);
            if(active){t.setBackground(shape(ACCENT,15));t.setTypeface(null,Typeface.BOLD);}
            t.setSelected(active);
            bar.addView(tappable(t,labels[i],()->{homeTab=index;render();}),new LinearLayout.LayoutParams(0,-2,1));
        }
        full(body,bar);gap(body,18);
    }

    private void dayOverview(List<Entry> timeline,List<Entry> collected,int count,long[] w) throws Exception {
        LinearLayout c=card(body);
        LinearLayout top=row();full(c,top);
        top.addView(heading(timeline.isEmpty()?"하루의 순간":"하루의 순간  "+timeline.size(),19),new LinearLayout.LayoutParams(0,-2,1));
        TextView plus=text("＋ 기록",14,ACCENT);
        top.addView(tappable(plus,"순간 남기기",()->edit(null)));
        if(timeline.isEmpty()){
            c.addView(text("아직 남긴 순간이 없어요. 사진과 일정이 있다면 타임라인으로 정리해 보세요.",15,MUTED));
        }else{
            for(Entry e:timeline.subList(Math.max(0,timeline.size()-3),timeline.size())){
                LinearLayout line=row();
                line.addView(text(clock(e.time),13,ACCENT),new LinearLayout.LayoutParams(dp(60),-2));
                TextView label=text(e.title,15,INK);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                line.addView(label,new LinearLayout.LayoutParams(0,-2,1));
                full(c,tappable(line,clock(e.time)+" "+e.title,()->{page="timeline";render();}));
            }
        }
        gap(c,14);
        String mood=store.mood(day.toString());
        TextView feel=text(mood.equals("아직 고르지 않았어요")?"오늘의 마음 남기기  ›":"오늘의 마음  ·  "+mood+"  ›",14,ACCENT);
        feel.setBackground(shape(CARD2,14));full(c,tappable(feel,"오늘의 마음 고르기",this::chooseMood));
        LinearLayout summary=card(body);
        summary.addView(heading("모인 자료   ›",16));gap(summary,8);
        List<String> stats=new ArrayList<>();
        if(photosAllowed())stats.add("사진 "+photos(w[0],w[1]).size()+"장");
        stats.add("일정 "+calendar(w[0],w[1],day).size()+"개");
        if(locationAllowed())stats.add("장소 "+stays(collected).size()+"곳");
        long recordings=collected.stream().filter(e->"녹음".equals(e.kind)).count();
        if(recordings>0)stats.add("녹음 "+recordings+"건");
        String detail=stats.isEmpty()?"사진, 일정, 위치 등 기록할 항목을 선택하세요.":String.join("   ·   ",stats);
        summary.addView(text(detail,14,MUTED));
        tappable(summary,"모인 자료 "+detail,()->{homeTab=2;render();});
        if(count>0)full(body,button("녹음에서 찾은 할 일 "+count+"개 확인하기",false,()->{homeTab=1;render();}));
        liveDay(w,collected,timeline,mood);
        recordCard(collected);memoryCard();
    }

    private void taskInbox(List<String> tasks){
        LinearLayout c=card(body);
        c.addView(heading("일상으로 보낼 할 일",18));gap(c,8);
        c.addView(text(tasks.isEmpty()?"아직 찾은 할 일이 없어요. 녹음 받아쓰기를 켜면 대화에서 찾은 약속이 여기에 모여요.":"보낼 문장을 누르세요. 일상 탭에서 날짜를 확인한 뒤 저장하세요.",14,MUTED));gap(c,12);
        for(String task:tasks){
            TextView item=text(task+"   ›",16,INK);item.setBackground(shape(CARD2,14));item.setPadding(dp(14),dp(14),dp(14),dp(14));
            full(c,tappable(item,task,()->sendTask(task)));gap(c,8);
        }
        full(c,button("＋ 직접 입력하기",false,()->sendTask("")));
        full(body,button("녹음 목록 보기",false,()->{page="recordings";render();}));
    }

    private void returnDraft(String type,String value){
        if(!JournalSession.active(this)) return;
        if(getCallingActivity()==null){
            toast("정리노트에서 하루를 열어 저장해 주세요.");
            return;
        }
        setResult(RESULT_OK,new Intent().putExtra("type",type)
            .putExtra("text",value).putExtra("day",day.toString()));
        finish();
    }

    private void liveDay(long[] window,List<Entry> collected,List<Entry> timeline,String mood){
        List<Entry> events=calendar(window[0],window[1],day);
        events.addAll(timeline);
        for(Entry place:stays(collected)){
            String name=place.sub.isBlank()?"위치 기록":place.sub;
            events.add(new Entry(day.toString(),place.time,"위치",name,true));
        }
        for(Entry e:collected) if(e.kind.equals("녹음")) events.add(e);
        Map<Long,Integer> photosByMinute=new TreeMap<>();
        for(Photo photo:photos(window[0],window[1])) photosByMinute.merge(photo.time()/60000,1,Integer::sum);
        photosByMinute.forEach((minute,count)->events.add(
            new Entry(day.toString(),minute*60000,"사진","사진 "+count+"장",true)));
        File[] videos=VideoRecorder.directory(this).listFiles(file->file.getName().endsWith(".mp4"));
        if(videos!=null) for(File file:videos){
            long at;
            try {
                at=LocalDateTime.parse(file.getName().substring(0,23),DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss-SSS"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch(RuntimeException invalidName){at=file.lastModified();}
            if(at>=window[0] && at<window[1])events.add(new Entry(day.toString(),at,"영상","영상 저장",true));
        }
        events.sort(Comparator.comparingLong(e->e.time));
        List<String> lines=new ArrayList<>();
        if(!mood.equals("아직 고르지 않았어요")) lines.add("마음 · "+mood);
        for(Entry e:events){
            String time=e.kind.equals("일정") && !e.memo.isEmpty()?"시간 미정":clock(e.time);
            String line=time+"  "+e.title;
            if(!e.kind.equals("일정") && !e.memo.isBlank()) line+="\n"+e.memo;
            lines.add(line);
        }
        ticker.postDelayed(()->{
            if(hasWindowFocus() && !busy && !isFinishing() && !isDestroyed()) render();
        },60000);
        if(lines.isEmpty()) return;
        LinearLayout panel=card(body);
        panel.addView(heading("시간순 기록",17));
        String content=String.join("\n\n",lines);
        panel.addView(text(String.join("\n\n",lines.subList(Math.max(0,lines.size()-5),lines.size())),14,INK));
        if(lines.size()>5) full(panel,button("전체 "+lines.size()+"건 보기",false,()->
            dialog().setTitle(day.toString()).setMessage(content).setPositiveButton("닫기",null).show()));
        panel.addView(text("다음 화면에서 내용을 편집하고 저장하면 연결한 AI가 읽을 수 있어요. 비공개도 선택할 수 있어요.",13,MUTED));
        full(panel,button("업무노트에 남기기",true,()->{
            if(content.length()>59980){toast("기록이 너무 길어요. 장면을 정리한 뒤 다시 시도해 주세요.");return;}
            returnDraft("record",content);
        }));
    }

    private void sendTask(String task){
        LinearLayout p=form();EditText field=input("할 일",task,true);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)});
        full(p,field);p.addView(text("선택한 문장만 일상 탭에 입력돼요. 저장 전에 날짜와 내용을 수정할 수 있어요.",14,MUTED));
        AlertDialog d=dialog().setTitle("일상 할 일 확인").setView(scroll(p)).setNegativeButton("취소",null).setPositiveButton("일상에 추가하기",null).create();
        d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{
            String value=field.getText().toString().trim();
            if(value.isEmpty()){field.setError("할 일을 입력하세요.");return;}
            returnDraft("task",value);
            d.dismiss();
        }));d.show();
    }

    private void sourceDetails(long[] w,List<Entry> collected) throws Exception {
        // 사진
        LinearLayout photoCard=sourceCard(body,"📷","사진",photosAllowed());LinearLayout grid=col();full(photoCard,grid);
        if(!photosAllowed()){photoGrid(grid,Collections.emptyList(),0);gap(photoCard,10);photoCard.addView(text("탭하여 허용",13,MUTED));tappable(photoCard,"사진 연결하기",this::askPhotos);}
        else{List<Photo> list=photos(w[0],w[1]);photoGrid(grid,list,list.size());gap(photoCard,10);photoCard.addView(text(list.isEmpty()?"이 날 찍은 사진이 없어요":"사진 "+list.size()+"장",13,MUTED));tappable(photoCard,"사진",this::makeTimeline);}
        // 일정
        LinearLayout cal=sourceCard(body,"📅","업무노트 일정",true);
        {List<Entry> events=calendar(w[0],w[1],day);if(events.isEmpty())cal.addView(text("일정이 없어요",14,MUTED));
            for(int i=0;i<Math.min(4,events.size());i++){Entry e=events.get(i);LinearLayout r=row();r.setPadding(0,dp(4),0,dp(4));TextView t=text(clock(e.time),13,ACCENT);r.addView(t,new LinearLayout.LayoutParams(dp(56),-2));TextView name=text(e.title,15,INK);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);r.addView(name);full(cal,r);}
            if(events.size()>4)cal.addView(text("외 "+(events.size()-4)+"개",13,MUTED));}
        List<Entry> stays=stays(collected);
        LinearLayout loc=sourceCard(null,"📍","위치",locationAllowed()&&LocationRecorder.active);loc.addView(text("가장 오래 머문 곳",12,MUTED));gap(loc,4);
        Entry longest=null;for(Entry s:stays)if(longest==null||s.end-s.time>longest.end-longest.time)longest=s;
        long minutes=longest==null?0:(longest.end-longest.time)/60000;String stayed=minutes<1?"잠깐 들른 곳":minutes<60?minutes+"분 머묾":minutes/60+"시간 "+minutes%60+"분 머묾";
        if(longest!=null&&!longest.sub.isEmpty()){TextView place=heading(longest.sub,15);place.setMaxLines(2);loc.addView(place);loc.addView(text(stayed,12,MUTED));}else loc.addView(heading(longest==null?"기록 없음":stayed,16));gap(loc,8);
        loc.addView(text(LocationRecorder.active?"● 기록 중 · 탭하여 중지":locationAllowed()?"탭하여 기록 시작":"탭하여 허용",13,LocationRecorder.active?ACCENT:MUTED));tappable(loc,"위치",()->{if(locationAllowed()||!stays.isEmpty()){page="places";render();}else locationAction();});
        full(body,loc);gap(body,12);
        recordCard(collected);videoCard();usageCard();
    }
    private void home() throws Exception {
        LinearLayout header=row();TextView date=heading(day.format(TITLE)+"  ⌄",24);tappable(date,"날짜 바꾸기",this::dateSheet);header.addView(date,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(tappable(text("⌕",28,INK),"검색",()->{page="search";render();}),new LinearLayout.LayoutParams(dp(48),-2));
        header.addView(tappable(text("↺",28,INK),"지난 기록",()->{page="history";render();}));full(body,header);gap(body,18);
        long[] w=window(day);
        List<Entry> collected=store.range(w[0],w[1]);
        List<Entry> timeline=timelineOf(day);
        List<String> tasks=JournalLinks.suggestions(collected);
        homeTabs(tasks.size());
        if(homeTab==0)dayOverview(timeline,collected,tasks.size(),w);
        else if(homeTab==1)taskInbox(tasks);
        else sourceDetails(w,collected);
        String err=options().getString("captureError","");if(!err.isEmpty()){LinearLayout warn=card(body);warn.addView(text(err,13,DANGER));tappable(warn,"안내 닫기",()->{options().edit().remove("captureError").apply();render();});}
        // CTA
        boolean made=false;for(Entry e:timeline)if(e.kind.equals("AI"))made=true;
        LinearLayout cta=row();cta.setTag("home-action");cta.setPadding(dp(20),dp(16),dp(20),dp(16));cta.setBackground(shape(ACCENT,24));
        int ctaInk=ON_ACCENT;TextView clockIcon=text("◷",34,ctaInk);cta.addView(clockIcon);LinearLayout words=col();words.setPadding(dp(14),0,0,0);
        TextView main=text(timeline.isEmpty()?"타임라인 만들기":"타임라인 보기",18,ctaInk);main.setTypeface(null,Typeface.BOLD);words.addView(main);words.addView(text(timeline.isEmpty()?"오늘의 순간을 하나로":timeline.size()+"개의 장면"+(made?"":" · 아직 AI 정리 전"),13,ctaInk));
        cta.addView(words,new LinearLayout.LayoutParams(0,-2,1));cta.addView(text("→",26,ctaInk));
        tappable(cta,main.getText().toString(),()->{if(timelineOf0().isEmpty())makeTimeline();else{page="timeline";render();}});
        if(getResources().getConfiguration().screenHeightDp<480){LinearLayout.LayoutParams actionLayout=new LinearLayout.LayoutParams(-1,-2);actionLayout.bottomMargin=dp(16);body.addView(cta,2,actionLayout);}else{LinearLayout dock=col();dock.setPadding(dp(20),dp(8),dp(20),dp(10));dock.setBackgroundColor(BG);full(dock,cta);full(root,dock);}
        if(homeTab!=0){TextView manual=text("＋ 직접 기록하기",14,MUTED);manual.setGravity(Gravity.CENTER);manual.setPadding(0,dp(10),0,dp(10));full(body,tappable(manual,"직접 기록하기",()->edit(null)));}
    }
    private List<Entry> timelineOf0(){try{return timelineOf(day);}catch(Exception e){return Collections.emptyList();}}
    private LinearLayout sourceCard(LinearLayout parent,String icon,String label,boolean on){
        LinearLayout c=col();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(outline(CARD,LINE,22));
        if(parent!=null){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(16);parent.addView(c,lp);}
        LinearLayout h=row();h.addView(text(icon,20,INK));TextView l=heading(label,17);l.setPadding(dp(8),0,0,0);h.addView(l,new LinearLayout.LayoutParams(0,-2,1));TextView dot=text("  ●",10,on?ACCENT:MUTED);dot.setContentDescription(on?"켜짐":"권한 꺼짐");h.addView(dot);
        h.addView(text(" ›",22,MUTED));full(c,h);gap(c,12);return c;
    }
    private void photoGrid(LinearLayout grid,List<Photo> list,int count){
        if(list.isEmpty()){TextView empty=text("사진 속 순간을 이곳에 모아요",13,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(16),dp(24),dp(16),dp(24));empty.setMinHeight(dp(80));empty.setBackground(shape(CARD2,16));full(grid,empty);return;}
        for(int r=0;r<2;r++){LinearLayout line=row();for(int i=0;i<3;i++){int n=r*3+i;ImageView img=tile(10);if(n<list.size())thumb(img,list.get(n).id(),list.get(n).uri());
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(96),1);if(i<2)lp.rightMargin=dp(6);line.addView(img,lp);}
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(6);grid.addView(line,lp);}
    }

    // ---------- 잠금 ----------
    private boolean lockOn(){return options().getBoolean("lock",false);}
    private void lockScreen(){
        LinearLayout box=col();box.setGravity(Gravity.CENTER);box.setPadding(dp(32),dp(120),dp(32),dp(32));
        TextView icon=text("🔒",48,INK);icon.setGravity(Gravity.CENTER);box.addView(icon);gap(box,16);TextView t=heading("하루 기록이 잠겨 있어요",20);t.setGravity(Gravity.CENTER);box.addView(t);gap(box,8);
        TextView s=text("지문이나 화면 잠금으로 열어 주세요.",14,MUTED);s.setGravity(Gravity.CENTER);box.addView(s);gap(box,28);full(box,button("잠금 해제",true,()->authenticate(()->{unlocked=true;render();})));
        body.addView(box,new LinearLayout.LayoutParams(-1,-1));if(!prompting)authenticate(()->{unlocked=true;render();});
    }
    private void authenticate(Runnable ok){
        if(prompting)return;prompting=true;
        try{new android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle("하루 기록 잠금 해제").setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK|android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
            .authenticate(new CancellationSignal(),getMainExecutor(),new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult r){prompting=false;ok.run();}
                @Override public void onAuthenticationError(int code,CharSequence msg){prompting=false;}});}
        catch(Exception e){prompting=false;error(e);}
    }
    private void toggleLock(){
        if(lockOn()){authenticate(()->{options().edit().putBoolean("lock",false).apply();setRecentsScreenshotEnabled(true);render();});return;}
        if(!getSystemService(KeyguardManager.class).isDeviceSecure()){dialog().setTitle("폰 화면 잠금이 필요해요").setMessage("앱 잠금은 폰의 지문·PIN·패턴을 그대로 써요. 먼저 폰 설정에서 화면 잠금을 켜 주세요.").setPositiveButton("확인",null).show();return;}
        authenticate(()->{options().edit().putBoolean("lock",true).apply();unlocked=true;setRecentsScreenshotEnabled(false);render();toast("앱 잠금을 켰어요. 30초 넘게 나갔다 오면 다시 잠겨요.");});
    }

    // ---------- 검색 ----------
    private String query="";
    private void searchPage() throws Exception {
        LinearLayout header=row();header.addView(tappable(text("‹",30,INK),"뒤로",()->{page="";query="";render();}),new LinearLayout.LayoutParams(dp(48),-2));
        EditText box=input("장면, 사람, 장소, 녹음 내용 검색",query,false);box.setBackground(outline(CARD,LINE,16));box.setPadding(dp(14),dp(12),dp(14),dp(12));header.addView(box,new LinearLayout.LayoutParams(0,-2,1));full(body,header);gap(body,12);
        LinearLayout results=col();full(body,results);List<Entry> all=store.list(null);
        Runnable run=()->{results.removeAllViews();String q=query.trim();if(q.length()<1){results.addView(text("두 글자 이상 넣으면 더 정확해요. 받아쓴 녹음 내용까지 찾아요.",13,MUTED));return;}
            String low=q.toLowerCase(Locale.ROOT);int n=0;List<Entry> hits=new ArrayList<>();
            for(Entry e:all){if(e.kind.equals("위치")||e.kind.equals("사진"))continue;String hay=(e.title+"\n"+e.sub+"\n"+e.memo+"\n"+e.question+"\n"+e.text).toLowerCase(Locale.ROOT);if(hay.contains(low))hits.add(e);}
            hits.sort((a,b)->Long.compare(b.time,a.time));results.addView(text(hits.isEmpty()?"찾는 기록이 없어요":hits.size()+"개 찾았어요",13,MUTED));gap(results,8);
            for(Entry e:hits){if(n++>=100)break;LinearLayout c=card(results);c.addView(text(e.day+" · "+clock(e.time)+" · "+(e.kind.equals("AI")?"장면":e.kind),12,ACCENT));gap(c,4);c.addView(heading(e.title,16));
                String hay=e.sub+"\n"+e.memo+"\n"+e.text;int at=hay.toLowerCase(Locale.ROOT).indexOf(low);if(at>=0){int a=Math.max(0,at-40),b=Math.min(hay.length(),at+q.length()+60);gap(c,4);c.addView(text((a>0?"…":"")+hay.substring(a,b).replace('\n',' ')+(b<hay.length()?"…":""),13,MUTED));}
                LocalDate d=LocalDate.parse(e.day);tappable(c,e.title,()->{day=d;query="";page=e.kind.equals("녹음")?"recordings":e.source?"":"timeline";render();});}};
        run.run();box.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(android.text.Editable s){query=s.toString();run.run();}});
        box.requestFocus();
    }

    // ---------- 장소 ----------
    private void placesPage() throws Exception {
        LinearLayout header=row();header.addView(tappable(text("‹",30,INK),"뒤로",()->{page="";render();}),new LinearLayout.LayoutParams(dp(48),-2));header.addView(heading("머문 곳 · "+day.format(TITLE),20),new LinearLayout.LayoutParams(0,-2,1));full(body,header);gap(body,12);
        full(body,button(LocationRecorder.active?"● 위치 기록 중 · 중지하기":locationAllowed()?"위치 기록 시작":"위치 연결하기",!LocationRecorder.active,this::locationAction));gap(body,14);
        long[] w=window(day);List<Entry> points=store.range(w[0],w[1]);List<Entry> stays=stays(points);
        if(stays.isEmpty()){TextView empty=text("이 날 남은 위치 기록이 없어요.",15,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(40),0,dp(40));full(body,empty);return;}
        if(stays.size()>1){StringBuilder url=new StringBuilder("https://www.google.com/maps/dir");int step=Math.max(1,stays.size()/9);for(int i=0;i<stays.size();i+=step){double[] at=Daybook.coords(stays.get(i));if(at!=null)url.append(String.format(Locale.US,"/%.5f,%.5f",at[0],at[1]));}
            full(body,button("🗺 오늘 동선 지도로 보기",false,()->openMap(url.toString())));gap(body,12);}
        int unnamed=0;for(Entry s:stays){long min=(s.end-s.time)/60000;LinearLayout c=card(body);LinearLayout r=row();full(c,r);LinearLayout words=col();r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            words.addView(text(clock(s.time)+" ~ "+clock(s.end)+" · "+(min<1?"잠깐":min+"분"),13,ACCENT));words.addView(heading(s.sub.isEmpty()?"주소 확인 중":s.sub,17));r.addView(text("›",22,MUTED));
            double[] at=Daybook.coords(s);if(at!=null)tappable(c,s.sub.isEmpty()?"지도에서 보기":s.sub+" 지도에서 보기",()->openMap(String.format(Locale.US,"geo:%.6f,%.6f?q=%.6f,%.6f",at[0],at[1],at[0],at[1])));
            if(s.sub.isEmpty()&&unnamed++<5)for(Entry p:points)if(p.id.equals(s.id)){Daybook.name(this,p,()->runOnUiThread(()->{if(page.equals("places"))render();}));break;}}
        gap(body,6);body.addView(text("장소 이름은 폰의 주소 찾기 서비스(Google)로 좌표를 보내서 찾아요. 설정에서 끌 수 있어요.",12,MUTED));
    }
    private void openMap(String uri){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(uri)));}catch(Exception e){toast("지도를 열 앱이 없어요.");}}

    // ---------- 그날의 기억 ----------
    private void memoryCard() throws Exception {
        LocalDate[] back={day.minusYears(1),day.minusYears(2),day.minusYears(3),day.minusMonths(1),day.minusWeeks(1)};String[] names={"1년 전 오늘","2년 전 오늘","3년 전 오늘","한 달 전 오늘","일주일 전 오늘"};
        for(int i=0;i<back.length;i++){List<Entry> items=timelineOf(back[i]);if(items.isEmpty())continue;LocalDate d=back[i];
            LinearLayout c=card(body);LinearLayout r=row();full(c,r);String cover=coverPhoto(items);
            if(!cover.isEmpty()){ImageView img=tile(12);fileThumb(img,cover);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(64),dp(64));lp.rightMargin=dp(14);r.addView(img,lp);}
            LinearLayout words=col();words.addView(text("✦ "+names[i]+" · "+d.format(TITLE),12,ACCENT));gap(words,4);words.addView(heading(items.get(0).title,16));
            if(items.size()>1)words.addView(text("외 "+(items.size()-1)+"개의 장면",13,MUTED));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            tappable(c,names[i]+" 기록 보기",()->{day=d;page="timeline";render();});return;}
    }

    // ---------- 돌아보기 ----------
    private static String reviewId(String period){return UUID.nameUUIDFromBytes(("review|"+period).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();}
    private void reviews() throws Exception {
        LocalDate weekEnd=LocalDate.now(),weekStart=weekEnd.minusDays(6);String weekKey=weekStart+"~"+weekEnd,monthKey=month.toString();
        section("AI 돌아보기");LinearLayout g=group();
        for(String[] p:new String[][]{{"week",weekKey,"최근 7일 돌아보기",weekStart.getMonthValue()+"/"+weekStart.getDayOfMonth()+" ~ "+weekEnd.getMonthValue()+"/"+weekEnd.getDayOfMonth()},{"month",monthKey,month.getMonthValue()+"월 돌아보기",month.getYear()+"년 "+month.getMonthValue()+"월"}}){
            Entry saved=null;for(Entry e:store.list(p[0].equals("week")?weekStart.toString():month.atDay(1).toString()))if(e.id.equals(reviewId(p[1])))saved=e;final Entry have=saved;
            settingRow(g,p[0].equals("week")?"✦":"✧",p[2],have==null?"만들기":"보기",have!=null,()->{if(have!=null)showReview(have,p);else makeReview(p);});}
    }
    private void showReview(Entry e,String[] p){
        TextView t=text(e.memo,15,INK);t.setTextIsSelectable(true);t.setPadding(dp(22),dp(8),dp(22),dp(16));
        dialog().setTitle(e.title).setView(scroll(t)).setPositiveButton("닫기",null).setNeutralButton("다시 만들기",(d,w)->makeReview(p)).show();
    }
    private void makeReview(String[] p){
        try{if(KeyVault.get(this).isBlank()){toast("설정에서 Gemini API 키를 먼저 넣어 주세요.");return;}}catch(Exception e){error(e);return;}
        LocalDate from,to;if(p[0].equals("week")){String[] r=p[1].split("~");from=LocalDate.parse(r[0]);to=LocalDate.parse(r[1]);}else{YearMonth m=YearMonth.parse(p[1]);from=m.atDay(1);to=m.atEndOfMonth();}
        StringBuilder records=new StringBuilder();int days=0;
        try{for(LocalDate d=from;!d.isAfter(to);d=d.plusDays(1)){List<Entry> items=timelineOf(d);List<Entry> heard=new ArrayList<>();for(Entry e:store.list(d.toString()))if(Daybook.transcribed(e))heard.add(e);
            String mood=store.mood(d.toString());if(items.isEmpty()&&heard.isEmpty())continue;days++;records.append("\n## ").append(d).append(mood.equals("아직 고르지 않았어요")?"":" · 마음: "+mood).append('\n');
            for(Entry e:items)records.append("- ").append(clock(e.time)).append(' ').append(e.title).append(e.sub.isEmpty()?"":" ("+e.sub+")").append(e.memo.isEmpty()?"":": "+e.memo.replace('\n',' ')).append('\n');
            for(Entry e:heard)records.append("- 녹음 ").append(clock(e.time)).append(": ").append(e.memo.replace('\n',' ')).append('\n');}}catch(Exception e){error(e);return;}
        if(days==0){toast("이 기간에 돌아볼 기록이 없어요.");return;}
        // shortcut: very long periods are cut at 120k characters; summarise per week first if months get that dense.
        String text=records.length()>120000?records.substring(0,120000):records.toString();String key,model;try{key=KeyVault.get(this);model=options().getString("model",Gemini.DEFAULT_MODEL);}catch(Exception e){error(e);return;}
        final int count=days;
        dialog().setTitle(p[2]+"를 만들까요?").setMessage(count+"일치 기록(장면 제목·메모·녹음 요약)이 Google Gemini로 전송돼요. 사진과 녹음 파일은 보내지 않아요.").setNegativeButton("취소",null)
            .setPositiveButton("만들기",(d,w)->job("AI가 "+p[3]+"을 돌아보고 있어요",()->{String out=Gemini.review(this,key,model,p[3],text);Entry e=new Entry(from.toString(),from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),"회고",p[2]+" · "+p[3],true);
                e.id=reviewId(p[1]);e.memo=out.length()>12000?out.substring(0,12000):out;store.save(e);return e;},v->{render();showReview((Entry)v,p);})).show();
    }

    // ---------- 녹음 ----------
    private String elapsed(long ms){long s=Math.max(0,ms/1000);return String.format(Locale.US,"%02d:%02d:%02d",s/3600,s/60%60,s%60);}
    private void recordCard(List<Entry> collected){
        boolean on=Recorder.startedAt>0;List<Entry> recs=new ArrayList<>();long total=0;for(Entry e:collected)if(e.kind.equals("녹음")&&e.end>e.time){recs.add(e);total+=e.end-e.time;}
        LinearLayout c=sourceCard(body,"🎙","녹음",on);LinearLayout r=row();full(c,r);LinearLayout words=col();r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView main=heading(on?elapsed(System.currentTimeMillis()-Recorder.startedAt):recs.isEmpty()?"녹음이 없어요":"녹음 "+recs.size()+"개",17);words.addView(main);
        java.time.ZonedDateTime nextRec=Recorder.armed?Recorder.next(this):null;
        words.addView(text(on?"● 녹음 중 · 폰에만 저장돼요":nextRec!=null?"⏰ 예약 대기 · 다음 "+nextRec.format(DateTimeFormatter.ofPattern("M/d HH:mm")):recs.isEmpty()?"버튼을 누르면 녹음을 시작해요":"총 "+total/60000+"분 · 탭하여 듣기",13,on?DANGER:MUTED));
        TextView rec=text(on?"■":"REC",on?20:15,on?ON_DANGER:ON_ACCENT);rec.setTypeface(null,Typeface.BOLD);rec.setGravity(Gravity.CENTER);rec.setBackground(shape(on?DANGER:ACCENT,24));
        r.addView(tappable(rec,on?"녹음 중지":"녹음 시작",this::toggleRecording),new LinearLayout.LayoutParams(dp(64),dp(64)));
        tappable(c,"녹음 목록",()->{page="recordings";render();});
        if(on)ticker.post(new Runnable(){public void run(){if(Recorder.startedAt==0){render();return;}main.setText(elapsed(System.currentTimeMillis()-Recorder.startedAt));ticker.postDelayed(this,1000);}});
    }
    private void toggleRecording(){
        if(Recorder.startedAt>0){startService(new Intent(this,Recorder.class).setAction("stop"));new Handler(Looper.getMainLooper()).postDelayed(this::render,400);return;}
        Runnable start=()->permission(new String[]{Manifest.permission.RECORD_AUDIO},()->{
            Runnable go=()->{try{startForegroundService(new Intent(this,Recorder.class));new Handler(Looper.getMainLooper()).postDelayed(this::render,400);}catch(Exception e){error(e);}};
            if(!granted(Manifest.permission.POST_NOTIFICATIONS))permission(new String[]{Manifest.permission.POST_NOTIFICATIONS},go);else go.run();});
        if(options().getBoolean("recordNoticeSeen",false)){start.run();return;}
        dialog().setTitle("녹음을 시작할까요?").setMessage("녹음은 폰에만 저장되고 AI로 보내지 않아요. 상단 알림에서 언제든 멈출 수 있어요.\n\n내가 참여한 대화를 녹음하는 것은 괜찮지만, 내가 참여하지 않은 다른 사람들의 대화를 몰래 녹음하는 것은 법으로 금지돼 있어요.")
            .setNegativeButton("취소",null).setPositiveButton("시작",(d,w)->{options().edit().putBoolean("recordNoticeSeen",true).apply();start.run();}).show();
    }
    private void videoCard(){
        boolean active=VideoRecorder.active;
        long started=VideoRecorder.startedAt;
        LinearLayout card=card(body);
        card.addView(heading("영상 촬영",17));
        if(active){
            gap(card,8);
            TextView state=text(started==0?"카메라 준비 중":"영상 촬영 중 · "+elapsed(System.currentTimeMillis()-started),13,MUTED);
            full(card,state);
            ticker.postDelayed(new Runnable(){public void run(){
                if(!VideoRecorder.active||VideoRecorder.startedAt!=started){render();return;}
                if(started!=0)state.setText("영상 촬영 중 · "+elapsed(System.currentTimeMillis()-started));
                ticker.postDelayed(this,1000);
            }},500);
        }
        gap(card,12);
        Button capture=button(active?"촬영 중지":"촬영 시작",!active,this::toggleVideo);
        capture.setSoundEffectsEnabled(false);
        full(card,capture);
        full(card,button("저장한 영상",false,this::showVideos));
    }

    private void toggleVideo(){
        Intent video=new Intent(this,VideoRecorder.class);
        if(VideoRecorder.active){startService(video.setAction(VideoRecorder.STOP));return;}
        Runnable start=()->permission(new String[]{Manifest.permission.CAMERA,Manifest.permission.POST_NOTIFICATIONS},()->{
            if(!granted(Manifest.permission.CAMERA)){
                toast("촬영하려면 카메라를 허용해 주세요.");return;
            }
            try{
                startForegroundService(video.putExtra("rotation",getDisplay().getRotation()));
                new Handler(Looper.getMainLooper()).postDelayed(this::render,300);
            }catch(RuntimeException e){error(e);}
        });
        if(options().getBoolean("videoNoticeSeen",false)){start.run();return;}
        AlertDialog notice=dialog().setTitle("영상 촬영을 시작할까요?")
            .setMessage("후면 카메라로 무음 영상을 촬영해요. 다른 앱으로 이동해도 계속되고, 홈이나 알림에서 멈출 수 있어요. 영상은 이 휴대폰에 저장돼요.")
            .setNegativeButton("취소",null)
            .setPositiveButton("시작",(d,w)->{options().edit().putBoolean("videoNoticeSeen",true).apply();start.run();}).show();
        notice.getButton(AlertDialog.BUTTON_POSITIVE).setSoundEffectsEnabled(false);
    }

    private void showVideos(){
        File[] files=VideoRecorder.directory(this).listFiles(f->f.isFile()&&f.getName().endsWith(".mp4"));
        AlertDialog.Builder sheet=dialog().setTitle("저장한 영상").setNegativeButton("닫기",null);
        if(files==null||files.length==0){setVideoDialog(sheet.setMessage("저장한 영상이 없어요.").create(),null);return;}
        Arrays.sort(files,Comparator.comparing(File::getName).reversed());
        String[] names=Arrays.stream(files).map(f->{
            String name=f.getName();
            return name.substring(0,11)+name.substring(11,19).replace('-',':');
        }).toArray(String[]::new);
        setVideoDialog(sheet.setItems(names,(d,w)->playVideo(files[w],names[w])).create(),null);
    }

    private void playVideo(File file,String title){
        VideoView video=new VideoView(this);
        FrameLayout frame=new FrameLayout(this);
        frame.setMinimumHeight(Math.min(dp(340),getResources().getDisplayMetrics().heightPixels/2));
        frame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        MediaController controls=new MediaController(this);
        video.setMediaController(controls);
        AlertDialog playback=dialog().setTitle(title).setView(frame).setPositiveButton("닫기",null)
            .setNeutralButton("삭제",(d,w)->setVideoDialog(dialog().setTitle("이 영상을 삭제할까요?")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(confirm,which)->{
                    try{Files.deleteIfExists(file.toPath());showVideos();}catch(IOException e){error(e);}
                }).create(),null)).create();
        setVideoDialog(playback,()->{controls.hide();video.stopPlayback();});
        video.setVideoURI(Uri.fromFile(file));
        video.start();
    }

    private void setVideoDialog(AlertDialog current,Runnable cleanup){
        videoDialog=current;
        current.setOnDismissListener(d->{if(cleanup!=null)cleanup.run();if(videoDialog==current)videoDialog=null;});
        current.show();
    }
    private void recordingsPage() throws Exception {
        LinearLayout header=row();header.addView(tappable(text("‹",30,INK),"뒤로",()->{page="";render();}),new LinearLayout.LayoutParams(dp(48),-2));header.addView(heading("녹음",22),new LinearLayout.LayoutParams(0,-2,1));
        boolean starredOnly=options().getBoolean("starredOnly",false);TextView filter=text(starredOnly?"★ 북마크":"전체",14,INK);filter.setPadding(dp(14),dp(8),dp(14),dp(8));filter.setBackground(outline(CARD2,LINE,18));
        header.addView(tappable(filter,starredOnly?"북마크만 보는 중":"전체 보는 중",()->{options().edit().putBoolean("starredOnly",!starredOnly).apply();render();}));full(body,header);gap(body,10);
        // Week strip like the original: tap a day to see its recordings.
        LinearLayout week=row();LocalDate first=day.minusDays(day.getDayOfWeek().getValue()%7);boolean canNext=!first.plusDays(7).isAfter(LocalDate.now());
        week.addView(tappable(text("‹",22,INK),"이전 주",()->{day=day.minusWeeks(1);render();}),new LinearLayout.LayoutParams(dp(28),-2));
        for(int i=0;i<7;i++){LocalDate d=first.plusDays(i);boolean sel=d.equals(day),future=d.isAfter(LocalDate.now());LinearLayout cell=col();cell.setGravity(Gravity.CENTER);cell.setPadding(0,dp(6),0,dp(6));
            cell.addView(text(d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT,Locale.KOREAN),12,MUTED));TextView n=heading(""+d.getDayOfMonth(),16);n.setTextColor(sel?ON_ACCENT:future?LINE:INK);n.setGravity(Gravity.CENTER);if(sel)n.setBackground(shape(ACCENT,18));cell.addView(n,new LinearLayout.LayoutParams(dp(36),dp(36)));
            if(!future)tappable(cell,d.format(TITLE),()->{day=d;render();});week.addView(cell,new LinearLayout.LayoutParams(0,-2,1));}
        TextView nextWeek=text("›",22,canNext?INK:LINE);nextWeek.setGravity(Gravity.END);week.addView(tappable(nextWeek,"다음 주",()->{if(canNext){day=day.plusWeeks(1);if(day.isAfter(LocalDate.now()))day=LocalDate.now();render();}}),new LinearLayout.LayoutParams(dp(28),-2));full(body,week);gap(body,14);
        List<Entry> recs=new ArrayList<>();for(Entry e:store.list(starredOnly?null:day.toString()))if(e.kind.equals("녹음")&&(!starredOnly||e.star))recs.add(e);recs.sort(Comparator.comparingLong(e->e.time));
        usageCard();
        LinearLayout dayRow=row();dayRow.addView(heading(starredOnly?"북마크한 녹음":day.toString(),15),new LinearLayout.LayoutParams(0,-2,1));if(!starredOnly&&!recs.isEmpty())dayRow.addView(tappable(text("전체 삭제",13,MUTED),"이 날 녹음 전체 삭제",()->deleteRecordings(recs)));full(body,dayRow);gap(body,10);
        if(recs.isEmpty()){TextView empty=text(starredOnly?"북마크한 녹음이 없어요":"녹음 파일이 없어요",15,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(60),0,dp(60));full(body,empty);}
        for(Entry e:recs)recordingRow(e);
        gap(body,16);Button rec=button(Recorder.startedAt>0?"■ 녹음 중지 · "+elapsed(System.currentTimeMillis()-Recorder.startedAt):"● REC",true,this::toggleRecording);rec.setBackground(new RippleDrawable(ColorStateList.valueOf((Recorder.startedAt>0?ON_DANGER:ON_ACCENT)&0x00ffffff|0x22000000),shape(Recorder.startedAt>0?DANGER:ACCENT,16),null));rec.setTextColor(Recorder.startedAt>0?ON_DANGER:ON_ACCENT);rec.setTextSize(17);
        body.addView(rec,new LinearLayout.LayoutParams(-1,dp(60)));
        if(Recorder.startedAt>0)ticker.post(new Runnable(){public void run(){if(Recorder.startedAt==0){render();return;}rec.setText("■ 녹음 중지 · "+elapsed(System.currentTimeMillis()-Recorder.startedAt));ticker.postDelayed(this,1000);}});
    }
    private void recordingRow(Entry e){
        LinearLayout c=card(body);boolean live=e.end==e.time&&Recorder.startedAt>0;LinearLayout r=row();full(c,r);
        TextView play=text(player.is(e.id)&&player.playing()?"❚❚":"▶",16,ON_ACCENT);play.setGravity(Gravity.CENTER);play.setBackground(shape(live?LINE:ACCENT,22));
        r.addView(tappable(play,player.is(e.id)&&player.playing()?"일시정지":"재생",()->{if(live)return;try{player.toggle(Backup.photo(this,e.photo),e.id,this::render);render();}catch(Exception ex){error(ex);}}),new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout words=col();words.setPadding(dp(14),0,dp(8),0);words.addView(heading(live?"녹음 중…":e.title,16));String[] lines=e.memo.split("\n",2);String state=live?"지금 녹음하고 있어요":(e.day.equals(day.toString())?"":e.day+" · ")+lines[0]+(e.text.isEmpty()&&options().getBoolean("listen",false)?(options().getInt("listenFail-"+e.id,0)>=3?" · 받아쓰기 실패":" · 받아쓰기 대기"):"");
        words.addView(text(state,13,MUTED));if(!e.sub.isEmpty())words.addView(text("👥 "+e.sub,13,INK));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        r.addView(tappable(text(e.star?"★":"☆",22,e.star?FAVORITE:MUTED),e.star?"북마크 해제":"북마크",()->{try{e.star=!e.star;store.save(e);render();}catch(Exception ex){error(ex);}}),new LinearLayout.LayoutParams(dp(48),-2));
        if(!live)r.addView(tappable(text("⋮",22,MUTED),"녹음 메뉴",()->dialog().setTitle(e.title).setItems(new String[]{"파일로 저장","삭제","받아쓰기 보기","더 정확하게 다시 받아쓰기"},(d,w)->{if(w==2)showTranscript(e);else if(w==3)relisten(e);else if(w==0){exporting=e;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("audio/mp4").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"녹음-"+e.day+"-"+clock(e.time).replace(":","")+".m4a"),22);}else deleteRecordings(List.of(e));}).show()),new LinearLayout.LayoutParams(dp(28),-2));
        if(lines.length>1&&!live){gap(c,8);TextView sum=text(lines[1],14,INK);sum.setMaxLines(6);sum.setEllipsize(android.text.TextUtils.TruncateAt.END);full(c,sum);tappable(sum,"받아쓰기 보기",()->showTranscript(e));}
        if(player.is(e.id)){gap(c,10);SeekBar bar=new SeekBar(this);bar.setMax(Math.max(1,player.duration()));bar.setProgress(player.position());full(c,bar);TextView pos=text(elapsed(player.position())+" / "+elapsed(player.duration()),12,MUTED);full(c,pos);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int v,boolean user){if(user)player.seek(v);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
            ticker.post(new Runnable(){public void run(){if(!player.is(e.id))return;bar.setProgress(player.position());pos.setText(elapsed(player.position())+" / "+elapsed(player.duration()));ticker.postDelayed(this,500);}});}
    }
    private void showTranscript(Entry e){
        if(e.text.isEmpty()){dialog().setTitle("아직 받아쓰지 않았어요").setMessage(options().getBoolean("listen",false)?"Wi-Fi 등 조건이 맞으면 순서대로 받아써요."+(options().getString("listenError","").isEmpty()?"":"\n최근 오류: "+options().getString("listenError","")):"설정 → 녹음에서 '받아쓰기·요약'을 켜면 녹음이 끝날 때마다 누가 무슨 얘기를 했는지 정리해요.")
            .setPositiveButton("확인",null).setNeutralButton(options().getBoolean("listen",false)?"지금 시도":null,(d,w)->{options().edit().remove("listenFail-"+e.id).apply();listenNow();}).show();return;}
        TextView t=text(e.memo+"\n\n— 받아쓰기 —\n"+e.text,14,INK);t.setTextIsSelectable(true);t.setPadding(dp(22),dp(8),dp(22),dp(16));
        dialog().setTitle(e.title).setView(scroll(t)).setPositiveButton("닫기",null).show();
    }
    /** Re-runs one recording on the stronger timeline model; for quiet or noisy parts the cheap model gave up on. */
    private void relisten(Entry e){
        String model=options().getString("model",Gemini.DEFAULT_MODEL);
        dialog().setTitle("더 정확하게 다시 받아쓸까요?").setMessage(model+" 모델로 이 녹음을 다시 보내 받아써요. 작은 소리나 시끄러운 곳의 대화를 더 잘 알아듣지만 비용이 약 2배예요 (1시간 약 200원). 지금 받아쓴 내용은 새 결과로 바뀌어요.")
            .setNegativeButton("취소",null).setPositiveButton("다시 받아쓰기",(d,w)->job("녹음을 다시 받아쓰고 있어요.\n몇 분 걸릴 수 있어요.",()->{
                String key=KeyVault.get(this);if(key.isBlank())throw new IllegalStateException("설정에서 Gemini API 키를 먼저 넣어 주세요.");
                Entry fresh=Entry.parse(e.json());JSONObject r=Gemini.listen(this,key,model,Backup.photo(this,fresh.photo),Nightly.places(this,store,fresh),fresh.end-fresh.time);Nightly.apply(fresh,r);store.save(fresh);return fresh;},
                v->{render();showTranscript((Entry)v);})).show();
    }
    private void listenNow(){job("녹음을 받아쓰고 있어요.\n녹음 길이에 따라 몇 분 걸릴 수 있어요.",()->Nightly.listenAll(this,()->false),v->{render();toast((Boolean)v?"일부 녹음은 받아쓰지 못했어요. 나중에 다시 시도할게요.":"받아쓰기를 마쳤어요.");});}
    private void scheduleSheet(){
        int[] s=Recorder.schedule(this);int[] start={s[0]},end={s[1]},days={s[2]};LinearLayout p=form();
        Button from=button("",false,()->{}),to=button("",false,()->{});Runnable label=()->{from.setText(String.format(Locale.KOREAN,"시작 %02d:%02d",start[0]/60,start[0]%60));to.setText(String.format(Locale.KOREAN,"종료 %02d:%02d",end[0]/60,end[0]%60)+(end[0]<=start[0]?" (다음 날)":""));};label.run();
        from.setOnClickListener(v->new TimePickerDialog(this,JournalPalette.nativeTheme(options().getString("colorMood","forest"),dark),(x,h,m)->{start[0]=h*60+m;label.run();},start[0]/60,start[0]%60,true).show());
        to.setOnClickListener(v->new TimePickerDialog(this,JournalPalette.nativeTheme(options().getString("colorMood","forest"),dark),(x,h,m)->{end[0]=h*60+m;label.run();},end[0]/60,end[0]%60,true).show());
        full(p,from);gap(p,8);full(p,to);gap(p,12);
        String[] dayNames={"매일","평일","주말"};int[] masks={0b11111110,0b00111110,0b11000000};int cur=0;for(int i=0;i<3;i++)if(masks[i]==days[0])cur=i;
        RadioGroup g=new RadioGroup(this);g.setOrientation(getResources().getConfiguration().fontScale>1.2f?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);for(int i=0;i<3;i++){RadioButton b=new RadioButton(this);b.setText(dayNames[i]);b.setTextColor(INK);b.setId(100+i);g.addView(b);}g.check(100+cur);g.setOnCheckedChangeListener((x,id)->days[0]=masks[id-100]);full(p,g);gap(p,12);
        p.addView(text("정한 시간이 되면 자동으로 녹음을 시작하고 끝나면 멈춰요. 대기하는 동안 상단에 '예약 녹음 대기' 알림이 떠 있어야 해요 (안드로이드는 앱이 꺼진 상태에서 스스로 마이크를 켜는 것을 막아요).\n\n폰을 껐다 켜면 알림을 한 번 눌러 다시 켜 주세요. 녹음 시간 동안 주변 소리가 계속 녹음되니, 대화 상대에게 알리고 내가 참여하지 않은 대화는 녹음하지 마세요.",12,MUTED));
        dialog().setTitle("예약 녹음").setView(scroll(p)).setNegativeButton(Recorder.scheduleOn(this)?"예약 끄기":"취소",(d,w)->{if(Recorder.scheduleOn(this)){options().edit().putBoolean("schedOn",false).apply();if(Recorder.armed)startService(new Intent(this,Recorder.class).setAction("disarm"));render();}})
            .setPositiveButton("저장하고 켜기",(d,w)->{if(start[0]==end[0]){toast("시작과 종료 시각이 같아요.");return;}
                options().edit().putInt("schedStart",start[0]).putInt("schedEnd",end[0]).putInt("schedDays",days[0]).apply();
                permission(new String[]{Manifest.permission.RECORD_AUDIO},()->permission(new String[]{Manifest.permission.POST_NOTIFICATIONS},()->{
                    options().edit().putBoolean("schedOn",true).putBoolean("recordNoticeSeen",true).apply();
                    try{startForegroundService(new Intent(this,Recorder.class).setAction("arm"));}catch(Exception e){error(e);return;}
                    if(!getSystemService(AlarmManager.class).canScheduleExactAlarms())dialog().setTitle("정확한 시각에 시작하려면").setMessage("'알람 및 리마인더' 권한을 켜면 정한 시각에 바로 시작해요. 켜지 않으면 폰이 쉬는 동안 몇 분 늦게 시작하거나 멈출 수 있어요.")
                        .setNegativeButton("그냥 쓰기",null).setPositiveButton("권한 켜기",(a,b)->startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())))).show();
                    new Handler(Looper.getMainLooper()).postDelayed(this::render,400);}));}).show();
    }
    private void deleteRecordings(List<Entry> recs){
        boolean starred=false;for(Entry e:recs)if(e.star)starred=true;
        dialog().setTitle(recs.size()==1?"이 녹음을 삭제할까요?":"녹음 "+recs.size()+"개를 삭제할까요?").setMessage("삭제한 녹음은 되돌릴 수 없어요."+(starred?"\n북마크한 녹음도 함께 삭제돼요.":"")).setNegativeButton("취소",null)
            .setPositiveButton("삭제",(d,w)->{try{for(Entry e:recs){if(e.end==e.time&&Recorder.startedAt>0)continue;if(player.is(e.id))player.stop();store.remove(e.id);Backup.removePhotoIfUnused(this,store,e.photo);}render();}catch(Exception ex){error(ex);}}).show();
    }
    /** One MediaPlayer for the recordings list; playing another file stops the current one. */
    private static final class MediaPlayerHolder {
        private android.media.MediaPlayer mp;private String id="";
        boolean is(String other){return mp!=null&&id.equals(other);}
        boolean playing(){return mp!=null&&mp.isPlaying();}
        int position(){return mp==null?0:mp.getCurrentPosition();}
        int duration(){return mp==null?0:mp.getDuration();}
        void seek(int ms){if(mp!=null)mp.seekTo(ms);}
        void toggle(File f,String which,Runnable onEnd) throws IOException{
            if(is(which)){if(mp.isPlaying())mp.pause();else mp.start();return;}
            stop();mp=new android.media.MediaPlayer();id=which;mp.setDataSource(f.getPath());mp.prepare();mp.setOnCompletionListener(x->{stop();onEnd.run();});mp.start();
        }
        void stop(){if(mp!=null){mp.release();mp=null;}id="";}
    }

    // ---------- 날짜 시트 ----------
    private void dateSheet(){
        LocalDate[] pick={day};YearMonth[] shown={YearMonth.from(day)};LinearLayout p=col();p.setPadding(dp(20),dp(8),dp(20),dp(4));
        LinearLayout chips=row();full(p,chips);gap(p,12);LinearLayout nav=row();full(p,nav);LinearLayout grid=col();full(p,grid);gap(p,14);
        LinearLayout range=row();range.addView(text("기록 범위",14,INK),new LinearLayout.LayoutParams(0,-2,1));TextView value=text(windowLabel(windowHour())+"  ⌄",14,INK);value.setPadding(dp(14),dp(8),dp(14),dp(8));value.setBackground(outline(CARD2,LINE,20));range.addView(value);full(p,range);
        gap(p,6);p.addView(text("이 시간 안에 모인 사진·일정·위치로 타임라인을 만들어요.",12,MUTED));
        Runnable[] draw={null};draw[0]=()->{chips.removeAllViews();LocalDate today=LocalDate.now();
            for(LocalDate d:new LocalDate[]{today,today.minusDays(1)}){TextView chip=text((d.equals(today)?"오늘":"어제")+" · "+d.getMonthValue()+"/"+d.getDayOfMonth(),13,d.equals(pick[0])?ON_ACCENT:INK);chip.setPadding(dp(14),dp(8),dp(14),dp(8));chip.setBackground(d.equals(pick[0])?shape(ACCENT,20):outline(CARD2,LINE,20));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=dp(8);chips.addView(tappable(chip,chip.getText().toString(),()->{pick[0]=d;shown[0]=YearMonth.from(d);draw[0].run();}),lp);}
            nav.removeAllViews();nav.addView(tappable(text("‹",24,INK),"이전 달 보기",()->{shown[0]=shown[0].minusMonths(1);draw[0].run();}),new LinearLayout.LayoutParams(dp(48),-2));
            TextView m=heading(shown[0].getYear()+"년 "+shown[0].getMonthValue()+"월",16);m.setGravity(Gravity.CENTER);nav.addView(m,new LinearLayout.LayoutParams(0,-2,1));
            TextView next=text("›",24,shown[0].isBefore(YearMonth.now())?INK:LINE);next.setGravity(Gravity.END);nav.addView(tappable(next,"다음 달 보기",()->{if(shown[0].isBefore(YearMonth.now())){shown[0]=shown[0].plusMonths(1);draw[0].run();}}),new LinearLayout.LayoutParams(dp(48),-2));
            grid.removeAllViews();monthGrid(grid,shown[0],44,(d,cell)->{boolean future=d.isAfter(LocalDate.now());TextView n=text(""+d.getDayOfMonth(),14,future?LINE:d.equals(pick[0])?ON_ACCENT:INK);n.setGravity(Gravity.CENTER);
                cell.setGravity(Gravity.CENTER);cell.addView(n);if(d.equals(pick[0]))cell.setBackground(shape(ACCENT,12));else if(d.equals(LocalDate.now()))cell.setBackground(outline(0,ACCENT,12));
                cell.setContentDescription(d.format(TITLE)+(future?", 선택할 수 없음":""));if(!future)cell.setOnClickListener(v->{pick[0]=d;draw[0].run();});});};
        draw[0].run();
        tappable(value,"기록 범위 바꾸기",()->chooseWindow(()->value.setText(windowLabel(windowHour())+"  ⌄")));
        dialog().setTitle("타임라인을 만들 날짜").setView(scroll(p)).setNegativeButton("취소",null).setPositiveButton("확인",(d,w)->{day=pick[0];render();}).show();
    }
    private interface Cell{void draw(LocalDate d,LinearLayout cell);}
    private void monthGrid(LinearLayout grid,YearMonth ym,int height,Cell cell){
        LinearLayout head=row();String[] names={"일","월","화","수","목","금","토"};for(int i=0;i<7;i++){TextView t=text(names[i],12,i==0?DANGER:i==6?ACCENT:MUTED);t.setGravity(Gravity.CENTER);head.addView(t,new LinearLayout.LayoutParams(0,dp(28),1));}full(grid,head);
        int lead=ym.atDay(1).getDayOfWeek().getValue()%7,days=ym.lengthOfMonth();
        for(int start=-lead;start<days;start+=7){LinearLayout line=row();line.setGravity(Gravity.TOP);
            for(int i=0;i<7;i++){int n=start+i;LinearLayout c=col();c.setPadding(dp(2),dp(4),dp(2),dp(4));if(n>=0&&n<days)cell.draw(ym.atDay(n+1),c);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp((int)(Math.max(48,height)*Math.max(1f,getResources().getConfiguration().fontScale))),1);lp.setMargins(dp(1),dp(1),dp(1),dp(1));line.addView(c,lp);}
            full(grid,line);}
    }

    // ---------- 타임라인 만들기 ----------
    private void makeTimeline(){
        try{if(KeyVault.get(this).isBlank()){dialog().setTitle("본인 Gemini API 키가 필요해요").setMessage("설정에서 Gemini API 키를 저장하면 타임라인을 만들 수 있어요. 키 없이도 직접 기록과 백업은 가능해요.").setNegativeButton("닫기",null).setPositiveButton("설정 열기",(d,w)->{page="";tab=2;render();}).show();return;}}catch(Exception e){error(e);return;}
        LocalDate selectedDay=day;long[] w=window(selectedDay);
        job("오늘 모인 자료를 살펴보고 있어요",()->new Object[]{Daybook.photos(this,w[0],w[1]),Daybook.sources(this,store,selectedDay)},
            v->{Object[] r=(Object[])v;@SuppressWarnings("unchecked") List<Photo> ph=(List<Photo>)r[0];confirmTimeline(selectedDay,ph,(Daybook.Sources)r[1]);});
    }
    private void confirmTimeline(LocalDate selectedDay,List<Photo> ph,Daybook.Sources src){
        Set<Long> chosen=new LinkedHashSet<>();boolean[] use={true,true,true};
        List<List<Entry>> groups=List.of(src.events,src.stays,src.heard);String[] names={"📅 일정","📍 위치","🎙 녹음"};String[] units={"개","곳","개"};
        LinearLayout p=col();p.setPadding(dp(22),dp(8),dp(22),dp(4));AlertDialog[] box={null};Runnable[] draw={null};
        java.util.function.IntSupplier total=()->{int t=chosen.size();for(int i=0;i<groups.size();i++)if(use[i])t+=groups.get(i).size();return t;};
        draw[0]=()->{p.removeAllViews();LinearLayout head=row();head.addView(text("📷  사진 "+chosen.size()+"장",15,INK),new LinearLayout.LayoutParams(0,-2,1));full(p,head);gap(p,8);
            LinearLayout pick=col();pick.setGravity(Gravity.CENTER);pick.setPadding(dp(12),dp(16),dp(12),dp(16));pick.setBackground(shape(CARD2,14));
            if(chosen.isEmpty()){TextView hint=text(ph.isEmpty()?"이 기록 범위에 찍은 사진이 없어요":"사진을 고르면 촬영 시각이 정리에 반영돼요",13,MUTED);hint.setGravity(Gravity.CENTER);pick.addView(hint);}
            else{LinearLayout strip=row();int n=0;for(Photo x:ph)if(chosen.contains(x.id())&&n++<5){ImageView img=tile(8);thumb(img,x.id(),x.uri());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.rightMargin=dp(4);strip.addView(img,lp);}pick.addView(strip);}
            if(!ph.isEmpty()){gap(pick,6);TextView choose=text("사진 고르기",14,ACCENT);choose.setPadding(dp(8),dp(6),dp(8),dp(6));pick.addView(tappable(choose,"사진 고르기",()->choosePhotos(ph,chosen,draw[0])));}
            full(p,pick);gap(p,12);
            for(int r=0;r<2;r++){LinearLayout tiles=row();for(int i=r*2;i<Math.min(groups.size(),r*2+2);i++){final int k=i;int count=groups.get(i).size();LinearLayout t=col();t.setGravity(Gravity.CENTER);t.setPadding(0,dp(12),0,dp(12));boolean on=use[i]&&count>0;t.setBackground(on?outline(CARD2,ACCENT,14):shape(CARD2,14));t.setAlpha(count==0?.5f:1);
                t.addView(text(names[i],13,INK));t.addView(heading(count+units[i],16));if(count>0)t.addView(text(on?"포함":"제외",11,on?ACCENT:MUTED));
                tappable(t,names[i]+" "+count+units[i]+(on?", 포함":", 제외"),()->{if(count>0){use[k]=!use[k];draw[0].run();}});
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i%2==0)lp.rightMargin=dp(8);lp.bottomMargin=dp(8);tiles.addView(t,lp);}full(p,tiles);}
            gap(p,4);p.addView(text("기록 범위 "+windowLabel(windowHour())+"\n고른 사진의 촬영 시각과 포함한 글이 Google Gemini로 전송돼요. 녹음은 받아쓴 글만 보내요. 본인 API 사용량에 따라 요금이 발생할 수 있어요.",12,MUTED));
            if(box[0]!=null)box[0].getButton(-1).setEnabled(total.getAsInt()>0);};
        draw[0].run();
        AlertDialog d=dialog().setTitle("타임라인을 만들까요?").setView(scroll(p)).setNegativeButton("취소",null).setPositiveButton("만들기",null).create();box[0]=d;
        d.setOnShowListener(x->{d.getButton(-1).setEnabled(total.getAsInt()>0);d.getButton(-1).setOnClickListener(v->{d.dismiss();
            List<Photo> picked=new ArrayList<>();for(Photo q:ph)if(chosen.contains(q.id()))picked.add(q);
            List<Entry> extra=new ArrayList<>();for(int i=1;i<groups.size();i++)if(use[i])extra.addAll(groups.get(i));List<Entry> events=use[0]?src.events:List.of();extra.addAll(events);
            boolean exists=false;try{exists=Daybook.hasAi(store,selectedDay);}catch(Exception ignored){}
            if(exists)dialog().setTitle("타임라인을 새로 만들까요?").setMessage("이 날의 AI 장면을 새 결과로 바꿔요. 직접 남기거나 수정한 기록은 그대로예요.").setNegativeButton("취소",null).setPositiveButton("새로 만들기",(a,b)->buildTimeline(selectedDay,picked,extra,events)).show();
            else buildTimeline(selectedDay,picked,extra,events);});});
        d.show();
    }
    private void choosePhotos(List<Photo> ph,Set<Long> chosen,Runnable done){
        Set<Long> draft=new LinkedHashSet<>(chosen);LinearLayout p=col();p.setPadding(dp(16),dp(4),dp(16),dp(4));TextView status=text("",13,MUTED);full(p,status);gap(p,8);
        Runnable count=()->status.setText(draft.size()+"장 선택 · 한 번에 8장까지");count.run();
        LinearLayout line=null;for(int i=0;i<ph.size();i++){if(i%3==0){line=row();full(p,line);}Photo x=ph.get(i);FrameLayout f=new FrameLayout(this);ImageView img=tile(8);thumb(img,x.id(),x.uri());f.addView(img,new FrameLayout.LayoutParams(-1,-1));
            TextView mark=text("",14,ON_ACCENT);mark.setGravity(Gravity.CENTER);FrameLayout.LayoutParams ml=new FrameLayout.LayoutParams(dp(26),dp(26),Gravity.TOP|Gravity.END);ml.setMargins(0,dp(6),dp(6),0);f.addView(mark,ml);
            TextView time=text(clock(x.time()),11,0xffffffff);time.setShadowLayer(4,0,0,0xff000000);FrameLayout.LayoutParams tl=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START);tl.setMargins(dp(6),0,0,dp(4));f.addView(time,tl);
            Runnable paint=()->{boolean on=draft.contains(x.id());mark.setText(on?"✓":"");mark.setBackground(on?shape(ACCENT,13):outline(0x55000000,0xffffffff,13));img.setAlpha(on?1f:.85f);};paint.run();
            tappable(f,clock(x.time())+" 사진",()->{if(draft.contains(x.id()))draft.remove(x.id());else if(draft.size()<8)draft.add(x.id());else toast("사진은 한 번에 8장까지 고를 수 있어요.");paint.run();count.run();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(104),1);lp.setMargins(dp(2),dp(2),dp(2),dp(2));line.addView(f,lp);}
        if(ph.size()%3!=0)for(int i=ph.size()%3;i<3;i++)line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        dialog().setTitle("사진 고르기").setView(scroll(p)).setNegativeButton("취소",null).setPositiveButton("완료",(d,w)->{chosen.clear();chosen.addAll(draft);done.run();}).show();
    }
    private void buildTimeline(LocalDate selectedDay,List<Photo> picked,List<Entry> extra,List<Entry> events){
        job("AI가 하루를 정리하고 있어요.\n최대 2분 정도 걸릴 수 있어요.",()->Daybook.build(this,store,selectedDay,picked,extra,events),v->{@SuppressWarnings("unchecked") List<Entry> drafts=(List<Entry>)v;preview(selectedDay,drafts);});
    }
    private void preview(LocalDate selectedDay,List<Entry> drafts){
        if(drafts.isEmpty()){toast("AI가 정리할 장면을 찾지 못했어요. 기록은 그대로예요.");return;}
        StringBuilder result=new StringBuilder("아직 저장하지 않은 AI 초안이에요. 저장 후 각 장면을 눌러 고칠 수 있어요.\n\n");
        for(Entry e:drafts)result.append(Entry.ICONS.getOrDefault(e.icon,"✨")).append(' ').append(clock(e.time)).append(e.end>e.time?" ~ "+clock(e.end):"").append("  ").append(e.title).append('\n').append(e.sub.isEmpty()?"":e.sub+"\n").append(e.memo).append("\n\n");
        TextView preview=text(result.toString(),15,INK);preview.setPadding(dp(22),dp(8),dp(22),dp(16));
        dialog().setTitle("하루의 초안 · "+drafts.size()+"장면").setView(scroll(preview)).setNegativeButton("저장하지 않기",null).setPositiveButton("타임라인에 저장",(d,w)->{try{
            Daybook.save(store,selectedDay,drafts);day=selectedDay;page="timeline";render();toast("타임라인을 저장했어요.");}catch(Exception e){error(e);}}).show();
    }

    // ---------- 타임라인 ----------
    private void timelinePage() throws Exception {
        LinearLayout header=row();header.addView(tappable(text("‹",30,INK),"뒤로",()->{page="";render();}),new LinearLayout.LayoutParams(dp(48),-2));
        header.addView(heading(day.format(TITLE),20),new LinearLayout.LayoutParams(0,-2,1));header.addView(tappable(text("＋",26,INK),"장면 추가",()->edit(null)));full(body,header);gap(body,14);
        TextView mood=text("오늘의 마음 · "+store.mood(day.toString())+"  ›",14,INK);mood.setPadding(dp(16),dp(12),dp(16),dp(12));mood.setBackground(outline(CARD,LINE,16));full(body,tappable(mood,"오늘의 마음 고르기",this::chooseMood));gap(body,18);
        List<Entry> items=timelineOf(day);
        if(items.isEmpty()){LinearLayout empty=card(body);empty.addView(heading("아직 타임라인이 없어요",18));gap(empty,8);empty.addView(text("모인 사진·일정·위치로 AI가 하루를 정리해요.",14,MUTED));gap(empty,12);full(empty,button("타임라인 만들기",true,this::makeTimeline));return;}
        long[] w=window(day);Map<String,Entry> sources=new HashMap<>();for(Entry e:store.range(w[0]-86400000L,w[1]+86400000L))sources.put(e.id,e);
        for(int i=0;i<items.size();i++)timelineItem(items.get(i),sources,i==items.size()-1);
        gap(body,12);boolean made=false;for(Entry e:items)if(e.kind.equals("AI"))made=true;full(body,button(made?"타임라인 다시 만들기":"AI로 타임라인 만들기",!made,this::makeTimeline));
    }
    private void timelineItem(Entry e,Map<String,Entry> sources,boolean last){
        LinearLayout r=row();r.setGravity(Gravity.TOP);full(body,r);
        LinearLayout rail=col();rail.setGravity(Gravity.CENTER_HORIZONTAL);TextView icon=text(e.kind.equals("AI")?Entry.ICONS.getOrDefault(e.icon,"✨"):e.kind.equals("메모")?"✎":"•",17,INK);icon.setGravity(Gravity.CENTER);icon.setBackground(shape(CARD2,20));
        rail.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));View line=new View(this);line.setBackgroundColor(last?0:LINE);LinearLayout.LayoutParams ll=new LinearLayout.LayoutParams(dp(2),0,1);ll.topMargin=dp(4);rail.addView(line,ll);
        r.addView(rail,new LinearLayout.LayoutParams(dp(44),-1));
        LinearLayout c=col();c.setPadding(dp(12),dp(6),0,dp(26));r.addView(c,new LinearLayout.LayoutParams(0,-2,1));
        c.addView(heading(clock(e.time)+(e.end>e.time?" ~ "+clock(e.end):""),16));gap(c,8);
        List<String> pics=new ArrayList<>();if(e.hasImage())pics.add(e.photo);for(String id:e.refs){Entry s=sources.get(id);if(s!=null&&s.hasImage()&&!pics.contains(s.photo))pics.add(s.photo);}
        if(!pics.isEmpty()){LinearLayout strip=row();for(int i=0;i<Math.min(2,pics.size());i++){ImageView img=tile(14);fileThumb(img,pics.get(i));img.setContentDescription("장면 사진");LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(130),1);if(i==0)lp.rightMargin=dp(8);strip.addView(img,lp);}
            if(pics.size()==1)strip.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));full(c,strip);gap(c,10);}
        c.addView(heading(e.title,18));if(!e.sub.isEmpty()){gap(c,4);c.addView(text(e.sub,13,MUTED));}
        if(!e.memo.isEmpty()){gap(c,8);LinearLayout quote=row();quote.setGravity(Gravity.TOP);View bar=new View(this);bar.setBackgroundColor(LINE);quote.addView(bar,new LinearLayout.LayoutParams(dp(3),-1));TextView memo=text(e.memo,15,INK);memo.setPadding(dp(12),0,0,0);quote.addView(memo,new LinearLayout.LayoutParams(0,-2,1));full(c,quote);}
        if(!e.question.isEmpty()){gap(c,8);c.addView(text("나에게 묻기 · "+e.question,13,ACCENT));}
        int heard=0;for(Entry s:sources.values())if(s.kind.equals("녹음")&&s.time<=Math.max(e.end,e.time+60000)&&s.end>=e.time)heard++;
        if(heard>0){gap(c,8);TextView listen=text("🎙 이 시간의 녹음 "+heard+"개 듣기",13,ACCENT);listen.setPadding(0,dp(4),0,dp(4));c.addView(tappable(listen,"이 시간의 녹음 듣기",()->{page="recordings";render();}));}
        tappable(c,e.title,()->edit(e));
    }
    private void chooseMood(){String[] moods={"평온해요","기뻐요","뿌듯해요","보통이에요","지쳤어요","속상해요","불안해요"};dialog().setTitle("오늘은 어떤 마음이었나요?").setItems(moods,(d,w)->{try{store.mood(day.toString(),moods[w]);render();}catch(Exception e){error(e);}}).show();}

    // ---------- 지난 기록 / 캘린더 ----------
    private TreeMap<String,List<Entry>> recordedDays() throws Exception{
        // shortcut: scans every record; add a day index if journals grow past a few thousand entries.
        TreeMap<String,List<Entry>> days=new TreeMap<>();for(Entry e:store.list(null))if(!e.source)days.computeIfAbsent(e.day,k->new ArrayList<>()).add(e);return days;
    }
    private String coverPhoto(List<Entry> items){for(Entry e:items)if(e.hasImage())return e.photo;return "";}
    private void historyPage() throws Exception {
        LinearLayout header=row();header.addView(tappable(text("‹",30,INK),"뒤로",()->{page="";render();}),new LinearLayout.LayoutParams(dp(48),-2));header.addView(heading("지난 기록",22));full(body,header);gap(body,6);
        body.addView(text("기록해 둔 하루를 다시 만나보세요.",14,MUTED));gap(body,18);
        TreeMap<String,List<Entry>> days=recordedDays();if(days.isEmpty()){TextView empty=text("아직 저장된 기록이 없어요.\n타임라인을 만들어 하루를 기록해보세요.",15,MUTED);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(40),0,0);full(body,empty);return;}
        for(String key:days.descendingKeySet()){List<Entry> items=days.get(key);items.sort(Comparator.comparingLong(x->x.time));LocalDate d=LocalDate.parse(key);
            LinearLayout c=card(body);LinearLayout r=row();full(c,r);String cover=coverPhoto(items);
            if(!cover.isEmpty()){ImageView img=tile(12);fileThumb(img,cover);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(64),dp(64));lp.rightMargin=dp(14);r.addView(img,lp);}
            LinearLayout words=col();words.addView(heading(d.format(TITLE),17));gap(words,4);StringBuilder titles=new StringBuilder();for(int i=0;i<Math.min(3,items.size());i++)titles.append(i>0?" · ":"").append(items.get(i).title);
            TextView t=text(items.size()+"개의 장면 · "+titles,13,MUTED);t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(t);r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            tappable(c,d.format(TITLE),()->{day=d;page="timeline";render();});}
    }
    private void calendarTab() throws Exception {
        LinearLayout header=row();header.addView(tappable(text("‹",26,INK),"이전 달",()->{month=month.minusMonths(1);render();}),new LinearLayout.LayoutParams(dp(48),-2));
        TextView title=heading(month.getYear()+"년 "+month.getMonthValue()+"월  ⌄",20);title.setGravity(Gravity.CENTER);header.addView(tappable(title,month.getYear()+"년 "+month.getMonthValue()+"월, 눌러서 연·월 선택",()->new DatePickerDialog(this,JournalPalette.nativeTheme(options().getString("colorMood","forest"),dark),(v,y,m,d)->{month=YearMonth.of(y,m+1);render();},month.getYear(),month.getMonthValue()-1,1).show()),new LinearLayout.LayoutParams(0,-2,1));
        TextView next=text("›",26,INK);next.setGravity(Gravity.END);header.addView(tappable(next,"다음 달",()->{month=month.plusMonths(1);render();}),new LinearLayout.LayoutParams(dp(48),-2));full(body,header);gap(body,14);
        TreeMap<String,List<Entry>> days=recordedDays();int[] count={0};
        monthGrid(body,month,92,(d,cell)->{List<Entry> items=days.get(d.toString());boolean today=d.equals(LocalDate.now());
            if(today)cell.setBackground(outline(0,ACCENT,12));else if(items!=null)cell.setBackground(shape(CARD,12));
            TextView n=text(""+d.getDayOfMonth(),13,today?ACCENT:INK);n.setGravity(Gravity.CENTER);cell.addView(n);
            if(items!=null){count[0]++;String cover=coverPhoto(items);if(!cover.isEmpty()){ImageView img=tile(8);fileThumb(img,cover);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1);lp.topMargin=dp(4);cell.addView(img,lp);}
                else{items.sort(Comparator.comparingLong(x->x.time));TextView t=text(items.get(0).title,10,MUTED);t.setMaxLines(3);t.setGravity(Gravity.CENTER);t.setPadding(0,dp(4),0,0);cell.addView(t);}}
            cell.setContentDescription(d.format(TITLE)+(today?", 오늘":"")+(items==null?", 기록 없음":", 장면 "+items.size()+"개"));
            cell.setOnClickListener(v->{day=d;if(items!=null)page="timeline";else tab=0;render();});});
        gap(body,14);TextView summary=text(count[0]==0?"이 달에는 아직 기록이 없어요.":"이 달에 "+count[0]+"일을 기록했어요.",13,MUTED);summary.setGravity(Gravity.CENTER);full(body,summary);gap(body,10);reviews();
    }

    // ---------- 편집 ----------
    private EditText input(String hint,String value,boolean multiline){EditText e=new EditText(this);e.setText(value);e.setHint(hint);e.setContentDescription(hint);e.setTextSize(15);e.setTextColor(INK);e.setHintTextColor(MUTED);StateListDrawable fieldBackground=new StateListDrawable();fieldBackground.addState(new int[]{android.R.attr.state_focused},outline(CARD2,ACCENT,14));fieldBackground.addState(new int[]{},outline(CARD2,LINE,14));e.setBackground(fieldBackground);e.setMinHeight(dp(52));e.setIncludeFontPadding(false);e.setPadding(dp(16),dp(14),dp(16),dp(14));e.setGravity(Gravity.TOP|Gravity.START);e.setLineSpacing(0,1.2f);e.setInputType(InputType.TYPE_CLASS_TEXT|(multiline?InputType.TYPE_TEXT_FLAG_MULTI_LINE:InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));if(multiline){e.setMinLines(3);e.setMaxLines(8);}return e;}
    private LinearLayout form(){LinearLayout p=col();p.setPadding(dp(24),dp(16),dp(24),dp(16));return p;}
    private ScrollView scroll(View v){ScrollView s=new ScrollView(this);s.addView(v);return s;}
    private void edit(Entry existing){edit(existing,false);}
    private void edit(Entry existing,boolean incoming){
        try {
            final Entry e=existing==null?new Entry(day.toString(),day.atTime(day.equals(LocalDate.now())?LocalTime.now().withSecond(0).withNano(0):LocalTime.NOON).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),"메모","",false):Entry.parse(existing.json());
            LinearLayout p=form();EditText title=input("어떤 순간이었나요?",e.title,false),sub=input("장소 · 함께한 사람 (선택)",e.sub,false),memo=input("기억하고 싶은 이야기",e.memo,true),question=input("나에게 남기는 질문 (선택)",e.question,true);
            final LocalTime[] time={Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).toLocalTime()};Button clock=button(getString(R.string.change_time,time[0].format(CLOCK)),false,()->{});
            clock.setOnClickListener(v->new TimePickerDialog(this,JournalPalette.nativeTheme(options().getString("colorMood","forest"),dark),(pick,h,m)->{time[0]=LocalTime.of(h,m);clock.setText(getString(R.string.change_time,time[0].format(CLOCK)));},time[0].getHour(),time[0].getMinute(),true).show());
            full(p,clock);full(p,title);full(p,sub);full(p,memo);full(p,question);if(existing!=null&&existing.kind.equals("AI"))p.addView(text("AI가 만든 장면이에요. 실제 하루에 맞게 고쳐 주세요.",12,MUTED));
            AlertDialog d=dialog().setTitle(incoming?e.day+" · 기록 확인":existing==null?"순간 남기기":"장면 다듬기").setView(scroll(p)).setNegativeButton("취소",null).setPositiveButton("저장",null).setNeutralButton(existing==null||incoming?null:"삭제",null).create();
            d.setOnShowListener(x->{d.getButton(-1).setOnClickListener(v->{try{
                    // Keep the entry on its own date even when the record window runs past midnight.
                    LocalDate base=Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).toLocalDate();long at=base.atTime(time[0]).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();long duration=e.end-e.time;e.time=at;e.end=at+duration;
                    e.title=title.getText().toString().trim();e.sub=sub.getText().toString().trim();e.memo=memo.getText().toString().trim();e.question=question.getText().toString().trim();
                    if(e.kind.equals("AI"))e.kind="메모";
                    store.save(e);if(incoming){day=LocalDate.parse(e.day);tab=0;homeTab=0;}d.dismiss();page="timeline";render();}catch(Exception ex){error(ex);}});
                if(existing!=null&&!incoming)d.getButton(-3).setOnClickListener(v->dialog().setTitle("이 장면을 삭제할까요?").setMessage("폰의 원본 사진과 다른 기록은 그대로 남아요.").setNegativeButton("취소",null).setPositiveButton("삭제",(a,b)->{try{store.remove(e.id);Backup.removePhotoIfUnused(this,store,e.photo);d.dismiss();render();}catch(Exception ex){error(ex);}}).show());});d.show();
        }catch(Exception e){error(e);}
    }

    // ---------- 작업 ----------
    private interface Work {Object run() throws Exception;}private interface Done{void accept(Object value) throws Exception;}
    private void job(String message,Work work,Done done){
        if(busy)return;busy=true;ProgressDialog progress=new ProgressDialog(this,JournalPalette.nativeTheme(options().getString("colorMood","forest"),dark));progress.setMessage(message);progress.setCancelable(false);progress.show();
        worker.execute(()->{try{Object result=work.run();runOnUiThread(()->{busy=false;if(isDestroyed())return;progress.dismiss();try{done.accept(result);}catch(Exception e){error(e);}});}catch(Exception e){runOnUiThread(()->{busy=false;if(isDestroyed())return;progress.dismiss();error(e);});}});
    }
    private void importLegacy(){
        if(!LegacyImport.supported(this)){
            dialog().setTitle("기존 오롯이 사용자만 필요해요")
                .setMessage("원래 앱을 삭제하지 말고 오롯이 0.5.1로 업데이트한 뒤 다시 눌러 주세요. ZIP 백업만 있다면 아래 백업 복원에서 가져올 수 있어요. 오롯이 ZIP에는 영상과 API 키가 포함되지 않아요.")
                .setPositiveButton("확인",null).show();return;
        }
        String account=JournalSession.label();
        Intent i=new Intent("kr.myday.MOVE").setClassName(LegacyImport.SOURCE,LegacyImport.SOURCE+".MainActivity").putExtra("account",account);
        try{startActivityForResult(i,42);}catch(ActivityNotFoundException e){toast("기존 오롯이를 열지 못했어요.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();
        if(request==42){
            job("기존 기록을 복사하고 있어요",()->LegacyImport.receive(this,store,uri),v->{render();dialog().setTitle("가져오기 완료").setMessage(v+"\n두 앱에서 동시에 자동 기록하지 않도록 기존 오롯이의 자동 기록을 꺼 주세요.").setPositiveButton("확인",null).show();});return;
        }
        if(request==22&&exporting!=null){Entry e=exporting;exporting=null;job("녹음 파일을 저장하고 있어요",()->{try(OutputStream out=getContentResolver().openOutputStream(uri,"wt");InputStream in=new FileInputStream(Backup.photo(this,e.photo))){if(out==null)throw new IOException("파일을 열지 못했어요.");in.transferTo(out);}return "녹음 파일을 저장했어요.";},v->toast((String)v));}
        else if(request==20)job("백업 파일을 만들고 있어요",()->{try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("파일을 열지 못했어요.");Backup.exportTo(this,store,out);}return "사진과 기록을 백업했어요. API 키는 포함하지 않았어요.";},v->toast((String)v));
        else if(request==21)dialog().setTitle("백업을 불러올까요?").setMessage("새 기록을 추가하며, 현재 기록을 덮어쓰지 않아요. 같은 기록의 내용이 다르면 전체 복원을 취소해요.").setNegativeButton("취소",null).setPositiveButton("불러오기",(d,w)->job("백업을 확인하고 있어요",()->{try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("파일을 열지 못했어요.");return Backup.restore(this,store,in);}},v->{render();toast(v+"개의 기록을 추가했어요.");})).show();
    }

    // ---------- 설정 ----------
    private void section(String label){gap(body,20);body.addView(heading(label,14));gap(body,12);}
    private LinearLayout group(){LinearLayout g=col();g.setBackground(outline(CARD,LINE,20));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);body.addView(g,lp);return g;}
    private void settingRow(LinearLayout g,String icon,String label,String status,boolean good,Runnable action){
        if(g.getChildCount()>0){View line=new View(this);line.setBackgroundColor(LINE);LinearLayout.LayoutParams divider=new LinearLayout.LayoutParams(-1,dp(1));divider.setMargins(dp(56),0,dp(20),0);g.addView(line,divider);}
        LinearLayout r=row();r.setPadding(dp(20),dp(16),dp(16),dp(16));r.addView(text(icon,22,ACCENT),new LinearLayout.LayoutParams(dp(36),-2));
        LinearLayout words=col();words.setPadding(0,0,dp(12),0);words.addView(text(label,15,INK));
        if(status!=null){gap(words,6);words.addView(text((good?"● ":"")+status,13,good?ACCENT:MUTED));}
        r.addView(words,new LinearLayout.LayoutParams(0,-2,1));r.addView(text("›",22,MUTED));full(g,tappable(r,label+(status==null?"":", "+status),action));
    }
    private void openUsage(){page="usage";render();}
    private void usageCard() throws Exception {
        LinearLayout c=card(body);c.addView(heading("AI 사용량 · 자세히 ›",16));gap(c,12);
        TextView value=text(AiUsage.report(this,false),13,MUTED);c.addView(value);tappable(c,"AI 사용량",this::openUsage);refreshUsage(value,false);
    }
    private void refreshUsage(TextView value,boolean details){
        ticker.postDelayed(new Runnable(){public void run(){if(isFinishing()||isDestroyed()||!value.isAttachedToWindow())return;
            try{value.setText(AiUsage.report(MainActivity.this,details));}catch(Exception e){value.setText("사용량을 불러오지 못했어요. 다시 열어 주세요.");}
            ticker.postDelayed(this,3000);}},3000);
    }
    private void usagePage() throws Exception {
        full(body,tappable(text("‹ 뒤로",18,INK),"뒤로",()->{page="";render();}));gap(body,12);full(body,heading("AI 사용량",22));gap(body,12);
        TextView value=text(AiUsage.report(this,true),15,INK);full(body,value);refreshUsage(value,true);
        gap(body,20);
        full(body,text("작업 응답을 받으면 자동으로 갱신돼요. 토큰은 AI가 읽고 쓰는 분량이에요. AI 생각은 답을 준비하는 데 쓴 분량이고 출력 요금에 포함돼요.\n\n2026-10-26 Google 표준 유료 요금표 · 환산 기준 1달러 = 1,400원 고정. 무료 이용·할인·세금·환율에 따라 실제 청구액과 달라요. 다른 모델은 토큰만 표시해요.\n\n이 업데이트 이후 이 폰의 요청만 집계해요. 재시도와 결과를 저장하지 않은 요청도 포함해요. 통신 실패로 사용량을 받지 못한 요청은 확인 불가로 남겨요. 사용량 내역은 백업에 포함되지 않아요.",13,MUTED));gap(body,16);
    }
    private void settings() throws Exception {
        TextView title=heading("설정",20);title.setGravity(Gravity.CENTER);full(body,title);gap(body,18);
        boolean hasKey=!KeyVault.get(this).isBlank();
        LinearLayout ai=card(body);LinearLayout r=row();r.addView(text("✦",30,ACCENT),new LinearLayout.LayoutParams(dp(48),-2));LinearLayout words=col();words.addView(heading("나의 Gemini",17));words.addView(text(hasKey?options().getString("model",Gemini.DEFAULT_MODEL)+" · 본인 키로 동작":"키를 넣으면 타임라인을 만들 수 있어요",13,MUTED));r.addView(words,new LinearLayout.LayoutParams(0,-2,1));full(ai,r);
        gap(ai,12);full(ai,button(hasKey?"API 키 등록됨 · 변경하기":"Gemini API 키 입력",!hasKey,this::apiSettings));
        usageCard();
        section("내 기록");LinearLayout links=group();
        String account=JournalSession.label();
        settingRow(links,"✓","정리노트 계정",account,true,()->dialog().setTitle("정리노트 계정").setMessage(account+"\n하루 기록과 AI 키는 이 휴대폰에서 계정별로 보관합니다. 기기를 바꾸기 전에는 기록을 백업하세요.").setPositiveButton("확인",null).show());
        settingRow(links,"↓","기존 오롯이에서 가져오기","기록 · 마음 · 사진 · 녹음 · 영상 · AI 키",false,this::importLegacy);
        section("데이터 소스");LinearLayout src=group();
        settingRow(src,"📷","사진",photosAllowed()?"허용됨":"허용 안 됨",photosAllowed(),()->{if(photosAllowed())openAppSettings();else askPhotos();});
        settingRow(src,"📍","위치",LocationRecorder.active?"기록 중":locationAllowed()?"꺼짐":"허용 안 됨",LocationRecorder.active,this::locationAction);
        section("앱 설정");LinearLayout app=group();String theme=options().getString("theme","dark");String[] themes={"light","dark","system"},themeNames={"라이트","다크","시스템 설정과 같이"};int appearanceIndex=Math.max(0,Arrays.asList(themes).indexOf(theme));
        settingRow(app,"◐","테마",themeNames[appearanceIndex],false,()->dialog().setTitle("테마").setSingleChoiceItems(themeNames,appearanceIndex,(d,w)->{options().edit().putString("theme",themes[w]).apply();d.dismiss();render();}).show());
        String mood=options().getString("colorMood","forest");
        settingRow(app,"◐","색감",JournalPalette.NAMES[JournalPalette.index(mood)],false,this::colorMoodSheet);
        settingRow(app,"◷","기록 범위",windowLabel(windowHour()),false,()->chooseWindow(this::render));
        boolean names=options().getBoolean("placeNames",true);settingRow(app,"📍","장소 이름 찾기",names?"켜짐":"꺼짐",names,()->{options().edit().putBoolean("placeNames",!names).apply();render();});
        settingRow(app,"✎","AI 지시문 보기",null,false,()->dialog().setTitle("직접 작성한 AI 지시문").setMessage("[하루 타임라인]\n"+Gemini.PROMPT+"\n[녹음 받아쓰기]\n"+Gemini.LISTEN+"\n[돌아보기]\n"+Gemini.REVIEW).setPositiveButton("닫기",null).show());
        section("보안");LinearLayout sec=group();settingRow(sec,"🔒","앱 잠금 (지문·화면 잠금)",lockOn()?"켜짐":"꺼짐",lockOn(),this::toggleLock);
        section("자동 정리");LinearLayout auto=group();int hour=options().getInt("dailyHour",22);boolean autoOn=options().getBoolean("autoTimeline",false),remind=options().getBoolean("reminder",false);
        settingRow(auto,"✦","매일 자동으로 타임라인 만들기",autoOn?"켜짐":"꺼짐",autoOn,()->{if(autoOn){options().edit().putBoolean("autoTimeline",false).apply();Nightly.scheduleDaily(this);render();}
            else dialog().setTitle("매일 자동으로 정리할까요?").setMessage(hour+"시에 그날 모인 일정·위치·사진 촬영 시각·녹음 받아쓰기로 타임라인을 만들어 Google Gemini로 보내요."+" 이미 만든 날은 건너뛰어요.").setNegativeButton("취소",null)
                .setPositiveButton("켜기",(d,w)->permission(new String[]{Manifest.permission.POST_NOTIFICATIONS},()->{options().edit().putBoolean("autoTimeline",true).apply();Nightly.scheduleDaily(this);render();})).show();});
        settingRow(auto,"🔔","돌아보기 알림",remind?"켜짐":"꺼짐",remind,()->{if(remind){options().edit().putBoolean("reminder",false).apply();Nightly.scheduleDaily(this);render();}else permission(new String[]{Manifest.permission.POST_NOTIFICATIONS},()->{options().edit().putBoolean("reminder",true).apply();Nightly.scheduleDaily(this);render();});});
        settingRow(auto,"◷","정리·알림 시간",hour+"시",false,()->pickInt("정리·알림 시간","dailyHour",new int[]{20,21,22,23},new String[]{"20시","21시","22시","23시"},22));
        section("녹음");LinearLayout rec=group();boolean listen=options().getBoolean("listen",false),wifiOnly=options().getBoolean("wifiOnly",true);
        settingRow(rec,"✍","받아쓰기·요약 (누구와 무슨 얘기)",listen?"켜짐":"꺼짐",listen,()->{if(listen){options().edit().putBoolean("listen",false).apply();render();return;}
            dialog().setTitle("녹음을 받아쓰고 정리할까요?").setMessage("녹음 조각이 끝날 때마다 녹음 파일을 본인 키로 Google Gemini에 보내 받아쓰고, 무엇을 했는지·누구와 무슨 얘기를 했는지·약속을 정리해요. 처리가 끝나면 Google에 올린 파일을 바로 지워요.\n\n1시간 녹음은 약 14MB이고, 사용량에 따라 요금이 발생할 수 있어요. 대화 상대의 목소리도 함께 전송된다는 점을 기억해 주세요.").setNegativeButton("취소",null)
                .setPositiveButton("켜기",(d,w)->{options().edit().putBoolean("listen",true).apply();Nightly.queueListen(this);render();}).show();});
        if(listen){int pending=0;for(Entry e:store.list(null))if(e.kind.equals("녹음")&&e.text.isEmpty()&&e.end>e.time)pending++;
            settingRow(rec,"📶","Wi-Fi에서만 보내기",wifiOnly?"켜짐":"모바일 데이터도",wifiOnly,()->{options().edit().putBoolean("wifiOnly",!wifiOnly).apply();Nightly.queueListen(this);render();});
            settingRow(rec,"⟳","받아쓰기 대기",pending+"개 · 지금 하기",false,this::listenNow);}int split=options().getInt("splitMinutes",60),keep=options().getInt("keepDays",0);boolean builtin=options().getBoolean("builtinMic",true);
        boolean sched=Recorder.scheduleOn(this);settingRow(rec,"⏰","예약 녹음",sched?Recorder.scheduleLabel(this)+(Recorder.armed?"":" · 멈춤"):"꺼짐",sched&&Recorder.armed,this::scheduleSheet);
        settingRow(rec,"🔔","녹음 알림 설정","상단 녹음 알림 표시 조절",false,()->{
            Recorder.createChannel(this);
            startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,Recorder.CHANNEL));
        });
        settingRow(rec,"✂","자동 분할",split>=60?"1시간":split+"분",false,()->pickInt("자동 분할","splitMinutes",new int[]{10,20,30,60},new String[]{"10분","20분","30분","1시간"},60));
        settingRow(rec,"🗑","자동 삭제",keep==0?"끔":keep+"일 지난 녹음",keep>0,()->pickInt("자동 삭제 (북마크한 녹음은 남겨요)","keepDays",new int[]{0,3,7,14,28},new String[]{"끔","3일","7일","14일","28일"},0));
        settingRow(rec,"🎙","내장 마이크만 사용",builtin?"켜짐":"꺼짐",builtin,()->{options().edit().putBoolean("builtinMic",!builtin).apply();render();});
        long bytes=0;int files=0,starred=0;for(Entry e:store.list(null))if(e.kind.equals("녹음")){files++;if(e.star)starred++;try{bytes+=Backup.photo(this,e.photo).length();}catch(Exception ignored){}}
        settingRow(rec,"▤","녹음 사용량",String.format(Locale.KOREAN,"%d개 · 북마크 %d · %.1fMB",files,starred,bytes/1048576.0),false,()->{page="recordings";render();});
        section("백업");LinearLayout backup=group();
        settingRow(backup,"⇪","백업 파일 만들기",null,false,()->dialog().setTitle("백업을 저장할 곳을 골라 주세요").setMessage("기록·감정·앱에 보관한 사진과 녹음, 영상을 ZIP 하나로 저장해요. API 키는 포함하지 않아요.\n백업 파일은 암호화되지 않아요. 클라우드 폴더를 고르면 그 서비스로 파일이 업로드돼요.").setNegativeButton("취소",null).setPositiveButton("저장 위치 선택",(d,w)->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"하루 기록-"+LocalDate.now()+".zip"),20)).show());
        settingRow(backup,"⇩","백업에서 불러오기",null,false,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE),21));
        section("정보");LinearLayout about=group();String installed="";try{installed=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}final String version=installed;
        settingRow(about,"ⓘ","버전 정보","v"+version,false,()->dialog().setTitle("정리노트 v"+version).setMessage("일정과 노트는 정리노트 계정으로 동기화해요. 하루 기록과 사진은 이 폰에 보관해요. 업무노트에 저장한 글은 계정에 동기화되고 공개한 글은 연결된 AI가 읽을 수 있어요.\n\n앱을 삭제하면 기록도 삭제돼요. 중요한 기록은 먼저 백업해 주세요.").setPositiveButton("닫기",null).show());
    }
    private void colorMoodSheet(){
        LinearLayout choices=form();AlertDialog d=dialog().setTitle("하루를 담는 색감").setView(scroll(choices)).setNegativeButton("닫기",null).create();
        for(int i=0;i<JournalPalette.IDS.length;i++){
            String id=JournalPalette.IDS[i];JournalPalette colors=JournalPalette.of(id,dark);boolean selected=id.equals(options().getString("colorMood","forest"));
            Button choice=button(JournalPalette.NAMES[i]+(selected?" · 선택됨":""),false,()->{options().edit().putString("colorMood",id).apply();d.dismiss();render();});
            choice.setBackground(new RippleDrawable(ColorStateList.valueOf(colors.accent()&0x00ffffff|0x22000000),outline(colors.surface(),selected?colors.accent():colors.border(),16),null));choice.setTextColor(colors.ink());
            choice.setCompoundDrawablesRelative(new JournalIcon("◐",colors.accent(),dp(24)),null,null,null);choice.setCompoundDrawablePadding(dp(12));full(choices,choice);
        }d.show();
    }
    private void pickInt(String title,String key,int[] values,String[] names,int fallback){int now=options().getInt(key,fallback),current=0;for(int i=0;i<values.length;i++)if(values[i]==now)current=i;
        dialog().setTitle(title).setSingleChoiceItems(names,current,(d,w)->{options().edit().putInt(key,values[w]).apply();d.dismiss();render();}).show();}
    private void openAppSettings(){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null)));}
    private void apiSettings(){
        LinearLayout p=form();EditText key=input("새 API 키 (변경할 때만 입력)","",false);key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);key.setSaveEnabled(false);full(p,key);
        p.addView(text("타임라인·돌아보기 모델",12,MUTED));EditText model=input("모델 이름",options().getString("model",Gemini.DEFAULT_MODEL),false);model.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);full(p,model);
        p.addView(text("녹음 받아쓰기·요약 모델",12,MUTED));EditText listen=input("모델 이름",options().getString("listenModel",Gemini.LISTEN_MODEL),false);listen.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);full(p,listen);
        p.addView(text("기본값: "+Gemini.DEFAULT_MODEL+" / "+Gemini.LISTEN_MODEL+" (녹음은 저렴한 모델, 1시간 약 100원)\n키를 비워 두면 기존 키를 유지해요. 키는 채팅에 보내지 않고 여기에 직접 입력하세요.",12,MUTED));
        AlertDialog d=dialog().setTitle("Gemini 연결 설정").setView(scroll(p)).setNegativeButton("취소",null).setNeutralButton("저장된 키 삭제",null).setPositiveButton("저장",null).create();
        d.setOnShowListener(x->{d.getButton(-1).setOnClickListener(v->{try{String m=model.getText().toString().trim(),lm=listen.getText().toString().trim();if(!m.matches("gemini-[A-Za-z0-9.-]{1,70}")||!lm.matches("gemini-[A-Za-z0-9.-]{1,70}"))throw new IllegalArgumentException("모델 이름을 확인해 주세요.");String k=key.getText().toString().trim();if(!k.isBlank())KeyVault.set(this,k);if(!options().edit().putString("model",m).putString("listenModel",lm).commit())throw new IOException("설정을 저장하지 못했어요.");key.setText("");d.dismiss();render();toast("Gemini 설정을 저장했어요.");}catch(Exception e){error(e);}});
            d.getButton(-3).setOnClickListener(v->{try{KeyVault.set(this,"");key.setText("");d.dismiss();render();}catch(Exception e){error(e);}});});d.show();
    }
}
