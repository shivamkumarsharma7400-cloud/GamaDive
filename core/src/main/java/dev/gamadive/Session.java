package dev.gamadive;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.*;
import static dev.gamadive.Live.obj;

public final class Session {
    public static final String MODEL="gemini-live-1";
    private final Port port;
    private final String url;
    private static Thread daemon(Runnable r){Thread t=new Thread(r,"GamaDive");t.setDaemon(true);return t;}
    private final ScheduledExecutorService clock=Executors.newSingleThreadScheduledExecutor(Session::daemon);
    private final ExecutorService worker=Executors.newSingleThreadExecutor(Session::daemon);
    private Live live;
    private String key,model,history="",state="Idle",reply="",utterance="";
    private boolean mic,screen,ready,busy,requested,checking,verified;
    private int attempts,steps;
    private volatile long generation;
    private long observed,deadline;
    private String pending;
    private ScheduledFuture<?> frames;
    private final Queue<String> queue=new ArrayDeque<>();
    public Session(Port p){this(p,Live.ENDPOINT);}
    Session(Port p,String endpoint){port=p;url=endpoint;}
    public synchronized boolean active(){return live!=null;}
    String capabilities(){return port.capabilities();}
    static JsonObject verifier(){
        return obj("name","verify","description","Report visual evidence from the new screenshot after act. continue means verified intermediate step, done means verified full task. unclear stops.",
            "parameters",obj("type","OBJECT","properties",obj("step",obj("type","INTEGER"),"outcome",obj("type","STRING","enum",List.of("continue","done","unclear")),
            "evidence",obj("type","STRING")),"required",List.of("step","outcome","evidence")));
    }
    private void status(String s){
        state=s;
        port.show(s+(ready?(mic?" • MIC":"")+(screen?" • SCREEN":""):"")+
            (queue.isEmpty()?"":" • queued "+queue.size()),history);
    }
    private void record(String msg){
        history+=msg;
        if(history.length()>5000)history=history.substring(history.length()-5000);
    }
    private void arm(){
        long tick=++deadline;
        clock.schedule(()->{synchronized(this){
            if(live!=null&&tick==deadline&&busy)stop("Timed out • check the screen and retry");
        }},70,TimeUnit.SECONDS);
    }
    public synchronized void start(String secret,String name,boolean voice,boolean share){
        if(active())return;
        if(!secret.matches("[A-Za-z0-9_.-]{15,256}")||!name.matches("gemini-[a-z0-9.-]{1,80}")){
            status("Check key and model");return;
        }
        key=secret;model=name;mic=voice;screen=share;attempts=0;steps=0;connect();
    }
    private void connect(){
        Live l=live=new Live(this,model,screen);
        status(attempts==0?"Connecting":"Reconnecting • context reset");
        l.connect(url,key);
        clock.schedule(()->{synchronized(this){if(live==l&&!ready)lost(l,408);}},15,TimeUnit.SECONDS);
    }
    private void cancel(){
        generation++;deadline++;pending=null;port.release();port.silence();port.callout("");
        requested=busy=checking=verified=false;steps=0;utterance=reply="";queue.clear();
    }
    private void disconnect(){
        ready=false;observed=0;cancel();
        if(frames!=null)frames.cancel(false);
        port.endCapture();
        if(live!=null)live.close();
    }
    public synchronized void stop(String why){
        disconnect();live=null;key=null;status(why);port.closed();
    }
    public synchronized void clear(){history="";port.callout("");status(state);}
    public synchronized void pause(){stop("Paused • start again to resume");}
    static int delay(int n){return n>=3?-1:1<<n;}
    synchronized void lost(Live l,int code){
        if(l!=live)return;
        int seconds=delay(attempts++);
        if(code==400||code==401||code==403||code==1008||seconds<0||busy||screen||mic&&port.requiresConsent()){
            stop("Disconnected "+code+" • check network, key and consent");return;
        }
        disconnect();
        Live waiting=live=new Live(this,model,screen);
        status("Offline "+code+" • retry in "+seconds+"s • tasks cleared");
        clock.schedule(()->{synchronized(this){if(live==waiting)connect();}},seconds,TimeUnit.SECONDS);
    }
    private void task(){
        requested=busy=true;steps=0;checking=verified=false;utterance=reply="";
        port.callout("");status("Working");arm();
    }
    public synchronized boolean submit(String raw){
        String msg=raw.trim();
        if(!ready||msg.isEmpty()||msg.length()>2000||queue.size()>=5){status("Wait for Live • max 2000 chars / 5 queued");return false;}
        if(busy){queue.add(msg);status(state);return true;}
        task();record("\nYou   "+msg+"\n");
        if(screen){
            port.handoff();
            long token=generation;Live l=live;status("Observing");
            worker.execute(()->{
                if(!observe(l,token))return;
                synchronized(this){if(token==generation&&l==live)sendText(msg);}
            });
        }else sendText(msg);
        return true;
    }
    private void sendText(String msg){
        if(!live.send(obj("realtimeInput",obj("text",msg))))stop("Network busy • retry");
        else status("Working");
    }
    private boolean frame(Live l,long token){
        try{
            synchronized(this){if(l!=live||token!=generation)return false;}
            byte[] jpeg=port.frame();
            synchronized(this){
                if(l!=live||token!=generation||jpeg==null||jpeg.length==0)return false;
                if(!l.media("video","image/jpeg",jpeg))return false;
                observed=System.nanoTime();return true;
            }
        }catch(Exception ex){synchronized(this){if(l==live&&token==generation)stop("Screen unavailable • unlock or re-share");}return false;}
    }
    private boolean observe(Live l,long token){
        for(int n=0;n<9&&generation==token;n++){
            if(frame(l,token))return true;
            try{Thread.sleep(220);}catch(InterruptedException e){Thread.currentThread().interrupt();return false;}
        }
        synchronized(this){if(l==live&&token==generation)stop("No fresh frame • check screen permission");}
        return false;
    }
    private synchronized void ready(Live l){
        if(l!=live||ready)return;
        ready=true;
        try{
            if(mic)port.mic(data->{synchronized(this){if(l==live&&ready&&!l.media("audio","audio/pcm;rate=16000",data))stop("Audio link busy • reconnect");}});
            if(screen)frames=clock.scheduleWithFixedDelay(()->{
                synchronized(this){
                    if(l!=live||!ready||pending!=null||checking)return;
                    long token=generation;
                    worker.execute(()->{if(token==generation)frame(l,token);});
                }
            },1100,1100,TimeUnit.MILLISECONDS);
            status(mic?"Listening":"Live");
        }catch(Exception e){stop("Microphone unavailable");}
    }
    synchronized void receive(Live l,JsonObject event){
        if(l!=live)return;
        if(event.has("setupComplete")&&!ready){
            if(screen){
                long token=generation;status("Observing");port.handoff();
                worker.execute(()->{if(observe(l,token))ready(l);});
            }else ready(l);
            return;
        }
        if(!ready)return;
        JsonObject content=event.getAsJsonObject("serverContent");
        if(event.has("toolCallCancellation")||content!=null&&content.has("interrupted")&&content.get("interrupted").getAsBoolean()){
            cancel();status("Interrupted");return;
        }
        if(content!=null){
            JsonObject input=content.getAsJsonObject("inputTranscription");
            if(mic&&input!=null&&input.has("text")){
                String fragment=input.get("text").getAsString();
                if(!fragment.trim().isEmpty()){
                    if(pending!=null||checking){stop("Voice interruption • action cancelled");return;}
                    if(!requested)task();
                    utterance+=fragment;
                }
            }
            JsonObject output=content.getAsJsonObject("outputTranscription");
            if(output!=null&&output.has("text"))reply+=output.get("text").getAsString();
            if(content.has("modelTurn")){
                for(JsonElement item:content.getAsJsonObject("modelTurn").getAsJsonArray("parts")){
                    JsonObject part=item.getAsJsonObject();
                    if(part.has("text")&&!part.has("thought")&&output==null)reply+=part.get("text").getAsString();
                }
            }
            if(!screen&&!reply.isBlank()&&busy)port.callout(reply);
        }
        if(event.has("toolCall")){
            JsonArray calls=event.getAsJsonObject("toolCall").getAsJsonArray("functionCalls");
            if(calls.size()!=1||pending!=null){stop("Multiple actions blocked");return;}
            JsonObject call=calls.get(0).getAsJsonObject();
            if(!requested||!screen||verified){stop("Blocked • start a new screen task");return;}
            String id=call.get("id").getAsString(),name=call.get("name").getAsString();
            if(checking&&name.equals("verify")){
                JsonObject a=call.getAsJsonObject("args");
                if(!a.keySet().equals(Set.of("step","outcome","evidence"))||Action.integer(a,"step",1,8)!=steps){stop("Verification mismatch");return;}
                String evidence=a.get("evidence").getAsString().trim(), outcome=a.get("outcome").getAsString();
                if(evidence.isEmpty()||evidence.length()>350||!Set.of("done","continue").contains(outcome)){
                    stop("Unclear result • confirm target and retry");return;
                }
                checking=false;verified=outcome.equals("done");reply="";
                record("Step "+steps+" • "+evidence+"\n");port.callout(evidence);
                status(verified?"Model checked result":"Working • step "+steps);
                if(verified)requested=false;
                arm();respond(id,name,verified?"End this turn now.":"Inspect the latest screen and take one next action.");
                return;
            }
            if(checking||!"act".equals(name)||++steps>8||!fresh()){stop("Blocked • missing verification or fresh screen");return;}
            Action a;
            try{a=new Action(call.getAsJsonObject("args"));}catch(RuntimeException ex){stop("Invalid tool arguments");return;}
            pending=id;reply="";port.callout("");
            long token=++generation;
            status("Waiting for approval • "+a.op);
            clock.schedule(()->{synchronized(this){if(generation==token&&pending!=null)stop("Approval expired");}},45,TimeUnit.SECONDS);
            port.approve(a,yes->decide(token,id,a,yes));return;
        }
        if(content!=null&&content.has("turnComplete")&&content.get("turnComplete").getAsBoolean()&&pending==null&&busy){
            deadline++;requested=busy=false;
            if(!utterance.isBlank())record("\nYou   "+utterance+"\n");
            if(!reply.isBlank())record("GamaDive   "+reply.trim()+"\n");
            if(screen&&!verified){
                String note=steps==0?"No action executed. Check the target or rephrase.":"Result unverified. Check the screen before retrying.";
                port.callout(note+(reply.trim().endsWith("?")?"\n"+reply.trim():""));
                status(steps==0?"Waiting for instructions":"Unverified");queue.clear();return;
            }
            if(!screen&&reply.isBlank())port.callout("No visual response. Please retry.");
            status(mic?"Listening":"Live");
            if(!queue.isEmpty())submit(queue.remove());
        }
    }
    private void respond(String id,String name,String message){
        if(!live.send(obj("toolResponse",obj("functionResponses",List.of(obj("id",id,"name",name,
            "response",obj("result",message)))))))stop("Tool response failed");
    }
    private boolean fresh(){return observed!=0&&System.nanoTime()-observed<TimeUnit.SECONDS.toNanos(4);}
    private synchronized void decide(long token,String id,Action a,boolean yes){
        if(token!=generation||pending==null)return;
        if(!yes){stop("Denied or focus changed • stopped");return;}
        long run=++generation;
        status("Working • "+a.op);
        Live l=live;
        worker.execute(()->{
            try{
                if(run!=generation)return;
                port.execute(a,()->run==generation);
                Thread.sleep(a.op.equals("openChrome")?1650:950);
                if(!observe(l,run))return;
                synchronized(this){
                    if(run!=generation)return;
                    pending=null;checking=true;arm();
                    status("Verifying step "+steps);
                    respond(id,"act","Step "+steps+" dispatched only. Compare the NEW screen with expected state. Call verify now. "+port.context());
                }
            }catch(Exception ex){synchronized(this){if(run==generation)stop("Action interrupted • check focus and permission");}}
        });
    }
    public synchronized void dispose(){stop("Stopped");clock.shutdownNow();worker.shutdownNow();}
}
