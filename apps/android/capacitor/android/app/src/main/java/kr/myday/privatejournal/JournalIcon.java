package kr.myday.privatejournal;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Map;

/** Small original line icons, drawn on a shared 24-unit grid. */
final class JournalIcon extends Drawable {
    private static final Map<String,String> KINDS=Map.ofEntries(
        Map.entry("📷","photo"),Map.entry("📅","calendar"),Map.entry("▦","calendar"),Map.entry("📍","pin"),Map.entry("🔔","bell"),
        Map.entry("🎙","mic"),Map.entry("🔒","lock"),Map.entry("🗺","map"),Map.entry("⚙","settings"),Map.entry("⌂","home"),
        Map.entry("⌕","search"),Map.entry("↺","history"),Map.entry("◷","clock"),Map.entry("◐","theme"),Map.entry("✎","pen"),Map.entry("✍","pen"),
        Map.entry("✦","spark"),Map.entry("✧","spark"),Map.entry("✨","spark"),Map.entry("⇪","upload"),Map.entry("⇩","download"),Map.entry("ⓘ","info"),
        Map.entry("★","star"),Map.entry("☆","star"));
    static boolean supports(String symbol){return KINDS.containsKey(symbol);}
    private final String kind;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    JournalIcon(String symbol,int color,int size){kind=KINDS.getOrDefault(symbol,"spark");paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.65f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);setBounds(0,0,size,size);}
    private void line(Canvas c,float... points){Path p=new Path();p.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)p.lineTo(points[i],points[i+1]);c.drawPath(p,paint);}
    @Override public void draw(Canvas c){c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);
        switch(kind){
            case "home" -> {line(c,3,10,12,3,21,10);line(c,5,9,5,21,10,21,10,15,14,15,14,21,19,21,19,9);}
            case "calendar" -> {c.drawRoundRect(3,5,21,21,3,3,paint);line(c,3,10,21,10);line(c,8,3,8,7);line(c,16,3,16,7);line(c,8,14,10,14);line(c,14,14,16,14);line(c,8,17,10,17);}
            case "photo" -> {c.drawRoundRect(3,3,21,21,3,3,paint);c.drawCircle(8,8,1.5f,paint);line(c,4,18,10,12,14,16,17,12,21,16);}
            case "pin" -> {Path p=new Path();p.moveTo(12,22);p.cubicTo(9,18,5,14,5,9);p.cubicTo(5,-1,19,-1,19,9);p.cubicTo(19,14,15,18,12,22);c.drawPath(p,paint);c.drawCircle(12,9,2.5f,paint);}
            case "bell" -> {line(c,4,18,6,15,6,9);c.drawArc(6,3,18,15,180,180,false,paint);line(c,18,9,18,15,20,18,4,18);c.drawArc(9,17,15,23,20,140,false,paint);}
            case "mic" -> {c.drawRoundRect(9,2,15,15,3,3,paint);c.drawArc(5,5,19,19,0,180,false,paint);line(c,5,12,5,10);line(c,19,12,19,10);line(c,12,19,12,22);line(c,8,22,16,22);}
            case "lock" -> {c.drawRoundRect(4,10,20,22,2,2,paint);c.drawArc(7,2,17,14,180,180,false,paint);line(c,7,7,7,10);line(c,17,7,17,10);line(c,12,15,12,18);}
            case "search" -> {c.drawCircle(10,10,6.5f,paint);line(c,15,15,21,21);}
            case "clock","history" -> {c.drawCircle(12,12,9,paint);line(c,12,6,12,12,16,14);if(kind.equals("history"))line(c,2,3,2,8,7,8);}
            case "theme" -> {c.drawCircle(12,12,9,paint);Paint fill=new Paint(paint);fill.setStyle(Paint.Style.FILL);c.drawArc(3,3,21,21,90,180,true,fill);}
            case "settings" -> {c.drawCircle(12,12,6.5f,paint);c.drawCircle(12,12,2.5f,paint);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);line(c,12,2,12,5);c.restore();}}
            case "pen" -> {line(c,4,20,5,15,17,3,21,7,9,19,4,20);line(c,14,6,18,10);}
            case "map" -> {line(c,3,5,9,2,15,5,21,2,21,19,15,22,9,19,3,22,3,5);line(c,9,2,9,19);line(c,15,5,15,22);}
            case "upload","download" -> {line(c,4,16,4,21,20,21,20,16);line(c,12,3,12,16);if(kind.equals("upload"))line(c,7,8,12,3,17,8);else line(c,7,11,12,16,17,11);}
            case "info" -> {c.drawCircle(12,12,9,paint);line(c,12,11,12,17);c.drawCircle(12,7,0.5f,paint);}
            case "star" -> {line(c,12,2,15,8,22,9,17,14,18,21,12,18,6,21,7,14,2,9,9,8,12,2);}
            default -> {line(c,12,2,15,9,22,12,15,15,12,22,9,15,2,12,9,9,12,2);}
        }c.restore();}
    @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
