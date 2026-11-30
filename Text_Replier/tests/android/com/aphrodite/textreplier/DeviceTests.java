package com.aphrodite.textreplier;

import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.StatusBarNotification;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/** Runs on a device, with isolated preferences and a local broadcast as the reply destination. */
public final class DeviceTests extends Instrumentation {
    private int checks;
    private Context isolated;
    private Store store;
    private Rule rule;
    private final AtomicReference<String> received=new AtomicReference<>();
    private CountDownLatch latch;
    private PendingIntent pending;
    private BroadcastReceiver receiver;

    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    private void check(boolean condition,String message){checks++;if(!condition)throw new AssertionError(message);}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try {
            isolated=new ContextWrapper(getTargetContext()) {
                @Override public SharedPreferences getSharedPreferences(String name,int mode) {
                    return super.getSharedPreferences("test_only_"+name,mode);
                }
            };
            isolated.getSharedPreferences("replier",0).edit().clear().commit();
            store=new Store(isolated);
            check(store.rules().isEmpty(),"Fresh install has no preloaded contacts");
            check(new Rule().name.isEmpty(),"New contact has no preloaded name");
            check(store.preview(),"Fresh install starts in preview mode");
            check(store.conversations().length()==0 && store.array("log").length()==0,"Fresh install contains no conversation or activity history");
            check(new Store(isolated).rules().isEmpty(),"Reopening an empty store does not seed contacts");
            testReader();testDispatch();testPersistence();testMigration();testPersonal();testAsync();testModelRecovery();testLocalModel();testMessagingOnly();testContactEditor();
            result.putString("stream","PASS: "+checks+" Android assertions; only a local broadcast received a reply.\n");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable e) {
            result.putString("stream","FAIL after "+checks+" assertions: "+android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);
        } finally {
            if(receiver!=null)getTargetContext().unregisterReceiver(receiver);
            if(pending!=null)pending.cancel();
            if(isolated!=null)isolated.getSharedPreferences("replier",0).edit().clear().commit();
        }
    }
    private void testMessagingOnly() throws Exception {
        android.content.pm.PackageInfo info=getTargetContext().getPackageManager().getPackageInfo(getTargetContext().getPackageName(),android.content.pm.PackageManager.GET_PERMISSIONS|android.content.pm.PackageManager.GET_SERVICES|android.content.pm.PackageManager.GET_PROVIDERS);
        List<String> permissions=info.requestedPermissions==null?Collections.emptyList():Arrays.asList(info.requestedPermissions);
        for(String forbidden:new String[]{"android.permission.READ_PHONE_STATE","android.permission.RECORD_AUDIO","android.permission.FOREGROUND_SERVICE","android.permission.FOREGROUND_SERVICE_SPECIAL_USE","android.permission.INTERNET"})check(!permissions.contains(forbidden),"Messaging APK excludes "+forbidden);
        boolean recorder=false;
        if(info.services!=null)for(android.content.pm.ServiceInfo service:info.services)recorder|=service.name.contains("CallRecorder");
        if(info.providers!=null)for(android.content.pm.ProviderInfo provider:info.providers)recorder|=provider.authority.contains("recorder");
        check(!recorder,"No recorder service or provider in messaging APK");
        boolean absent=false;try{Class.forName("com.aphrodite.textreplier.CallAudioHelper");}catch(ClassNotFoundException e){absent=true;}
        check(absent,"Recorder helper class is absent");
    }
    private android.view.View findText(android.view.View view,String label){
        if(view instanceof android.widget.TextView && label.contentEquals(((android.widget.TextView)view).getText()))return view;
        if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++){android.view.View found=findText(group.getChildAt(i),label);if(found!=null)return found;}}
        return null;
    }
    private void inputFields(android.view.View view,List<android.widget.EditText> fields){
        if(view instanceof android.widget.EditText)fields.add((android.widget.EditText)view);
        if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)inputFields(group.getChildAt(i),fields);}
    }
    private interface UiStep {void run() throws Exception;}
    private void onUi(UiStep step){
        AtomicReference<Throwable> failure=new AtomicReference<>();
        runOnMainSync(()->{try{step.run();}catch(Throwable e){failure.set(e);}});
        if(failure.get()!=null)throw new AssertionError("Contact UI regression",failure.get());
        // Dialog OnShow callbacks are posted; allow them to install button handlers before tapping.
        waitForIdleSync();
    }
    private void testContactEditor() throws Exception {
        Rule fixture=new Rule();fixture.name="UI fixture";fixture.conversation="shortcut:ui-test";fixture.responses=new ArrayList<>();fixture.responses.add(new Rule.Response("love you","Love you too",85));fixture.smart=false;fixture.enabled=true;
        store.saveRules(Collections.emptyList());store.setting("preview",true);
        Activity screen=startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("store");field.setAccessible(true);Store original=(Store)field.get(screen);
        java.lang.reflect.Method home=MainActivity.class.getDeclaredMethod("home");home.setAccessible(true);
        AtomicReference<Rule> draft=new AtomicReference<>();
        AtomicReference<AlertDialog> active=new AtomicReference<>();
        List<android.widget.EditText> inputs=new ArrayList<>();
        android.view.View root=screen.getWindow().getDecorView();
        try{onUi(()->{
            field.set(screen,store);home.invoke(screen);
            check(findText(root,"Add contact")!=null && findText(root,"Open contact")==null,"Clean home offers setup without a sample contact");
            store.saveRules(Collections.singletonList(fixture));home.invoke(screen);
            check(findText(root,"Contacts")!=null && findText(root,"Settings")!=null && findText(root,"Activity")!=null && findText(root,"Calls")==null,"Messaging-only navigation");
            check(findText(root,"Preview only")!=null,"Mode states that no messages are sent");
            findText(root,"Open contact").performClick();
            check(findText(root,"Save contact")!=null && findText(root,"When they say → send")!=null,"Focused response editor has persistent Save");
            findText(root,"Smart replies").performClick();findText(root,"Use smart replies").performClick();
            check(!store.rules().get(0).smart,"Changing smart settings does not save prematurely");
            findText(root,"Responses").performClick();findText(root,"Smart replies").performClick();
            check(((android.widget.Switch)findText(root,"Use smart replies")).isChecked(),"Draft settings survive section navigation");
            callActivityOnPause(screen);callActivityOnResume(screen);
            check(findText(root,"Save contact")!=null && ((android.widget.Switch)findText(root,"Use smart replies")).isChecked(),"Unsaved editor survives pause and resume");
            findText(root,"Options").performClick();findText(root,"Enable replies for this contact").performClick();
            findText(root,"Save contact").performClick();
            Rule saved=store.rules().get(0);check(saved.smart && !saved.enabled && saved.responses.size()==1 && saved.conversation.equals("shortcut:ui-test"),"Save preserves response/link and applies edited options");
            check(store.preview(),"Editing a contact never turns on live sending");
            java.lang.reflect.Method response=MainActivity.class.getDeclaredMethod("editResponse",Rule.class,int.class);response.setAccessible(true);
            AlertDialog dialog=(AlertDialog)response.invoke(screen,saved,-1);
            draft.set(saved);active.set(dialog);inputFields(dialog.getWindow().getDecorView(),inputs);
        });onUi(()->{
            Rule saved=draft.get();AlertDialog dialog=active.get();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            check(dialog.isShowing() && inputs.get(0).getError()!=null,"Blank trigger shows an inline error without closing the editor");
            inputs.get(0).setText("LOVE YOU!!!");inputs.get(1).setText("A different response");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            check(saved.responses.size()==1 && inputs.get(0).getError().toString().contains("already"),"Normalized duplicate trigger cannot introduce a conflicting response");
            inputs.get(0).setText("Thank you");inputs.get(1).setText(String.join("",Collections.nCopies(501,"x")));dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            check(dialog.isShowing() && inputs.get(1).getError()!=null,"Oversized reply identifies the offending field");
            inputs.get(1).setText("You're welcome");dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            check(!dialog.isShowing() && saved.responses.size()==2 && store.rules().get(0).responses.size()==1,"Valid response stays in the draft until Save contact");
            findText(root,"Save contact").performClick();check(store.rules().get(0).responses.size()==2,"Response persists on Save contact");
            java.lang.reflect.Method hours=MainActivity.class.getDeclaredMethod("advanced",Rule.class);hours.setAccessible(true);
            saved.startMinute=1320;saved.endMinute=360;dialog=(AlertDialog)hours.invoke(screen,saved);active.set(dialog);
        });onUi(()->{
            Rule saved=draft.get();AlertDialog dialog=active.get();
            check(findText(dialog.getWindow().getDecorView(),"Start: 22:00")!=null && findText(dialog.getWindow().getDecorView(),"End: 06:00")!=null,"Native time controls display overnight hours");
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();check(saved.startMinute==1320 && saved.endMinute==360,"Cancel leaves hour values unchanged");
            java.lang.reflect.Method preview=MainActivity.class.getDeclaredMethod("testReply",Rule.class);preview.setAccessible(true);
            dialog=(AlertDialog)preview.invoke(screen,saved);active.set(dialog);inputs.clear();inputFields(dialog.getWindow().getDecorView(),inputs);
        });onUi(()->{
            AlertDialog dialog=active.get();
            inputs.get(0).setText("Thanks for your help!");android.view.View run=findText(dialog.getWindow().getDecorView(),"Preview automatic reply");run.performClick();
            check(!run.isEnabled() && findText(dialog.getWindow().getDecorView(),"Checking offline reply...")!=null,"Model preview blocks repeated taps while inference is pending");
        });
            // Queue a no-op job after the real preview to wait for its callback and cleanup.
            CountDownLatch drained=new CountDownLatch(1);
            new LocalReplies(()->new LocalReplies.Client(){
                public void predict(List<Turn> history,ReplyProcessor.Generated callback){callback.complete(Collections.emptyList(),"");}
                public void close(){}
            },1000).generate(Collections.emptyList(),(choices,error)->drained.countDown());
            check(drained.await(25,TimeUnit.SECONDS),"Preview inference leaves the model queue available");
            onUi(()->{
                android.view.View run=findText(active.get().getWindow().getDecorView(),"Preview automatic reply");
                check(run!=null && run.isEnabled(),"Preview button recovers after the model callback");
            });
        }finally{onUi(()->{if(active.get()!=null)active.get().dismiss();field.set(screen,original);screen.finish();});}
    }
    private Person person(String name,String uri){return new Person.Builder().setName(name).setUri(uri).build();}
    private Notification notification(boolean group, boolean outgoing, boolean multi) {
        Person me=person("Me","tel:+15550000000"),contact=person("Test Contact","tel:+15550000001");
        Notification.MessagingStyle style=new Notification.MessagingStyle(me).setGroupConversation(group);
        if(multi)style.addMessage("Hi",System.currentTimeMillis()-2000,person("Other","tel:+15550000002"));
        style.addMessage("Love you man",System.currentTimeMillis()-1000,contact);
        if(outgoing)style.addMessage("Love you too",System.currentTimeMillis(),(Person)null);
        return new Notification.Builder(getTargetContext(),"test-channel")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setStyle(style).setShortcutId("fixture-test").build();
    }
    private StatusBarNotification sbn(String pkg,Notification n) {
        return new StatusBarNotification(pkg,pkg,42,"test",android.os.Process.myUid(),0,0,n,android.os.Process.myUserHandle(),System.currentTimeMillis());
    }
    private void testReader() {
        NotificationReader.Incoming parsed=NotificationReader.read(sbn(NotificationReader.MESSAGES,notification(false,false,false)));
        check(parsed!=null,"Parse Android MessagingStyle");
        check("Test Contact".equals(parsed.name) && "Love you man".equals(parsed.text),"Latest incoming text and sender");
        check("shortcut:fixture-test".equals(parsed.identity),"Stable conversation identity");
        Notification renamed=new Notification.Builder(getTargetContext(),"test-channel").setShortcutId("fixture-test").setStyle(new Notification.MessagingStyle(person("Me","tel:+15550000000")).setGroupConversation(false).addMessage("Love you man",parsed.time,person("Test Contact renamed","tel:+15550000001"))).build();
        check(parsed.fingerprint.equals(NotificationReader.read(sbn(NotificationReader.MESSAGES,renamed)).fingerprint),"Contact rename does not create a duplicate message");
        check(parsed.action==null,"Never invent a reply action");
        check(NotificationReader.read(sbn("other.app",notification(false,false,false)))==null,"Reject other packages");
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,notification(true,false,false)))==null,"Reject group conversation");
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,notification(false,true,false))).outgoing,"Recognize outgoing context without replying");
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,notification(false,false,true)))==null,"Reject multiple senders");
        Notification summary=notification(false,false,false);summary.flags|=Notification.FLAG_GROUP_SUMMARY;
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,summary))==null,"Reject group summary");
        Notification unknown=notification(false,false,false);unknown.extras.remove(Notification.EXTRA_IS_GROUP_CONVERSATION);
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,unknown))==null,"Reject missing group metadata");
        Notification legacy=new Notification.Builder(getTargetContext(),"test-channel").setContentText("Love you").build();
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,legacy))==null,"Reject ambiguous legacy notification");
        Notification noShortcut=notification(false,false,false);noShortcut=new Notification.Builder(getTargetContext(),"test-channel")
            .setStyle(new Notification.MessagingStyle(person("Me","tel:0")).setGroupConversation(false).addMessage("Love you",System.currentTimeMillis(),person("Test Contact","tel:+15550000001"))).build();
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,noShortcut)).identity.equals("person:tel:+15550000001"),"Phone identity fallback");
        Notification untrustedAction=notification(false,false,false);
        PendingIntent local=PendingIntent.getBroadcast(getTargetContext(),15,new Intent("test.untrusted").setPackage(getTargetContext().getPackageName()),PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action action=new Notification.Action.Builder(null,"Reply",local).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            .addRemoteInput(new RemoteInput.Builder("reply").build()).build();
        untrustedAction.actions=new Notification.Action[]{action};
        check(NotificationReader.read(sbn(NotificationReader.MESSAGES,untrustedAction)).action==null,"Reject reply action from wrong creator");local.cancel();
    }
    private void reset() {
        store.prefs.edit().clear().commit();store=new Store(isolated);rule=new Rule();rule.name="Test Contact";rule.responses=new ArrayList<>(RuleEngine.responses(rule));rule.conversation="shortcut:fixture-test";rule.smart=false;
        store.saveRules(Collections.singletonList(rule));store.setting("preview",false);
        store.prefs.edit().putLong("armedAt",System.currentTimeMillis()-60_000L).commit();
        received.set(null);latch=new CountDownLatch(1);
    }
    private NotificationReader.Incoming incoming(String unique) {
        NotificationReader.Incoming in=new NotificationReader.Incoming();in.name="Test Contact";in.text="Love you man";
        in.identity="shortcut:fixture-test";in.time=System.currentTimeMillis()-500;in.fingerprint=Store.hash(unique);
        in.input=new RemoteInput.Builder("reply").setAllowFreeFormInput(true).build();
        in.action=new Notification.Action.Builder(null,"Reply",pending).addRemoteInput(in.input).setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).build();
        return in;
    }
    private void run(NotificationReader.Incoming in,boolean observe){new ReplyProcessor(isolated).processIncoming(in,observe);}
    private void testDispatch() throws Exception {
        receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent intent){
            Bundle results=RemoteInput.getResultsFromIntent(intent);received.set(results==null?"MISSING":results.getCharSequence("reply","").toString());latch.countDown();
        }};
        IntentFilter filter=new IntentFilter("com.aphrodite.textreplier.TEST_REPLY");
        if(Build.VERSION.SDK_INT>=33)getTargetContext().registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
        else getTargetContext().registerReceiver(receiver,filter);
        Intent local=new Intent("com.aphrodite.textreplier.TEST_REPLY").setPackage(getTargetContext().getPackageName());
        pending=PendingIntent.getBroadcast(getTargetContext(),7,local,PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        reset();NotificationReader.Incoming first=incoming("first");run(first,false);
        check(latch.await(3,TimeUnit.SECONDS),"Real Android PendingIntent delivered locally");
        check("auto reply: \"Love you too\"".equals(received.get()),"Real RemoteInput carries labeled reply");
        check(store.seen(first.fingerprint),"Persisted duplicate guard");
        latch=new CountDownLatch(1);received.set(null);run(first,false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Duplicate did not dispatch");
        run(incoming("second"),false);check(latch.await(3,TimeUnit.SECONDS),"Second message sends immediately: no cooldown");
        latch=new CountDownLatch(1);NotificationReader.Incoming bubba=incoming("bubba");bubba.text="love you bubba";run(bubba,false);
        check(latch.await(3,TimeUnit.SECONDS) && received.get().contains("Love you too"),"Similar phrase sends saved response through RemoteInput");
        rule.responses.add(new Rule.Response("Made it home","Glad you arrived",85));store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();
        latch=new CountDownLatch(1);NotificationReader.Incoming home=incoming("home");home.text="Got home safely";run(home,false);
        check(latch.await(3,TimeUnit.SECONDS) && received.get().contains("Glad you arrived"),"Second saved response uses similarity in live dispatch");
        for(int i=0;i<6;i++){latch=new CountDownLatch(1);run(incoming("unlimited"+i),false);check(latch.await(3,TimeUnit.SECONDS),"No daily cap "+i);}
        reset();store.setting("preview",true);store.prefs.edit().putLong("armedAt",0).commit();run(incoming("preview"),false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Preview sends nothing");check(store.array("log").optJSONObject(0).optString("text").startsWith("TEST"),"Preview journal entry");
        reset();rule.conversation="";store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();run(incoming("unbound"),false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Display name alone never sends live");
        reset();NotificationReader.Incoming other=incoming("other");other.identity="shortcut:someone-else";run(other,false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Wrong conversation skipped despite same name");
        reset();run(incoming("observe"),true);check(!latch.await(150,TimeUnit.MILLISECONDS),"Startup notifications only observed");
        reset();NotificationReader.Incoming stale=incoming("stale");stale.time=System.currentTimeMillis()-600_000;run(stale,false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Old message skipped");
        reset();store.setting("enabled",false);run(incoming("paused"),false);check(!latch.await(150,TimeUnit.MILLISECONDS),"Master pause works");
        reset();NotificationReader.Incoming missing=incoming("no-action");missing.action=null;run(missing,false);check(!latch.await(150,TimeUnit.MILLISECONDS),"Missing reply action skipped");
        check(!store.seen(missing.fingerprint),"Preliminary notification is not consumed");
        int diagnostics=store.array("log").length();run(missing,false);check(store.array("log").length()==diagnostics,"Repeated incomplete notification does not flood Activity");
        missing.action=incoming("temporary").action;run(missing,false);check(latch.await(3,TimeUnit.SECONDS),"Updated notification with Reply action still sends");
        reset();NotificationReader.Incoming cached=incoming("cache-eviction");run(cached,false);check(latch.await(3,TimeUnit.SECONDS),"Initial message before cache eviction sends");
        for(int i=0;i<260;i++)store.markSeen("different-contact-"+i);
        check(!store.seen(cached.fingerprint),"Global cache actually evicted old fingerprint");
        latch=new CountDownLatch(1);run(cached,false);check(!latch.await(150,TimeUnit.MILLISECONDS),"Conversation guard prevents repeat after global eviction");
        reset();NotificationReader.Incoming negative=incoming("negative");negative.text="I don't love you";run(negative,false);check(!latch.await(150,TimeUnit.MILLISECONDS),"Non-match skipped");
        check(store.array("log").optJSONObject(0).optString("text").contains("no saved response matched"),"Unmatched message explained in Activity");
        reset();NotificationReader.Incoming canceled=incoming("canceled");pending.cancel();run(canceled,false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Canceled action sends nothing");
        check(store.array("log").optJSONObject(0).optString("text").contains("failed"),"Failed action logged");
        check(store.seen(canceled.fingerprint),"Uncertain send remains consumed");
    }
    private void testPersistence() {
        reset();
        store.markSeen("persistent");store.clearHistory();check(new Store(isolated).seen("persistent"),"History clearing retains duplicate guard");
        check(new Store(isolated).rules().get(0).conversation.equals("shortcut:fixture-test"),"Conversation binding persists");
        for(int i=0;i<280;i++)store.markSeen("item"+i);check(store.array("seen").length()==256,"Duplicate cache bounded");
        for(int i=0;i<50;i++)store.log("entry"+i);check(store.array("log").length()==40,"Journal bounded");
        for(int i=0;i<25;i++)store.observe("Contact"+i,"shortcut:"+i);check(store.conversations().length()==20,"Conversation cache bounded");
        check(!store.prefs.getAll().toString().contains("Love you man"),"Phrase-only mode does not save message context");
        List<Turn> turns=new ArrayList<>();for(int i=0;i<30;i++)turns.add(new Turn("message "+i,i+1,i%2==0));
        store.addTurns(rule.conversation,turns);check(store.history(rule.conversation).size()==20,"Context bounded to 20 messages");
        store.addTurns(rule.conversation,turns);check(store.history(rule.conversation).size()==20,"Context merges duplicates");
        check(Store.hash("").equals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"),"Empty SHA-256 remains compatible with persisted keys");
        check(Store.hash("abc").equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),"SHA-256 hex encoding remains compatible with duplicate guards");
        store.clearContext(rule.conversation);check(store.history(rule.conversation).isEmpty(),"Context deletion");
    }
    private void testAsync() throws Exception {
        Intent local=new Intent("com.aphrodite.textreplier.TEST_REPLY").setPackage(getTargetContext().getPackageName());
        pending=PendingIntent.getBroadcast(getTargetContext(),7,local,PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        reset();rule.smart=true;rule.disclose=false;rule.tone="Flirting";store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();
        final AtomicReference<ReplyProcessor.Generated> callback=new AtomicReference<>();
        ReplyProcessor p=new ReplyProcessor(isolated,(h,c)->callback.set(c));
        NotificationReader.Incoming in=incoming("smart");in.text="Hello";p.processIncoming(in,false);
        check(callback.get()!=null,"Smart engine invoked for unmatched phrase");
        callback.get().complete(Collections.singletonList("Hello"),"");check(latch.await(3,TimeUnit.SECONDS),"Smart reply sent");
        check("Auto response\"Hey, you ;)\"".equals(received.get()),"Testing label is mandatory for smart replies even when saved labels are off");
        latch=new CountDownLatch(1);callback.get().complete(Collections.singletonList("Hello"),"");check(!latch.await(150,TimeUnit.MILLISECONDS),"Repeated model callback cannot send twice");
        reset();rule.smart=true;store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();
        in=incoming("pause-async");in.text="Thanks";p.processIncoming(in,false);store.setting("enabled",false);
        callback.get().complete(Collections.singletonList("No problem"),"");check(!latch.await(150,TimeUnit.MILLISECONDS),"Pause cancels in-flight reply");
        reset();rule.smart=true;store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();
        in=incoming("outgoing-async");in.text="Thanks";p.processIncoming(in,false);
        NotificationReader.Incoming outgoing=incoming("manual");outgoing.outgoing=true;outgoing.text="Already replied";outgoing.time=in.time+1;p.processIncoming(outgoing,false);
        callback.get().complete(Collections.singletonList("No problem"),"");check(!latch.await(150,TimeUnit.MILLISECONDS),"Observed manual reply cancels old prediction");
        reset();rule.smart=true;store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();
        in=incoming("old-async");in.text="Thanks";p.processIncoming(in,false);ReplyProcessor.Generated old=callback.get();
        NotificationReader.Incoming newer=incoming("new-async");newer.text="Bye";newer.time=in.time+1;p.processIncoming(newer,false);
        old.complete(Collections.singletonList("No problem"),"");check(!latch.await(150,TimeUnit.MILLISECONDS),"Newer message cancels stale answer");
        callback.get().complete(Collections.singletonList("Bye"),"");check(latch.await(3,TimeUnit.SECONDS),"Newest reply still sends");
    }
    private void testMigration() throws Exception {
        org.json.JSONObject old=new org.json.JSONObject().put("id","legacy").put("name","Test Contact").put("conversation","shortcut:kept").put("enabled",true).put("reply","Love you too").put("loveVariants",true).put("smart",false).put("disclose",false);
        store.prefs.edit().putInt("schema",2).putString("rules",new org.json.JSONArray().put(old).toString()).putString("examples_legacy","Them: Made it home\nMe: Glad you arrived").commit();
        Store migrated=new Store(isolated);Rule saved=migrated.rules().get(0);
        check(saved.responses.size()==2,"Old phrase and pasted example migrate into separate response rows");
        check(saved.conversation.equals("shortcut:kept") && saved.enabled && !saved.smart && !saved.disclose,"Migration preserves contact binding and sending preferences");
        check(RuleEngine.select(saved,"Love you bubba").matched(),"Legacy love rule gains similarity");
        check(RuleEngine.select(saved,"Made it home!").response.outgoing.equals("Glad you arrived"),"Legacy example retains response");
        check(!RuleEngine.select(saved,"Got home safely").matched(),"Existing custom example retains exact threshold");
        check(!migrated.prefs.contains("examples_legacy"),"Migrated example text is removed");
        check(new Store(isolated).rules().get(0).responses.size()==2,"Migration is idempotent");
        org.json.JSONObject compact=migrated.array("rules").getJSONObject(0);
        check(!compact.has("reply") && !compact.has("phrases") && !compact.has("loveVariants"),"Migrated response pairs do not retain redundant legacy fields");
        saved.responses.clear();migrated.saveRules(Collections.singletonList(saved));
        check(new Store(isolated).rules().get(0).responses.isEmpty(),"Deliberately empty rules stay empty");
    }
    private void testPersonal() throws Exception {
        reset();rule.smart=true;rule.responses=new ArrayList<>();store.saveRules(Collections.singletonList(rule));
        long time=System.currentTimeMillis()-60000;
        List<Turn> exchange=Arrays.asList(new Turn("Thanks for your help",time,false),new Turn("Anytime, man!",time+1000,true));
        store.learn(rule,exchange);check(store.personal(rule.conversation).size()==1,"Manual exchange learned for linked contact");
        check(!PersonalReplies.choose(store.personal(rule.conversation),"Thanks for your help",System.currentTimeMillis()).matched(),"One observation requires approval or repetition");
        store.learn(rule,exchange);check(store.personal(rule.conversation).get(0).count==1,"Notification repost does not inflate evidence");
        store.learn(rule,Arrays.asList(new Turn("Thanks for your help",time+10000,false),new Turn("Anytime, man!",time+11000,true)));
        check(store.personal(rule.conversation).get(0).count==2,"Independent exchange increases evidence");
        check(store.personal("shortcut:someone-else").isEmpty(),"Personal memory never crosses contacts");
        Rule other=new Rule();other.conversation="shortcut:other";
        store.learn(other,Arrays.asList(new Turn("Thanks",time,false),new Turn("Auto response\"No problem\"",time+1000,true)));
        check(store.personal(other.conversation).isEmpty(),"Generated reply label excluded from learning");
        store.automatic(other.conversation,"Always happy to help");
        store.learn(other,Arrays.asList(new Turn("Thanks",time,false),new Turn("Always happy to help",time+1000,true)));
        check(store.personal(other.conversation).isEmpty(),"Unlabeled app output excluded from learning");
        other.learn=false;store.learn(other,exchange);check(store.personal(other.conversation).isEmpty(),"Learning switch respected");
        other.learn=true;store.learn(other,Arrays.asList(new Turn("Hello",time,false),new Turn("Can you help",time+500,false),new Turn("Anytime",time+1000,true)));
        check(store.personal(other.conversation).isEmpty(),"Ambiguous multi-message exchange not learned");
        store.teach(other.conversation,"Good morning","Morning, pal!");
        check(PersonalReplies.choose(store.personal(other.conversation),"Good morning buddy",System.currentTimeMillis()).matched(),"Explicit taught example usable immediately");
        store.clearPersonal(other.conversation);check(store.personal(other.conversation).isEmpty(),"Delete personal memory");
        List<PersonalReplies.Example> many=new ArrayList<>();for(int i=0;i<75;i++)many.add(new PersonalReplies.Example("message"+i,"Thanks",1,time+i,false));
        store.savePersonal(other.conversation,many);check(store.personal(other.conversation).size()==60,"Personal memory bounded");
        pending=PendingIntent.getBroadcast(getTargetContext(),7,new Intent("com.aphrodite.textreplier.TEST_REPLY").setPackage(getTargetContext().getPackageName()),PendingIntent.FLAG_MUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        rule.genericFallback=false;rule.tone="Flirting";store.saveRules(Collections.singletonList(rule));store.prefs.edit().putLong("armedAt",0).commit();
        ReplyProcessor processor=new ReplyProcessor(isolated,(h,c)->{throw new AssertionError("Personal response must not invoke generic model");});
        NotificationReader.Incoming personal=incoming("personal");personal.text="Thanks for your help buddy";processor.processIncoming(personal,false);
        check(latch.await(3,TimeUnit.SECONDS),"Personal example dispatches through real Android RemoteInput");
        check(received.get().equals("Auto response\"Anytime, man!\""),"Personal wording preserved without applying flirting tone");
        check(store.array("log").optJSONObject(0).optString("text").contains("Personal example"),"Activity explains personal source");
        latch=new CountDownLatch(1);personal=incoming("no-personal");personal.text="A completely different situation";processor.processIncoming(personal,false);
        check(!latch.await(150,TimeUnit.MILLISECONDS),"Personal-only mode abstains without good evidence");
    }
    private void testModelRecovery() throws Exception {
        CountDownLatch complete=new CountDownLatch(3);java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger(),closed=new java.util.concurrent.atomic.AtomicInteger();
        AtomicReference<ReplyProcessor.Generated> late=new AtomicReference<>();List<String> errors=Collections.synchronizedList(new ArrayList<>());
        List<Turn> history=Collections.singletonList(new Turn("Hello",System.currentTimeMillis(),false));
        LocalReplies.Factory factory=()->{
            int job=calls.getAndIncrement();if(job==0)throw new IllegalStateException("simulated initialization failure");
            return new LocalReplies.Client(){
                public void predict(List<Turn> h,ReplyProcessor.Generated callback){if(job==1)late.set(callback);else{callback.complete(Collections.singletonList("Hello"),"");callback.complete(Collections.singletonList("Hello"),"");}}
                public void close(){closed.incrementAndGet();}
            };
        };
        ReplyProcessor.Generated result=(choices,error)->{errors.add(error);complete.countDown();};
        LocalReplies replies=new LocalReplies(factory,150);replies.generate(history,result);replies.generate(history,result);replies.generate(history,result);
        check(complete.await(8,TimeUnit.SECONDS),"Queue recovers from failed initialization and hung prediction");
        check(errors.size()==3 && errors.get(0).contains("unavailable") && errors.get(1).contains("timed out") && errors.get(2).isEmpty(),"Each job reports one result with useful failure reason");
        runOnMainSync(()->{});check(closed.get()==2,"Both opened model clients released");
        late.get().complete(Collections.singletonList("Late response"),"");runOnMainSync(()->{});check(errors.size()==3,"Late callback after timeout ignored");
    }
    private void testLocalModel() throws Exception {
        CountDownLatch done=new CountDownLatch(1);AtomicReference<List<String>> output=new AtomicReference<>();AtomicReference<String> error=new AtomicReference<>();java.util.concurrent.atomic.AtomicLong measuredPss=new java.util.concurrent.atomic.AtomicLong();
        long before=SystemClock.elapsedRealtime();
        runOnMainSync(()->new LocalReplies().generate(Collections.singletonList(new Turn("Thanks for your help!",System.currentTimeMillis(),false)),(choices,problem)->{output.set(choices);error.set(problem);measuredPss.set(Debug.getPss());done.countDown();}));
        check(done.await(45,TimeUnit.SECONDS),"Local model completes on phone");
        check(error.get().isEmpty(),"Bundled model works offline");check(!output.get().isEmpty(),"Actual model returns suggestions");
        Bundle measurement=new Bundle();measurement.putString("stream","MODEL: "+(SystemClock.elapsedRealtime()-before)+" ms; process PSS at result "+measuredPss.get()+" KB; suggestions "+output.get()+"\n");sendStatus(0,measurement);
        for(String sample:new String[]{"Thanks for your help!","Good morning!","See you later!","How are you?"}){
            CountDownLatch sampleDone=new CountDownLatch(1);AtomicReference<List<String>> suggestions=new AtomicReference<>();AtomicReference<String> failure=new AtomicReference<>();
            new LocalReplies().generate(Collections.singletonList(new Turn(sample,System.currentTimeMillis(),false)),(choices,problem)->{suggestions.set(choices);failure.set(problem);sampleDone.countDown();});
            check(sampleDone.await(30,TimeUnit.SECONDS) && failure.get().isEmpty(),"Offline model completes example: "+sample);
            List<String> formatted=new ArrayList<>();for(String choice:suggestions.get())if(ReplyPolicy.suitableSuggestion(sample,choice))formatted.add(ReplyPolicy.smartFormat(choice));
            Bundle example=new Bundle();example.putString("stream","MODEL EXAMPLE: "+sample+" => "+formatted+"\n");sendStatus(0,example);
        }
    }
}
