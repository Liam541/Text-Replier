package com.aphrodite.textreplier;

import android.content.ComponentName;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public final class ReplyListener extends NotificationListenerService {
    public static volatile boolean connected=false;
    private ReplyProcessor processor;
    private void stateChanged(){new Store(this).prefs.edit().putLong("listener_state",System.nanoTime()).apply();}
    @Override public void onListenerConnected() {
        connected=true; processor=new ReplyProcessor(this);
        stateChanged();
        // Existing notifications may identify a conversation, but must never trigger a reply.
        try{StatusBarNotification[] active=getActiveNotifications();
            if(active!=null) for(StatusBarNotification n:active) processor.process(n,true);
        }catch(RuntimeException e){new Store(this).log("Notification connection is starting; waiting for new messages");}
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if(connected && processor!=null) processor.process(sbn,false);
    }
    @Override public void onListenerDisconnected() {
        connected=false; stateChanged();requestRebind(new ComponentName(this,ReplyListener.class));
    }
    @Override public void onDestroy() { connected=false;stateChanged();super.onDestroy(); }
}
