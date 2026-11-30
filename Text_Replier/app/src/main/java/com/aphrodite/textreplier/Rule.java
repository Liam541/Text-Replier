package com.aphrodite.textreplier;

import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

/** Plain Java model: no Android dependency in the matching engine. */
public final class Rule {
    public static final class Response {
        public String incoming, outgoing;
        public int threshold;
        public Response(String incoming,String outgoing,int threshold) {
            this.incoming=incoming;this.outgoing=outgoing;this.threshold=Math.max(70,Math.min(100,threshold));
        }
    }
    // Null means a pre-v0.3 rule; an empty list deliberately contains no saved replies.
    public List<Response> responses;
    public String id = UUID.randomUUID().toString();
    public String name = "";
    public String phone = "";
    public String conversation = "";
    public String reply = "Love you too";
    public String phrases = "";
    public boolean enabled = true;
    public boolean loveVariants = true;
    public int startMinute = 0;
    public int endMinute = 0; // Equal endpoints mean all day.
    public boolean smart = true;
    public boolean learn = true;
    public boolean genericFallback = true;
    public boolean disclose = true;
    public String tone = "Plain";
}
