package com.aphrodite.textreplier;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Plain native controls. No WebView or UI framework. */
public final class MainActivity extends Activity {
    private static final int INK=Color.rgb(24,24,24), GREEN=Color.rgb(48,48,48), MUTED=Color.rgb(90,90,90);
    private static final int PAPER=Color.WHITE, LINE=Color.rgb(220,220,220);
    private Store store;
    private LinearLayout page;
    private String tab="Contacts";
    private boolean editing=false;
    private LinearLayout screen;
    private Rule draft;
    private String section="Responses";
    private final android.os.Handler ui=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean resumed;
    private final Runnable refreshHome=()->{if(resumed && !editing)home();};
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener changes=(prefs,key)->{
        if(!editing && ("Activity".equals(tab) && "log".equals(key) || "listener_state".equals(key))){ui.removeCallbacks(refreshHome);ui.post(refreshHome);}
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);store=new Store(this);
        // Remove the obsolete recorder notification channel when upgrading the messaging app.
        getSystemService(NotificationManager.class).deleteNotificationChannel("calls");
    }
    @Override public void onResume() { super.onResume();resumed=true;store.prefs.registerOnSharedPreferenceChangeListener(changes); if(store!=null && !editing) home(); }

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));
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
        c.setPadding(dp(14),dp(12),dp(14),dp(12)); c.setBackground(shape(Color.WHITE,8));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(14);
        parent.addView(c,lp); return c;
    }
    private Button button(String label,boolean primary,Runnable action) {
        Button b=new Button(this); b.setText(label); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(primary?Color.WHITE:GREEN); b.setBackground(shape(primary?GREEN:Color.WHITE,6));
        b.setMinHeight(dp(48)); b.setElevation(0);b.setStateListAnimator(null);b.setPadding(dp(12),dp(8),dp(12),dp(8));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=dp(8); b.setLayoutParams(lp);
        if(action!=null)b.setOnClickListener(v->action.run()); return b;
    }
    private void base(String title,boolean navigation) {
        LinearLayout root=new LinearLayout(this); screen=root; root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(PAPER);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom()); return insets;
        });
        TextView brand=text(title,18,INK,true); brand.setPadding(dp(22),dp(18),dp(22),dp(14)); root.addView(brand);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true);
        page=new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(22),dp(6),dp(22),dp(24));
        scroll.addView(page); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(navigation) {
            LinearLayout nav=new LinearLayout(this); nav.setPadding(dp(12),dp(6),dp(12),dp(8));
            for(String label:new String[]{"Contacts","Activity","Settings"}) {
                TextView item=text(label,14,label.equals(tab)?GREEN:MUTED,label.equals(tab));
                item.setContentDescription(label);item.setSelected(label.equals(tab));item.setBackgroundColor(label.equals(tab)?Color.rgb(238,238,238):Color.WHITE);item.setGravity(Gravity.CENTER); item.setMinHeight(dp(48));
                item.setOnClickListener(v->{tab=label;home();}); nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));
            }
            root.addView(nav);
        }
        setContentView(root); root.requestApplyInsets();
    }
    private boolean access() {
        return getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(this,ReplyListener.class));
    }
    private void home() {
        ui.removeCallbacksAndMessages(null);editing=false;draft=null;
        base("Text Replier",true);
        if(tab.equals("Settings")){setup();return;}
        if(tab.equals("Activity")){activity();return;}
        LinearLayout state=card(page);
        String mode=!store.enabled()?"Paused":store.preview()?"Preview only":"Sending automatically";
        state.addView(text(mode,22,INK,true));
        state.addView(text(!store.enabled()?"All automatic replies are paused.":store.preview()?"Replies appear in Activity. No texts are sent.":"New matching messages from enabled contacts receive a reply.",14,MUTED,false));
        state.addView(button("Change mode",false,this::chooseMode));
        if(!access() || !ReplyListener.connected){
            state.addView(text(!access()?"Setup needed: notification access":"Waiting for Android to connect notifications",14,INK,true));
            state.addView(button("Connect Messages",false,()->{tab="Settings";home();}));
        }else state.addView(text("Messages connected · runs on this phone",13,MUTED,false));
        page.addView(button("Add contact",true,this::addContact));gap(page,16);
        page.addView(text("Your contacts",18,INK,true));
        List<Rule> rules=store.rules();
        if(rules.isEmpty())page.addView(text("Choose a contact, add an incoming message and your response, then try it in Preview.",15,MUTED,false));
        for(Rule r:rules){
            LinearLayout c=card(page);
            Switch toggle=new Switch(this);toggle.setText(r.name);toggle.setTextSize(20);toggle.setTextColor(INK);toggle.setTypeface(null,Typeface.BOLD);toggle.setMinHeight(dp(48));toggle.setChecked(r.enabled);
            toggle.setContentDescription("Enable replies for "+r.name);
            toggle.setOnCheckedChangeListener((v,on)->{r.enabled=on;store.saveRules(rules);});c.addView(toggle);
            int count=RuleEngine.responses(r).size();
            c.addView(text(count+" saved "+(count==1?"response":"responses")+(r.smart?" · Smart replies on":" · Saved responses only"),14,MUTED,false));
            c.addView(text(r.conversation.isEmpty()?"Action needed: link their conversation":hours(r)+" · Conversation linked",13,INK,false));
            LinearLayout actions=new LinearLayout(this);c.addView(actions);
            rowButton(actions,"Open contact",()->{section="Responses";edit(r);});
            rowButton(actions,"Preview",()->testReply(r));
        }
    }
    private void rowButton(LinearLayout row,String label,Runnable action){
        Button b=button(label,false,action);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.topMargin=dp(8);lp.rightMargin=dp(4);row.addView(b,lp);
    }
    private void chooseMode(){
        int selected=!store.enabled()?0:store.preview()?1:2;
        new AlertDialog.Builder(this).setTitle("Reply mode")
            .setSingleChoiceItems(new String[]{"Paused - do not process replies","Preview only - log, do not send","Send automatically"},selected,(dialog,index)->{
                if(index==2){
                    boolean linked=false;for(Rule r:store.rules())if(r.enabled&&!r.conversation.isEmpty())linked=true;
                    if(!access()||!linked){dialog.dismiss();toast("Connect notifications and link an enabled contact first.");return;}
                }
                store.setting("preview",index!=2);store.setting("enabled",index!=0);dialog.dismiss();home();
            }).setNegativeButton("Cancel",null).show();
    }
    private String hours(Rule r) { return r.startMinute==r.endMinute?"Any time":time(r.startMinute)+"–"+time(r.endMinute); }
    private String time(int minute) {return String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60);}
    private EditText field(LinearLayout parent,String label,String value,String hint,boolean multiline) {
        parent.addView(text(label,13,MUTED,true));
        EditText e=new EditText(this); e.setText(value); e.setHint(hint); e.setTextSize(16); e.setTextColor(INK);
        e.setPadding(dp(12),dp(12),dp(12),dp(12)); e.setBackground(shape(PAPER,10));
        e.setSingleLine(!multiline); e.setMinHeight(dp(48));
        if(multiline) {e.setMinLines(3);e.setGravity(Gravity.TOP);}
        parent.addView(e,new LinearLayout.LayoutParams(-1,-2)); gap(parent,10); return e;
    }
    private void addContact() {
        new AlertDialog.Builder(this).setTitle("Choose who gets replies")
            .setItems(new String[]{"Recent Messages conversation (links immediately)","Phone contacts","Enter a name"},(dialog,index)->{
                Rule r=new Rule();r.name="";r.smart=false;r.responses=new ArrayList<>();section="Responses";
                if(index==0)link((name,identity)->{r.name=name;r.conversation=identity;edit(r);});
                else{edit(r);if(index==1)pickContact();}
            }).setNegativeButton("Cancel",null).show();
    }
    private void pickContact(){
        try{startActivityForResult(new Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI),42);}
        catch(Exception e){toast("Contact picker unavailable. Enter a name instead.");}
    }
    private void edit(Rule r){
        editing=true;draft=r;
        if(r.responses==null)r.responses=new ArrayList<>(RuleEngine.responses(r));
        base(r.name.isEmpty()?"New contact":r.name,false);
        LinearLayout identity=card(page);
        if(r.name.isEmpty()){
            EditText editorName=field(identity,"Contact name",r.name,"Name shown in Messages",false);
            editorName.addTextChangedListener(watcher(()->r.name=editorName.getText().toString().trim()));
        }
        identity.addView(text(r.conversation.isEmpty()?"1. Link their Messages conversation":"Conversation linked",16,INK,true));
        if(r.conversation.isEmpty()){
            identity.addView(text("After they text you, leave the notification visible and select it below. A phone contact alone cannot receive automatic replies.",14,MUTED,false));
            identity.addView(button("Link conversation",true,()->link((name,id)->{r.name=name;r.conversation=id;edit(r);})));
        }
        LinearLayout tabs=new LinearLayout(this);page.addView(tabs);
        for(String label:new String[]{"Responses","Smart replies","Options"}){
            Button b=button(label,label.equals(section),()->{section=label;edit(r);});b.setTextSize(12);b.setSelected(label.equals(section));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.rightMargin=dp(3);tabs.addView(b,lp);
        }
        gap(page,14);
        if(section.equals("Responses"))responsePage(r);
        else if(section.equals("Smart replies"))smartPage(r);
        else optionsPage(r);
        LinearLayout footer=new LinearLayout(this);footer.setPadding(dp(18),dp(6),dp(18),dp(10));
        rowButton(footer,"Cancel",this::discardDraft);
        Button save=button("Save contact",true,()->saveContact(r));LinearLayout.LayoutParams saveLayout=new LinearLayout.LayoutParams(0,-2,2);saveLayout.topMargin=dp(8);footer.addView(save,saveLayout);screen.addView(footer);
    }
    private void responsePage(Rule r){
        page.addView(text("When they say → send",20,INK,true));
        page.addView(text("Your saved responses are checked first. Similar wording can match the same response.",14,MUTED,false));
        page.addView(button("Add response",true,()->editResponse(r,-1)));
        page.addView(button("Preview a message",false,()->testReply(r)));gap(page,12);
        if(r.responses.isEmpty()){
            LinearLayout empty=card(page);empty.addView(text("Start with a simple exchange",16,INK,true));
            empty.addView(text("They say: Thank you\nYou send: You're welcome\nAlso matches: thanks",15,MUTED,false));
            empty.addView(button("Use this example",false,()->{r.responses.add(new Rule.Response("Thank you","You're welcome",85));edit(r);}));
        }
        for(int i=0;i<r.responses.size();i++){
            final int index=i;Rule.Response response=r.responses.get(i);LinearLayout c=card(page);
            c.addView(text("WHEN THEY SAY",11,MUTED,true));c.addView(text(response.incoming,18,INK,true));
            c.addView(text("SEND",11,MUTED,true));c.addView(text(response.outgoing,17,INK,false));
            c.addView(text(response.threshold==100?"Exact wording":"Similar wording · score at least "+response.threshold,13,MUTED,false));
            c.addView(button("Edit response",false,()->editResponse(r,index)));
        }
        page.addView(text(r.smart?"No saved match? Your reply memory is checked next. Manage it in Smart replies.":"No match means no reply. You can enable personal suggestions in Smart replies.",13,MUTED,false));
    }
    private Switch toggle(LinearLayout parent,String title,boolean checked,java.util.function.Consumer<Boolean> changed){
        Switch value=new Switch(this);value.setText(title);value.setTextSize(16);value.setTextColor(INK);value.setMinHeight(dp(52));value.setChecked(checked);parent.addView(value);value.setOnCheckedChangeListener((v,on)->changed.accept(on));return value;
    }
    private void smartPage(Rule r){
        page.addView(text("Replies in your own words",20,INK,true));
        page.addView(text("Saved responses → your reply memory → optional model suggestion. If evidence conflicts, nothing is sent.",14,MUTED,false));
        LinearLayout c=card(page);
        toggle(c,"Use smart replies",r.smart,on->{r.smart=on;edit(r);});
        c.addView(text(r.smart?"Used only when none of your saved responses matches.":"Off. Only saved responses can be sent.",14,MUTED,false));
        if(r.smart){
            toggle(c,"Learn from my manual replies",r.learn,on->r.learn=on);
            c.addView(text("Learns simple exchanges available in notifications. It cannot read the full Messages archive.",13,MUTED,false));
            c.addView(button("Reply memory / teach an example",false,()->personalMemory(r)));
            toggle(c,"Allow generic offline suggestions",r.genericFallback,on->r.genericFallback=on);
            c.addView(text("Switch off to use only your saved responses and reliable personal examples.",13,MUTED,false));
        }
        page.addView(text("Generated replies use Auto response\"Text here\" during testing. Your personal wording stays unchanged.",14,MUTED,false));
        page.addView(button("Preview a message",false,()->testReply(r)));
    }
    private void optionsPage(Rule r){
        LinearLayout c=card(page);c.addView(text("Sending",19,INK,true));
        toggle(c,"Enable replies for this contact",r.enabled,on->r.enabled=on);
        toggle(c,"Label saved responses",r.disclose,on->{r.disclose=on;edit(r);});
        c.addView(text("Example: "+ReplyPolicy.format(r,r.responses.isEmpty()?"Your response":r.responses.get(0).outgoing),14,MUTED,false));
        c.addView(text("Reply hours: "+hours(r)+" · No cooldown",14,MUTED,false));
        c.addView(button("Hours, tone and recent context",false,()->advanced(r)));
        LinearLayout person=card(page);person.addView(text("Contact",19,INK,true));
        person.addView(button("Edit contact name",false,()->{
            LinearLayout form=dialogContent();EditText name=field(form,"Name shown in Messages",r.name,"Contact name",false);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Contact name").setView(form).setPositiveButton("Apply",null).setNegativeButton("Cancel",null).create();
            dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String value=name.getText().toString().trim();if(value.isEmpty()){name.setError("Enter a name");return;}
                if(!RuleEngine.sameName(value,r.name))r.conversation="";r.name=value;dialog.dismiss();edit(r);
            }));dialog.show();
        }));
        person.addView(button("Choose phone contact",false,this::pickContact));
        person.addView(button("Change linked conversation",false,()->link((name,id)->{r.name=name;r.conversation=id;edit(r);})));
        person.addView(button("Remove auto replies for this contact",false,()->new AlertDialog.Builder(this).setTitle("Remove "+r.name+"?")
            .setMessage("Removes this contact's rules and reply memory. Your phone contact and Messages chat stay intact.")
            .setPositiveButton("Remove",(d,w)->{List<Rule> rules=store.rules();rules.removeIf(x->x.id.equals(r.id));store.saveRules(rules);store.clearContext(r.conversation);store.clearPersonal(r.conversation);home();}).setNegativeButton("Cancel",null).show()));
    }
    private void discardDraft(){
        new AlertDialog.Builder(this).setTitle("Discard unsaved contact changes?").setPositiveButton("Discard",(d,w)->home()).setNegativeButton("Keep editing",null).show();
    }
    private android.text.TextWatcher watcher(Runnable action){return new android.text.TextWatcher(){
        public void beforeTextChanged(CharSequence s,int start,int count,int after){}
        public void onTextChanged(CharSequence s,int start,int before,int count){action.run();}
        public void afterTextChanged(android.text.Editable e){}
    };}
    private void saveContact(Rule r){
        if(r.name.isEmpty()){toast("Choose or enter a contact name.");return;}
        if(r.responses.isEmpty() && !r.smart){toast("Add a response or turn on local smart replies.");return;}
        List<Rule> rules=store.rules();
        for(Rule other:rules)if(!other.id.equals(r.id) && (RuleEngine.sameName(r.name,other.name) || !r.conversation.isEmpty() && r.conversation.equals(other.conversation))){toast("This contact already exists. Open it from Contacts.");return;}
        boolean found=false;for(int i=0;i<rules.size();i++)if(rules.get(i).id.equals(r.id)){rules.set(i,r);found=true;}
        if(!found)rules.add(r);store.saveRules(rules);if(!r.smart)store.clearContext(r.conversation);home();
        if(r.conversation.isEmpty())toast("Saved. Link a Messages conversation before replies can send.");
    }
    private LinearLayout dialogContent(){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(20),dp(12),dp(20),dp(12));return c;}
    private ScrollView scrolling(LinearLayout c){ScrollView scroll=new ScrollView(this);scroll.addView(c);return scroll;}
    private boolean validMessage(EditText field,int limit){
        String value=field.getText().toString().trim();
        if(!value.isEmpty() && value.length()<=limit){field.setError(null);return true;}
        field.setError(value.isEmpty()?"Enter a message.":"Use up to "+limit+" characters.");field.requestFocus();return false;
    }
    private AlertDialog editResponse(Rule r,int index){
        Rule.Response row=index<0?new Rule.Response("","",85):r.responses.get(index);
        LinearLayout c=dialogContent();
        EditText incoming=field(c,"When they say something like...",row.incoming,"Thank you",true);
        EditText outgoing=field(c,"Send this response",row.outgoing,"You're welcome",true);
        TextView threshold=text("",14,INK,true);c.addView(threshold);
        SeekBar slider=new SeekBar(this);slider.setMax(30);slider.setProgress(row.threshold-70);slider.setContentDescription("Minimum similarity score, 70 to 100");c.addView(slider);
        Runnable update=()->threshold.setText(slider.getProgress()==30?"100: exact wording":"Minimum similarity: "+(70+slider.getProgress())+" / 100");update.run();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean user){update.run();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        c.addView(text("85 is a useful starting point. Lower scores accept more wording changes. Nicknames and common shorthand are recognized. This is a wording score, not an AI certainty percentage.",13,MUTED,false));
        EditText sample=field(c,"Try an incoming message",row.incoming.isEmpty()?"Thanks":row.incoming,"Incoming text",false);
        TextView score=text("",14,INK,false);c.addView(score);
        c.addView(button("Check similarity",false,()->{
            int value=RuleEngine.similarity(incoming.getText().toString(),sample.getText().toString());
            score.setText(ReplyPolicy.skipIncoming(sample.getText().toString())?"Skipped: reply-loop pattern":value+" / 100 — "+(value>=70+slider.getProgress()?"matches":"does not match"));
        }));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(index<0?"Add response":"Edit response").setView(scrolling(c)).setPositiveButton("Use response",null).setNegativeButton("Cancel",null)
            .setNeutralButton(index<0?"":"Remove",(d,w)->{if(index>=0){r.responses.remove(index);edit(r);}}).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!validMessage(incoming,500) || !validMessage(outgoing,500))return;
            String a=incoming.getText().toString().trim(),b=outgoing.getText().toString().trim();
            for(int i=0;i<r.responses.size();i++)if(i!=index && RuleEngine.normalize(a).equals(RuleEngine.normalize(r.responses.get(i).incoming))){
                incoming.setError("This trigger already has a response. Edit that response instead.");incoming.requestFocus();return;
            }
            if(index<0 && r.responses.size()>=30){toast("Maximum 30 responses per contact.");return;}
            Rule.Response saved=new Rule.Response(a,b,70+slider.getProgress());if(index<0)r.responses.add(saved);else r.responses.set(index,saved);
            dialog.dismiss();edit(r);
        }));dialog.show();return dialog;
    }
    private AlertDialog testReply(Rule r){
        LinearLayout c=dialogContent();EditText sample=field(c,"Message received from "+r.name,"","Type a message",true);
        TextView result=text("Nothing is sent. Uses the settings currently shown for this contact.",14,INK,false);c.addView(result);
        final int[] request={0};
        sample.addTextChangedListener(watcher(()->{request[0]++;result.setText("Tap Preview automatic reply to check this message.");}));
        Button run=button("Preview automatic reply",true,null);c.addView(run);
        run.setOnClickListener(v->{
            if(!validMessage(sample,2000))return;
            String input=sample.getText().toString().trim();final int current=++request[0];
            if(ReplyPolicy.skipIncoming(input)){result.setText("Skipped: automated message or reply-loop pattern.");return;}
            RuleEngine.Match match=RuleEngine.select(r,input);
            if(match.ambiguous){result.setText("Two equally strong rules have different responses. Edit them to remove the conflict. Nothing would be sent.");return;}
            if(match.matched()){result.setText("Saved response matched at "+match.score+"/100 (minimum "+match.response.threshold+").\n\n"+ReplyPolicy.format(r,match.response.outgoing)+"\n\n"+(r.conversation.isEmpty()?"Link this conversation before sending.":!r.enabled?"This contact is paused.":store.preview()?"Preview only is on.":!store.enabled()?"Text Replier is paused.":"Eligible for automatic sending during "+hours(r)+" when a new Messages notification arrives."));return;}
            String reason=match.response==null?"No saved response.":"Closest rule: "+match.score+"/100, below "+match.response.threshold+".";
            if(!r.smart){result.setText(reason+"\nNothing would be sent. Add a response or adjust similarity.");return;}
            PersonalReplies.Choice personal=PersonalReplies.choose(store.personal(r.conversation),input,System.currentTimeMillis());
            if(personal.conflict){result.setText(personal.reason+". Nothing would be sent.");return;}
            if(personal.matched()){result.setText(personal.reason+"\nBased on: "+personal.example.incoming+"\n\n"+ReplyPolicy.smartFormat(personal.example.outgoing)+"\n\nYour original wording is preserved. Nothing is sent from this preview.");return;}
            if(!r.genericFallback){result.setText(personal.reason+". Generic fallback is off. Nothing would be sent.");return;}
            result.setText(reason+"\nChoosing a local smart reply...");
            run.setEnabled(false);run.setText("Checking offline reply...");
            List<Turn> context=store.history(r.conversation);context.add(new Turn(input,System.currentTimeMillis(),false));
            new LocalReplies().generate(context,(choices,error)->{
                run.setEnabled(true);run.setText("Preview automatic reply");
                if(current!=request[0] || isFinishing() || isDestroyed())return;
                List<String> suitable=new ArrayList<>();
                for(String choice:choices)if(ReplyPolicy.suitableSuggestion(input,choice)){
                    String formatted=ReplyPolicy.smartFormat(ReplyPolicy.tone(choice,r.tone));if(!suitable.contains(formatted))suitable.add(formatted);
                }
                if(!suitable.isEmpty()){
                    StringBuilder output=new StringBuilder(reason+"\nSmart fallback would send:\n"+suitable.get(0));
                    if(suitable.size()>1){output.append("\n\nOther model suggestions (not sent):");for(int i=1;i<suitable.size();i++)output.append("\n").append(suitable.get(i));}
                    output.append("\n\nNothing is sent from this preview.");result.setText(output.toString());return;
                }
                result.setText(reason+"\n"+(error.isEmpty()?"No suitable smart reply. Nothing would be sent.":error));
            });
        });AlertDialog preview=new AlertDialog.Builder(this).setTitle("Preview a message").setView(scrolling(c)).setPositiveButton("Close",null).create();
        preview.setOnDismissListener(dialog->request[0]++);preview.show();return preview;
    }
    private void personalMemory(Rule r){
        if(r.conversation.isEmpty()){toast("Link and save this contact's Messages conversation first.");return;}
        LinearLayout c=dialogContent();
        c.addView(text("Memory changes save immediately. Up to 60 exchanges stay on this phone, only for this conversation. Reuse needs a 90+ wording score and either two consistent observations or an example you teach. Conflicting examples and changing facts are skipped. Observed replies need at least 80% agreement. This retrieves your wording; it does not train a language model.",14,MUTED,false));
        List<PersonalReplies.Example> rows=store.personal(r.conversation);
        if(rows.isEmpty())c.addView(text("No personal examples yet. Manual replies exposed in future notifications can be learned; teach an older exchange below to start now.",14,MUTED,false));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Your reply memory").setView(scrolling(c)).setPositiveButton("Close",null).create();
        for(PersonalReplies.Example row:rows){
            LinearLayout entry=card(c);entry.addView(text("Them: "+row.incoming+"\nYou: "+row.outgoing,15,INK,false));
            entry.addView(text(row.approved?"Approved by you":row.count+" observations",13,MUTED,false));
            entry.addView(button("Forget this example",false,()->{rows.remove(row);store.savePersonal(r.conversation,rows);store.prefs.edit().putLong("revision",store.revision()+1).commit();dialog.dismiss();personalMemory(r);}));
        }
        c.addView(button("Teach a past exchange",true,()->{
            LinearLayout form=dialogContent();EditText input=field(form,"What they said","","Thanks for your help",true),reply=field(form,"How you replied","","Anytime, man",true);
            AlertDialog teach=new AlertDialog.Builder(this).setTitle("Teach your wording").setView(scrolling(form)).setPositiveButton("Save example",null).setNegativeButton("Cancel",null).create();
            teach.setOnShowListener(d->teach.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                if(!validMessage(input,500) || !validMessage(reply,300))return;
                String a=input.getText().toString().trim(),b=reply.getText().toString().trim();
                if(!PersonalReplies.reusable(a,b)){toast("That reply includes a commitment, changing fact, or sensitive topic. Use an explicit saved response rule if needed.");return;}
                store.teach(r.conversation,a,b);teach.dismiss();dialog.dismiss();personalMemory(r);
            }));teach.show();
        }));
        c.addView(button("Delete all personal examples",false,()->new AlertDialog.Builder(this).setTitle("Delete personal reply memory?").setMessage("Your saved rules and Messages conversation stay intact. Learning can collect new examples while enabled.").setPositiveButton("Delete",(d,w)->{store.clearPersonal(r.conversation);dialog.dismiss();personalMemory(r);}).setNegativeButton("Cancel",null).show()));
        dialog.show();
    }
    private Button timeButton(String label,int[] minutes,int index){
        Button pick=button(label+time(minutes[index]),false,null);
        pick.setOnClickListener(v->new TimePickerDialog(this,(view,hour,minute)->{
            minutes[index]=hour*60+minute;pick.setText(label+time(minutes[index]));
        },minutes[index]/60,minutes[index]%60,true).show());return pick;
    }
    private AlertDialog advanced(Rule r){
        LinearLayout c=dialogContent();c.addView(text("Tone applies only to generic model fallback. Saved responses and personal examples stay in your own words.",14,MUTED,false));
        Spinner tone=new Spinner(this);tone.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,ReplyPolicy.TONES));for(int i=0;i<ReplyPolicy.TONES.length;i++)if(ReplyPolicy.TONES[i].equals(r.tone))tone.setSelection(i);c.addView(tone);
        c.addView(text("Reply hours: use equal times for any time. Uses the phone's local time.",14,MUTED,false));
        int[] minutes={r.startMinute,r.endMinute};
        c.addView(timeButton("Start: ",minutes,0));c.addView(timeButton("End: ",minutes,1));
        c.addView(button("View recent context",false,()->showContext(r.conversation)));
        c.addView(button("Delete recent context now",false,()->{store.clearContext(r.conversation);toast("Recent context deleted");}));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Hours, tone and context").setView(scrolling(c)).setPositiveButton("Apply",(d,w)->{
            r.startMinute=minutes[0];r.endMinute=minutes[1];r.tone=tone.getSelectedItem().toString();edit(r);
        }).setNegativeButton("Cancel",null).create();dialog.show();return dialog;
    }
    interface LinkChoice {void choose(String name,String identity);}
    private void link(LinkChoice choice) {
        JSONArray data=store.conversations();
        if(data.length()==0) {new AlertDialog.Builder(this).setTitle("Waiting for a conversation")
            .setMessage("Enable notification access in Settings. When a new Google Messages notification arrives, return here to link it. Keep the conversation notifications enabled.")
            .setPositiveButton("OK",null).show();return;}
        String[] labels=new String[data.length()];
        for(int i=0;i<data.length();i++) {JSONObject o=data.optJSONObject(i);labels[i]=o.optString("name")+" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(o.optLong("seen")));}
        new AlertDialog.Builder(this).setTitle("Choose the intended conversation")
            .setItems(labels,(d,index)->{JSONObject o=data.optJSONObject(index);
                new AlertDialog.Builder(this).setTitle("Link "+o.optString("name")+"?")
                    .setMessage("This rule will reply only to this specific conversation. Verify the contact name before linking.")
                    .setPositiveButton("Link",(dialog,w)->choice.choose(o.optString("name"),o.optString("identity")))
                    .setNegativeButton("Cancel",null).show();}).setNegativeButton("Cancel",null).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==42 && result==RESULT_OK && data!=null && data.getData()!=null && draft!=null){
            try(Cursor cursor=getContentResolver().query(data.getData(),new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){
                if(cursor!=null && cursor.moveToFirst()){
                    String name=cursor.getString(0),phone=cursor.getString(1);
                    if(!RuleEngine.sameName(name,draft.name)||!phone.equals(draft.phone))draft.conversation="";
                    draft.name=name;draft.phone=phone;edit(draft);
                }
            }catch(Exception e){toast("Could not read that contact. Enter a name instead.");}
        }
    }
    @Override protected void onPause(){resumed=false;store.prefs.unregisterOnSharedPreferenceChangeListener(changes);ui.removeCallbacksAndMessages(null);super.onPause();}
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);super.onDestroy();}
    private void setup(){
        page.addView(text("Settings",22,INK,true));
        LinearLayout connection=card(page);connection.addView(text("Messages connection",18,INK,true));
        connection.addView(text(access()?(ReplyListener.connected?"Connected and listening":"Access granted; Android is reconnecting"):
            "Allow notification access so Text Replier can use Google Messages' Reply action.",14,MUTED,false));
        connection.addView(button("Notification access",true,()->{
            try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(Exception e){toast("Open Android Settings → Notification access.");}
        }));
        LinearLayout guide=card(page);guide.addView(text("Get started",18,INK,true));
        guide.addView(text("1. Add a contact from a recent Messages notification.\n2. Add what they say and what you want to send.\n3. Preview a message to check the match.\n4. Change mode to Send automatically on Contacts.",15,INK,false));
        guide.addView(button("Open Google Messages",false,()->{Intent i=getPackageManager().getLaunchIntentForPackage(NotificationReader.MESSAGES);if(i!=null)startActivity(i);else toast("Google Messages is not installed.");}));
        LinearLayout reliability=card(page);reliability.addView(text("If replies stop",18,INK,true));
        reliability.addView(text("Keep Messages notifications enabled for each contact. An open or muted chat may not produce a notification with a Reply action. On Samsung, keep Text Replier out of sleeping apps in Battery settings. Delivery is handled by Google Messages.",14,MUTED,false));
        reliability.addView(button("Android app settings",false,()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))));
        LinearLayout privacy=card(page);privacy.addView(text("Local and lightweight",18,INK,true));
        privacy.addView(text("The offline model runs only when needed. No Internet, SMS, microphone, phone-state or full address-book permission.\n\nEach smart contact keeps up to 20 recent messages and 60 personal exchanges. Review or delete these in the contact's Smart replies and Options screens. Full chat history is unavailable. Android backup is disabled.",14,MUTED,false));
        page.addView(text("Text Replier 0.5 · Messaging only",13,MUTED,false));
    }
    private void activity() {
        page.addView(text("Activity",22,INK,true));gap(page,12);
        JSONArray logs=store.array("log");
        if(logs.length()==0)page.addView(text("No reply activity yet.",16,MUTED,false));
        for(int i=0;i<logs.length();i++){JSONObject o=logs.optJSONObject(i);if(o==null)continue;LinearLayout c=card(page);
            c.addView(text(DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(o.optLong("time"))),12,MUTED,false));
            c.addView(text(o.optString("text"),16,INK,false));}
        page.addView(button("Refresh",false,this::home));
        page.addView(button("Clear activity & conversation list",false,()->{store.clearHistory();home();}));
        page.addView(text("Rules and duplicate protection are retained. Delete message context from the contact's editor.",12,MUTED,false));
    }
    private void showContext(String identity){
        StringBuilder content=new StringBuilder();for(Turn t:store.history(identity))content.append(t.local?"Me: ":"Them: ").append(t.text).append("\n\n");
        new AlertDialog.Builder(this).setTitle("Recent context").setMessage(content.length()==0?"No stored messages yet.":content.toString()).setPositiveButton("Close",null).show();
    }
    private void toast(String message) {Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    @Override public void onBackPressed() {if(editing){discardDraft();return;}if(!tab.equals("Contacts")){tab="Contacts";home();return;}super.onBackPressed();}
}
