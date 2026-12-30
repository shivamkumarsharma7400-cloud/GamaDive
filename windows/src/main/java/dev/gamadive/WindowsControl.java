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
    volatile JWindow aiCursor;
    volatile Point cursorPos;
    volatile Timer cursorAnim;
    volatile int pulseTick;
    abstract Window composer();
    static class CursorCanvas extends JComponent {
        int pulse;
        protected void paintComponent(Graphics raw){
            Graphics2D g=(Graphics2D)raw.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            if(pulse>0){
                float frac=pulse/12f;
                int r=(int)(8+(1f-frac)*20);
                g.setColor(new Color(0,187,255,(int)(200*frac)));
                g.setStroke(new BasicStroke(2.5f));
                g.drawOval(10-r,10-r,r*2,r*2);
            }
            // Sleek glowing AI pointer arrow anchored near (10,10)
            Polygon shadow=new Polygon(new int[]{11,11,17,22,26,21,29},new int[]{11,33,27,36,34,25,25},7);
            g.setColor(new Color(10,20,40,120));
            g.fillPolygon(shadow);
            Polygon arrow=new Polygon(new int[]{10,10,16,21,25,20,28},new int[]{10,32,26,35,33,24,24},7);
            g.setPaint(new GradientPaint(10,10,new Color(0,198,255),28,34,new Color(32,103,245)));
            g.fillPolygon(arrow);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.drawPolygon(arrow);
            g.dispose();
        }
    }
    final CursorCanvas cursorCanvas=new CursorCanvas();
    void ensureCursor(){
        if(aiCursor!=null&&aiCursor.isDisplayable())return;
        JWindow cw=new JWindow();
        cw.setFocusableWindowState(false);
        cw.setAlwaysOnTop(true);
        cw.setType(Window.Type.UTILITY);
        cw.setBackground(new Color(0,0,0,0));
        cw.setContentPane(cursorCanvas);
        cw.setSize(64,64);
        aiCursor=cw;
    }
    void moveAiCursor(Point targetPoint,boolean pulse){
        SwingUtilities.invokeLater(()->{
            ensureCursor();
            JWindow cw=aiCursor;
            if(cw==null)return;
            Point from=cursorPos!=null?cursorPos:new Point(targetPoint.x-80,targetPoint.y-60);
            if(cursorAnim!=null&&cursorAnim.isRunning())cursorAnim.stop();
            final int total=12;
            final int[] step={0};
            if(!cw.isVisible()){
                cw.setLocation(from.x-10,from.y-10);
                cw.setVisible(true);
            }
            cursorAnim=new Timer(16,e->{
                step[0]++;
                double t=Math.min(1.0,step[0]/(double)total);
                double ease=1-Math.pow(1-t,3);
                int nx=(int)Math.round(from.x+(targetPoint.x-from.x)*ease);
                int ny=(int)Math.round(from.y+(targetPoint.y-from.y)*ease);
                cursorPos=new Point(nx,ny);
                cw.setLocation(nx-10,ny-10);
                if(t>=1.0){
                    ((Timer)e.getSource()).stop();
                    if(pulse){
                        cursorCanvas.pulse=12;
                        cursorCanvas.repaint();
                        Timer pt=new Timer(28,pe->{
                            cursorCanvas.pulse--;
                            cursorCanvas.repaint();
                            if(cursorCanvas.pulse<=0)((Timer)pe.getSource()).stop();
                        });
                        pt.start();
                    }
                }
            });
            cursorAnim.start();
        });
    }
    void snapAiCursor(Point p){
        SwingUtilities.invokeLater(()->{
            ensureCursor();
            JWindow cw=aiCursor;
            if(cw==null)return;
            cursorPos=new Point(p);
            cw.setLocation(p.x-10,p.y-10);
            if(!cw.isVisible())cw.setVisible(true);
        });
    }
    void hideAiCursor(){
        SwingUtilities.invokeLater(()->{
            if(cursorAnim!=null){cursorAnim.stop();cursorAnim=null;}
            JWindow cw=aiCursor;aiCursor=null;cursorPos=null;
            if(cw!=null)cw.dispose();
        });
    }
    static boolean isPassiveWindow(Window w,WindowsControl self){
        return self!=null&&(w==self.aiCursor||w==self.marker);
    }
    static void mask(BufferedImage img,Rectangle displayArea,Rectangle overlay){
        Rectangle cover=overlay.intersection(displayArea);
        if(cover.isEmpty())return;
        Graphics2D painter=img.createGraphics();
        painter.setColor(Color.BLACK);
        painter.fillRect(cover.x-displayArea.x,cover.y-displayArea.y,cover.width,cover.height);
        painter.dispose();
    }
    java.util.List<Rectangle> overlays(){
        java.util.List<Rectangle> list=new java.util.ArrayList<>();
        for(Window w:Window.getWindows())if(w.isShowing()&&!isPassiveWindow(w,this))list.add(w.getBounds());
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
        if(a.op.equals("mark")){moveAiCursor(p,true);SwingUtilities.invokeLater(()->mark(p));return;}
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
        for(Window w:Window.getWindows())if(w.isShowing()&&!isPassiveWindow(w,this)&&(w.getBounds().contains(p)||
            a.op.equals("drag")&&w.getBounds().intersectsLine(p.x,p.y,q.x,q.y)))throw new IllegalStateException();
        check(active);r.mouseMove(p.x,p.y);snapAiCursor(p);Thread.sleep(45);
        check(active);require(MouseInfo.getPointerInfo().getLocation().distance(p)<3);
        if(a.op.equals("move")){moveAiCursor(p,false);return;}
        if(a.op.equals("scroll")){moveAiCursor(p,true);r.mouseWheel(a.amount);return;}
        try{
            moveAiCursor(p,true);
            synchronized(this){check(active);held=r;r.mousePress(InputEvent.BUTTON1_DOWN_MASK);}
            if(a.op.equals("drag")){
                Point last=p;
                for(int i=1;i<=25;i++){
                    Thread.sleep(14);check(active);require(MouseInfo.getPointerInfo().getLocation().distance(last)<3);
                    last=new Point(p.x+(q.x-p.x)*i/25,p.y+(q.y-p.y)*i/25);r.mouseMove(last.x,last.y);snapAiCursor(last);
                }
            }
        }finally{release();}
    }
}
