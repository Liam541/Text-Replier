package com.aphrodite.callrecorder;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.telephony.TelephonyManager;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


/** Manual recording only; stops on call end, owner death, or notification Stop. */
public final class CallRecorderService extends Service {
    public static volatile boolean active;
    public static volatile String message="Not recording";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();

    private volatile CallAudioClient audio;
    private volatile boolean stopping;
    private File file;


    public static File directory(Context context){File dir=new File(context.getFilesDir(),"calls");dir.mkdirs();return dir;}
    public static String readiness(Context context){
        if(Build.VERSION.SDK_INT<31)return "Call recorder requires Android 12 or later.";
        if(context.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)return "Allow phone-state access to detect when a call ends.";
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return "Allow notifications so the recording indicator and Stop button remain visible.";
        if(!context.getSystemService(NotificationManager.class).areNotificationsEnabled())return "Enable notifications for Call Recorder before recording.";
        if(!CallAudioClient.available())return "Run scripts/start-call-recorder.ps1 from the separate call-recorder project.";
        return "Ready for a test call. Two-sided audio has not been verified on this phone.";
    }
    private final Runnable poll=new Runnable(){public void run(){
        if(stopping)return;
        try {
            if(getSystemService(TelephonyManager.class).getCallState()==TelephonyManager.CALL_STATE_IDLE){stopRecording("Call ended");return;}

        }catch(Exception e){stopRecording("Call-state access lost");return;}
        worker.execute(()->{try{if(audio!=null && !"Recording".equals(audio.status()))handler.post(()->stopRecording("Recorder stopped"));}catch(Exception e){handler.post(()->stopRecording("Recording helper disconnected"));}});
        handler.postDelayed(this,1000);
    }};
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null && "STOP".equals(intent.getAction())){stopRecording("Stopped by you");return START_NOT_STICKY;}
        if(active)return START_NOT_STICKY;
        String ready=readiness(this);
        if(!ready.startsWith("Ready")){message=ready;stopSelf();return START_NOT_STICKY;}
        try{if(getSystemService(TelephonyManager.class).getCallState()!=TelephonyManager.CALL_STATE_OFFHOOK){message="Answer or place a cellular call before starting.";stopSelf();return START_NOT_STICKY;}}
        catch(Exception e){message="Unable to read call state.";stopSelf();return START_NOT_STICKY;}
        File dir=directory(this);
        if(dir.getUsableSpace()<50L*1024*1024){message="At least 50 MB of free storage is needed.";stopSelf();return START_NOT_STICKY;}
        file=new File(dir,"Call-"+new SimpleDateFormat("yyyyMMdd-HHmmss-SSS",Locale.ROOT).format(new Date())+".m4a");
        active=true;message="Connecting recorder...";notifyRecording();
        worker.execute(()->{
            try {
                audio=new CallAudioClient();
                try(ParcelFileDescriptor output=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_CREATE|ParcelFileDescriptor.MODE_TRUNCATE|ParcelFileDescriptor.MODE_READ_WRITE)){
                    String status=audio.start(output);
                    if(!status.equals("Recording")){handler.post(()->stopRecording(status));return;}
                    message="Recording call locally";handler.post(()->{if(!stopping){notifyRecording();handler.post(poll);}});
                }
            }catch(Exception e){handler.post(()->stopRecording("Recorder unavailable: "+e.getClass().getSimpleName()));}
        });
        return START_NOT_STICKY;
    }
    private void notifyRecording(){
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("calls","Call recording",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,10,new Intent(this,MainActivity.class).putExtra("tab","Calls"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,11,new Intent(this,CallRecorderService.class).setAction("STOP"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        startForeground(21,new Notification.Builder(this,"calls").setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Call Recorder - call recording").setContentText(message).setOngoing(true).setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop recording",stop).build()).build());
    }
    private void stopRecording(String reason){
        if(stopping)return;stopping=true;handler.removeCallbacksAndMessages(null);
        worker.execute(()->{
            String status="";
            try{if(audio!=null){status=audio.stop();audio.close();audio=null;}}catch(Exception ignored){if(audio!=null)try{audio.close();}catch(Exception ignoredClose){}}
            final String outcome=status;
            handler.post(()->{
                boolean saved=file!=null && file.length()>512 && !outcome.contains("could not");
                if(!saved && file!=null)file.delete();
                message=reason+(saved?". Saved locally; play it to check both voices.":". No usable recording saved.");
                android.util.Log.i("CallRecorder",message);active=false;

                stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
            });
        });
    }
    @Override public void onDestroy(){
        handler.removeCallbacksAndMessages(null);active=false;
        if(!stopping){worker.execute(()->{try{if(audio!=null){audio.stop();audio.close();}}catch(Exception ignored){}});}
        worker.shutdown();super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
