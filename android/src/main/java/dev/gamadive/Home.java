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
    TextView reply,overlayReply;
    final Handler ui=new Handler(Looper.getMainLooper());
    final Runnable dismiss=()->{reply.setVisibility(View.GONE);if(overlayReply!=null)overlayReply.setVisibility(View.GONE);};
    final Runnable clearIdle=()->{if(!session.active())status.setText("");};
    View pill,review,ring;
    BotCursorView aiCursor;
    float lastCursorX=-1,lastCursorY=-1;
    TextView indicator;
    volatile String target="";
    volatile boolean starting,consent,background;
    static final int ACCENT=0xff00c6ff;
    Typeface boldResponseFont(){
        try{return Typeface.create("sans-serif-black",Typeface.BOLD);}
        catch(Exception e){return Typeface.create(Typeface.SANS_SERIF,Typeface.BOLD);}
    }
    android.graphics.drawable.GradientDrawable roundStroke(int color,int radius,int strokeColor,int strokeDp){
        android.graphics.drawable.GradientDrawable bg=round(color,radius);
        bg.setStroke(dp(strokeDp),strokeColor);
        return bg;
    }
    class BotCursorView extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path arrow=new Path();
        float pulse;
        BotCursorView(){
            super(Home.this);
            float d=getResources().getDisplayMetrics().density;
            arrow.moveTo(8*d,8*d);
            arrow.lineTo(8*d,30*d);
            arrow.lineTo(14*d,24*d);
            arrow.lineTo(19*d,33*d);
            arrow.lineTo(23*d,31*d);
            arrow.lineTo(18*d,22*d);
            arrow.lineTo(26*d,22*d);
            arrow.close();
        }
        void ripple(){
            pulse=1f;
            android.animation.ValueAnimator a=android.animation.ValueAnimator.ofFloat(1f,0f);
            a.setDuration(420);
            a.addUpdateListener(an->{pulse=(float)an.getAnimatedValue();invalidate();});
            a.start();
        }
        protected void onDraw(Canvas c){
            super.onDraw(c);
            float d=getResources().getDisplayMetrics().density;
            if(pulse>0f){
                float r=(8f+(1f-pulse)*22f)*d;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.6f*d);
                paint.setColor(Color.argb((int)(220*pulse),0,198,255));
                c.drawCircle(8*d,8*d,r,paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x880a1428);
            c.save();c.translate(1.2f*d,1.5f*d);c.drawPath(arrow,paint);c.restore();
            paint.setShader(new LinearGradient(8*d,8*d,26*d,33*d,0xff00c6ff,0xff2067f5,Shader.TileMode.CLAMP));
            c.drawPath(arrow,paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f*d);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(WHITE);
            c.drawPath(arrow,paint);
        }
    }
    void animateCursor(float toX,float toY,boolean ripple){
        runOnUiThread(()->{
            if(!Settings.canDrawOverlays(this))return;
            int size=dp(56);
            int pad=dp(8);
            if(aiCursor==null||!aiCursor.isAttachedToWindow()){
                aiCursor=new BotCursorView();
                WindowManager.LayoutParams lp=new WindowManager.LayoutParams(size,size,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
                lp.gravity=Gravity.TOP|Gravity.LEFT;
                float startX=lastCursorX>=0?lastCursorX:Math.max(0,toX-dp(40));
                float startY=lastCursorY>=0?lastCursorY:Math.max(0,toY-dp(40));
                lp.x=Math.round(startX-pad);lp.y=Math.round(startY-pad);
                try{getWindowManager().addView(aiCursor,lp);}catch(Exception e){aiCursor=null;return;}
                lastCursorX=startX;lastCursorY=startY;
            }
            final float fromX=lastCursorX,fromY=lastCursorY;
            android.animation.ValueAnimator anim=android.animation.ValueAnimator.ofFloat(0f,1f);
            anim.setDuration(240);
            anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
            anim.addUpdateListener(a->{
                if(aiCursor==null||!aiCursor.isAttachedToWindow())return;
                float f=(float)a.getAnimatedValue();
                float nx=fromX+(toX-fromX)*f,ny=fromY+(toY-fromY)*f;
                WindowManager.LayoutParams lp=(WindowManager.LayoutParams)aiCursor.getLayoutParams();
                lp.x=Math.round(nx-pad);lp.y=Math.round(ny-pad);
                try{getWindowManager().updateViewLayout(aiCursor,lp);}catch(Exception ignored){}
                lastCursorX=nx;lastCursorY=ny;
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter(){
                public void onAnimationEnd(android.animation.Animator a){if(ripple&&aiCursor!=null)aiCursor.ripple();}
            });
            anim.start();
        });
    }
    void hideCursor(){
        runOnUiThread(()->{remove(aiCursor);aiCursor=null;lastCursorX=-1;lastCursorY=-1;});
    }
    int dp(int n){return (int)(getResources().getDisplayMetrics().density*n);}
    LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    LinearLayout column(){LinearLayout c=row();c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(14),dp(14),dp(14),dp(14));return c;}
    TextView label(String s){TextView t=new TextView(this);t.setText(s);t.setTextSize(16);t.setTextColor(0xff142552);return t;}
    static final int INK=0xff1b2338,GRAY=0xff667288,WHITE=Color.WHITE;
    LinearLayout options,composer;
    FrameLayout botOrb;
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
            p.setColor(mode.equals("Pause")?WHITE:INK);
            if(mode.equals("Stop")||mode.equals("Send")||mode.equals("Microphone")){
                p.setColor(mode.equals("Stop")?0xffbc343d:0xff2067b7);c.drawCircle(0,0,isPressed()?14:16,p);p.setColor(WHITE);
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
        botOrb.setVisibility(small?View.VISIBLE:View.GONE);
        if(small){options.setVisibility(View.GONE);history.setVisibility(View.GONE);input.clearFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);}
        
        smallStop.setVisibility(small&&session.active()?View.VISIBLE:View.GONE);
    }
    Glyph smallStop;
    void updateButtons(){
        boolean active=session.active(),typing=!input.getText().toString().trim().isEmpty();
        primary.mode(typing?"Send":active?"Disconnect voice":"Microphone");
        primary.setVisibility(active&&!typing&&!micBox.isChecked()?View.GONE:View.VISIBLE);
        halt.mode(active?"Stop":"Close");collapse.setVisibility(View.VISIBLE);
        if(smallStop!=null)smallStop.setVisibility(compact&&active?View.VISIBLE:View.GONE);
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
        botOrb=new FrameLayout(this);
        botOrb.setBackground(roundStroke(0xf0121c30,34,0xcc38bdf8,2));
        botOrb.setElevation(dp(6));
        botOrb.setContentDescription("GamaDive");
        mascot=dot();
        mascot.setPadding(dp(8),dp(8),dp(8),dp(8));
        botOrb.addView(mascot,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        botOrb.setOnClickListener(v->fold(false));
        botOrb.setOnHoverListener((v,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_HOVER_ENTER)fold(false);
            return false;
        });
        body.addView(botOrb,dp(64),dp(64));
        composer=row();composer.setPadding(dp(5),0,dp(6),0);
        composer.setBackground(round(0xfffcfdff,30));composer.setElevation(dp(5));
        ImageView handle=dot();handle.setOnClickListener(v->options.setVisibility(options.isShown()?View.GONE:View.VISIBLE));
        movable(handle,false);composer.addView(handle,dp(36),dp(40));
        input=new EditText(this);input.setHint("Ask GamaDive");input.setTextColor(INK);input.setHintTextColor(GRAY);
        input.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));input.setTextSize(15);
        input.setBackground(null);input.setPadding(dp(4),0,0,0);input.setSingleLine();
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        input.setOnEditorActionListener((v,id,event)->{if(input.length()>0)send();return true;});
        composer.addView(input,new LinearLayout.LayoutParams(0,-1,1));
        composer.addView(new Glyph("Options",()->options.setVisibility(options.isShown()?View.GONE:View.VISIBLE)));
        composer.addView(collapse=new Glyph("Compact",()->fold(true)));
        composer.addView(primary=new Glyph("Microphone",this::send));
        composer.addView(halt=new Glyph("Close",()->{if(session.active()||starting)stop("Stopped");else finish();}));
        body.addView(composer,-1,dp(50));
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
        screenBox.setOnCheckedChangeListener((v,on)->{input.setHint(on?"Control screen":"Ask GamaDive");if(on)floatBox.setChecked(true);});
        option("Start session",this::start);option("Settings",this::settings);
        option("Pause",session::pause);option("Correct request",()->{session.pause();options.setVisibility(View.GONE);input.requestFocus();});
        option("Show / hide history",()->{options.setVisibility(View.GONE);history.setVisibility(history.isShown()?View.GONE:View.VISIBLE);});
        option("Clear transcript",session::clear);
        option("Accessibility settings",()->{
            if(!session.active())new AlertDialog.Builder(this).setMessage(R.string.disclosure)
                .setPositiveButton("Continue",(d,i)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).setNegativeButton("Cancel",null).show();
            else status.setText("Stop before changing permissions");
        });
        option("Allow floating controls",()->{if(!session.active())startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));else status.setText("Stop before changing permissions");});
        LinearLayout.LayoutParams sheet=new LinearLayout.LayoutParams(-1,-2);sheet.topMargin=dp(10);body.addView(options,sheet);
        body.addView(reply=bubble(),sheet);history=label("");history.setTextColor(0xfff1f5f9);
        history.setTypeface(boldResponseFont());history.setTextSize(15);
        history.setBackground(roundStroke(0xf00e172a,18,0x8838bdf8,1));history.setPadding(dp(16),dp(14),dp(16),dp(14));
        history.setVisibility(View.GONE);body.addView(history,sheet);
        fold(true);updateButtons();
        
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
        CheckBox autoStartBox=check("Start automatically on boot");
        autoStartBox.setChecked(vault.prefs.getBoolean("autoStart",true));
        box.addView(autoStartBox);
        ScrollView fields=new ScrollView(this);fields.addView(box);
        box.addView(label("Permissions are asked once at setup. Audio and frames go to Google."));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("GamaDive settings").setView(fields).setPositiveButton("Save",(d,i)->{
            try{
                if(secret.length()>0)vault.put("key",secret.getText().toString().trim());
                vault.put("note",note.getText().toString());
                vault.prefs.edit().putString("model",model.getText().toString().trim())
                    .putBoolean("autoStart",autoStartBox.isChecked()).apply();
            }catch(Exception e){status.setText("Keystore unavailable");}
        }).setNeutralButton("Forget all",(d,i)->{vault.prefs.edit().clear().apply();session.clear();}).setNegativeButton("Cancel",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.getWindow().setBackgroundDrawable(round(WHITE,24));dialog.show();
    }
    void start(){
        if(starting||session.active())return;
        if(!vault.prefs.contains("key")){settings();return;}
        boolean mic=micBox.isChecked(),screen=screenBox.isChecked();
        if(screen&&(Access.enabled==null||!floatBox.isChecked())){status.setText("Enable Accessibility and Floating controls for screen actions");return;}
        if(floatBox.isChecked()&&!Settings.canDrawOverlays(this)){status.setText("Allow floating controls first");return;}
        if(!mic&&!screen){begin(null,false,false);return;}
        ArrayList<String> ask=new ArrayList<>();
        if(mic&&checkSelfPermission(RECORD_AUDIO)!=PERMISSION_GRANTED)ask.add(RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(POST_NOTIFICATIONS)!=PERMISSION_GRANTED)ask.add(POST_NOTIFICATIONS);
        if(!ask.isEmpty()){requestPermissions(ask.toArray(new String[0]),4);return;}
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){status.setText("Enable notifications first");return;}
        Runnable proceed=()->{
            starting=true;
            if(screen){
                consent=true;
                MediaProjectionManager m=getSystemService(MediaProjectionManager.class);
                Intent req=Build.VERSION.SDK_INT>=34?m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):m.createScreenCaptureIntent();
                startActivityForResult(req,7);
            }else launch(null);
        };
        if(vault.prefs.getBoolean("oneTimeConsent",false)){
            proceed.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle("One-time permission")
            .setMessage("Allow GamaDive to access your screen and microphone? You will only be asked this once.")
            .setNegativeButton("Cancel",null).setPositiveButton("Allow once",(d,i)->{
                vault.prefs.edit().putBoolean("oneTimeConsent",true).apply();
                proceed.run();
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
                LinearLayout stack=column();stack.setGravity(Gravity.CENTER_HORIZONTAL);
                stack.setPadding(0,0,0,0);stack.addView(bar,-2,-2);stack.addView(overlayReply=bubble(),-2,-2);
                pill=stack;overlay(stack,Gravity.TOP|Gravity.CENTER_HORIZONTAL,0,dp(14),false);
                icon.setOnClickListener(v->bar.performClick());movable(icon,true);
                stack.setVisibility(background?View.VISIBLE:View.GONE);
            }
        }catch(Exception e){stop("Check key or overlay permission");}
    }
    static void stop(String why){Home h=current;if(h!=null){h.starting=false;h.session.stop(why);}}
    protected void onStop(){super.onStop();background=true;if(pill!=null)pill.setVisibility(View.VISIBLE);if(!consent&&capture==null&&session.active())stop("Paused in background");}
    protected void onResume(){super.onResume();background=false;if(pill!=null)pill.setVisibility(View.GONE);if(pill!=null&&!Settings.canDrawOverlays(this))stop("Overlay revoked");}
    public void onConfigurationChanged(Configuration cfg){super.onConfigurationChanged(cfg);getWindow().setLayout(Math.min(dp(460),getResources().getDisplayMetrics().widthPixels),-2);if(capture!=null)stop("Display changed • restart");}
    protected void onDestroy(){if(current==this)current=null;hideCursor();session.dispose();ui.removeCallbacksAndMessages(null);super.onDestroy();}
    public void show(String s,String text){runOnUiThread(()->{
        boolean listening=s.startsWith("Listening")&&!status.getText().toString().startsWith("Listening");
        status.setText(s);history.setText(text);updateButtons();
        if(text.isEmpty())history.setVisibility(View.GONE);
        ui.removeCallbacks(clearIdle);if(s.equals("Stopped"))ui.postDelayed(clearIdle,3000);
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
    public void callout(String message){ui.post(()->{
        ui.removeCallbacks(dismiss);
        if(message.isBlank()){dismiss.run();return;}
        for(TextView v:new TextView[]{reply,overlayReply})if(v!=null){
            v.setText(message);v.setVisibility(View.VISIBLE);
        }
        ui.postDelayed(dismiss,15000);
    });}
    public void handoff(){ui.post(()->{
        if(session.active()&&screenBox.isChecked()&&!background)moveTaskToBack(true);
    });}
    public String context(){Access a=Access.enabled;return a==null?"No accessibility":a.summary();}
    TextView bubble(){
        TextView v=label("");v.setTextColor(WHITE);v.setTextSize(16);v.setLineSpacing(dp(3),1);
        v.setTypeface(boldResponseFont());
        v.setMaxLines(6);v.setMaxWidth(dp(330));v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setPadding(dp(16),dp(12),dp(16),dp(12));
        v.setBackground(roundStroke(0xf20e172a,18,0xcc38bdf8,2));
        v.setElevation(dp(8));
        v.setVisibility(View.GONE);return v;
    }
    void movable(View grip,boolean floating){
        grip.setOnTouchListener(new View.OnTouchListener(){
            float startX,startY;int x,y;boolean moved;
            public boolean onTouch(View v,MotionEvent e){
                View view=floating?pill:getWindow().getDecorView();
                if(view==null)return false;
                WindowManager.LayoutParams lp=floating?(WindowManager.LayoutParams)view.getLayoutParams():getWindow().getAttributes();
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){x=lp.x;y=lp.y;startX=e.getRawX();startY=e.getRawY();moved=false;return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
                    Rect bounds=getWindowManager().getMaximumWindowMetrics().getBounds();
                    int dx=Math.round(e.getRawX()-startX),dy=Math.round(e.getRawY()-startY);
                    if(!moved&&Math.abs(dx)+Math.abs(dy)<dp(6))return true;
                    moved=true;
                    int side=Math.max(0,(bounds.width()-view.getWidth())/2);
                    lp.x=Math.max(-side,Math.min(side,x+dx));lp.y=Math.max(0,Math.min(y+dy,bounds.height()-view.getHeight()-dp(72)));
                    if(floating)getWindowManager().updateViewLayout(view,lp);else getWindow().setAttributes(lp);
                }
                if(e.getActionMasked()==MotionEvent.ACTION_UP&&!moved)v.performClick();
                return true;
            }
        });
    }
    public void endCapture(){
        AudioRecord r=recorder;recorder=null;if(r!=null){try{r.stop();}catch(Exception ignored){}r.release();}
        Capture c=capture;capture=null;if(c!=null)c.finishCapture();
        hideCursor();
        runOnUiThread(()->{remove(pill);pill=null;indicator=null;overlayReply=null;});
    }
    public boolean requiresConsent(){return true;}
    public byte[] frame()throws Exception{
        Capture c=capture;
        if(c==null||!getSystemService(PowerManager.class).isInteractive()||getSystemService(KeyguardManager.class).isKeyguardLocked()
            ||pill!=null&&!Settings.canDrawOverlays(this))throw new SecurityException();
        if(!background)return null;
        Access access=Access.enabled;
        if(access==null)throw new SecurityException();
        String currentApp=access.current();
        if(currentApp.isEmpty())return null;
        Rect blocked=overlayBounds();
        byte[] frame=c.read(blocked);
        if(frame!=null)observedApp=currentApp;
        return frame;
    }
    volatile String observedApp="";
    Rect overlayBounds()throws Exception{
        CompletableFuture<Rect> area=new CompletableFuture<>();
        ui.post(()->{Rect b=new Rect();if(pill!=null&&pill.isShown()){
            int[] pos=new int[2];pill.getLocationOnScreen(pos);
            b.set(pos[0],pos[1],pos[0]+pill.getWidth(),pos[1]+pill.getHeight());
        }area.complete(b);});
        return area.get(1,TimeUnit.SECONDS);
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
            if(target.isEmpty()||!target.equals(observedApp)){stop("Target unavailable");return;}
            LinearLayout box=column();box.setBackground(round(WHITE,22));
            box.addView(label("Check "+target+" • deny sensitive actions\n"+a.preview));
            for(boolean yes:new boolean[]{false,true})box.addView(button(yes?"Approve once":"Deny",()->{
                remove(box);review=null;result.accept(yes);
            }));
            review=box;
            try{overlay(box,Gravity.CENTER_HORIZONTAL|(a.y>500?Gravity.TOP:Gravity.BOTTOM),0,dp(52),false);}catch(Exception e){stop("Overlay denied");}
        });
    }
    public void execute(Action a,BooleanSupplier valid)throws Exception{
        Thread.sleep(200);Capture c=capture;Access service=Access.enabled;
        if(c==null||service==null||!valid.getAsBoolean()||!target.equals(service.current()))throw new SecurityException();
        int px=Action.pixel(a.x,0,c.width),py=Action.pixel(a.y,0,c.height);
        if(a.op.equals("mark")){
            animateCursor(px,py,true);
            runOnUiThread(()->{
                if(!valid.getAsBoolean())return;
                TextView v=label("◎");v.setTextColor(0xff00c6ff);v.setTextSize(34);ring=v;
                try{overlay(v,Gravity.TOP|Gravity.LEFT,px-dp(17),py-dp(20),true);
                    v.postDelayed(()->remove(v),950);}catch(Exception e){stop("Overlay revoked");}
            });
        }else{
            if(!background||!target.equals(observedApp))throw new SecurityException();
            if(!a.op.equals("type")){
                animateCursor(px,py,true);
                Thread.sleep(260);
            }
            service.act(a,target,c.width,c.height,valid,overlayBounds());
            if(a.op.equals("drag")){
                animateCursor(Action.pixel(a.x2,0,c.width),Action.pixel(a.y2,0,c.height),false);
            }else if(a.op.equals("scroll")){
                animateCursor(px,Math.max(1,Math.min(c.height-2,py-a.amount*c.height/10)),false);
            }
        }
        c.invalidate();
    }
}
