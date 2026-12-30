package dev.gamadive;

import com.sun.jna.platform.win32.*;
import com.sun.jna.platform.win32.WinDef.*;
import com.sun.jna.platform.win32.WinUser.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.*;
import java.io.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import java.util.function.*;

abstract class WindowsControl implements Port {
    volatile GraphicsDevice display;
    volatile JWindow review;
    volatile HWND target;
    volatile Robot held;
    volatile int keyHeld;
    static boolean down(int key){return User32.INSTANCE.GetAsyncKeyState(key)<0;}
    static HWND focused(){return User32.INSTANCE.GetForegroundWindow();}
    static void require(boolean ok){if(!ok)throw new IllegalStateException();}
    public byte[] frame()throws Exception{
        Rectangle bounds=display.getDefaultConfiguration().getBounds();
        BufferedImage img=new Robot(display).createScreenCapture(bounds);
        int w=Math.min(1152,img.getWidth()), h=w*img.getHeight()/img.getWidth();
        BufferedImage small=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=small.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img,0,0,w,h,null);g.dispose();
        int visible=0;
        for(int y=0;y<h;y+=12)for(int x=0;x<w;x+=12)if((small.getRGB(x,y)&0xffffff)!=0)visible++;
        require(visible>30);
        ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(small,"jpg",out);return out.toByteArray();
    }
    static Point point(Rectangle b,int x,int y){
        return new Point(Action.pixel(x,b.x,b.width),Action.pixel(y,b.y,b.height));
    }
    static void mark(Point p){
        JWindow ring=new JWindow();ring.setFocusableWindowState(false);ring.setAlwaysOnTop(true);
        ring.setBackground(new Color(0,0,0,0));
        ring.setContentPane(new JComponent(){protected void paintComponent(Graphics g){
            g.setColor(new Color(0,187,235));((Graphics2D)g).setStroke(new BasicStroke(4));g.drawOval(4,4,40,40);
        }});
        ring.setBounds(p.x-24,p.y-24,50,50);ring.setVisible(true);
        Timer t=new Timer(850,e->ring.dispose());t.setRepeats(false);t.start();
    }
    public void approve(Action a,Consumer<Boolean> answer){
        target=focused();
        SwingUtilities.invokeLater(()->{
            if(target==null)return;
            JWindow dialog=review=new JWindow();dialog.setAlwaysOnTop(true);dialog.setFocusableWindowState(false);
            JPanel box=new JPanel(new BorderLayout(4,4));
            box.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
            JTextArea text=new JTextArea("Check target and consequences. Deny sensitive actions.\n"+a.preview,5,42);
            text.setLineWrap(true);text.setEditable(false);box.add(text);
            JButton yes=new JButton("Approve once"),no=new JButton("Deny and stop");
            JPanel buttons=new JPanel();buttons.add(no);buttons.add(yes);box.add(buttons,"South");
            for(JButton b:new JButton[]{yes,no})b.addActionListener(e->{dialog.dispose();answer.accept(b==yes);});
            dialog.setContentPane(box);dialog.pack();dialog.setLocationRelativeTo(null);dialog.setVisible(true);
            if(!a.text.isEmpty())return;
            mark(point(display.getDefaultConfiguration().getBounds(),a.x,a.y));
        });
    }
    public synchronized void release(){
        Robot r=held;held=null;target=null;
        if(r!=null){if(keyHeld!=0)r.keyRelease(keyHeld);else r.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);}
        keyHeld=0;
        JWindow w=review;if(w!=null)SwingUtilities.invokeLater(w::dispose);
    }
    private static void unicode(char c){
        INPUT[] pair=(INPUT[])new INPUT().toArray(2);
        for(int i=0;i<2;i++){
            INPUT in=pair[i];in.type=new DWORD(INPUT.INPUT_KEYBOARD);
            in.input.setType(KEYBDINPUT.class);in.input.ki=new KEYBDINPUT();
            in.input.ki.wVk=new WORD(0);in.input.ki.wScan=new WORD(c);
            in.input.ki.dwFlags=new DWORD(4+i*2);in.input.ki.time=new DWORD(0);
            in.input.ki.dwExtraInfo=new BaseTSD.ULONG_PTR(0);
        }
        require(User32.INSTANCE.SendInput(new DWORD(2),pair,pair[0].size()).intValue()==2);
    }
    private void check(BooleanSupplier active){
        require(active.getAsBoolean()&&target!=null&&target.equals(focused())&&!down(16)&&!down(17)&&!down(18)&&!down(91)&&!down(92));
    }
    public void execute(Action a,BooleanSupplier active)throws Exception{
        Thread.sleep(160);check(active);
        Robot r=new Robot(display);
        Rectangle bounds=display.getDefaultConfiguration().getBounds();
        Point p=point(bounds,a.x,a.y),q=point(bounds,a.x2,a.y2);
        for(Window w:Window.getWindows())if(w.isShowing()&&w.isFocused())throw new IllegalStateException();
        if(a.op.equals("mark")){SwingUtilities.invokeLater(()->mark(p));return;}
        require(!down(1)&&!down(2));
        if(a.op.equals("type")){
            Point initial=MouseInfo.getPointerInfo().getLocation();
            for(char c:a.text.toCharArray()){
                check(active);require(initial.equals(MouseInfo.getPointerInfo().getLocation()));
                for(int i=8;i<=90;i++)require(!down(i));
                unicode(c);Thread.sleep(8);
            }
            return;
        }
        if(a.op.equals("key")){
            int k=KeyEvent.class.getField("VK_"+a.text).getInt(null);
            synchronized(this){check(active);held=r;keyHeld=k;try{r.keyPress(k);}finally{release();}}
            return;
        }
        for(Window w:Window.getWindows())if(w.isShowing()&&w.getBounds().contains(p))throw new IllegalStateException();
        check(active);r.mouseMove(p.x,p.y);Thread.sleep(45);
        check(active);require(MouseInfo.getPointerInfo().getLocation().distance(p)<3);
        if(a.op.equals("move"))return;
        if(a.op.equals("scroll")){r.mouseWheel(a.amount);return;}
        try{
            synchronized(this){check(active);held=r;r.mousePress(InputEvent.BUTTON1_DOWN_MASK);}
            if(a.op.equals("drag")){
                Point last=p;
                for(int i=1;i<=25;i++){
                    Thread.sleep(14);check(active);require(MouseInfo.getPointerInfo().getLocation().distance(last)<3);
                    last=new Point(p.x+(q.x-p.x)*i/25,p.y+(q.y-p.y)*i/25);r.mouseMove(last.x,last.y);
                }
            }
        }finally{release();}
    }
}
