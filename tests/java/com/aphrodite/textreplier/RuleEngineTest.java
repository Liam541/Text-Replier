package com.aphrodite.textreplier;

public final class RuleEngineTest {
    private static int assertions;
    private static void check(boolean condition,String message) {assertions++;if(!condition)throw new AssertionError(message);}
    public static void main(String[] args) {
        Rule r=new Rule();
        for(String text:new String[]{"Love you man","love you","LOVE YOU!!!","I love you ❤️","luv u","Love ya buddy","Good morning, love you son!","Love you so much","Love you. Have a great day!","  love   you  ","Ｌｏｖｅ ｙｏｕ","love you 💙"})
            check(RuleEngine.matches(r,text),"Expected match: "+text);
        for(String text:new String[]{"I don't love you","Do you love me?","Love you?","I used to love you","love you but I'm upset","Love you too","I love your car","love yourself","I love you but call me urgently","love you, can you call?","He said love you","love you 💔","", "love", "Love you\nPlease call me"})
            check(!RuleEngine.matches(r,text),"Unexpected match: "+text);
        r.startMinute=300;r.endMinute=720;
        check(RuleEngine.inWindow(r,300),"start inclusive");check(!RuleEngine.inWindow(r,720),"end exclusive");check(!RuleEngine.inWindow(r,299),"before start");
        r.startMinute=1320;r.endMinute=360;
        check(RuleEngine.inWindow(r,1380),"overnight evening");check(RuleEngine.inWindow(r,120),"overnight morning");check(!RuleEngine.inWindow(r,720),"overnight noon");
        r.startMinute=0;r.endMinute=0;check(RuleEngine.inWindow(r,1439),"all day");
        r.loveVariants=false;r.phrases="Good morning\nMade it home\n";
        check(RuleEngine.matches(r,"Good morning!"),"custom punctuation");check(!RuleEngine.matches(r,"Not a good morning"),"custom full phrase");check(!RuleEngine.matches(r,""),"empty custom");
        check(RuleEngine.sameName(" Test Contact ","test contact"),"name case");check(!RuleEngine.sameName("Test Contact","Test Contact work"),"exact name");check(!RuleEngine.sameName("",""),"empty name");
        check(RuleEngine.fresh(999_000,1_000_000,900_000),"fresh");check(!RuleEngine.fresh(800_000,1_000_000,900_000),"before arming");
        check(!RuleEngine.fresh(500_000,1_000_000,100_000),"stale");check(!RuleEngine.fresh(1_100_000,1_000_000,900_000),"future");
        r.enabled=false;check(!"MATCH".equals(RuleEngine.evaluate(r,"Good morning",600)),"paused");
        check(ReplyPolicy.format(r,"Hello").equals("auto reply: \"Hello\""),"disclosure on by default");
        check(ReplyPolicy.unwrap("auto reply: \"Hello\"").equals("Hello"),"context strips disclosure");
        r.disclose=false;check(ReplyPolicy.format(r,"Hello").equals("Hello"),"per-contact disclosure off");
        check(ReplyPolicy.skipIncoming("auto reply: \"Hello\""),"skip incoming auto reply");
        check(ReplyPolicy.skipIncoming("Love you too"),"skip reply loop");
        check(!ReplyPolicy.skipIncoming("Love you man"),"new affectionate message remains eligible");
        check(ReplyPolicy.tone("Hello","Flirting").equals("Hey, you ;)"),"flirting tone");
        check(ReplyPolicy.tone("Unrelated response","Flirting").equals("Unrelated response"),"no indiscriminate tone suffix");
        check(!ReplyPolicy.suitableSuggestion("Are you coming?","I'm on my way"),"don't invent location");
        check(ReplyPolicy.suitableSuggestion("Thanks!","No problem"),"generic acknowledgement");
        check(!ReplyPolicy.suitableSuggestion("Thanks!","😊"),"prefer text over emoji-only suggestions");
        r.responses=new java.util.ArrayList<>();r.responses.add(new Rule.Response("love you","Love you too",85));
        for(String message:new String[]{"love you bubba","luv u bubba","I love you buddy!","Good morning, love you son","Love you"})
            check(RuleEngine.select(r,message).matched(),"Similar affection: "+message);
        for(String message:new String[]{"I don't love you","love you but I'm upset","love you?","love you too","love your car","love you, please call me","love you 💔","He said love you"})
            check(!RuleEngine.select(r,message).matched(),"Different meaning: "+message);
        check(RuleEngine.similarity("thank you","thanks buddy")==97,"Common equivalent with nickname");
        check(RuleEngine.similarity("Made it home","Got home safely")>=85,"Arrival equivalent");
        int typo=RuleEngine.similarity("Good morning","Good mornign");check(typo>=70 && typo<95,"Wording score reflects typo");
        r.responses.clear();r.responses.add(new Rule.Response("Good morning","Morning!",70));
        check(RuleEngine.select(r,"Good mornign").matched(),"Lower threshold permits typo");
        r.responses.get(0).threshold=95;check(!RuleEngine.select(r,"Good mornign").matched(),"Higher threshold rejects same typo");
        r.responses.get(0).threshold=100;check(RuleEngine.select(r,"GOOD MORNING!").matched(),"Exact mode normalization");
        check(!RuleEngine.select(r,"Good morning buddy").matched(),"Exact mode rejects nickname");
        r.responses.add(new Rule.Response("Made it home","Glad you arrived",85));
        check(RuleEngine.select(r,"Got home safely").response.outgoing.equals("Glad you arrived"),"Correct response among several rules");
        r.responses.add(new Rule.Response("Made it home","Different response",85));
        check(RuleEngine.select(r,"Got home safely").ambiguous,"Conflicting tie does not choose arbitrary reply");
        check(!RuleEngine.select(r,"Got home safely").matched(),"Ambiguous reply skipped");
        check(RuleEngine.similarity("I am home","I am not home")==0,"Negation guard");
        check(RuleEngine.similarity("See you tomorrow","See you tomorrow?")==0,"Question guard");
        check(RuleEngine.similarity("Made it home","Made it home urgently")==0,"Urgency guard");
        check(RuleEngine.similarity("","hello")==0,"Empty example cannot match");
        check(RuleEngine.similarity("Meet me outside at 7 tonight","Meet me outside at 8 tonight")==0,"Changed number is not a wording variant");
        check(RuleEngine.similarity("See you on Monday","See you on Tuesday")==0,"Changed weekday");
        check(RuleEngine.similarity("I will see you tomorrow","I will see you today")==0,"Changed relative day");
        check(RuleEngine.similarity("I'll be home","I’ll be home")==100,"Curly apostrophe normalization");
        check(RuleEngine.similarity("thank you very much","thanks buddy")==97,"Long thank-you equivalent");
        check(ReplyPolicy.smartFormat("No problem!").equals("Auto response\"No problem!\""),"Requested smart label");
        check(ReplyPolicy.unwrap("Auto response\"No problem!\"").equals("No problem!"),"Smart label removed from model context");
        for(String prefix:new String[]{"Auto response\"Hello\"","auto-reply: Hello","automatic reply: Hello","Auto response: Hello"})check(ReplyPolicy.skipIncoming(prefix),"Automatic reply loop: "+prefix);
        java.util.List<PersonalReplies.Example> memory=new java.util.ArrayList<>();long now=System.currentTimeMillis();
        memory.add(new PersonalReplies.Example("Thanks for your help","Anytime, man!",1,now,false));
        check(!PersonalReplies.choose(memory,"Thanks for your help!",now).matched(),"One observed reply is insufficient");
        memory.get(0).count=2;
        check(PersonalReplies.choose(memory,"Thanks for your help buddy",now).matched(),"Repeated strong example reuses personal wording");
        check(PersonalReplies.choose(memory,"Thanks for your help",now).example.outgoing.equals("Anytime, man!"),"Personal wording unchanged");
        memory.add(new PersonalReplies.Example("Thanks for your help","Don't ask me again",2,now,false));
        check(PersonalReplies.choose(memory,"Thanks for your help",now).conflict,"Conflicting past responses abstain");
        memory.get(0).approved=true;
        check(PersonalReplies.choose(memory,"Thanks for your help",now).example.outgoing.equals("Anytime, man!"),"Explicit example wins over observed conflicts");
        memory.get(1).approved=true;check(PersonalReplies.choose(memory,"Thanks for your help",now).conflict,"Conflicting approved examples abstain");
        memory.clear();memory.add(new PersonalReplies.Example("Thanks","You're welcome",5,now-181L*24*60*60*1000,false));
        check(!PersonalReplies.choose(memory,"Thanks",now).matched(),"Old unapproved evidence expires");
        for(String response:new String[]{"I'll be there","I’m at work","See you at 8","I feel sick today","I promise","I'm going tomorrow"})check(!PersonalReplies.reusable("Hello",response),"Don't reuse changing fact or commitment: "+response);
        memory.clear();memory.add(new PersonalReplies.Example("Hello","Hey, you!",1,now,true));
        check(!PersonalReplies.choose(memory,"The car won't start",now).matched(),"Unrelated personal example skipped");
        check(PersonalReplies.choose(memory,"Hey",now).matched(),"Explicit greeting paraphrase");
        check(!PersonalReplies.reusable("Okay","Love you too"),"Ambiguous short cue needs conversation context");
        check(!PersonalReplies.reusable("How are you?","I'm not well"),"Past personal state is not assumed current");
        memory.clear();memory.add(new PersonalReplies.Example("Thanks","Anytime",1,now,false));memory.add(new PersonalReplies.Example("Thanks","Leave me alone",1,now,false));
        check(PersonalReplies.choose(memory,"Thanks",now).conflict,"Conflicting single observations block generic fallback too");
        System.out.println("PASS: "+assertions+" rule/policy assertions");
    }
}
