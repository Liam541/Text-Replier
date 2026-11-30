package com.aphrodite.textreplier;

import com.google.mlkit.nl.smartreply.*;
import java.util.*;
import android.os.Handler;
import android.os.Looper;

/** One bundled-model job at a time, with bounded waiting and cleanup on every exit. */
public final class LocalReplies implements ReplyProcessor.Generator {
    interface Client {void predict(List<Turn> history,ReplyProcessor.Generated callback);void close();}
    interface Factory {Client open();}
    private static final ArrayDeque<Runnable> queue=new ArrayDeque<>();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static boolean running;
    private final Factory factory;
    private final long timeoutMs;
    public LocalReplies(){this(ModelClient::new,20000);}
    LocalReplies(Factory factory,long timeoutMs){this.factory=factory;this.timeoutMs=timeoutMs;}
    @Override public void generate(List<Turn> history,ReplyProcessor.Generated callback){
        List<Turn> snapshot=new ArrayList<>(history);
        synchronized(queue){
            if(queue.size()>=32){main.post(()->callback.complete(Collections.emptyList(),"Local model busy"));return;}
            queue.add(()->new Job(snapshot,callback).start());
            if(running)return;running=true;
        }
        next();
    }
    private static void next(){
        Runnable task;
        synchronized(queue){task=queue.poll();if(task==null){running=false;return;}}
        main.post(task);
    }
    private final class Job {
        final List<Turn> history;
        final ReplyProcessor.Generated callback;
        Client client;
        boolean completed;
        final Runnable timeout=()->finish(Collections.emptyList(),"Local model timed out; no reply sent");
        Job(List<Turn> history,ReplyProcessor.Generated callback){this.history=history;this.callback=callback;}
        void start(){
            main.postDelayed(timeout,timeoutMs);
            try{
                client=factory.open();
                client.predict(history,(suggestions,error)->main.post(()->finish(suggestions,error)));
            }catch(RuntimeException e){finish(Collections.emptyList(),"Local model unavailable");}
        }
        void finish(List<String> suggestions,String error){
            if(completed)return;completed=true;main.removeCallbacks(timeout);
            try{callback.complete(suggestions,error);}
            catch(RuntimeException e){android.util.Log.w("TextReplier","Reply callback failed",e);}
            finally{try{if(client!=null)client.close();}catch(RuntimeException ignored){}finally{next();}}
        }
    }
    private static final class ModelClient implements Client {
        final SmartReplyGenerator model=SmartReply.getClient();
        public void predict(List<Turn> history,ReplyProcessor.Generated callback){
            List<TextMessage> messages=new ArrayList<>();
            for(int i=Math.max(0,history.size()-10);i<history.size();i++){
                Turn t=history.get(i);String text=ReplyPolicy.unwrap(t.text);
                messages.add(t.local?TextMessage.createForLocalUser(text,t.time):TextMessage.createForRemoteUser(text,t.time,"contact"));
            }
            model.suggestReplies(messages).addOnCompleteListener(task->{
                List<String> suggestions=new ArrayList<>();
                if(task.isSuccessful() && task.getResult().getStatus()==SmartReplySuggestionResult.STATUS_SUCCESS)
                    for(SmartReplySuggestion suggestion:task.getResult().getSuggestions())suggestions.add(suggestion.getText());
                callback.complete(suggestions,task.isSuccessful()?"":"Local model unavailable");
            });
        }
        public void close(){model.close();}
    }
}