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
        volatile String state="";
        boolean deny;
        public void show(String s,String t){state=s;}
        public void mic(Consumer<byte[]> f){if(deny)throw new SecurityException();}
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
                session.start("local-test-fixture",Session.MODEL,true,true);
                WebSocket ws=peers.poll(5,TimeUnit.SECONDS);assertNotNull(ws);
                if(mode==1){until(()->!session.active());assertTrue(p.state.contains("Microphone"));return;}
                until(()->events.stream().anyMatch(m->m.contains("video")));
                if(mode==3){ws.close(1012,"restart");assertNotNull(peers.poll(5,TimeUnit.SECONDS));return;}
                if(mode!=5)assertTrue(session.submit("यहाँ दिखाओ"));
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
                }
                ws.close(1000,"done");
            }finally{session.dispose();}
        }
    }
}
