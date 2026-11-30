package com.aphrodite.textreplier;

import java.util.*;

/** Conservative retrieval of this contact's prior replies, not model training. */
public final class PersonalReplies {
    public static final class Example {
        public String incoming,outgoing;
        public int count;
        public long last;
        public boolean approved;
        public Example(String incoming,String outgoing,int count,long last,boolean approved){this.incoming=incoming;this.outgoing=outgoing;this.count=count;this.last=last;this.approved=approved;}
    }
    public static final class Choice {
        public Example example;
        public int score,uses;
        public boolean conflict;
        public String reason="No strong personal example yet";
        public boolean matched(){return example!=null && !conflict;}
    }
    public static boolean reusable(String incoming,String outgoing){
        if(!ReplyPolicy.suitableSuggestion(incoming,outgoing))return false;
        if(RuleEngine.normalize(incoming).matches("ok|okay|yes|no|sure|fine|right|yep|yeah|hmm|maybe"))return false;
        String body=RuleEngine.normalize(outgoing);
        return !body.matches(".*(?:\\d|\\b(?:today|tomorrow|yesterday|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday|at work|at home|i need|i want|i have|i feel|i'm|i am|i was|i did|i've|we are|we're|i promise|i'll|i will|i can|i can't|i cannot)\\b).*" );
    }
    public static Choice choose(List<Example> memory,String input,long now){
        Choice choice=new Choice();int highest=0;
        List<Example> candidates=new ArrayList<>();List<Integer> scores=new ArrayList<>();
        for(Example e:memory){
            if(!e.approved && now-e.last>180L*24*60*60*1000 || !reusable(input,e.outgoing))continue;
            int score=RuleEngine.similarity(e.incoming,input);
            if(score<90)continue;candidates.add(e);scores.add(score);highest=Math.max(highest,score);
        }
        Map<String,Integer> votes=new LinkedHashMap<>();Map<String,Example> representatives=new HashMap<>();Set<String> approved=new HashSet<>();int total=0;
        for(int i=0;i<candidates.size();i++){
            if(scores.get(i)<highest-3)continue;Example e=candidates.get(i);String key=RuleEngine.normalize(e.outgoing);
            int weight=Math.max(1,e.count);votes.put(key,votes.getOrDefault(key,0)+weight);total+=weight;
            Example previous=representatives.get(key);if(previous==null || e.last>previous.last)representatives.put(key,e);
            if(e.approved)approved.add(key);
        }
        if(votes.isEmpty())return choice;
        if(approved.size()>1){choice.conflict=true;choice.reason="Conflicting approved personal examples";return choice;}
        String winner=null;int count=0;
        for(String key:votes.keySet())if(winner==null || votes.get(key)>count){winner=key;count=votes.get(key);}
        if(approved.size()==1){winner=approved.iterator().next();count=votes.get(winner);}
        else if(count*1.0/total<0.8){choice.conflict=true;choice.reason="Similar past messages received conflicting replies";return choice;}
        else if(count<2){choice.reason="A similar past reply needs a second observation or your approval";return choice;}
        choice.example=representatives.get(winner);choice.uses=count;choice.score=RuleEngine.similarity(choice.example.incoming,input);
        choice.reason="Personal example matched at "+choice.score+"/100; "+(approved.contains(winner)?"approved by you":count+" observations");
        return choice;
    }
}
