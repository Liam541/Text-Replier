package com.aphrodite.callrecorder;
import android.app.*;import android.content.*;import android.os.*;
public final class DeviceTests extends Instrumentation {
    private int checks;
    private void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{testRecorder();result.putString("stream","PASS: "+checks+" recorder assertions; no audio captured.\n");finish(Activity.RESULT_OK,result);}catch(Throwable e){result.putString("stream",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}}
    private void testRecorder() throws Exception {
        long deadline=SystemClock.elapsedRealtime()+12000;
        while(!CallAudioClient.available() && SystemClock.elapsedRealtime()<deadline)Thread.sleep(200);
        check(CallAudioClient.available(),"Embedded helper accepts the installed app UID: "+CallAudioClient.error);
        java.io.File probe=new java.io.File(getTargetContext().getCacheDir(),"recorder-probe.m4a");
        try(CallAudioClient client=new CallAudioClient();ParcelFileDescriptor output=ParcelFileDescriptor.open(probe,ParcelFileDescriptor.MODE_CREATE|ParcelFileDescriptor.MODE_TRUNCATE|ParcelFileDescriptor.MODE_READ_WRITE)){
            check(!client.status().equals("Recording"),"Probe starts idle");
            String response=client.probe(output);
            check(response.equals("VOICE_CALL prepared; no audio captured"),"Real VOICE_CALL source and private file descriptor: "+response);
            check(client.status().equals("Ready"),"Probe releases audio resources");
        }finally{probe.delete();}
        try(CallAudioClient next=new CallAudioClient()){check(next.status().equals("Ready"),"Helper survives client reconnect");}
        check(getTargetContext().checkSelfPermission(android.Manifest.permission.INTERNET)!=android.content.pm.PackageManager.PERMISSION_GRANTED,"App still has no Internet permission");
        boolean denied=false;try{getTargetContext().getContentResolver().call(android.net.Uri.parse("content://"+RecorderBridge.AUTHORITY),"connect",null,new Bundle());}catch(SecurityException e){denied=true;}
        check(denied,"Ordinary app identity cannot replace USB-authorized helper");
        int state=getTargetContext().getSystemService(android.telephony.TelephonyManager.class).getCallState();
        check(state==android.telephony.TelephonyManager.CALL_STATE_IDLE,"No call is active during diagnostics");
        Activity screen=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        java.io.File[] beforeFiles=CallRecorderService.directory(getTargetContext()).listFiles();int beforeCount=beforeFiles==null?0:beforeFiles.length;
        try{
            runOnMainSync(()->getTargetContext().startService(new Intent(getTargetContext(),CallRecorderService.class)));
            long waitUntil=SystemClock.elapsedRealtime()+4000;while(!CallRecorderService.message.contains("before starting") && SystemClock.elapsedRealtime()<waitUntil)Thread.sleep(100);
            check(!CallRecorderService.active && CallRecorderService.message.contains("before starting"),"Start without an active call is rejected");
            java.io.File[] afterFiles=CallRecorderService.directory(getTargetContext()).listFiles();check((afterFiles==null?0:afterFiles.length)==beforeCount,"No recording file created without a call");
        }finally{runOnMainSync(screen::finish);}
    }
}
