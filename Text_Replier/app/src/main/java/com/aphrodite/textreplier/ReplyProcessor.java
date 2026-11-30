package com.aphrodite.textreplier;

import android.content.Context;
import android.content.Intent;
import android.app.RemoteInput;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;

public final class ReplyProcessor {
    interface Generated {void complete(List<String> suggestions,String error);}
    interface Generator {void generate(List<Turn> history,Generated callback);}
    private final Context context;
    private final Store store;
    private final Generator generator;
    public ReplyProcessor(Context context){this(context,new LocalReplies());}
    ReplyProcessor(Context context,Generator generator){this.context=context;store=new Store(context);this.generator=generator;}
    public void process(StatusBarNotification sbn,boolean observeOnly){
        try{processIncoming(NotificationReader.read(sbn),observeOnly);}
        catch(RuntimeException e){store.log("Skipped an unreadable notification");}
    }
    void processIncoming(NotificationReader.Incoming in,boolean observeOnly){
        if(in==null)return;
        store.observe(in.name,in.identity);
        for(Rule rule:store.rules()){
            boolean linked=!rule.conversation.isEmpty() && rule.conversation.equals(in.identity);
            boolean previewName=rule.conversation.isEmpty() && RuleEngine.sameName(rule.name,in.name);
            if(!linked && !previewName)continue;
            if(linked){
                store.learn(rule,in.history);
                if(rule.smart)store.addTurns(in.identity,in.history.isEmpty()?Collections.singletonList(new Turn(in.text,in.time,in.outgoing)):in.history);
                store.observeLatest(in.identity,in.fingerprint,in.time);
            }
            if(observeOnly || in.outgoing || !store.enabled() || store.seen(in.fingerprint) || store.handled(in.identity,in.fingerprint))return;
            long now=System.currentTimeMillis(),armed=store.armedAt(),revision=store.revision();
            if(!RuleEngine.fresh(in.time,now,armed) || !rule.enabled || !inWindow(rule,now) || ReplyPolicy.skipIncoming(in.text))return;
            if(!linked && !store.preview()){store.logOnce(in.fingerprint,rule.name+": link this Messages conversation before sending");return;}
            if(linked && !in.fingerprint.equals(store.latest(in.identity)))return;
            // Messages can post text before it attaches a Reply action. An updated notification can qualify later.
            if(in.action==null || in.input==null){store.logOnce(in.fingerprint,rule.name+": waiting for a usable notification Reply action");return;}
            if(!store.markSeen(in.identity,in.fingerprint)){store.log("Skipped: could not save duplicate guard");return;}
            RuleEngine.Match match=RuleEngine.select(rule,in.text);
            if(match.ambiguous){store.log(rule.name+": tied reply rules; nothing sent");return;}
            if(match.matched()){finish(rule,in,match.response.outgoing,revision,"Saved rule");return;}
            if(!rule.smart){store.log(rule.name+": no saved response matched"+(match.response==null?"":" (closest "+match.score+"/100; needs "+match.response.threshold+")")+"; smart replies are off");return;}
            PersonalReplies.Choice personal=PersonalReplies.choose(store.personal(rule.conversation),in.text,now);
            if(personal.conflict){store.log(rule.name+": "+personal.reason+"; nothing sent");return;}
            if(personal.matched()){finish(rule,in,personal.example.outgoing,revision,personal.reason+" ["+personal.example.incoming+"]");return;}
            if(!rule.genericFallback){store.log(rule.name+": "+personal.reason+"; generic fallback is off");return;}
            List<Turn> history=linked?store.history(in.identity):Collections.singletonList(new Turn(in.text,in.time,false));
            java.util.concurrent.atomic.AtomicBoolean completed=new java.util.concurrent.atomic.AtomicBoolean();
            generator.generate(history,(choices,error)->{
                if(!completed.compareAndSet(false,true))return;
                for(String choice:choices)if(ReplyPolicy.suitableSuggestion(in.text,choice)){
                    finish(rule,in,ReplyPolicy.tone(choice,rule.tone),revision,"Generic local model");return;
                }
                store.log(rule.name+": "+(error.isEmpty()?"no suitable local reply":error));
            });
            return;
        }
    }
    private boolean inWindow(Rule rule,long now){ZonedDateTime t=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault());return RuleEngine.inWindow(rule,t.getHour()*60+t.getMinute());}
    private void finish(Rule original,NotificationReader.Incoming in,String body,long revision,String source){
        long now=System.currentTimeMillis();
        if(!store.enabled() || store.revision()!=revision || !RuleEngine.fresh(in.time,now,store.armedAt()))return;
        Rule rule=null;
        for(Rule candidate:store.rules())if(candidate.id.equals(original.id)){rule=candidate;break;}
        if(rule==null || !rule.enabled || !inWindow(rule,now))return;
        boolean linked=!rule.conversation.isEmpty() && rule.conversation.equals(in.identity);
        if(!linked && !store.preview())return;
        if(linked && !in.fingerprint.equals(store.latest(in.identity)))return;
        if(body==null || body.trim().isEmpty() || body.length()>500)return;
        String outgoing="Saved rule".equals(source)?ReplyPolicy.format(rule,body):ReplyPolicy.smartFormat(body);
        if(store.preview()){store.log("TEST · "+rule.name+" → "+outgoing+" (not sent; "+source+")");return;}
        Bundle results=new Bundle();results.putCharSequence(in.input.getResultKey(),outgoing);
        Intent intent=new Intent();RemoteInput.addResultsToIntent(new RemoteInput[]{in.input},intent,results);
        RemoteInput.setResultsSource(intent,RemoteInput.SOURCE_FREE_FORM_INPUT);
        try{
            store.automatic(in.identity,outgoing);
            in.action.actionIntent.send(context,0,intent);
            if(rule.smart)store.addTurns(in.identity,Collections.singletonList(new Turn(outgoing,now,true)));
            store.log("REPLY · "+rule.name+" → "+outgoing+" (handed to Messages; "+source+")");
        }catch(Exception e){store.log(rule.name+": reply action failed; this message will not be retried");}
    }
}
