package com.aphrodite.textreplier;
import java.util.Locale;

/** Formatting and explicit tone transformations, not an LLM rewriter. */
public final class ReplyPolicy {
    private ReplyPolicy() {}
    public static final String[] TONES={"Plain","Friendly","Playful","Flirting"};
    public static boolean skipIncoming(String text) {
        String s=text==null?"":text.trim().toLowerCase(Locale.ROOT);
        return s.matches("(?s)^(?:auto[ -]?(?:reply|response)|automatic reply)\\s*[:\"“\\[].*") || s.startsWith("[auto reply]")
            || RuleEngine.normalize(s).matches("(?:i )?(?:love|luv) (?:you|u|ya) too(?: .*)?");
    }
    public static boolean suitableSuggestion(String incoming,String reply) {
        String s=RuleEngine.normalize(reply);
        if(s.isEmpty() || !s.matches(".*\\p{L}.*") || reply.length()>300 || s.startsWith("auto reply") || s.startsWith("auto response"))return false;
        if(s.matches("(?:yes|yeah|yep|yup|no|nope|sure|of course|absolutely|definitely)"))return false;
        if(s.matches(".*\\b(?:on my way|be there|i will|i'll|i can|i am at|i'm at|i agree|send money|password)\\b.*"))return false;
        return !RuleEngine.normalize(incoming).matches(".*\\b(?:password|verification code|bank account|send money|emergency|hospital|suicide)\\b.*");
    }
    public static String tone(String value,String tone) {
        String s=RuleEngine.normalize(value);
        if("Plain".equals(tone))return value;
        boolean playful="Playful".equals(tone),flirting="Flirting".equals(tone);
        if(s.matches("hi|hey|hello|hey there"))return flirting?"Hey, you ;)":playful?"Hey you!":"Hey!";
        if(s.matches("good morning|morning"))return flirting?"Morning, you :)":playful?"Morning! Ready for another round?":"Good morning!";
        if(s.matches("good night|goodnight|night"))return flirting?"Goodnight, sweet dreams ;)":playful?"Night! Don't let tomorrow sneak up on you.":"Goodnight!";
        if(s.matches("you'?re welcome|no problem|anytime|no worries"))return flirting?"For you? Anytime ;)":"No problem!";
        if(s.matches("thanks|thank you|thank you so much"))return flirting?"Thank you, you're sweet :)":playful?"Thanks! You get bonus points for that.":"Thank you!";
        if(s.equals("love you too"))return flirting?"Love you too, cutie.":playful?"Love you too, obviously.":"Love you too!";
        if(s.matches("haha|hahaha|lol|that's funny|that is funny"))return flirting?"Okay, you made me smile ;)":playful?"Haha, well played!":"Haha!";
        return value;
    }
    public static String format(Rule rule,String text) {
        String body=text.trim();return rule.disclose?"auto reply: \""+body.replace('"','\'')+"\"":body;
    }
    public static String unwrap(String text) {
        if(text!=null && text.startsWith("Auto response\"") && text.endsWith("\""))return text.substring(14,text.length()-1);
        if(text!=null && text.startsWith("auto reply: \"") && text.endsWith("\""))return text.substring(13,text.length()-1);
        return text;
    }
    /** Generated replies remain identifiable throughout this testing iteration. */
    public static String smartFormat(String text){return "Auto response\""+text.trim().replace('"','\'')+"\"";}
}
