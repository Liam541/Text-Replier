package com.aphrodite.callrecorder;
import android.os.*;
import java.io.*;

/** Private Binder channel published only by the USB shell. No network permission is used. */
final class CallAudioClient implements Closeable {
    static String error="";
    private final IBinder remote;
    private final Binder owner=new Binder();
    CallAudioClient() throws IOException {
        remote=RecorderBridge.helper;
        if(remote==null || !remote.pingBinder())throw new IOException("Start the built-in recorder over USB");
    }
    String start(ParcelFileDescriptor output) throws IOException{return command(1,output);}
    String stop() throws IOException{return command(2,null);}
    String status() throws IOException{return command(3,null);}
    String probe(ParcelFileDescriptor output) throws IOException{return command(4,output);}
    private synchronized String command(int command,ParcelFileDescriptor output) throws IOException {
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try{
            data.writeInterfaceToken(RecorderBridge.DESCRIPTOR);data.writeStrongBinder(owner);
            if(output!=null)data.writeTypedObject(output,0);
            if(!remote.transact(command,data,reply,0))throw new IOException("Recorder protocol unavailable");
            reply.readException();return reply.readString();
        }catch(RemoteException|RuntimeException e){throw new IOException("Recorder connection failed",e);}
        finally{data.recycle();reply.recycle();}
    }
    @Override public void close() throws IOException {stop();}
    static boolean available(){IBinder binder=RecorderBridge.helper;return binder!=null && binder.pingBinder();}
}