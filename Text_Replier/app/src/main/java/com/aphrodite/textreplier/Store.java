package com.aphrodite.textreplier;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Bounded private context, rules, and duplicate guards. */
public final class Store {
    final SharedPreferences prefs;
    public Store(Context context) {
        prefs = context.getSharedPreferences("replier", Context.MODE_PRIVATE);
        if (!prefs.contains("rules")) {
            saveRules(Collections.emptyList());
        }
        if(prefs.getInt("schema",0)<4) {
            saveRules(rules());
            SharedPreferences.Editor edit=prefs.edit().putInt("schema",4);
            for(String key:prefs.getAll().keySet())if(key.startsWith("guard_") || key.startsWith("examples_"))edit.remove(key);
            edit.commit();
        }
    }
    public boolean enabled() { return prefs.getBoolean("enabled", true); }
    public boolean preview() { return prefs.getBoolean("preview", true); }
    public long armedAt() { return prefs.getLong("armedAt", Long.MAX_VALUE); }
    public long revision(){return prefs.getLong("revision",0L);}
    public void setting(String key, boolean value) {
        prefs.edit().putBoolean(key, value).putLong("armedAt", System.currentTimeMillis()).putLong("revision",revision()+1).commit();
    }
    public List<Rule> rules() {
        List<Rule> result = new ArrayList<>();
        JSONArray data = array("rules");
        for (int i=0;i<data.length();i++) {
            JSONObject o = data.optJSONObject(i); if(o==null) continue;
            Rule r = new Rule();
            r.id=o.optString("id",r.id); r.name=o.optString("name", "Contact");
            r.phone=o.optString("phone"); r.conversation=o.optString("conversation");
            r.reply=o.optString("reply", "Love you too"); r.phrases=o.optString("phrases");
            r.enabled=o.optBoolean("enabled",false); r.loveVariants=o.optBoolean("loveVariants",true);
            r.startMinute=o.optInt("start",0); r.endMinute=o.optInt("end",0);
            r.smart=o.optBoolean("smart",true);r.disclose=o.optBoolean("disclose",true);
            r.learn=o.optBoolean("learn",true);r.genericFallback=o.optBoolean("genericFallback",true);
            r.tone=o.optString("tone","Plain");
            if(o.has("responses")) {
                r.responses=new ArrayList<>();JSONArray rows=o.optJSONArray("responses");
                if(rows!=null)for(int j=0;j<rows.length();j++){JSONObject row=rows.optJSONObject(j);if(row!=null)r.responses.add(new Rule.Response(row.optString("incoming"),row.optString("outgoing"),row.optInt("threshold",85)));}
            } else {
                r.responses=new ArrayList<>(RuleEngine.responses(r));
                String incoming="";
                for(String line:examples(r.id).split("\\r?\\n")){
                    if(line.startsWith("Them: "))incoming=line.substring(6).trim();
                    else if(line.startsWith("Me: ") && !incoming.isEmpty()){r.responses.add(0,new Rule.Response(incoming,line.substring(4).trim(),100));incoming="";}
                }
            }
            result.add(r);
        }
        return result;
    }
    public void saveRules(List<Rule> rules) {
        JSONArray data = new JSONArray();
        try {
            for(Rule r:rules) {
                JSONArray rows=new JSONArray();for(Rule.Response row:RuleEngine.responses(r))rows.put(new JSONObject().put("incoming",row.incoming).put("outgoing",row.outgoing).put("threshold",row.threshold));
                data.put(new JSONObject().put("id",r.id).put("name",r.name)
                .put("phone",r.phone).put("conversation",r.conversation).put("enabled",r.enabled)
                .put("start",r.startMinute).put("end",r.endMinute).put("smart",r.smart).put("learn",r.learn).put("genericFallback",r.genericFallback).put("disclose",r.disclose).put("tone",r.tone).put("responses",rows));
            }
            prefs.edit().putString("rules",data.toString()).putLong("armedAt",System.currentTimeMillis()).putLong("revision",revision()+1).commit();
        } catch(Exception e) { throw new IllegalStateException("Could not save rules",e); }
    }
    JSONArray array(String key) {
        try { return new JSONArray(prefs.getString(key,"[]")); } catch(Exception e) { return new JSONArray(); }
    }
    public JSONArray conversations() { return array("conversations"); }
    public void observe(String name, String identity) {
        if(name.isEmpty() || identity.isEmpty()) return;
        JSONArray old=conversations(), next=new JSONArray();
        try {
            next.put(new JSONObject().put("name",name).put("identity",identity).put("seen",System.currentTimeMillis()));
            for(int i=0;i<old.length() && next.length()<20;i++) {
                JSONObject o=old.optJSONObject(i);
                if(o!=null && !identity.equals(o.optString("identity"))) next.put(o);
            }
            prefs.edit().putString("conversations",next.toString()).commit();
        } catch(Exception ignored) {}
    }
    public void log(String message) {
        JSONArray old=array("log"), next=new JSONArray();
        try {
            next.put(new JSONObject().put("time",System.currentTimeMillis()).put("text",message));
            for(int i=0;i<old.length() && next.length()<40;i++) next.put(old.get(i));
            prefs.edit().putString("log",next.toString()).commit();
        } catch(Exception ignored) {}
    }
    public void logOnce(String fingerprint,String message){
        String key=hash(fingerprint+"|"+message);JSONArray old=array("diagnostics");
        for(int i=0;i<old.length();i++)if(key.equals(old.optString(i)))return;
        JSONArray next=new JSONArray().put(key);for(int i=0;i<old.length() && next.length()<64;i++)next.put(old.optString(i));
        prefs.edit().putString("diagnostics",next.toString()).commit();log(message);
    }
    public void clearHistory() { prefs.edit().remove("log").remove("conversations").remove("diagnostics").commit(); }
    public static String hash(String value) {
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            char[] out=new char[bytes.length*2];String digits="0123456789abcdef";
            for(int i=0;i<bytes.length;i++){int b=bytes[i]&255;out[2*i]=digits.charAt(b>>>4);out[2*i+1]=digits.charAt(b&15);}
            return new String(out);
        } catch(Exception e) { throw new IllegalStateException(e); }
    }
    public boolean seen(String fingerprint) {
        JSONArray items=array("seen");
        for(int i=0;i<items.length();i++) if(fingerprint.equals(items.optString(i))) return true;
        return false;
    }
    public boolean markSeen(String fingerprint) {
        return markSeen("",fingerprint);
    }
    public boolean handled(String identity,String fingerprint){return !identity.isEmpty() && fingerprint.equals(prefs.getString("handled_"+hash(identity),""));}
    public boolean markSeen(String identity,String fingerprint) {
        JSONArray next=new JSONArray().put(fingerprint), old=array("seen");
        for(int i=0;i<old.length() && next.length()<256;i++) next.put(old.optString(i));
        SharedPreferences.Editor edit=prefs.edit().putString("seen",next.toString());
        if(!identity.isEmpty())edit.putString("handled_"+hash(identity),fingerprint);
        return edit.commit();
    }
    public List<Turn> history(String identity) {
        List<Turn> result=new ArrayList<>();JSONArray items=array("context_"+hash(identity));
        for(int i=0;i<items.length();i++){JSONObject o=items.optJSONObject(i);if(o!=null)result.add(new Turn(o.optString("text"),o.optLong("time"),o.optBoolean("local")));}
        return result;
    }
    public void addTurns(String identity,List<Turn> turns) {
        if(identity.isEmpty())return;
        List<Turn> items=history(identity);
        for(Turn t:turns) {
            if(t.text==null || t.text.trim().isEmpty())continue;
            boolean duplicate=false;
            for(Turn old:items)if(old.local==t.local && old.text.equals(t.text) && (old.time==t.time || t.local && Math.abs(old.time-t.time)<15000))duplicate=true;
            if(!duplicate)items.add(new Turn(t.text.substring(0,Math.min(2000,t.text.length())),t.time,t.local));
        }
        Collections.sort(items,Comparator.comparingLong(t->t.time));
        JSONArray data=new JSONArray();
        try {
            for(int i=Math.max(0,items.size()-20);i<items.size();i++){Turn t=items.get(i);data.put(new JSONObject().put("text",t.text).put("time",t.time).put("local",t.local));}
            prefs.edit().putString("context_"+hash(identity),data.toString()).commit();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    public void clearContext(String identity){prefs.edit().remove("context_"+hash(identity)).commit();}
    public List<PersonalReplies.Example> personal(String identity){
        List<PersonalReplies.Example> result=new ArrayList<>();if(identity.isEmpty())return result;
        JSONArray rows=array("personal_"+hash(identity));
        for(int i=0;i<rows.length();i++){JSONObject o=rows.optJSONObject(i);if(o!=null)result.add(new PersonalReplies.Example(o.optString("incoming"),o.optString("outgoing"),o.optInt("count",1),o.optLong("last"),o.optBoolean("approved")));}
        return result;
    }
    public void savePersonal(String identity,List<PersonalReplies.Example> rows){
        if(identity.isEmpty())return;
        rows.sort((a,b)->Long.compare(b.last,a.last));JSONArray data=new JSONArray();
        try{for(int i=0;i<rows.size() && i<60;i++){PersonalReplies.Example e=rows.get(i);data.put(new JSONObject().put("incoming",e.incoming).put("outgoing",e.outgoing).put("count",e.count).put("last",e.last).put("approved",e.approved));}
            prefs.edit().putString("personal_"+hash(identity),data.toString()).commit();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    public void teach(String identity,String incoming,String outgoing){
        List<PersonalReplies.Example> rows=personal(identity);boolean found=false;
        for(PersonalReplies.Example e:rows)if(RuleEngine.normalize(e.incoming).equals(RuleEngine.normalize(incoming)) && RuleEngine.normalize(e.outgoing).equals(RuleEngine.normalize(outgoing))){e.approved=true;e.last=System.currentTimeMillis();found=true;break;}
        if(!found)rows.add(new PersonalReplies.Example(incoming,outgoing,1,System.currentTimeMillis(),true));
        savePersonal(identity,rows);prefs.edit().putLong("revision",revision()+1).commit();
    }
    public void clearPersonal(String identity){prefs.edit().remove("personal_"+hash(identity)).putLong("revision",revision()+1).commit();}
    public void automatic(String identity,String outgoing){
        JSONArray old=array("automatic"),next=new JSONArray().put(hash(identity+"|"+RuleEngine.normalize(ReplyPolicy.unwrap(outgoing))));
        for(int i=0;i<old.length() && next.length()<128;i++)next.put(old.optString(i));prefs.edit().putString("automatic",next.toString()).commit();
    }
    private boolean automaticReply(Rule rule,String outgoing){
        if(ReplyPolicy.skipIncoming(outgoing))return true;
        String normalized=RuleEngine.normalize(outgoing),key=hash(rule.conversation+"|"+normalized);JSONArray sent=array("automatic");
        for(int i=0;i<sent.length();i++)if(key.equals(sent.optString(i)))return true;
        for(Rule.Response row:RuleEngine.responses(rule))if(normalized.equals(RuleEngine.normalize(row.outgoing)))return true;
        return false;
    }
    public void learn(Rule rule,List<Turn> history){
        if(!rule.smart || !rule.learn || rule.conversation.isEmpty())return;
        List<PersonalReplies.Example> rows=personal(rule.conversation);JSONArray seen=array("learned_"+hash(rule.conversation));boolean changed=false;
        long now=System.currentTimeMillis();
        for(int i=1;i<history.size();i++){
            Turn incoming=history.get(i-1),outgoing=history.get(i);
            if(incoming.local || !outgoing.local || i>1 && !history.get(i-2).local || i+1<history.size() && history.get(i+1).local)continue;
            if(incoming.text.length()>500 || outgoing.text.length()>300 || incoming.text.trim().isEmpty() || outgoing.time<incoming.time || outgoing.time-incoming.time>30*60*1000 || now-outgoing.time>180L*24*60*60*1000 || outgoing.time>now+10000)continue;
            if(ReplyPolicy.skipIncoming(incoming.text) || automaticReply(rule,outgoing.text) || !PersonalReplies.reusable(incoming.text,outgoing.text))continue;
            String stamp=hash(rule.conversation+"|"+incoming.time+"|"+outgoing.time+"|"+incoming.text+"|"+outgoing.text);boolean duplicate=false;
            for(int j=0;j<seen.length();j++)if(stamp.equals(seen.optString(j)))duplicate=true;if(duplicate)continue;
            seen.put(stamp);boolean found=false;
            for(PersonalReplies.Example e:rows)if(RuleEngine.normalize(e.incoming).equals(RuleEngine.normalize(incoming.text)) && RuleEngine.normalize(e.outgoing).equals(RuleEngine.normalize(outgoing.text))){if(outgoing.time>e.last){e.count=Math.min(10000,e.count+1);e.last=outgoing.time;}found=true;break;}
            if(!found)rows.add(new PersonalReplies.Example(incoming.text,outgoing.text,1,outgoing.time,false));changed=true;
        }
        if(changed){savePersonal(rule.conversation,rows);JSONArray recent=new JSONArray();for(int i=Math.max(0,seen.length()-256);i<seen.length();i++)recent.put(seen.optString(i));prefs.edit().putString("learned_"+hash(rule.conversation),recent.toString()).commit();}
    }
    public String latest(String identity){return prefs.getString("latest_"+hash(identity),"");}
    public void observeLatest(String identity,String fingerprint,long time){
        String key=hash(identity);
        if(time>=prefs.getLong("observed_"+key,0))prefs.edit().putLong("observed_"+key,time).putString("latest_"+key,fingerprint).commit();
    }
    private String examples(String ruleId){return prefs.getString("examples_"+ruleId,"");}
}
