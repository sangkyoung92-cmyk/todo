package com.sangkyoung.todo.companion;

import android.app.Activity;
import android.content.Intent;
import android.media.*;
import android.os.*;
import android.speech.*;
import com.getcapacitor.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

final class OfflineSpeech implements RecognitionListener {
    private final PluginCall call;
    private final SpeechRecognizer recognizer;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final StringBuilder lines=new StringBuilder();
    private ParcelFileDescriptor[] pipe;
    private volatile boolean done;
    private OfflineSpeech(Activity activity,PluginCall call){
        this.call=call;
        recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
    }
    static OfflineSpeech start(Activity activity,File file,PluginCall call)throws Exception{
        if(!file.getName().endsWith(".m4a")||!SpeechRecognizer.isOnDeviceRecognitionAvailable(activity))throw new IOException();
        OfflineSpeech job=new OfflineSpeech(activity,call);
        try{job.run(file);}catch(Exception e){job.finish(false);}
        return job;
    }
    private void run(File file)throws Exception{
        pipe=ParcelFileDescriptor.createPipe();
        recognizer.setRecognitionListener(this);
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"ko-KR")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE,pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,16000)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT,1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,RecognizerIntent.EXTRA_AUDIO_SOURCE);
        recognizer.startListening(i);
        main.postDelayed(()->finish(false),360000);
        new Thread(()->decode(file),"vault-transcribe").start();
    }
    private void decode(File file){
        MediaExtractor source=new MediaExtractor();
        MediaCodec codec=null;
        try(OutputStream output=new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])){
            source.setDataSource(file.getPath());
            source.selectTrack(0);
            MediaFormat format=source.getTrackFormat(0);
            codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format,null,null,0);
            codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean eos=false;
            int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE),phase=0;
            while(!done){
                int in=eos?-1:codec.dequeueInputBuffer(10000);
                if(in>=0){
                    int n=source.readSampleData(codec.getInputBuffer(in),0);
                    eos=n<0;
                    codec.queueInputBuffer(in,0,Math.max(n,0),eos?0:source.getSampleTime(),eos?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                    if(!eos)source.advance();
                }
                int idx=codec.dequeueOutputBuffer(info,10000);
                if(idx<0)continue;
                ByteBuffer buffer=codec.getOutputBuffer(idx);
                ByteArrayOutputStream block=new ByteArrayOutputStream();
                while(buffer.remaining()>=2){
                    int lo=buffer.get(),hi=buffer.get();
                    phase+=16000;
                    if(phase>=rate){phase-=rate;block.write(lo);block.write(hi);}
                }
                output.write(block.toByteArray());
                codec.releaseOutputBuffer(idx,false);
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
            }
        }catch(Exception e){main.post(()->finish(false));}
        finally{source.release();if(codec!=null)codec.release();}
    }
    private void append(Bundle b){
        List<String> words=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if(words!=null&&!words.isEmpty())lines.append(words.get(0)).append('\n');
    }
    void finish(boolean success){
        if(done)return;
        done=true;
        main.removeCallbacksAndMessages(null);
        recognizer.destroy();
        if(pipe!=null)for(ParcelFileDescriptor fd:pipe)try{fd.close();}catch(Exception ignored){}
        if(!success||lines.length()==0){call.reject("기기에서 받아쓰지 못했어요. 한국어 오프라인 음성 인식 설정을 확인하거나 직접 메모하세요.");return;}
        JSObject result=new JSObject();result.put("text",lines.toString().trim());call.resolve(result);
    }
    public void onResults(Bundle b){if(lines.length()==0)append(b);finish(true);}
    public void onSegmentResults(Bundle b){append(b);}
    public void onEndOfSegmentedSession(){finish(true);}
    public void onError(int code){finish(false);}
    public void onReadyForSpeech(Bundle b){}
    public void onBeginningOfSpeech(){}
    public void onRmsChanged(float r){}
    public void onBufferReceived(byte[] b){}
    public void onEndOfSpeech(){}
    public void onPartialResults(Bundle b){}
    public void onEvent(int event,Bundle b){}
}