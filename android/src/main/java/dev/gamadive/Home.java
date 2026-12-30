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
    static final int INK=0xff1b2338,GRAY=0xff667288,WHITE=Color.WHITE;
    LinearLayout options,composer;
    Glyph primary,halt,collapse;
    ImageView mascot;
    ScrollView scroll;
    String queued="";
    boolean compact;
    android.graphics.drawable.GradientDrawable round(int color,int radius){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(radius));bg.setColor(color);return bg;
    }
    ImageView dot(){
        ImageView face=new ImageView(this);
        try(java.io.InputStream asset=getAssets().open("dot3.png")){face.setImageBitmap(BitmapFactory.decodeStream(asset));}catch(Exception ignored){}
        face.setContentDescription("GamaDive");return face;
    }
    class Glyph extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        String mode;
        Glyph(String name,Runnable action){
            super(Home.this);setFilterTouchesWhenObscured(true);setFocusable(true);
            setOnClickListener(v->action.run());mode(name);
            setLayoutParams(new LinearLayout.LayoutParams(dp(44),dp(48)));
        }
        void mode(String s){mode=s;setContentDescription(s);invalidate();}
        protected void onDraw(Canvas c){
            super.onDraw(c);c.translate(getWidth()/2f,getHeight()/2f);
            float scale=getResources().getDisplayMetrics().density;c.scale(scale,scale);
            Paint p=paint;p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.FILL);
            p.setColor(WHITE);
            if(mode.equals("Stop")||mode.equals("Send")||mode.equals("Microphone")){
                c.drawCircle(0,0,isPressed()?16:18,p);p.setColor(0xff405583);
            }
            switch(mode){
                case "Options":for(int i=-7;i<=7;i+=7)c.drawCircle(i,0,1.9f,p);break;
                case "Stop":c.drawRoundRect(-6,-6,6,6,2,2,p);break;
                case "Pause":c.drawLine(-3,-6,-3,6,p);c.drawLine(3,-6,3,6,p);break;
                case "Send":c.drawLine(0,8,0,-8,p);c.drawLine(-7,-1,0,-8,p);c.drawLine(7,-1,0,-8,p);break;
                case "Microphone":
                    p.setStyle(Paint.Style.STROKE);c.drawRoundRect(-4,-10,4,3,5,5,p);
                    c.drawArc(-8,-6,8,7,0,180,false,p);c.drawLine(0,7,0,10,p);break;
                case "Compact":c.drawLine(-5,2,0,-3,p);c.drawLine(0,-3,5,2,p);break;
                case "Close":c.drawLine(-5,-5,5,5,p);c.drawLine(-5,5,5,-5,p);break;
                default:
                    for(int i=-8;i<=8;i+=4){float h=(float)(2+6*Math.abs(Math.sin(i+SystemClock.uptimeMillis()/170.0)));c.drawLine(i,-h,i,h,p);}
                    postInvalidateDelayed(80);
            }
        }
    }
    Button button(String s,Runnable fn){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(INK);b.setTextSize(15);
        b.setBackground(round(0xfff2f5fb,18));b.setPadding(dp(14),dp(8),dp(14),dp(8));b.setStateListAnimator(null);
        b.setFilterTouchesWhenObscured(true);b.setOnClickListener(v->fn.run());return b;
    }
    CheckBox check(String s){CheckBox c=new CheckBox(this);c.setText(s);c.setTextColor(INK);return c;}
    void option(String label,Runnable action){
        Button b=button(label,action);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(44));lp.topMargin=dp(6);
        options.addView(b,lp);
    }
    void fold(boolean small){
        compact=small;
        composer.setVisibility(small?View.GONE:View.VISIBLE);
        mascot.setVisibility(small?View.VISIBLE:View.GONE);
        if(small){options.setVisibility(View.GONE);history.setVisibility(View.GONE);input.clearFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);}
        else if(history.length()>0)history.setVisibility(View.VISIBLE);
        smallStop.setVisibility(small?View.VISIBLE:View.GONE);
    }
    Glyph smallStop;
    void updateButtons(){
        boolean active=session.active(),typing=!input.getText().toString().trim().isEmpty();
        primary.mode(typing?"Send":active?"Disconnect voice":"Microphone");
        primary.setVisibility(active&&!typing&&!micBox.isChecked()?View.GONE:View.VISIBLE);
        halt.mode(active?"Stop":"Close");collapse.setVisibility(active?View.VISIBLE:View.GONE);
        if(!active&&compact)fold(false);
    }
    void send(){
        if(starting)return;
        if(input.getText().toString().trim().isEmpty()){
            if(session.active())stop("Stopped");
            else{micBox.setChecked(true);start();}
        }else if(session.active()){
            if(session.submit(input.getText().toString()))input.setText("");
        }else{micBox.setChecked(false);start();}
    }
    public void onCreate(Bundle state){
        super.onCreate(state);current=this;vault=new Vault(this);
        Window w=getWindow();w.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);w.setBackgroundDrawableResource(android.R.color.transparent);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        scroll=new ScrollView(this);LinearLayout body=column();body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(dp(10),dp(10),dp(10),dp(18));scroll.addView(body);setContentView(scroll);
        w.setLayout(Math.min(dp(460),getResources().getDisplayMetrics().widthPixels),-2);
        mascot=dot();mascot.setOnClickListener(v->fold(false));body.addView(mascot,dp(72),dp(70));mascot.setVisibility(View.GONE);
        composer=row();composer.setPadding(dp(5),0,dp(6),0);
        android.graphics.drawable.GradientDrawable glass=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xf5699dbf,0xfa6376af});
        glass.setCornerRadius(dp(32));glass.setStroke(dp(1),0x66ffffff);composer.setBackground(glass);composer.setElevation(dp(6));
        composer.addView(new Glyph("Options",()->options.setVisibility(options.isShown()?View.GONE:View.VISIBLE)));
        input=new EditText(this);input.setHint("Talk or type");input.setTextColor(WHITE);input.setHintTextColor(0xf2ffffff);
        input.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));input.setTextSize(17);
        input.setBackground(null);input.setPadding(dp(4),0,0,0);input.setSingleLine();
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v,id,event)->{if(input.length()>0)send();return true;});
        composer.addView(input,new LinearLayout.LayoutParams(0,-1,1));
        composer.addView(collapse=new Glyph("Compact",()->fold(true)));
        composer.addView(primary=new Glyph("Microphone",this::send));
        composer.addView(halt=new Glyph("Close",()->{if(session.active()||starting)stop("Stopped");else finish();}));
        body.addView(composer,-1,dp(56));
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void afterTextChanged(android.text.Editable e){updateButtons();}
            public void beforeTextChanged(CharSequence s,int i,int j,int k){}
            public void onTextChanged(CharSequence s,int i,int j,int k){}
        });
        LinearLayout badge=row();badge.setBackground(round(0xe6222530,25));badge.setPadding(dp(14),0,dp(10),0);
        status=label("");badge.setVisibility(View.GONE);status.addTextChangedListener(new android.text.TextWatcher(){
            public void afterTextChanged(android.text.Editable e){badge.setVisibility(e.length()>0?View.VISIBLE:View.GONE);}
            public void beforeTextChanged(CharSequence s,int i,int j,int k){}
            public void onTextChanged(CharSequence s,int i,int j,int k){}
        });status.setTextSize(13);status.setTextColor(WHITE);status.setPadding(0,dp(9),dp(4),dp(9));
        badge.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        badge.addView(smallStop=new Glyph("Stop",()->stop("Stopped")));
        smallStop.setVisibility(View.GONE);badge.setOnClickListener(v->fold(false));
        LinearLayout.LayoutParams wrap=new LinearLayout.LayoutParams(-2,-2);wrap.topMargin=dp(8);body.addView(badge,wrap);
        options=column();options.setBackground(round(WHITE,24));options.setVisibility(View.GONE);
        LinearLayout head=row();head.addView(dot(),dp(42),dp(42));TextView title=label("  GamaDive");title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title);options.addView(head);
        micBox=check("Microphone");screenBox=check("Share screen");floatBox=check("Floating controls");
        options.addView(micBox);options.addView(screenBox);options.addView(floatBox);
        option("Start session",this::start);option("Settings",this::settings);
        option("Pause",session::pause);option("Correct request",()->{session.pause();options.setVisibility(View.GONE);input.requestFocus();});
        option("Clear transcript",session::clear);
        option("Accessibility settings",()->{
            if(!session.active())new AlertDialog.Builder(this).setMessage(R.string.disclosure)
                .setPositiveButton("Continue",(d,i)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).setNegativeButton("Cancel",null).show();
            else status.setText("Stop before changing permissions");
        });
        option("Allow floating controls",()->{if(!session.active())startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));else status.setText("Stop before changing permissions");});
        LinearLayout.LayoutParams sheet=new LinearLayout.LayoutParams(-1,-2);sheet.topMargin=dp(10);body.addView(options,sheet);
        history=label("");history.setTextColor(WHITE);history.setBackground(round(0xf01c1d22,22));history.setPadding(dp(16),dp(14),dp(16),dp(14));
        history.setVisibility(View.GONE);body.addView(history,sheet);updateButtons();
        speaker=new Thread(this::listen);speaker.start();
    }
    void field(LinearLayout box,String name,EditText value){
        TextView title=label(name);title.setTextSize(13);title.setTypeface(Typeface.DEFAULT_BOLD);title.setPadding(0,dp(12),0,dp(5));box.addView(title);
        value.setTextColor(INK);value.setTextSize(15);value.setHintTextColor(GRAY);value.setBackground(round(0xfff1f4f9,14));
        value.setPadding(dp(12),dp(12),dp(12),dp(12));value.setSingleLine();box.addView(value);
    }

    void settings(){
        if(session.active()||starting){status.setText("Stop before changing settings");return;}
        LinearLayout box=column();
        EditText secret=new EditText(this),model=new EditText(this),note=new EditText(this);
        secret.setHint("AI Studio key • blank keeps saved");secret.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        model.setText(vault.prefs.getString("model",Session.MODEL));note.setHint("Private local note");
        try{note.setText(vault.get("note"));}catch(Exception e){status.setText("Cannot read note");}
        field(box,"AI Studio key",secret);field(box,"Live model",model);field(box,"Private note",note);
        ScrollView fields=new ScrollView(this);fields.addView(box);
        box.addView(label("Audio and frames go to Google, use quota and can add latency. No local recordings."));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("GamaDive settings").setView(fields).setPositiveButton("Save",(d,i)->{
            try{
                if(secret.length()>0)vault.put("key",secret.getText().toString().trim());
                vault.put("note",note.getText().toString());vault.prefs.edit().putString("model",model.getText().toString().trim()).apply();
            }catch(Exception e){status.setText("Keystore unavailable");}
        }).setNeutralButton("Forget all",(d,i)->{vault.prefs.edit().clear().apply();session.clear();}).setNegativeButton("Cancel",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.getWindow().setBackgroundDrawable(round(WHITE,24));dialog.show();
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
        super.onRequestPermissionsResult(r,p,grants);status.setText("Check granted permissions • tap mic or send again");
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
            options.setVisibility(View.GONE);queued=mic?"":input.getText().toString();session.start(vault.get("key"),vault.prefs.getString("model",Session.MODEL),mic,screen);
            if(!session.active()){endCapture();return;}
            if(floatBox.isChecked()&&c!=null){
                LinearLayout bar=row();bar.setBackground(round(0xf5222530,30));bar.setPadding(dp(10),0,dp(4),0);
                ImageView icon=dot();bar.addView(icon,dp(38),dp(38));
                indicator=label(" Connecting");indicator.setTextColor(WHITE);indicator.setTextSize(13);indicator.setMaxWidth(dp(160));bar.addView(indicator);
                bar.setOnClickListener(v->{fold(false);startActivity(new Intent(this,Home.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));});
                bar.addView(new Glyph("Pause",session::pause));bar.addView(new Glyph("Stop",()->stop("Stopped")));
                pill=bar;overlay(bar,Gravity.TOP|Gravity.CENTER_HORIZONTAL,0,dp(14),false);
                bar.setVisibility(background?View.VISIBLE:View.GONE);
            }
        }catch(Exception e){stop("Check key or overlay permission");}
    }
    static void stop(String why){Home h=current;if(h!=null){h.starting=false;h.session.stop(why);}}
    protected void onStop(){super.onStop();background=true;if(pill!=null)pill.setVisibility(View.VISIBLE);if(!consent&&capture==null&&session.active())stop("Paused in background");}
    protected void onResume(){super.onResume();background=false;if(pill!=null)pill.setVisibility(View.GONE);if(pill!=null&&!Settings.canDrawOverlays(this))stop("Overlay revoked");}
    public void onConfigurationChanged(Configuration cfg){super.onConfigurationChanged(cfg);getWindow().setLayout(Math.min(dp(460),getResources().getDisplayMetrics().widthPixels),-2);if(capture!=null)stop("Display changed • restart");}
    protected void onDestroy(){if(current==this)current=null;session.dispose();speaker.interrupt();super.onDestroy();}
    public void show(String s,String text){runOnUiThread(()->{
        boolean listening=s.startsWith("Listening")&&!status.getText().toString().startsWith("Listening");
        status.setText(s);history.setText(text);updateButtons();
        history.setVisibility(compact||text.isEmpty()?View.GONE:View.VISIBLE);
        if(!session.active()||s.startsWith("Offline"))queued="";
        if(s.startsWith("Live")&&!queued.isEmpty()){
            String message=queued;queued="";
            if(input.getText().toString().equals(message)&&session.submit(message))input.setText("");
        }
        if(listening&&input.length()==0)fold(true);
        if(indicator!=null)indicator.setText(" "+s);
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
            LinearLayout box=column();box.setBackground(round(WHITE,22));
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


