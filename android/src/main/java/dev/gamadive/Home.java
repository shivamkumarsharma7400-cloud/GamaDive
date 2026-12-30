package dev.gamadive;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.media.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static android.Manifest.permission.*;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;

public final class Home extends Activity implements Port {
    static volatile Home current;
    final Session session=new Session(this);
    volatile Capture capture;
    Vault vault;
    TextView status,history;
    CheckBox micBox,screenBox,floatBox;
    EditText input;
    volatile AudioRecord recorder;
    volatile AudioTrack track;
    final ArrayBlockingQueue<byte[]> sound=new ArrayBlockingQueue<>(100);
    Thread speaker;
    volatile long audioId;
    View pill,review,ring;
    TextView indicator;
    volatile String target="";
    boolean starting,consent,background;
    int dp(int n){return (int)(getResources().getDisplayMetrics().density*n);}
    LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    LinearLayout column(){LinearLayout c=row();c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(14),dp(14),dp(14),dp(14));return c;}
    TextView label(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);t.setTextColor(0xff142552);return t;}
    Button button(String s,Runnable fn){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setFilterTouchesWhenObscured(true);b.setOnClickListener(v->fn.run());return b;
    }
    CheckBox check(String s){CheckBox c=new CheckBox(this);c.setText(s);return c;}
    void send(){if(session.submit(input.getText().toString()))input.setText("");}
    public void onCreate(Bundle state){
        super.onCreate(state);current=this;vault=new Vault(this);
        ScrollView scroll=new ScrollView(this);LinearLayout body=column();scroll.addView(body);setContentView(scroll);
        body.setBackgroundColor(0xfff5f8ff);
        LinearLayout head=row();ImageView img=new ImageView(this);
        try(java.io.InputStream asset=getAssets().open("dot3.png")){img.setImageBitmap(BitmapFactory.decodeStream(asset));}catch(Exception ignored){}
        head.addView(img,dp(62),dp(62));TextView title=label("GamaDive");title.setTextSize(26);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1));head.addView(button("Settings",this::settings));body.addView(head);
        body.addView(status=label("Ready • capture off"));
        LinearLayout opts=row();opts.addView(micBox=check("Mic"));opts.addView(screenBox=check("Screen"));opts.addView(floatBox=check("Float"));body.addView(opts);
        LinearLayout controls=row();controls.addView(button("Start",this::start));controls.addView(button("Pause",session::pause));controls.addView(button("Stop",()->stop("Stopped")));body.addView(controls);
        LinearLayout compose=row();input=new EditText(this);input.setHint("Ask in Hindi or English");
        compose.addView(input,new LinearLayout.LayoutParams(0,-2,1));compose.addView(button("Send",this::send));body.addView(compose);
        LinearLayout edits=row();edits.addView(button("Correct",()->{session.pause();input.requestFocus();}));edits.addView(button("Clear",session::clear));body.addView(edits);
        body.addView(history=label(""));body.addView(label("Optional controls • stop before changing permissions"));
        body.addView(button("Accessibility settings",()->{
            if(!session.active())new AlertDialog.Builder(this).setMessage(R.string.disclosure)
                .setPositiveButton("Continue",(d,i)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).setNegativeButton("Cancel",null).show();
        }));
        body.addView(button("Allow floating controls",()->{if(!session.active())startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}));
        speaker=new Thread(this::listen);speaker.start();
    }
    void settings(){
        if(session.active()||starting){status.setText("Stop before changing settings");return;}
        LinearLayout box=column();
        EditText secret=new EditText(this),model=new EditText(this),note=new EditText(this);
        secret.setHint("AI Studio key • blank keeps saved");secret.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        model.setText(vault.prefs.getString("model",Session.MODEL));note.setHint("Private local note");
        try{note.setText(vault.get("note"));}catch(Exception e){status.setText("Cannot read note");}
        box.addView(secret);box.addView(model);box.addView(note);
        box.addView(label("Audio and frames go to Google, use quota and can add latency. No local recordings."));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Settings").setView(box).setPositiveButton("Save",(d,i)->{
            try{
                if(secret.length()>0)vault.put("key",secret.getText().toString().trim());
                vault.put("note",note.getText().toString());vault.prefs.edit().putString("model",model.getText().toString().trim()).apply();
            }catch(Exception e){status.setText("Keystore unavailable");}
        }).setNeutralButton("Forget all",(d,i)->{vault.prefs.edit().clear().apply();session.clear();}).setNegativeButton("Cancel",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
    }
    void start(){
        if(starting||session.active())return;
        if(!vault.prefs.contains("key")){settings();return;}
        boolean mic=micBox.isChecked(),screen=screenBox.isChecked();
        if(floatBox.isChecked()&&!Settings.canDrawOverlays(this)){status.setText("Allow floating controls first");return;}
        if(!mic&&!screen){begin(null,false,false);return;}
        ArrayList<String> ask=new ArrayList<>();
        if(mic&&checkSelfPermission(RECORD_AUDIO)!=PERMISSION_GRANTED)ask.add(RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(POST_NOTIFICATIONS)!=PERMISSION_GRANTED)ask.add(POST_NOTIFICATIONS);
        if(!ask.isEmpty()){requestPermissions(ask.toArray(new String[0]),4);return;}
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){status.setText("Enable notifications first");return;}
        new AlertDialog.Builder(this).setMessage("Stream "+(mic?"microphone ":"")+(screen?"the entire screen ":"")+"to Google until stopped? Hide private data first.")
            .setNegativeButton("Cancel",null).setPositiveButton("Share",(d,i)->{
                starting=true;
                if(screen){
                    consent=true;
                    MediaProjectionManager m=getSystemService(MediaProjectionManager.class);
                    Intent req=Build.VERSION.SDK_INT>=34?m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):m.createScreenCaptureIntent();
                    startActivityForResult(req,7);
                }else launch(null);
            }).show();
    }
    public void onRequestPermissionsResult(int r,String[] p,int[] grants){
        super.onRequestPermissionsResult(r,p,grants);status.setText("Check granted permissions • tap Start again");
    }
    protected void onActivityResult(int r,int result,Intent data){
        super.onActivityResult(r,result,data);consent=false;
        if(r==7&&result==RESULT_OK&&data!=null&&starting)launch(data);
        else{starting=false;status.setText("Screen denied • capture off");}
    }
    void launch(Intent data){
        try{startForegroundService(new Intent(this,Capture.class).putExtra("grant",data).putExtra("mic",micBox.isChecked()));}
        catch(Exception e){starting=false;status.setText("Cannot start sharing");}
    }
    void begin(Capture c,boolean mic,boolean screen){
        if(c!=null&&!starting){c.finishCapture();return;}
        starting=false;capture=c;
        try{
            session.start(vault.get("key"),vault.prefs.getString("model",Session.MODEL),mic,screen);
            if(!session.active()){endCapture();return;}
            if(floatBox.isChecked()&&c!=null){
                LinearLayout bar=row();bar.setBackgroundColor(0xffe4f4ff);
                bar.addView(indicator=label("Live"));bar.addView(button("Open",()->startActivity(new Intent(this,Home.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))));
                bar.addView(button("Ⅱ",session::pause));bar.addView(button("Stop",()->stop("Stopped")));
                pill=bar;overlay(bar,Gravity.TOP|Gravity.END,0,75,false);
            }
        }catch(Exception e){stop("Check key or overlay permission");}
    }
    static void stop(String why){Home h=current;if(h!=null){h.starting=false;h.session.stop(why);}}
    protected void onStop(){super.onStop();background=true;if(!consent&&capture==null&&session.active())stop("Paused in background");}
    protected void onResume(){super.onResume();background=false;if(pill!=null&&!Settings.canDrawOverlays(this))stop("Overlay revoked");}
    public void onConfigurationChanged(Configuration cfg){super.onConfigurationChanged(cfg);if(capture!=null)stop("Display changed • restart");}
    protected void onDestroy(){if(current==this)current=null;session.dispose();speaker.interrupt();super.onDestroy();}
    public void show(String s,String text){runOnUiThread(()->{
        status.setText(s);history.setText(text);
        if(indicator!=null)indicator.setText((s.contains("MIC")?"Mic ":"")+(s.contains("SCREEN")?"Screen":"")+" •");
        for(CheckBox box:new CheckBox[]{micBox,screenBox,floatBox})box.setEnabled(!session.active());
    });}
    public void mic(Consumer<byte[]> f){
        if(checkSelfPermission(RECORD_AUDIO)!=PERMISSION_GRANTED)throw new SecurityException();
        AudioRecord rec=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,Math.max(6400,AudioRecord.getMinBufferSize(16000,16,2)));
        recorder=rec;rec.startRecording();
        new Thread(()->{byte[] buf=new byte[1600];
            while(recorder==rec){
                int n=rec.read(buf,0,buf.length);
                if(n<=0){if(recorder==rec)stop("Mic interrupted");break;}
                f.accept(Arrays.copyOf(buf,n));
            }
        }).start();
    }
    void listen(){
        try{
            AudioTrack speaker=new AudioTrack.Builder().setAudioFormat(new AudioFormat.Builder().setSampleRate(24000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(4800,AudioTrack.getMinBufferSize(24000,4,2))).build();
            track=speaker;speaker.play();
            while(!Thread.currentThread().isInterrupted()){
                byte[] b=sound.take();long id=audioId;
                for(int i=0;i<b.length&&audioId==id;i+=960)speaker.write(b,i,Math.min(960,b.length-i));
            }
        }catch(InterruptedException ignored){}catch(Exception e){runOnUiThread(()->status.setText("Speaker unavailable"));}
        finally{if(track!=null)track.release();track=null;}
    }
    public void play(byte[] b){sound.offer(b);}
    public void silence(){audioId++;sound.clear();AudioTrack t=track;if(t!=null)try{t.pause();t.flush();t.play();}catch(IllegalStateException ignored){}}
    public void endCapture(){
        AudioRecord r=recorder;recorder=null;if(r!=null){try{r.stop();}catch(Exception ignored){}r.release();}
        Capture c=capture;capture=null;if(c!=null)c.finishCapture();
        runOnUiThread(()->{remove(pill);pill=null;indicator=null;});
    }
    public boolean requiresConsent(){return true;}
    public byte[] frame()throws Exception{
        Capture c=capture;
        if(c==null||!getSystemService(PowerManager.class).isInteractive()||getSystemService(KeyguardManager.class).isKeyguardLocked()
            ||pill!=null&&!Settings.canDrawOverlays(this))throw new SecurityException();
        return c.read();
    }
    void overlay(View v,int gravity,int x,int y,boolean passive){
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|(passive?WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE:0),PixelFormat.TRANSLUCENT);
        lp.gravity=gravity;lp.x=x;lp.y=y;getWindowManager().addView(v,lp);
    }
    void remove(View v){if(v!=null&&v.isAttachedToWindow())getWindowManager().removeView(v);}
    public void release(){target="";runOnUiThread(()->{remove(review);review=null;remove(ring);ring=null;});}
    public void approve(Action a,Consumer<Boolean> result){
        runOnUiThread(()->{
            Access access=Access.enabled;
            if(access==null||pill==null||!Settings.canDrawOverlays(this)||!session.active()){
                stop("Need Accessibility and Float for actions");return;
            }
            target=access.current();
            if(target.isEmpty()){stop("Target unavailable");return;}
            LinearLayout box=column();box.setBackgroundColor(Color.WHITE);
            box.addView(label("Check "+target+" • deny sensitive actions\n"+a.preview));
            for(boolean yes:new boolean[]{false,true})box.addView(button(yes?"Approve once":"Deny",()->{
                remove(box);review=null;result.accept(yes);
            }));
            review=box;
            try{overlay(box,Gravity.CENTER,0,0,false);}catch(Exception e){stop("Overlay denied");}
        });
    }
    public void execute(Action a,BooleanSupplier valid)throws Exception{
        Thread.sleep(200);Capture c=capture;Access service=Access.enabled;
        if(c==null||service==null||!valid.getAsBoolean()||!target.equals(service.current()))throw new SecurityException();
        if(a.op.equals("mark")){
            runOnUiThread(()->{
                if(!valid.getAsBoolean())return;
                TextView v=label("◎");v.setTextColor(0xff0077ff);v.setTextSize(34);ring=v;
                try{overlay(v,Gravity.TOP|Gravity.LEFT,Action.pixel(a.x,0,c.width)-dp(17),Action.pixel(a.y,0,c.height)-dp(20),true);
                    v.postDelayed(()->remove(v),950);}catch(Exception e){stop("Overlay revoked");}
            });
        }else service.act(a,target,c.width,c.height,valid);
        c.invalidate();
    }
}
