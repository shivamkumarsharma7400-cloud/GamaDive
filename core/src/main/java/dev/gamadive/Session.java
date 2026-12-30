package dev.gamadive;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.*;
import static dev.gamadive.Live.obj;

public final class Session {
    public static final String MODEL="gemini-live-1";
    private final Port port;
    private final String url;
    private final ScheduledExecutorService clock=Executors.newSingleThreadScheduledExecutor(r->{
        Thread t=new Thread(r,"GamaDive");t.setDaemon(true);return t;});
    private Live live;
    private String key,model,history="",state="Idle";
    private boolean mic,screen,ready,busy,requested;
    private int attempts,steps;
    private volatile long generation;
    private long observed;
    private String pending;
    private ScheduledFuture<?> frames;
    private final Queue<String> queue=new ArrayDeque<>();
    public Session(Port p){this(p,Live.ENDPOINT);}
    Session(Port p,String endpoint){port=p;url=endpoint;}
    public synchronized boolean active(){return live!=null;}
    private void status(String s){
        state=s;
        port.show(s+(ready?(mic?" • MIC":"")+(screen?" • SCREEN":""):"")+
            (queue.isEmpty()?"":" • queued "+queue.size()),history);
    }
    private void append(String msg){
        history+=msg;
        if(history.length()>5000)history=history.substring(history.length()-5000);
        status(state);
    }
    public synchronized void start(String secret,String name,boolean voice,boolean share){
        if(active())return;
        if(!secret.matches("[A-Za-z0-9_.-]{15,256}")||!name.matches("gemini-[a-z0-9.-]{1,80}")){
            status("Check key and model");return;
        }
        key=secret;model=name;mic=voice;screen=share;attempts=0;steps=0;connect();
    }
    private void connect(){
        status(attempts==0?"Connecting":"Reconnecting • context reset");
        Live l=live=new Live(this,model,screen);
        l.connect(url,key);
        clock.schedule(()->{synchronized(this){if(live==l&&!ready)lost(l,408);}},15,TimeUnit.SECONDS);
    }
    private void cancel(){
        generation++;pending=null;port.release();port.silence();
    }
    private void disconnect(){
        ready=false;busy=false;requested=false;observed=0;queue.clear();cancel();
        if(frames!=null)frames.cancel(false);
        port.endCapture();
        if(live!=null)live.close();
    }
    public synchronized void stop(String why){
        disconnect();live=null;key=null;status(why);port.closed();
    }
    public synchronized void clear(){history="";status(state);}
    public synchronized void pause(){stop("Paused • start a new session to resume");}
    static int delay(int n){return n>=3?-1:1<<n;}
    synchronized void lost(Live l,int code){
        if(l!=live)return;
        int seconds=delay(attempts++);
        if(code==400||code==401||code==403||code==1008||seconds<0||(screen||mic)&&port.requiresConsent()){
            stop("Disconnected "+code+" • check key, quota, network and consent");return;
        }
        disconnect();
        Live waiting=live=new Live(this,model,screen);
        status("Offline "+code+" • retry in "+seconds+"s • tasks cleared");
        clock.schedule(()->{synchronized(this){if(live==waiting)connect();}},seconds,TimeUnit.SECONDS);
    }
    public synchronized boolean submit(String raw){
        String msg=raw.trim();
        if(!ready||msg.isEmpty()||msg.length()>2000||queue.size()>=5){status("Wait for Live • max 2000 chars / 5 queued");return false;}
        if(busy){queue.add(msg);status(state);return true;}
        if(!live.send(obj("realtimeInput",obj("text",msg)))){status("Network busy • retry");return false;}
        requested=true;busy=true;steps=0;append("\nYou  "+msg+"\n");status("Working");return true;
    }
    private void frame(Live l){
        try{
            synchronized(this){if(l!=live||!ready)return;}
            byte[] jpeg=port.frame();
            synchronized(this){
                if(l!=live||!ready)return;
                if(jpeg==null){observed=0;return;}
                observed=l.media("video","image/jpeg",jpeg)?System.nanoTime():0;
            }
        }catch(Exception ex){synchronized(this){if(l==live)stop("Screen unavailable • stopped");}}
    }
    synchronized void receive(Live l,JsonObject event){
        if(l!=live)return;
        if(event.has("setupComplete")&&!ready){
            ready=true;
            try{
                if(mic)port.mic(data->{synchronized(this){if(l==live&&ready)l.media("audio","audio/pcm;rate=16000",data);}});
                if(screen)frames=clock.scheduleWithFixedDelay(()->frame(l),0,1050,TimeUnit.MILLISECONDS);
                status(mic?"Listening":"Live");
            }catch(Exception e){stop("Microphone unavailable");}
            return;
        }
        if(!ready)return;
        JsonObject content=event.getAsJsonObject("serverContent");
        if(event.has("toolCallCancellation")||content!=null&&content.has("interrupted")&&content.get("interrupted").getAsBoolean()){
            cancel();requested=false;busy=false;queue.clear();status("Interrupted");return;
        }
        if(content!=null){
            if(content.has("inputTranscription")){
                if(mic&&!content.getAsJsonObject("inputTranscription").get("text").getAsString().trim().isEmpty())requested=true;
                busy=true;append("\nYou  "+content.getAsJsonObject("inputTranscription").get("text").getAsString()+"\n");
            }
            if(content.has("outputTranscription"))append(content.getAsJsonObject("outputTranscription").get("text").getAsString());
            if(content.has("modelTurn")){
                busy=true;if(pending==null)status("Speaking");
                for(JsonElement item:content.getAsJsonObject("modelTurn").getAsJsonArray("parts")){
                    JsonObject data=item.getAsJsonObject().getAsJsonObject("inlineData");
                    if(data!=null&&data.get("mimeType").getAsString().startsWith("audio/pcm"))
                        port.play(Base64.getDecoder().decode(data.get("data").getAsString()));
                }
            }
            if(content.has("turnComplete")&&content.get("turnComplete").getAsBoolean()&&pending==null){
                requested=false;busy=false;status(mic?"Listening":"Live");if(!queue.isEmpty())submit(queue.remove());
            }
        }
        if(event.has("toolCall")){
            JsonArray calls=event.getAsJsonObject("toolCall").getAsJsonArray("functionCalls");
            if(calls.size()!=1||pending!=null){stop("Multiple actions blocked");return;}
            JsonObject call=calls.get(0).getAsJsonObject();
            if(!requested||!screen||!fresh()||++steps>8||!"act".equals(call.get("name").getAsString())){
                stop("Action blocked • need fresh screen or new task");return;
            }
            Action a;
            try{a=new Action(call.getAsJsonObject("args"));}catch(RuntimeException ex){stop("Invalid tool arguments");return;}
            String id=pending=call.get("id").getAsString();
            long token=++generation;
            busy=true;status("Review action • 20s");
            clock.schedule(()->{synchronized(this){if(generation==token&&pending!=null)stop("Approval expired");}},20,TimeUnit.SECONDS);
            port.approve(a,yes->decide(token,id,a,yes));
        }
    }
    private boolean fresh(){return observed!=0&&System.nanoTime()-observed<TimeUnit.SECONDS.toNanos(3);}
    private synchronized void decide(long token,String id,Action a,boolean yes){
        if(token!=generation||pending==null)return;
        if(!yes||!fresh()){stop("Denied or stale • stopped");return;}
        long run=++generation;
        status("Working • "+a.op);
        Live l=live;
        clock.execute(()->{
            try{
                if(run!=generation)return;
                port.execute(a,()->run==generation);
                Thread.sleep(1000);
                if(run!=generation)return;
                synchronized(this){if(run!=generation)return;observed=0;}
                frame(l);
                synchronized(this){
                    if(run!=generation)return;
                    if(!fresh()){stop("Cannot verify screen");return;}
                    pending=null;
                    if(!l.send(obj("toolResponse",obj("functionResponses",List.of(obj("id",id,"name","act",
                        "response",obj("result","Dispatched. Verify with new frame. "+port.context())))))))stop("Tool response failed");
                    else status("Verifying • outcome uncertain");
                }
            }catch(Exception ex){synchronized(this){if(run==generation)stop("Action unavailable or interrupted • verify manually");}}
        });
    }
    public synchronized void dispose(){stop("Stopped");clock.shutdownNow();}
}

