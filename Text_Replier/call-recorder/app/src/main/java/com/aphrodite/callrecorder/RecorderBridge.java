package com.aphrodite.callrecorder;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;

/** A USB-shell-only handoff of the recorder Binder. No files or messages are exposed. */
public final class RecorderBridge extends ContentProvider {
    static final String AUTHORITY="com.aphrodite.callrecorder.recorder";
    static final String DESCRIPTOR="com.aphrodite.callrecorder.CallAudio";
    static volatile IBinder helper;
    private final Binder lifetime=new Binder();
    @Override public boolean onCreate(){return true;}
    @Override public Bundle call(String method,String arg,Bundle extras){
        if(Binder.getCallingUid()!=2000)throw new SecurityException("USB shell only");
        if(!"connect".equals(method) || extras==null)throw new IllegalArgumentException("Unknown method");
        IBinder connected=extras.getBinder("recorder");if(connected==null)throw new IllegalArgumentException("Missing recorder");
        helper=connected;try{connected.linkToDeath(()->{if(helper==connected)helper=null;},0);}catch(RemoteException e){helper=null;}
        Bundle result=new Bundle();result.putBinder("lifetime",lifetime);return result;
    }
    @Override public Cursor query(Uri u,String[] p,String s,String[] a,String o){throw new UnsupportedOperationException();}
    @Override public String getType(Uri u){return null;}
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
