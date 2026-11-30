package com.aphrodite.callrecorder;

import android.content.Context;
import android.media.MediaRecorder;


import android.os.*;
import java.io.*;
import java.util.concurrent.*;

/** Recording code ships inside this APK. USB starts it with shell identity, never root. */
public final class CallAudioHelper {
    private MediaRecorder recorder;
    private ParcelFileDescriptor descriptor;
    private IBinder owner;
    private final IBinder.DeathRecipient ownerDied=()->stopInternal();
    private String state="Ready";
    private Context context;
    private int appUid;
    private static Context shellContext() throws Exception {
        Class<?> thread=Class.forName("android.app.ActivityThread");
        Object current=thread.getMethod("currentActivityThread").invoke(null);
        if(current==null)current=thread.getMethod("systemMain").invoke(null);
        Context system=(Context)thread.getMethod("getSystemContext").invoke(current);
        Context shell=system.createPackageContext("com.android.shell",0);
        // MediaRecorder also reads ActivityThread.currentPackageName(), independent of its Context.
        // app_process has no bound application; populate metadata in this helper process only.
        Class<?> binding=Class.forName("android.app.ActivityThread$AppBindData");
        java.lang.reflect.Constructor<?> constructor=binding.getDeclaredConstructor();constructor.setAccessible(true);
        Object data=constructor.newInstance();
        java.lang.reflect.Field info=binding.getDeclaredField("appInfo");info.setAccessible(true);info.set(data,shell.getApplicationInfo());
        java.lang.reflect.Field bound=thread.getDeclaredField("mBoundApplication");bound.setAccessible(true);bound.set(current,data);
        return shell;
    }
    private MediaRecorder prepare(ParcelFileDescriptor output) throws Exception {
        MediaRecorder audio=new MediaRecorder(context);
        try {
            audio.setAudioSource(MediaRecorder.AudioSource.VOICE_CALL);
            audio.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);audio.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            audio.setAudioChannels(1);audio.setAudioSamplingRate(16000);audio.setAudioEncodingBitRate(32000);
            audio.setOutputFile(output.getFileDescriptor());audio.setMaxDuration(60*60*1000);audio.setMaxFileSize(30L*1024*1024);
            audio.prepare();return audio;
        }catch(Exception e){audio.release();throw e;}
    }
    private synchronized String start(ParcelFileDescriptor output,IBinder client,boolean probe) {
        if(recorder!=null){try{output.close();}catch(Exception ignored){}return "Already recording";}
        try {
            descriptor=output;owner=client;owner.linkToDeath(ownerDied,0);recorder=prepare(output);
            if(probe){recorder.release();recorder=null;closeOutput();state="Ready";return "VOICE_CALL prepared; no audio captured";}
            recorder.setOnInfoListener((r,what,extra)->{if(what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED || what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED)stopInternal();});
            recorder.setOnErrorListener((r,what,extra)->{stopInternal();state="Audio recorder error "+what;});
            recorder.start();state="Recording";return state;
        }catch(Exception e){stopInternal();state="Cannot capture call audio: "+e.getClass().getSimpleName()+": "+e.getMessage();return state;}
    }
    private void closeOutput(){
        if(descriptor!=null){try{descriptor.close();}catch(Exception ignored){}descriptor=null;}if(owner!=null){owner.unlinkToDeath(ownerDied,0);owner=null;}
    }
    private synchronized String stopInternal(){
        String result="Stopped";
        if(recorder!=null){try{recorder.stop();}catch(RuntimeException e){result="Recording could not be finalized";}finally{recorder.release();recorder=null;}}
        closeOutput();state=result;return result;
    }
    private synchronized String status(){return state;}
    private final Binder endpoint=new Binder(){
        @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) throws RemoteException {
            if(Binder.getCallingUid()!=appUid)throw new SecurityException("Call Recorder only");
            data.enforceInterface(RecorderBridge.DESCRIPTOR);IBinder client=data.readStrongBinder();String result;
            if(client==null)throw new IllegalArgumentException("Missing owner");
            long identity=Binder.clearCallingIdentity();
            try {
                if(code==1 || code==4){ParcelFileDescriptor fd=data.readTypedObject(ParcelFileDescriptor.CREATOR);if(fd==null)throw new IllegalArgumentException("Missing output");result=start(fd,client,code==4);}
                else if(code==2){synchronized(CallAudioHelper.this){result=owner!=null && owner.equals(client)?stopInternal():state;}}
                else if(code==3)result=status();
                else return false;
                reply.writeNoException();reply.writeString(result);return true;
            }finally{Binder.restoreCallingIdentity(identity);}
        }
    };
    private void publish(Handler handler){
        // Shell processes use the external-provider API; they are not registered app processes.
        IBinder token=new Binder();Object manager=null;boolean acquired=false;
        try {
            if((context.getPackageManager().getApplicationInfo("com.aphrodite.callrecorder",0).flags & android.content.pm.ApplicationInfo.FLAG_STOPPED)!=0)throw new IllegalStateException("Open Call Recorder first");
            manager=Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
            Class<?> activityManager=Class.forName("android.app.IActivityManager");
            Object holder=activityManager.getMethod("getContentProviderExternal",String.class,int.class,IBinder.class,String.class)
                .invoke(manager,RecorderBridge.AUTHORITY,0,token,"Call Recorder recorder");
            if(holder==null)throw new IllegalStateException("Recorder bridge unavailable");acquired=true;
            Object provider=holder.getClass().getField("provider").get(holder);
            Bundle extras=new Bundle();extras.putBinder("recorder",endpoint);
            Bundle answer=(Bundle)Class.forName("android.content.IContentProvider").getMethod("call",android.content.AttributionSource.class,String.class,String.class,String.class,Bundle.class)
                .invoke(provider,context.getAttributionSource(),RecorderBridge.AUTHORITY,"connect",null,extras);
            IBinder lifetime=answer.getBinder("lifetime");
            lifetime.linkToDeath(()->{stopInternal();handler.postDelayed(()->publish(handler),1500);},0);
            System.out.println("Call Recorder recorder ready (UID 2000). No audio is captured until Start is pressed in the app.");
        }catch(Exception e){System.out.println("Waiting for Call Recorder: "+e);handler.postDelayed(()->publish(handler),10000);}
        finally{if(acquired)try{Class.forName("android.app.IActivityManager").getMethod("removeContentProviderExternal",String.class,IBinder.class).invoke(manager,RecorderBridge.AUTHORITY,token);}catch(Exception ignored){}}
    }
    public static void main(String[] args) throws Exception {
        if(android.os.Process.myUid()!=2000)throw new SecurityException("Start this helper using USB debugging");
        if(Looper.myLooper()==null)Looper.prepareMainLooper();
        CallAudioHelper helper=new CallAudioHelper();helper.context=shellContext();
        if(args.length==1 && "--probe".equals(args[0])){
            File file=new File("/data/local/tmp/call-recorder-probe.m4a");
            try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_CREATE|ParcelFileDescriptor.MODE_TRUNCATE|ParcelFileDescriptor.MODE_READ_WRITE)){
                String result=helper.start(fd,new Binder(),true);
                System.out.println(result);
                if(!result.equals("VOICE_CALL prepared; no audio captured"))System.exit(1);
            }finally{file.delete();}
            return;
        }
        helper.appUid=helper.context.getPackageManager().getApplicationInfo("com.aphrodite.callrecorder",0).uid;
        Handler handler=new Handler(Looper.getMainLooper());helper.publish(handler);Looper.loop();
    }
}
