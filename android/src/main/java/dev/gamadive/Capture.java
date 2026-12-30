package dev.gamadive;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.view.*;
import java.io.*;

public final class Capture extends Service {
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private long minTimestamp;
    synchronized void invalidate(){minTimestamp=System.nanoTime();}
    int width,height;
    boolean running;
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent intent,int flags,int id){
        Home owner=Home.current;
        if(intent==null||owner==null||"stop".equals(intent.getAction())){
            Home.stop("Stopped");stopSelf();return START_NOT_STICKY;
        }
        boolean mic=intent.getBooleanExtra("mic",false);
        Intent grant=intent.getParcelableExtra("grant");
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("live","Active session",NotificationManager.IMPORTANCE_LOW));
            int immutable=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Home.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),immutable);
            PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,Capture.class).setAction("stop"),immutable);
            Notification note=new Notification.Builder(this,"live").setContentTitle("GamaDive • "+(mic?"Mic ":"")+(grant!=null?"Screen":""))
                .setContentText("Live session • tap to return").setSmallIcon(R.drawable.gamadive)
                .setOngoing(true).setContentIntent(open).addAction(new Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this,R.drawable.gamadive),"Stop",stop).build()).build();
            startForeground(9,note,(mic?ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE:0)|
                (grant!=null?ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION:0));
            running=true;
            if(grant!=null){
                projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,grant);
                Rect b=owner.getWindowManager().getMaximumWindowMetrics().getBounds();width=b.width();height=b.height();
                projection.registerCallback(new MediaProjection.Callback(){
                    public void onStop(){if(running)Home.stop("Sharing revoked");}
                    public void onCapturedContentResize(int w,int h){
                        if(running&&(w!=width||h!=height))Home.stop("Size changed • restart with full display");
                    }
                },new Handler(getMainLooper()));
                reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
                display=projection.createVirtualDisplay("GamaDive",width,height,getResources().getDisplayMetrics().densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,null);
            }
            owner.begin(this,mic,grant!=null);
        }catch(Exception denied){Home.stop("Capture denied • check permissions");stopSelf();}
        return START_NOT_STICKY;
    }
    synchronized byte[] read(Rect mask)throws IOException{
        if(reader==null||!running)throw new IOException();
        try(Image img=reader.acquireLatestImage()){
            if(img==null||img.getTimestamp()<=minTimestamp){
                
                return null;
            }
            Image.Plane plane=img.getPlanes()[0];
            Bitmap padded=Bitmap.createBitmap(plane.getRowStride()/plane.getPixelStride(),height,Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(plane.getBuffer());
            if(!mask.isEmpty()){Paint cover=new Paint();cover.setColor(Color.BLACK);new Canvas(padded).drawRect(mask,cover);}
            Bitmap clipped=Bitmap.createBitmap(padded,0,0,width,height);
            int w=width*1000/Math.max(width,height);
            Bitmap b=Bitmap.createScaledBitmap(clipped,w,height*w/width,true);
            int visible=0;
            for(int y=0;y<b.getHeight();y+=12)for(int x=0;x<w;x+=12)if((b.getPixel(x,y)&0xffffff)!=0)visible++;
            if(visible<30)throw new IOException();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG,72,out);
            b.recycle();if(b!=clipped)clipped.recycle();if(clipped!=padded)padded.recycle();
            return out.toByteArray();
        }
    }
    synchronized void finishCapture(){
        running=false;
        if(display!=null)display.release();
        if(reader!=null)reader.close();
        if(projection!=null)projection.stop();
        display=null;reader=null;projection=null;
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    public void onDestroy(){if(running)Home.stop("Sharing stopped");finishCapture();super.onDestroy();}
}
