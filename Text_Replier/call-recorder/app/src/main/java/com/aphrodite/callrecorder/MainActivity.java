package com.aphrodite.callrecorder;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
public final class MainActivity extends Activity {
    private static final int INK=Color.rgb(24,24,24),GREEN=INK,MUTED=Color.rgb(90,90,90),LINE=Color.rgb(220,220,220);
    private LinearLayout page;
    private android.media.MediaPlayer playback;
    private java.io.File exporting;
    private final Handler callUi=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle state){super.onCreate(state);home();}
    @Override public void onResume(){super.onResume();home();}
    private void home(){
        callUi.removeCallbacksAndMessages(null);
        ScrollView scroll=new ScrollView(this);page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20),dp(30),dp(20),dp(30));scroll.addView(page);setContentView(scroll);calls();
    }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(3));
        d.setStroke(dp(1),LINE); return d;
    }
    private TextView text(String value,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(3),1); if(bold)t.setTypeface(null,Typeface.BOLD);
        t.setPadding(0,dp(4),0,dp(5)); return t;
    }
    private void gap(LinearLayout parent,int amount) {
        View v=new View(this); parent.addView(v,new LinearLayout.LayoutParams(1,dp(amount)));
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c=new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18),dp(15),dp(18),dp(15)); c.setBackground(shape(Color.WHITE,20));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(14);
        parent.addView(c,lp); return c;
    }
    private Button button(String label,boolean primary,Runnable action) {
        Button b=new Button(this); b.setText(label); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(primary?Color.WHITE:GREEN); b.setBackground(shape(primary?GREEN:Color.WHITE,12));
        b.setMinHeight(dp(48)); b.setElevation(0);b.setStateListAnimator(null);b.setPadding(dp(12),dp(8),dp(12),dp(8));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=dp(8); b.setLayoutParams(lp);
        b.setOnClickListener(v->action.run()); return b;
    }
    private void calls(){
        page.addView(text("Local call recording",21,INK,true));
        page.addView(text("Experimental on this Samsung. Record a short test and play it back to confirm both voices. Cellular calls only; no cloud upload. Transcription is not included yet.",14,MUTED,false));
        LinearLayout status=card(page);TextView state=text(CallRecorderService.message,17,INK,true);status.addView(state);
        TextView ready=text(CallRecorderService.readiness(this),14,MUTED,false);status.addView(ready);
        Button stop=button("Stop recording",true,()->startService(new Intent(this,CallRecorderService.class).setAction("STOP")));status.addView(stop);
        Runnable refresh=new Runnable(){public void run(){state.setText(CallRecorderService.message);ready.setText(CallRecorderService.readiness(MainActivity.this));stop.setEnabled(CallRecorderService.active);callUi.postDelayed(this,1000);}};refresh.run();
        status.addView(button("Record current call",true,()->{
            if(CallRecorderService.active){toast("A recording is already running.");return;}
            if(!CallRecorderService.readiness(this).startsWith("Ready")){toast(CallRecorderService.readiness(this));return;}
            if(getSystemService(android.telephony.TelephonyManager.class).getCallState()!=android.telephony.TelephonyManager.CALL_STATE_OFFHOOK){toast("Answer or place a cellular call before starting.");return;}
            new AlertDialog.Builder(this).setTitle("Start recording this call?")
                .setMessage("Tell everyone on the call and get their agreement before recording. The app does not announce recording to the other person. Recording stops when the call ends or after 60 minutes.")
                .setPositiveButton("Everyone agreed - start",(d,w)->startForegroundService(new Intent(this,CallRecorderService.class)))
                .setNegativeButton("Cancel",null).show();
        }));
        LinearLayout setup=card(page);setup.addView(text("One-time setup",18,INK,true));
        setup.addView(text("1. Connect this phone by USB and run start-call-recorder.ps1 from the call-recorder scripts folder on the computer. Repeat after a reboot or app update.\n2. Allow recording notifications and phone-state access below.\n3. During an answered call, return here and tap Record current call.\n\nThis separate project contains only the recorder. No root or Internet connection is needed. You can unplug USB after activation.",14,MUTED,false));
        setup.addView(button("Allow phone state and notifications",false,()->{
            List<String> permissions=new ArrayList<>();permissions.add(android.Manifest.permission.READ_PHONE_STATE);
            if(android.os.Build.VERSION.SDK_INT>=33)permissions.add(android.Manifest.permission.POST_NOTIFICATIONS);
            requestPermissions(permissions.toArray(new String[0]),44);
        }));
        page.addView(text("Saved recordings",18,INK,true));
        page.addView(text("AAC audio, about 0.24 MB per minute. Kept inside this app until you export or delete it. Uninstalling the app deletes recordings.",13,MUTED,false));
        java.io.File[] files=CallRecorderService.directory(this).listFiles((dir,name)->name.endsWith(".m4a"));
        if(files!=null){java.util.Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
            if(files.length==0)page.addView(text("No recordings yet.",14,MUTED,false));
            for(java.io.File file:files){
                LinearLayout item=card(page);item.addView(text(file.getName(),15,INK,true));item.addView(text(String.format(Locale.ROOT,"%.2f MB",file.length()/1000000.0),13,MUTED,false));
                item.addView(button("Play",false,()->{
                    if(CallRecorderService.active){toast("Stop recording before playback.");return;}stopPlayback();
                    try{playback=new android.media.MediaPlayer();playback.setDataSource(file.getAbsolutePath());playback.setOnCompletionListener(p->stopPlayback());playback.setOnErrorListener((p,what,extra)->{stopPlayback();toast("This file could not be played.");return true;});playback.prepare();playback.start();}
                    catch(Exception e){stopPlayback();toast("This file could not be played.");}
                }));
                item.addView(button("Export audio",false,()->{
                    if(CallRecorderService.active){toast("Stop recording before exporting.");return;}exporting=file;
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/mp4").putExtra(Intent.EXTRA_TITLE,file.getName()),43);
                }));
                item.addView(button("Delete",false,()->{
                    if(CallRecorderService.active){toast("Stop recording before deleting.");return;}
                    new AlertDialog.Builder(this).setTitle("Delete this recording?").setPositiveButton("Delete",(d,w)->{stopPlayback();if(!file.delete())toast("Could not delete recording");home();}).setNegativeButton("Cancel",null).show();
                }));
            }
        }
        page.addView(button("Stop playback",false,this::stopPlayback));
        page.addView(button("Refresh recordings",false,this::home));
    }
    private void stopPlayback(){if(playback!=null){playback.release();playback=null;}}

    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
        if(request==43 && result==RESULT_OK && data!=null && data.getData()!=null && exporting!=null){
            java.io.File source=exporting;Uri destination=data.getData();
            new Thread(()->{
                try(java.io.InputStream input=new java.io.FileInputStream(source);java.io.OutputStream output=getContentResolver().openOutputStream(destination)){
                    if(output==null)throw new java.io.IOException();byte[] buffer=new byte[8192];int read;while((read=input.read(buffer))!=-1)output.write(buffer,0,read);
                    runOnUiThread(()->toast("Recording exported"));
                }catch(Exception e){runOnUiThread(()->toast("Could not export recording"));}
            },"recording-export").start();return;
        }

    }
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    @Override protected void onPause(){callUi.removeCallbacksAndMessages(null);stopPlayback();super.onPause();}
    @Override protected void onDestroy(){callUi.removeCallbacksAndMessages(null);stopPlayback();super.onDestroy();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);home();}
}
