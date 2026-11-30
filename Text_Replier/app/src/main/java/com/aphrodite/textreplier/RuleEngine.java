package com.aphrodite.textreplier;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

public final class RuleEngine {
    private RuleEngine() {}
    private static final Pattern LOVE = Pattern.compile(
        "(?:(?:good morning|morning|hey|hi) )?(?:i )?(?:love|luv) (?:you|u|ya)" +
        "(?: (?:so much|very much|lots))?(?: (?:man|buddy|bud|bubba|son|kiddo|bro|dude|babe|baby|honey|darling|dad|mom))?" +
        "(?: have a (?:good|great|wonderful) day)?");

    public static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replace('’','\'').replace('‘','\'')
            .replaceAll("[❤️♥💕💙💚💛💜🤍🧡🩷😍🥰😘]", " ")
            .replaceAll("[!.,;:]+", " ").replaceAll("\\s+", " ").trim();
    }

    public static boolean matches(Rule rule, String text) {
        if(rule.responses!=null)return select(rule,text).matched();
        String normalized = normalize(text);
        if (normalized.isEmpty()) return false;
        if (rule.loveVariants) return LOVE.matcher(normalized).matches();
        for (String phrase : rule.phrases.split("\\r?\\n")) {
            String candidate = normalize(phrase);
            if (!candidate.isEmpty() && normalized.equals(candidate)) return true;
        }
        return false;
    }

    public static List<Rule.Response> responses(Rule rule) {
        if(rule.responses!=null)return rule.responses;
        List<Rule.Response> rows=new ArrayList<>();
        if(rule.loveVariants)rows.add(new Rule.Response("love you",rule.reply,85));
        else for(String p:rule.phrases.split("\\r?\\n"))if(!p.trim().isEmpty())rows.add(new Rule.Response(p.trim(),rule.reply,100));
        return rows;
    }
    public static final class Match {
        public Rule.Response response;
        public int score;
        public boolean ambiguous;
        public boolean matched(){return response!=null && !response.outgoing.trim().isEmpty() && score>=response.threshold && !ambiguous;}
    }
    public static Match select(Rule rule,String incoming) {
        Match nearest=new Match(), accepted=new Match();
        for(Rule.Response row:responses(rule)) {
            int score=similarity(row.incoming,incoming);
            if(nearest.response==null || score>nearest.score){nearest.response=row;nearest.score=score;}
            if(score<row.threshold || row.outgoing.trim().isEmpty())continue;
            if(accepted.response==null || score>accepted.score){accepted.response=row;accepted.score=score;accepted.ambiguous=false;}
            else if(score==accepted.score && !row.outgoing.equals(accepted.response.outgoing))accepted.ambiguous=true;
        }
        return accepted.response==null?nearest:accepted;
    }
    /** Small deterministic wording matcher. Scores are similarity, not confidence probabilities. */
    public static int similarity(String example,String incoming) {
        String a=normalize(example),b=normalize(incoming);
        if(a.isEmpty() || b.isEmpty() || a.length()>500 || b.length()>2000)return 0;
        if(a.equals(b))return 100;
        if(a.contains("?")!=b.contains("?") || !modifiers(a).equals(modifiers(b)) || !facts(a).equals(facts(b)))return 0;
        a=canonical(a);b=canonical(b);
        if(a.equals(b))return 97;
        // An affectionate statement with a new clause needs a human response.
        if(a.equals("love you") || b.equals("love you"))return 0;
        String[] left=a.split(" "),right=b.split(" ");
        if(Math.min(left.length,right.length)*1.0/Math.max(left.length,right.length)<0.75)return 0;
        boolean[] used=new boolean[right.length];double overlap=0;
        for(String token:left){
            double best=0;int at=-1;
            for(int j=0;j<right.length;j++)if(!used[j]){
                double score=token.equals(right[j])?1:token.length()>=4 && right[j].length()>=4?1-distance(token,right[j])*1.0/Math.max(token.length(),right[j].length()):0;
                if(score>=0.75 && score>best){best=score;at=j;}
            }
            if(at>=0){used[at]=true;overlap+=best;}
        }
        double tokenScore=2*overlap/(left.length+right.length);
        double orderScore=1-distance(a,b)*1.0/Math.max(a.length(),b.length());
        return Math.min(96,(int)Math.round(100*(0.65*tokenScore+0.35*orderScore)));
    }
    private static String canonical(String s) {
        s=s.replaceAll("\\b(?:luv)\\b","love").replaceAll("\\b(?:u|ya)\\b","you")
            .replaceAll("\\b(?:thank you very much|thanks a lot|thank you|thankyou|thx|thnx|ty)\\b","thanks");
        if(LOVE.matcher(s).matches())return "love you";
        s=s.replaceAll("^(?:hey|hi|hello) (?=.+)","")
            .replaceAll(" (?:man|buddy|bud|bubba|bro|dude|babe|honey|dad|mom)$","");
        if(s.matches("hi|hello|hey"))return "hello";
        if(s.matches("(?:i )?(?:made it|got|arrived) home(?: safely)?"))return "arrived home";
        return s;
    }
    private static Set<String> modifiers(String s) {
        Set<String> result=new HashSet<>();
        String expanded=s.replace('’','\'').replaceAll("n't\\b"," not");
        for(String t:expanded.split("[^a-z]+"))
            if(t.matches("no|not|never|cannot|can't|but|however|unless|used|urgent|urgently|emergency|help|too|also"))result.add(t);
        if(s.contains("💔"))result.add("broken-heart");
        return result;
    }
    private static List<String> facts(String s){
        List<String> result=new ArrayList<>();
        java.util.regex.Matcher m=Pattern.compile("\\d+|\\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|today|tomorrow|yesterday|am|pm)\\b").matcher(s);
        while(m.find())result.add(m.group());return result;
    }
    private static int distance(String a,String b) {
        int[] older=new int[b.length()+1],prev=new int[b.length()+1],next=new int[b.length()+1];for(int j=0;j<prev.length;j++)prev[j]=j;
        for(int i=1;i<=a.length();i++){next[0]=i;for(int j=1;j<=b.length();j++){
            next[j]=Math.min(Math.min(next[j-1]+1,prev[j]+1),prev[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));
            if(i>1 && j>1 && a.charAt(i-1)==b.charAt(j-2) && a.charAt(i-2)==b.charAt(j-1))next[j]=Math.min(next[j],older[j-2]+1);
        }int[] temp=older;older=prev;prev=next;next=temp;}
        return prev[b.length()];
    }

    public static boolean inWindow(Rule rule, int minute) {
        if (rule.startMinute == rule.endMinute) return true;
        if (rule.startMinute < rule.endMinute)
            return minute >= rule.startMinute && minute < rule.endMinute;
        return minute >= rule.startMinute || minute < rule.endMinute;
    }

    public static String evaluate(Rule rule, String text, int minute) {
        if (!rule.enabled) return "This contact is paused";
        if (!inWindow(rule, minute)) return "Outside this contact's hours";
        if (!matches(rule, text)) return "No phrase match";
        return "MATCH";
    }

    /** Full sender names only; name matching is for previews, never live sends. */
    public static boolean sameName(String a, String b) {
        return a != null && b != null && !a.trim().isEmpty() && a.trim().equalsIgnoreCase(b.trim());
    }

    public static boolean fresh(long messageTime, long now, long armedAt) {
        return messageTime > armedAt && messageTime <= now + 10_000L && now - messageTime <= 300_000L;
    }
}
