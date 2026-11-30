package com.aphrodite.textreplier;

import android.app.Notification;
import android.app.Person;
import android.app.RemoteInput;
import android.service.notification.StatusBarNotification;
import java.util.List;
import java.util.ArrayList;

/** Reject ambiguous/group/legacy notifications rather than guessing a recipient. */
public final class NotificationReader {
    public static final String MESSAGES="com.google.android.apps.messaging";
    public static final class Incoming {
        public String name, text, identity, fingerprint;
        public long time;
        public Notification.Action action;
        public RemoteInput input;
        public boolean outgoing;
        public List<Turn> history=new ArrayList<>();
    }
    public static Incoming read(StatusBarNotification sbn) {
        if(sbn==null || !MESSAGES.equals(sbn.getPackageName())) return null;
        Notification n=sbn.getNotification();
        if((n.flags & Notification.FLAG_GROUP_SUMMARY)!=0) return null;
        if(n.extras==null || !Notification.MessagingStyle.class.getName().equals(n.extras.getString(Notification.EXTRA_TEMPLATE))) return null;
        if(!n.extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION) || n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) return null;
        Person user=n.extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
        if(user==null) return null;
        android.os.Parcelable[] bundles=n.extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if(bundles==null) return null;
        List<Notification.MessagingStyle.Message> messages=Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles);
        if(messages.isEmpty()) return null;
        // Outgoing updates supply context and cancel pending predictions, never trigger replies.
        Notification.MessagingStyle.Message last=messages.get(messages.size()-1);
        Person sender=last.getSenderPerson();
        if(last.getText()==null || last.getTimestamp()<=0)return null;
        boolean outgoing=sender==null || samePerson(sender,user);
        if(outgoing){
            sender=null;
            for(Notification.MessagingStyle.Message m:messages)if(m.getSenderPerson()!=null && !samePerson(m.getSenderPerson(),user))sender=m.getSenderPerson();
            if(sender==null)return null;
        }
        String senderName=sender.getName()==null?"":sender.getName().toString().trim();
        if(senderName.isEmpty()) return null;
        // Also reject a history with multiple distinct incoming senders, even if group metadata is absent.
        for(Notification.MessagingStyle.Message m:messages) {
            Person p=m.getSenderPerson();
            if(p!=null && !samePerson(p,user) && !samePerson(p,sender)) return null;
        }
        Incoming out=new Incoming(); out.name=senderName; out.text=last.getText().toString(); out.time=last.getTimestamp();
        out.outgoing=outgoing;
        for(Notification.MessagingStyle.Message m:messages)if(m.getText()!=null && m.getTimestamp()>0)
            out.history.add(new Turn(m.getText().toString(),m.getTimestamp(),m.getSenderPerson()==null || samePerson(m.getSenderPerson(),user)));
        String shortcut=n.getShortcutId();
        String uri=sender.getUri();
        out.identity=shortcut!=null && !shortcut.isEmpty()?"shortcut:"+shortcut:
            uri!=null && (uri.startsWith("tel:") || uri.startsWith("content://com.android.contacts/"))?"person:"+uri:"";
        // Identity is package-scoped by the strict package check above.
        out.fingerprint=Store.hash((out.identity.isEmpty()?sbn.getKey():out.identity)+"|"+out.time+"|"+out.text);
        if(outgoing)return out;
        if(n.actions!=null) for(Notification.Action a:n.actions) {
            if(a.actionIntent==null || !MESSAGES.equals(a.actionIntent.getCreatorPackage())) continue;
            if(a.getSemanticAction()!=Notification.Action.SEMANTIC_ACTION_REPLY) continue;
            if(android.os.Build.VERSION.SDK_INT>=31 && a.isAuthenticationRequired()) continue;
            RemoteInput[] inputs=a.getRemoteInputs();
            if(inputs!=null) for(RemoteInput input:inputs) if(input.getAllowFreeFormInput()) {
                out.action=a; out.input=input; return out;
            }
        }
        return out; // Observe the conversation, but sending requires an actual reply action.
    }
    private static boolean samePerson(Person a,Person b) {
        if(a==null || b==null) return false;
        if(a.getUri()!=null && b.getUri()!=null) return a.getUri().equals(b.getUri());
        if(a.getKey()!=null && b.getKey()!=null) return a.getKey().equals(b.getKey());
        return a.getName()!=null && b.getName()!=null && a.getName().toString().equals(b.getName().toString());
    }
}
