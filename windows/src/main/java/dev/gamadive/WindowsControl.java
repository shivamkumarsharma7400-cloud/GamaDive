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
    volatile int keyHeld,modifier;
    volatile BufferedImage scene;
    volatile Rectangle area;
    volatile HWND observedWindow;
    volatile long capturedAt;
    volatile JWindow marker;
    abstract Window composer();
    static void mask(BufferedImage img,Rectangle displayArea,Rectangle overlay){
        Rectangle cover=overlay.intersection(displayArea);
        if(cover.isEmpty())return;
        Graphics2D painter=img.createGraphics();
        painter.setColor(Color.BLACK);
        painter.fillRect(cover.x-displayArea.x,cover.y-displayArea.y,cover.width,cover.height);
        painter.dispose();
    }
    static java.util.List<Rectangle> overlays(){
        java.util.List<Rectangle> list=new java.util.ArrayList<>();
        for(Window w:Window.getWindows())if(w.isShowing())list.add(w.getBounds());
        return list;
    }
    public String capabilities(){return "Windows click, move, drag, scroll, type, key, shortcut, openChrome, mark";}
    public String context(){return isChrome()?"Chrome foreground.":"Check the foreground app visually.";}
    static boolean isChrome(){
        HWND h=focused();if(h==null)return false;
        char[] title=new char[1024];
        User32.INSTANCE.GetWindowText(h,title,title.length);
        return com.sun.jna.Native.toString(title).endsWith("Google Chrome");
    }
    static void openChrome()throws Exception{
        for(String dir:new String[]{"ProgramFiles","ProgramFiles(x86)","LOCALAPPDATA"}){
            String root=System.getenv(dir);if(root==null)continue;
            File exe=new File(root,"Google/Chrome/Application/chrome.exe");
            if(exe.isFile()){new ProcessBuilder(exe.getAbsolutePath(),"--new-window").start();return;}
        }
        throw new IOException();
    }
    static boolean down(int key){return User32.INSTANCE.GetAsyncKeyState(key)<0;}
    static HWND focused(){return User32.INSTANCE.GetForegroundWindow();}
    static void require(boolean ok){if(!ok)throw new IllegalStateException();}
    public byte[] frame()throws Exception{
        Rectangle bounds=display.getDefaultConfiguration().getBounds();
        HWND front=focused();
        java.util.List<Rectangle> visibleBefore=overlays();
        BufferedImage img=new Robot(display).createScreenCapture(bounds);
        if(!visibleBefore.equals(overlays()))return null;
        for(Rectangle cover:visibleBefore)mask(img,bounds,cover);
        int w=Math.min(1152,img.getWidth()), h=w*img.getHeight()/img.getWidth();
        BufferedImage small=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=small.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img,0,0,w,h,null);g.dispose();
        int visible=0;
        for(int y=0;y<h;y+=12)for(int x=0;x<w;x+=12)if((small.getRGB(x,y)&0xffffff)!=0)visible++;
        require(visible>30);
        if(front==null||!front.equals(focused()))return null;
        observedWindow=front;scene=small;area=bounds;capturedAt=System.nanoTime();
        ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(small,"jpg",out);return out.toByteArray();
    }
    static Point point(Rectangle b,int x,int y){
        return new Point(Action.pixel(x,b.x,b.width),Action.pixel(y,b.y,b.height));
    }
    void mark(Point p){
        JWindow ring=marker=new JWindow();ring.setFocusableWindowState(false);ring.setAlwaysOnTop(true);
        ring.setBackground(new Color(0,0,0,0));
        ring.setContentPane(new JComponent(){protected void paintComponent(Graphics g){
            g.setColor(new Color(0,187,235));((Graphics2D)g).setStroke(new BasicStroke(4));g.drawOval(4,4,40,40);
        }});
        ring.setBounds(p.x-24,p.y-24,50,50);ring.setVisible(true);
        Timer t=new Timer(850,e->ring.dispose());t.setRepeats(false);t.start();
    }
    public void approve(Action a,Consumer<Boolean> answer){
        target=observedWindow;
        SwingUtilities.invokeLater(()->{
            if(target==null)return;if(!target.equals(focused())){answer.accept(false);return;}
            JWindow dialog=review=new JWindow(composer());dialog.setAlwaysOnTop(true);dialog.setFocusableWindowState(false);
            JPanel box=new JPanel(new BorderLayout(4,4));
            box.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
            JTextArea text=new JTextArea("Check target and consequences. Deny sensitive actions.\n"+a.preview,5,42);
            text.setLineWrap(true);text.setEditable(false);box.add(text);
            JButton yes=new JButton("Approve once"),no=new JButton("Deny and stop");
            JPanel buttons=new JPanel();buttons.add(no);buttons.add(yes);box.add(buttons,"South");
            for(JButton b:new JButton[]{yes,no})b.addActionListener(e->{dialog.dispose();if(marker!=null)marker.dispose();answer.accept(b==yes);});
            dialog.setContentPane(box);dialog.pack();Rectangle b=area;
            dialog.setLocation(b.x+(b.width-dialog.getWidth())/2,b.y+(a.y>500?32:b.height-dialog.getHeight()-32));
            dialog.setVisible(true);
            if(!a.text.isEmpty()||a.op.equals("openChrome"))return;
            mark(point(display.getDefaultConfiguration().getBounds(),a.x,a.y));
        });
    }
    public synchronized void release(){
        Robot r=held;held=null;target=null;
        if(r!=null){if(keyHeld!=0)r.keyRelease(keyHeld);else r.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);}
        if(r!=null&&modifier!=0){
            if(modifier==2)r.keyRelease(KeyEvent.VK_SHIFT);
            r.keyRelease(KeyEvent.VK_CONTROL);
        }
        keyHeld=modifier=0;
        JWindow ring=marker;if(ring!=null)SwingUtilities.invokeLater(ring::dispose);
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
    static boolean stable(BufferedImage before,BufferedImage after,Action a){
        if(before==null||after==null||before.getWidth()!=after.getWidth()||before.getHeight()!=after.getHeight())return false;
        int count=0,diff=0;
        boolean pointer=a.text.isEmpty();
        int cx=Action.pixel(a.x,0,before.getWidth()),cy=Action.pixel(a.y,0,before.getHeight());
        int radius=pointer?20:Math.max(before.getWidth(),before.getHeight());
        for(int y=Math.max(0,cy-radius);y<Math.min(before.getHeight(),cy+radius);y+=pointer?2:9)
            for(int x=Math.max(0,cx-radius);x<Math.min(before.getWidth(),cx+radius);x+=pointer?2:9){
                int v=before.getRGB(x,y),w=after.getRGB(x,y);
                count++;
                if(Math.abs((v&255)-(w&255))+Math.abs(((v>>8)&255)-((w>>8)&255))+Math.abs(((v>>16)&255)-((w>>16)&255))>105)diff++;
            }
        return diff*100<count*12;
    }
    public void execute(Action a,BooleanSupplier active)throws Exception{
        Thread.sleep(230);check(active);
        if(a.op.equals("openChrome")){openChrome();return;}
        BufferedImage old=scene;Rectangle selected=area;
        require(frame()!=null&&selected.equals(area)&&stable(old,scene,a));check(active);
        Robot r=new Robot(display);
        Rectangle bounds=display.getDefaultConfiguration().getBounds();
        Point p=point(bounds,a.x,a.y),q=point(bounds,a.x2,a.y2);
        for(Window w:Window.getWindows())if(w.isShowing()&&w.isFocused())throw new IllegalStateException();
        if(a.op.equals("mark")){SwingUtilities.invokeLater(()->mark(p));return;}
        require(!down(1)&&!down(2));
        if(a.op.equals("type")||a.op.equals("key")||a.op.equals("shortcut")){
            RECT rect=new RECT();require(User32.INSTANCE.GetWindowRect(target,rect)&&bounds.contains((rect.left+rect.right)/2,(rect.top+rect.bottom)/2));
        }
        if(a.op.equals("type")){
            Point initial=MouseInfo.getPointerInfo().getLocation();
            for(char c:a.text.toCharArray()){
                check(active);require(initial.equals(MouseInfo.getPointerInfo().getLocation()));
                for(int i=8;i<=90;i++)require(!down(i));
                unicode(c);Thread.sleep(8);
            }
            return;
        }
        if(a.op.equals("shortcut")){
            require(isChrome());
            int k=KeyEvent.getExtendedKeyCodeForChar(a.text.charAt(a.text.length()-1));
            synchronized(this){
                check(active);held=r;keyHeld=k;modifier=a.text.equals("CTRL_SHIFT_M")?2:1;
                try{r.keyPress(KeyEvent.VK_CONTROL);if(modifier==2)r.keyPress(KeyEvent.VK_SHIFT);r.keyPress(k);}
                finally{release();}
            }
            return;
        }
        if(a.op.equals("key")){
            int k=KeyEvent.class.getField("VK_"+a.text).getInt(null);
            synchronized(this){check(active);held=r;keyHeld=k;try{r.keyPress(k);}finally{release();}}
            return;
        }
        for(Window w:Window.getWindows())if(w.isShowing()&&(w.getBounds().contains(p)||
            a.op.equals("drag")&&w.getBounds().intersectsLine(p.x,p.y,q.x,q.y)))throw new IllegalStateException();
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
