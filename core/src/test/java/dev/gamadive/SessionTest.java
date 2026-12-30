package dev.gamadive;

import org.junit.*;
import static org.junit.Assert.*;
import com.google.gson.*;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import java.util.concurrent.*;
import java.util.function.*;

public class SessionTest {
    @Test public void contract(){
        for(String bad:new String[]{"{op:click,x:-1,y:9}","{op:click,x:0,y:1001}","{op:type,text:3}","{op:move,x:2}","{op:shell}","{op:click,x:0,y:9,z:2}","{op:key,text:WIN}","{op:scroll,x:0,y:0,amount:0}"})
            assertThrows(RuntimeException.class,()->new Action(JsonParser.parseString(bad).getAsJsonObject()));
        assertEquals("click",new Action(Live.obj("op","click","x",0,"y",1000)).op);
    }
    @Test public void mapping(){
        assertEquals(-1,Action.pixel(1000,-1920,1920));
        assertEquals(-1920,Action.pixel(0,-1920,1920));
        assertEquals(960,Action.pixel(500,0,1920));
        assertEquals(640,Action.pixel(500,0,1280));
    }
    @Test public void retries(){assertArrayEquals(new int[]{1,2,4,-1},new int[]{Session.delay(0),Session.delay(1),Session.delay(2),Session.delay(3)});}
    static class Fake implements Port {
        volatile Consumer<Boolean> approval;
        volatile int actions,flush;
        volatile String state="",answer="";
        volatile Consumer<byte[]> audio;
        public void callout(String msg){answer=msg;}
        boolean deny;
        public void show(String s,String t){state=s;}
        public void mic(Consumer<byte[]> f){if(deny)throw new SecurityException();audio=f;}
        public void play(byte[] b){}
        public void release(){}
        public void silence(){flush++;}
        public void endCapture(){}
        public byte[] frame(){return new byte[]{1};}
        public void approve(Action a,Consumer<Boolean> f){approval=f;}
        public void execute(Action a,BooleanSupplier b){actions++;}
    }
    private static void until(BooleanSupplier done)throws Exception{
        for(int i=0;i<250&&!done.getAsBoolean();i++)Thread.sleep(20);
        assertTrue(done.getAsBoolean());
    }
    @Test public void interruptedApproval()throws Exception{scenario(0);}
    @Test public void deniedMic()throws Exception{scenario(1);}
    @Test public void freshFrameAfterAction()throws Exception{scenario(2);}
    @Test public void denyStopsTask()throws Exception{scenario(4);}
    @Test public void promptInjectionWithoutTask()throws Exception{scenario(5);}
    @Test public void stopPending()throws Exception{scenario(6);}
    @Test public void reconnect()throws Exception{scenario(3);}
    @Test public void noSpokenPromiseAsResult()throws Exception{scenario(7);}
    @Test public void voiceTurnAndVisualVerification()throws Exception{scenario(8);}
    @Test public void requiresVerificationBeforeNextAction()throws Exception{scenario(9);}
    @Test public void shortcutAllowlist(){
        new Action(Live.obj("op","shortcut","text","CTRL_L"));
        new Action(Live.obj("op","openChrome"));
        assertThrows(IllegalArgumentException.class,()->new Action(Live.obj("op","shortcut","text","WIN_R")));
        assertThrows(IllegalArgumentException.class,()->new Action(Live.obj("op","openChrome","text","extra")));
    }
    void scenario(int mode)throws Exception{
        Fake p=new Fake();p.deny=mode==1;
        try(MockWebServer server=new MockWebServer()){
            BlockingQueue<WebSocket> peers=new LinkedBlockingQueue<>();
            BlockingQueue<String> events=new LinkedBlockingQueue<>();
            for(int i=0;i<2;i++)server.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener(){
                public void onMessage(WebSocket s,String msg){
                    JsonObject o=JsonParser.parseString(msg).getAsJsonObject();
                    if(o.has("setup")){peers.add(s);s.send("{\"setupComplete\":{}}");}
                    else events.add(msg);
                }
            }));
            Session session=new Session(p,server.url("/mock").toString());
            try{
                session.start("local-test-fixture",Session.MODEL,true,mode!=3);
                WebSocket ws=peers.poll(5,TimeUnit.SECONDS);assertNotNull(ws);
                if(mode==1){until(()->!session.active());assertTrue(p.state.contains("Microphone"));return;}
                until(()->p.audio!=null);
                if(mode==3){ws.close(1012,"restart");assertNotNull(peers.poll(5,TimeUnit.SECONDS));return;}
                if(mode==8){
                    p.audio.accept(new byte[1600]);
                    until(()->events.stream().anyMatch(m->m.contains("audio/pcm")));
                    ws.send(Live.obj("serverContent",Live.obj("inputTranscription",Live.obj("text","यहाँ दिखाओ"))).toString());
                }else if(mode!=5){
                    events.clear();assertTrue(session.submit("यहाँ दिखाओ"));
                    until(()->events.stream().anyMatch(m->m.contains("यहाँ")));
                    assertTrue(events.peek().contains("video"));
                }
                if(mode==7){
                    ws.send(Live.obj("serverContent",Live.obj("outputTranscription",Live.obj("text","I'll open Chrome"),"turnComplete",true)).toString());
                    until(()->p.answer.contains("No action executed"));assertEquals(0,p.actions);return;
                }
                ws.send(Live.obj("toolCall",Live.obj("functionCalls",java.util.List.of(Live.obj("name","act","id","1","args",Live.obj("op","mark","x",100,"y",500))))).toString());
                if(mode==5){until(()->!session.active());assertNull(p.approval);assertEquals(0,p.actions);return;}
                until(()->p.approval!=null);
                if(mode==4||mode==6){
                    if(mode==6)session.pause();else p.approval.accept(false);
                    p.approval.accept(true);assertFalse(session.active());assertEquals(0,p.actions);return;
                }
                if(mode==0){
                    ws.send("{\"serverContent\":{\"interrupted\":true}}");
                    until(()->p.flush>0);p.approval.accept(true);assertEquals(0,p.actions);
                }else{
                    events.clear();p.approval.accept(true);
                    until(()->events.stream().anyMatch(m->m.contains("toolResponse")));
                    assertTrue(events.peek().contains("video"));assertEquals(1,p.actions);
                    if(mode==8){
                        ws.send(Live.obj("toolCall",Live.obj("functionCalls",java.util.List.of(Live.obj("name","verify","id","2","args",Live.obj("step",1,"evidence","Marker visible","outcome","done"))))).toString());
                        until(()->p.answer.equals("Marker visible"));
                    }
                    if(mode==9){
                        ws.send(Live.obj("toolCall",Live.obj("functionCalls",java.util.List.of(Live.obj("name","act","id","2","args",Live.obj("op","openChrome"))))).toString());
                        until(()->!session.active());assertEquals(1,p.actions);
                    }
                }
                ws.close(1000,"done");
            }finally{session.dispose();}
        }
    }
}
