package dev.gamadive;

import android.accessibilityservice.*;
import android.view.accessibility.*;
import android.graphics.*;
import android.os.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

public final class Access extends AccessibilityService {
    static volatile Access enabled;
    protected void onServiceConnected(){enabled=this;}
    public void onAccessibilityEvent(AccessibilityEvent e){}
    public void onInterrupt(){Home.stop("Accessibility interrupted");}
    public void onDestroy(){enabled=null;Home.stop("Controls disconnected");super.onDestroy();}
    String current(){
        AccessibilityNodeInfo n=getRootInActiveWindow();
        if(n==null||n.getPackageName()==null)return "";
        String name=n.getPackageName().toString();
        AccessibilityNodeInfo edit=n.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if(name.equals(getPackageName())||name.contains("permissioncontroller")||name.equals("com.android.settings")
            ||name.equals("com.android.systemui")||edit!=null&&edit.isPassword())return "";
        return name;
    }
    String summary(){
        String app=current();if(app.isEmpty())return "Target unavailable";
        AccessibilityNodeInfo root=getRootInActiveWindow();
        AccessibilityNodeInfo node=root==null?null:root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        return "Foreground "+app+" • "+(node!=null&&node.isEditable()&&!node.isPassword()?"editable field focused":"no editable focus");
    }
    void act(Action a,String target,int w,int h,BooleanSupplier active,Rect blocked)throws Exception{
        if(target.isEmpty()||!target.equals(current())||!active.getAsBoolean())throw new SecurityException();
        if(a.op.equals("type")){
            AccessibilityNodeInfo node=getRootInActiveWindow().findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if(node==null||!node.isEditable()||node.isPassword()||!node.isVisibleToUser())throw new SecurityException();
            Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,a.text);
            if(!active.getAsBoolean()||!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))throw new IllegalStateException();
            return;
        }
        Path path=new Path();
        int x=Action.pixel(a.x,0,w),y=Action.pixel(a.y,0,h);
        path.moveTo(x,y);
        switch(a.op){
            case "click": break;
            case "drag":path.lineTo(Action.pixel(a.x2,0,w),Action.pixel(a.y2,0,h));break;
            case "scroll":path.lineTo(x,Math.max(1,Math.min(h-2,y-a.amount*h/10)));break;
            default:throw new UnsupportedOperationException();
        }
        RectF pathBox=new RectF();path.computeBounds(pathBox,true);pathBox.inset(-4,-4);
        if(RectF.intersects(pathBox,new RectF(blocked)))throw new SecurityException();
        GestureDescription gesture=new GestureDescription.Builder().addStroke(
            new GestureDescription.StrokeDescription(path,0,a.op.equals("click")?60:280)).build();
        CompletableFuture<Boolean> done=new CompletableFuture<>();
        if(!active.getAsBoolean()||!dispatchGesture(gesture,new GestureResultCallback(){
            public void onCompleted(GestureDescription g){done.complete(true);}
            public void onCancelled(GestureDescription g){done.complete(false);}
        },new Handler(Looper.getMainLooper()))||!done.get(2,TimeUnit.SECONDS))throw new IllegalStateException();
    }
}
