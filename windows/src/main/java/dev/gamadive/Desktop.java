package dev.gamadive;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import javax.sound.sampled.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.util.prefs.Preferences;
import com.sun.jna.platform.win32.*;

public final class Desktop extends WindowsControl {
    final Session session=new Session(this);
    final Preferences prefs=Preferences.userNodeForPackage(Desktop.class);
    final JFrame window=new JFrame("GamaDive");
    final JLabel status=new JLabel("",SwingConstants.CENTER);
    final JTextField prompt=new JTextField(){
        protected void paintComponent(Graphics g){
            super.paintComponent(g);
            if(getText().isEmpty()){
                g.setColor(muted);
                g.drawString(screen.isSelected()?"Control screen":"Ask GamaDive",5,(getHeight()-g.getFontMetrics().getHeight())/2+g.getFontMetrics().getAscent());
            }
        }
    };
    final JTextArea transcript=new JTextArea(6,28);
    final JCheckBoxMenuItem screen=new JCheckBoxMenuItem("Share screen next session");
    final JComboBox<GraphicsDevice> monitors=new JComboBox<>(GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices());
    volatile TargetDataLine mic;
    final JTextArea answer=new JTextArea();
    final JPanel call=new JPanel(new BorderLayout()){
        protected void paintComponent(Graphics g){
            Graphics2D x=(Graphics2D)g.create();
            x.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            x.setColor(new Color(14,23,42,248));x.fillRoundRect(1,1,getWidth()-2,getHeight()-2,22,22);
            x.setPaint(new GradientPaint(1,1,new Color(0,198,255),1,getHeight()-2,new Color(59,130,246)));
            x.fillRoundRect(1,1,7,getHeight()-2,8,8);
            x.setColor(new Color(56,189,248,140));x.setStroke(new BasicStroke(1.5f));
            x.drawRoundRect(1,1,getWidth()-3,getHeight()-3,22,22);x.dispose();
        }
    };
    final javax.swing.Timer expire=new javax.swing.Timer(15000,e->callout(""));
    final javax.swing.Timer idle=new javax.swing.Timer(3200,e->{if(!session.active())notice("");});
    boolean hovering;
    javax.swing.Timer autoCollapse;
    final JPanel botButton=new JPanel(new BorderLayout()){
        protected void paintComponent(Graphics g){
            Graphics2D x=(Graphics2D)g.create();
            x.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int size=Math.min(getWidth(),getHeight())-6;
            int ox=(getWidth()-size)/2,oy=(getHeight()-size)/2;
            x.setColor(new Color(0,180,255,hovering?75:35));
            x.fillOval(ox-3,oy-3,size+6,size+6);
            x.setColor(new Color(18,28,48,242));
            x.fillOval(ox,oy,size,size);
            x.setColor(new Color(56,189,248,hovering?230:145));
            x.setStroke(new BasicStroke(2f));
            x.drawOval(ox,oy,size,size);
            x.dispose();
        }
    };
    final JLabel botImage=new JLabel(asset("dot3",48),SwingConstants.CENTER);
    final Tool share=new Tool("Screen control",()->{
        if(session.active()){notice("Stop before changing mode");return;}
        screen.doClick();
    });
    final JLabel grip=new JLabel(asset("dot3",34));
    final JPanel strip=panel(new FlowLayout(FlowLayout.CENTER,0,0));
    final JPanel lower=panel(new BorderLayout(0,5));
    static final Color ink=new Color(23,32,52), muted=new Color(100,112,133);
    final JPanel root=panel(new BorderLayout(0,0)), more=panel(new BorderLayout(0,4));
    final JPanel bar=new Glass(false), badge=new Glass(true);
    final JPanel top=panel(new BorderLayout());
    final JLabel face=new JLabel(asset("dot3",74),SwingConstants.CENTER);
    final Tool menu=new Tool("Options",this::menu), go=new Tool("Microphone",this::primary);
    final Tool stop=new Tool("Stop",()->session.stop("Stopped"));
    final Tool fold=new Tool("Compact",()->compact(true));
    final Tool hide=new Tool("Minimize",this::minimize);
    boolean folded,voice;
    String waiting="",last="";
    double phase;
    static JPanel panel(LayoutManager layout){JPanel p=new JPanel(layout);p.setOpaque(false);return p;}
    static class Glass extends JPanel {
        final boolean dark;
        Glass(boolean dark){super(new BorderLayout(4,0));this.dark=dark;setOpaque(false);setBorder(new EmptyBorder(7,14,10,14));}
        protected void paintComponent(Graphics g){
            Graphics2D b=(Graphics2D)g.create();
            b.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int w=getWidth()-20,h=getHeight()-18;
            for(int i=9;i>0;i--){
                b.setColor(new Color(15,29,62,3+(10-i)*2));
                b.fillRoundRect(10-i,9-i/2,w+i*2,h+i*2,h+i*2,h+i*2);
            }
            b.setColor(dark?new Color(31,46,64,247):new Color(252,253,255,255));
            b.fillRoundRect(10,6,w,h,h,h);
            b.setColor(new Color(213,222,232));b.drawRoundRect(10,6,w-1,h-1,h,h);b.dispose();
        }
    }
    class Tool extends JButton{
        String glyph;
        Tool(String name,Runnable fn){
            setPreferredSize(new Dimension(36,36));setFocusable(true);setBorder(null);
            setOpaque(false);setContentAreaFilled(false);setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            icon(name);addActionListener(e->fn.run());
        }
        void icon(String s){glyph=s;setToolTipText(s);getAccessibleContext().setAccessibleName(s);repaint();}
        protected void paintComponent(Graphics raw){
            Graphics2D g=(Graphics2D)raw.create();
            g.translate(getWidth()/2,getHeight()/2);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            boolean white=glyph.equals("Send")||glyph.equals("Stop")||glyph.equals("Screen control")&&screen.isSelected();
            if(white||getModel().isRollover()||isFocusOwner()){
                g.setColor(white?(glyph.equals("Stop")?new Color(190,54,61):new Color(32,103,183)):new Color(225,235,245));g.fillOval(-17,-17,34,34);
            }
            g.setColor(white?Color.WHITE:ink);
            switch(glyph){
                case "Screen control" -> {g.drawRoundRect(-8,-7,16,11,3,3);g.drawLine(0,5,0,8);g.drawLine(-4,8,4,8);}
                                case "Microphone" -> {g.drawRoundRect(-4,-10,8,13,8,8);g.drawArc(-8,-6,16,13,180,180);g.drawLine(0,7,0,10);}
                case "Stop" -> g.fillRoundRect(-6,-6,12,12,4,4);
                case "Send" -> {g.drawLine(0,8,0,-8);g.drawLine(-7,-1,0,-8);g.drawLine(7,-1,0,-8);}
                case "Minimize" -> {g.drawLine(-5,-5,5,5);g.drawLine(5,-5,-5,5);}
                case "Options" -> {for(int x=-7;x<=7;x+=7)g.fillOval(x-2,-2,4,4);}
                case "Compact" -> {g.drawLine(-5,2,0,-3);g.drawLine(0,-3,5,2);}
                default -> {for(int x=-8;x<=8;x+=4){int a=(int)(3+5*Math.abs(Math.sin(phase+x)));g.drawLine(x,-a,x,a);}}
            }
            g.dispose();
        }
    }
    ImageIcon asset(String name,int n){return new ImageIcon(new ImageIcon(getClass().getResource("/"+name+".png")).getImage().getScaledInstance(n,n,Image.SCALE_SMOOTH));}
    void drag(Component c){
        MouseAdapter d=new MouseAdapter(){
            Point offset;
            public void mousePressed(MouseEvent e){offset=e.getLocationOnScreen();offset.translate(-window.getX(),-window.getY());}
            public void mouseDragged(MouseEvent e){
                Rectangle area=window.getGraphicsConfiguration().getBounds();
                window.setLocation(Math.max(area.x,Math.min(e.getXOnScreen()-offset.x,area.x+area.width-window.getWidth())),
                    Math.max(area.y,Math.min(e.getYOnScreen()-offset.y,area.y+area.height-window.getHeight())));
            }
        };c.addMouseListener(d);c.addMouseMotionListener(d);
    }
    void resize(){
        int middle=window.getX()+window.getWidth()/2;
        window.pack();
        Rectangle b=window.getGraphicsConfiguration().getBounds();
        window.setLocation(Math.max(b.x,Math.min(middle-window.getWidth()/2,b.x+b.width-window.getWidth())),
            Math.max(b.y,Math.min(window.getY(),b.y+b.height-window.getHeight())));
    }
    static final Font RESPONSE_FONT=resolveBoldFont(16);
    static final Font TRANSCRIPT_FONT=resolveBoldFont(15);
    static Font resolveBoldFont(int size){
        Set<String> available=new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for(String name:new String[]{"Segoe UI Semibold","Segoe UI","Montserrat","Poppins","Inter","Arial"}){
            if(available.contains(name))return new Font(name,Font.BOLD,size);
        }
        return new Font("Dialog",Font.BOLD,size);
    }
    void compact(boolean small){
        folded=small;
        top.removeAll();strip.removeAll();badge.removeAll();bar.removeAll();bar.add(grip,"West");bar.add(prompt);
        strip.add(badge);
        if(small){
            more.setVisible(false);
            if(session.active()){
                badge.add(grip,"West");
                badge.add(status);badge.add(stop,"East");top.add(strip);
            }else{
                top.add(botButton,BorderLayout.CENTER);
                if(!last.isBlank())top.add(strip,"South");
            }
        }else{
            JPanel tools=panel(new FlowLayout(FlowLayout.RIGHT,1,0));
            tools.add(menu);tools.add(share);tools.add(fold);tools.add(go);tools.add(stop);tools.add(hide);
            bar.add(tools,"East");top.add(bar,"North");badge.add(status);
            top.add(strip,"South");
        }
        refresh();resize();if(!small){window.setFocusableWindowState(true);prompt.requestFocusInWindow();if(autoCollapse!=null)autoCollapse.restart();}
    }
    void refresh(){
        boolean active=session.active(), typing=!prompt.getText().trim().isEmpty();
        screen.setEnabled(!active);share.setVisible(!active);share.repaint();prompt.repaint();
        stop.setVisible(active);fold.setVisible(active||!folded);hide.setVisible(!active);
        go.setVisible(typing||!active||voice);
        go.icon(typing?"Send":active?"Disconnect voice":"Microphone");
        String label=last;
        if(label.isBlank()&&screen.isSelected()&&!folded)label="Screen mode • ready";
        status.setText(label);status.setToolTipText(label);
        strip.setVisible(!label.isBlank()||(folded&&active));
        int max=Math.min(390,window.getGraphicsConfiguration().getBounds().width-8);
        int width=Math.min(max,Math.max(116,status.getPreferredSize().width+(folded&&active?112:44)));
        badge.setPreferredSize(new Dimension(width,folded&&active?54:40));
        if(folded&&!active){
            int bw=Math.max(70,strip.isVisible()?width:70);
            int bh=66+(strip.isVisible()?42:0);
            top.setPreferredSize(new Dimension(bw,bh));
        }else{
            top.setPreferredSize(new Dimension(folded?width:max,folded?54:55+(strip.isVisible()?40:0)));
        }
        bar.setPreferredSize(new Dimension(max,55));
        if(call.isVisible())call.setPreferredSize(new Dimension(Math.min(max,360),call.getPreferredSize().height));
        top.revalidate();top.repaint();
    }
    void open(){
        autoCollapse=new javax.swing.Timer(4500,e->{
            if(!folded&&!session.active()&&prompt.getText().isBlank()&&!more.isVisible()&&!hovering)compact(true);
        });
        autoCollapse.setRepeats(false);
        screen.setSelected(prefs.getBoolean("screenConsent",true));
        screen.addActionListener(e->{last="";refresh();resize();});
        window.setUndecorated(true);window.setAlwaysOnTop(true);window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setIconImage(asset("logo",96).getImage());
        window.setBackground(new Color(0,0,0,0));
        botButton.setOpaque(false);botButton.setPreferredSize(new Dimension(64,64));
        botButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        botButton.setToolTipText("Hover or click to ask GamaDive");
        botButton.getAccessibleContext().setAccessibleName("GamaDive bot");
        botButton.add(botImage,BorderLayout.CENTER);
        MouseAdapter hoverExpand=new MouseAdapter(){
            public void mouseEntered(MouseEvent e){hovering=true;botButton.repaint();autoCollapse.stop();if(folded&&!session.active())compact(false);}
            public void mouseExited(MouseEvent e){hovering=false;botButton.repaint();if(!session.active())autoCollapse.restart();}
            public void mouseClicked(MouseEvent e){compact(false);}
        };
        botButton.addMouseListener(hoverExpand);botImage.addMouseListener(hoverExpand);
        drag(botButton);drag(botImage);
        MouseAdapter barHover=new MouseAdapter(){
            public void mouseEntered(MouseEvent e){hovering=true;autoCollapse.stop();}
            public void mouseExited(MouseEvent e){
                Point p=MouseInfo.getPointerInfo()!=null?MouseInfo.getPointerInfo().getLocation():null;
                if(p==null||!window.getBounds().contains(p)){hovering=false;if(!session.active())autoCollapse.restart();}
            }
        };
        bar.addMouseListener(barHover);prompt.addMouseListener(barHover);
        prompt.getAccessibleContext().setAccessibleName("Ask GamaDive");prompt.setFont(new Font("Segoe UI",Font.BOLD,15));prompt.setForeground(ink);prompt.setBackground(new Color(0,0,0,0));
        prompt.setCaretColor(ink);prompt.setOpaque(false);prompt.setBorder(new EmptyBorder(0,5,0,1));
        prompt.addActionListener(e->send());
        prompt.getDocument().addDocumentListener(new DocumentListener(){
            public void changedUpdate(DocumentEvent e){autoCollapse.restart();refresh();}
            public void insertUpdate(DocumentEvent e){autoCollapse.restart();refresh();}
            public void removeUpdate(DocumentEvent e){autoCollapse.restart();refresh();}
        });
        status.setForeground(Color.WHITE);status.setFont(new Font("Segoe UI",Font.BOLD,12));
        status.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter expand=new MouseAdapter(){public void mouseClicked(MouseEvent e){if(folded)compact(false);else history();}};
        grip.setToolTipText("Drag to move • click to collapse");grip.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){compact(!folded);}});status.addMouseListener(expand);
        for(Component c:new Component[]{bar,grip,status})drag(c);
        
        transcript.setEditable(false);transcript.setLineWrap(true);transcript.setWrapStyleWord(true);
        transcript.setBorder(new EmptyBorder(12,16,12,16));transcript.setBackground(new Color(14,23,42));transcript.setForeground(new Color(241,245,249));
        transcript.setFont(TRANSCRIPT_FONT);
        JScrollPane scroll=new JScrollPane(transcript);scroll.setBorder(null);
        more.add(scroll);more.setPreferredSize(new Dimension(370,165));more.setVisible(false);
        answer.setFont(RESPONSE_FONT);answer.setForeground(Color.WHITE);answer.setEditable(false);answer.setOpaque(false);
        answer.setLineWrap(true);answer.setWrapStyleWord(true);answer.setBorder(new EmptyBorder(12,18,12,14));
        call.setOpaque(false);call.add(answer);call.setVisible(false);expire.setRepeats(false);idle.setRepeats(false);autoCollapse.setRepeats(false);
        lower.add(call,"North");lower.add(more);
        root.add(top,"North");root.add(lower);window.setContentPane(root);compact(true);
        Rectangle b=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        window.setLocation(b.x+(b.width-window.getWidth())/2,b.y+6);window.setVisible(true);
        window.addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){session.dispose();}});
        new javax.swing.Timer(70,e->{
            if(session.active()&&down(17)&&down(16)&&down(123))session.stop("Emergency stop");
            if(session.active()&&voice&&!folded){phase+=.42;go.repaint();}
        }).start();
        
    }
    void history(){more.setVisible(!more.isVisible());call.setVisible(false);resize();}
    Window composer(){return window;}
    public void handoff(){
        SwingUtilities.invokeLater(()->{
            if(!session.active())return;
            more.setVisible(false);
            if(!folded)compact(true);
            window.setFocusableWindowState(false);
        });
    }
    public void callout(String text){SwingUtilities.invokeLater(()->{
        expire.stop();call.setVisible(!text.isBlank()&&!more.isVisible());
        if(call.isVisible()){
            String snippet=text.strip().replaceAll("[\\r\\n]{3,}","\\n");
            if(snippet.length()>200)snippet=snippet.substring(0,195)+"…";
            answer.setText(snippet);answer.setSize(330,Short.MAX_VALUE);
            int h=answer.getPreferredSize().height;
            call.setPreferredSize(new Dimension(360,Math.min(165,h+8)));expire.restart();
        }
        resize();
    });}
    void minimize(){if(session.active())session.stop("Stopped");window.setState(Frame.ICONIFIED);}
    void menu(){
        JPopupMenu m=new JPopupMenu();
        m.add("Settings").addActionListener(e->settings());
        m.add(more.isVisible()?"Hide transcript":"Show transcript").addActionListener(e->history());
        m.add("Clear transcript").addActionListener(e->session.clear());
        m.addSeparator();m.add(screen);
        if(session.active()){
            m.add("Pause").addActionListener(e->session.pause());
            m.add("Correct request").addActionListener(e->{session.pause();prompt.requestFocusInWindow();});
        }else m.add("Start text session").addActionListener(e->start(false));
        m.addSeparator();m.add("Quit GamaDive").addActionListener(e->window.dispatchEvent(new WindowEvent(window,WindowEvent.WINDOW_CLOSING)));
        m.show(menu,0,menu.getHeight()+4);
    }
    void primary(){
        if(!prompt.getText().isBlank())send();
        else if(session.active())session.stop("Stopped");
        else start(true);
    }
    void send(){
        if(prompt.getText().isBlank())return;
        if(!session.active()){start(false);return;}
        if(session.submit(prompt.getText()))prompt.setText("");
    }

    String read(String id){
        try{byte[] b=prefs.getByteArray(id,null);return b==null?"":new String(Crypt32Util.cryptUnprotectData(b),java.nio.charset.StandardCharsets.UTF_8);}
        catch(Exception e){return "";}
    }
    void save(String id,String value){
        if(value.isEmpty())prefs.remove(id);
        else prefs.putByteArray(id,Crypt32Util.cryptProtectData(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    void notice(String msg){
        idle.stop();last=msg;
        if(!session.active()&&(msg.equals("Stopped")||msg.equals("Settings saved")||msg.equals("Emergency stop")))idle.restart();
        refresh();resize();
    }
    void field(JPanel box,String name,JComponent input){
        JLabel title=new JLabel(name);title.setForeground(ink);title.setFont(title.getFont().deriveFont(Font.BOLD,13f));
        title.setBorder(new EmptyBorder(12,0,6,0));title.setAlignmentX(0);box.add(title);
        input.setAlignmentX(0);input.setMaximumSize(new Dimension(366,38));input.setPreferredSize(new Dimension(366,38));box.add(input);
    }
    void settings(){
        if(session.active()){notice("Stop before opening Settings");return;}
        JDialog d=new JDialog(window,"GamaDive Settings",true);
        d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        d.setUndecorated(true);d.setBackground(new Color(0,0,0,0));
        JPanel sheet=new JPanel(){
            protected void paintComponent(Graphics g){
                Graphics2D b=(Graphics2D)g.create();b.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                b.setColor(Color.WHITE);b.fillRoundRect(0,0,getWidth()-1,getHeight()-1,36,36);
                b.setColor(new Color(202,209,220));b.drawRoundRect(0,0,getWidth()-1,getHeight()-1,36,36);b.dispose();
            }
        };
        sheet.setOpaque(false);sheet.setLayout(new BoxLayout(sheet,BoxLayout.Y_AXIS));sheet.setBorder(new EmptyBorder(18,24,20,24));
        JLabel title=new JLabel("GamaDive settings",asset("dot3",44),SwingConstants.LEFT);
        title.setFont(new Font("Dialog",Font.BOLD,20));title.setForeground(ink);title.setIconTextGap(10);title.setAlignmentX(0);sheet.add(title);
        JPasswordField secret=new JPasswordField();
        secret.putClientProperty("JTextField.placeholderText",read("key").isBlank()?"Enter your key":"Saved • leave blank to keep");
        JTextField model=new JTextField(prefs.get("model",Session.MODEL)), note=new JTextField(read("note"));
        monitors.setRenderer(new DefaultListCellRenderer(){
            public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){
                GraphicsDevice gd=(GraphicsDevice)v;
                if(gd==null)return super.getListCellRendererComponent(l,"",i,s,f);
                Rectangle b=gd.getDefaultConfiguration().getBounds();
                return super.getListCellRendererComponent(l,"Display "+(i<0?monitors.getSelectedIndex()+1:i+1)+"    "+b.width+" × "+b.height,i,s,f);
            }});
        field(sheet,"AI Studio key",secret);field(sheet,"Live model",model);field(sheet,"Screen to share",monitors);field(sheet,"Private note",note);
        JCheckBox autoStartBox=new JCheckBox("Start automatically when Windows turns on",prefs.getBoolean("autoStart",true));
        autoStartBox.setOpaque(false);autoStartBox.setForeground(ink);autoStartBox.setAlignmentX(0);
        autoStartBox.setBorder(new EmptyBorder(10,0,0,0));sheet.add(autoStartBox);
        JLabel help=new JLabel("<html>Screen permission is asked only once.<br>Ctrl + Shift + F12 stops the session.</html>");
        help.setForeground(muted);help.setBorder(new EmptyBorder(10,0,14,0));help.setAlignmentX(0);sheet.add(help);
        JPanel buttons=panel(new FlowLayout(FlowLayout.RIGHT,5,0));buttons.setAlignmentX(0);
        JButton cancel=new JButton("Cancel"),ok=new JButton("Save"),clear=new JButton("Forget key & note");
        clear.setForeground(new Color(174,41,64));clear.addActionListener(e->{
            if(JOptionPane.showConfirmDialog(d,"Remove your saved key, private note and screen permission?","Forget data",JOptionPane.YES_NO_OPTION,JOptionPane.PLAIN_MESSAGE)==0){
                prefs.remove("key");prefs.remove("note");prefs.remove("screenConsent");prefs.remove("micConsent");d.dispose();notice("Saved data removed");
            }
        });
        cancel.addActionListener(e->d.dispose());ok.addActionListener(e->{
            try{
                String k=new String(secret.getPassword()).trim();
                if(!k.isBlank())save("key",k);
                save("note",note.getText().substring(0,Math.min(500,note.getText().length())));
                prefs.put("model",model.getText().trim());
                boolean autoOn=autoStartBox.isSelected();
                prefs.putBoolean("autoStart",autoOn);
                syncAutoStart(autoOn);
                prefs.flush();d.dispose();notice("Settings saved");
            }catch(Exception ex){JOptionPane.showMessageDialog(d,"Secure storage unavailable");}
        });
        buttons.add(clear);buttons.add(cancel);buttons.add(ok);sheet.add(buttons);d.setContentPane(sheet);
        d.getRootPane().setDefaultButton(ok);d.getRootPane().registerKeyboardAction(e->d.dispose(),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.pack();d.setLocationRelativeTo(null);d.setVisible(true);secret.setText("");
    }
    static void syncAutoStart(boolean enabled){
        try{
            String runKey="Software\\Microsoft\\Windows\\CurrentVersion\\Run";
            if(!enabled){
                if(Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER,runKey,"GamaDive"))
                    Advapi32Util.registryDeleteValue(WinReg.HKEY_CURRENT_USER,runKey,"GamaDive");
                return;
            }
            String exe=ProcessHandle.current().info().command().orElse("");
            if(exe.isBlank())return;
            if(!exe.toLowerCase(Locale.ROOT).endsWith("gamadive.exe")){
                File candidate=new File(System.getProperty("user.dir"),"GamaDive.exe");
                if(candidate.isFile())exe=candidate.getAbsolutePath();
                else return;
            }
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER,runKey,"GamaDive","\""+exe+"\"");
        }catch(Exception ignored){}
    }
    void start(boolean useMic){
        if(session.active())return;
        String k=read("key");if(k.isBlank()){settings();return;}
        display=(GraphicsDevice)monitors.getSelectedItem();
        boolean needScreenConsent=screen.isSelected()&&!prefs.getBoolean("screenConsent",false);
        boolean needMicConsent=useMic&&!prefs.getBoolean("micConsent",false);
        if(needScreenConsent||needMicConsent){
            String what=(needScreenConsent?"screen access":"")+(needScreenConsent&&needMicConsent?" and ":"")+(needMicConsent?"microphone access":"");
            if(JOptionPane.showConfirmDialog(window,
                "Allow GamaDive "+what+" once?\nAfter allowing, GamaDive will remember this and won't ask again.",
                "One-Time Permission",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)!=0)return;
            if(needScreenConsent)prefs.putBoolean("screenConsent",true);
            if(needMicConsent)prefs.putBoolean("micConsent",true);
            try{prefs.flush();}catch(Exception ignored){}
        }
        
        voice=useMic;
        waiting=useMic?"":prompt.getText();
        session.start(k,prefs.get("model",Session.MODEL),voice,screen.isSelected());
    }
    public void show(String s,String t){SwingUtilities.invokeLater(()->{
        boolean live=session.active();
        transcript.setText(t);transcript.setCaretPosition(t.length());
        if(!live||s.startsWith("Offline"))waiting="";
        if(!live&&folded)compact(false);
        if(live&&s.startsWith("Live")&&!waiting.isEmpty()){
            String msg=waiting;waiting="";
            if(prompt.getText().equals(msg)&&session.submit(msg))prompt.setText("");
        }
        if(live&&s.startsWith("Listening")&&!last.startsWith("Listening")&&prompt.getText().isEmpty()&&!more.isVisible())compact(true);
        
        notice(s);
    });}
    void snapshot(String name){
        java.awt.image.BufferedImage out=new java.awt.image.BufferedImage(root.getWidth(),root.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=out.createGraphics();root.printAll(g);g.dispose();
        try{javax.imageio.ImageIO.write(out,"png",new File(name));}catch(IOException ex){throw new IllegalStateException(ex);}
    }

    public void mic(Consumer<byte[]> send)throws Exception{
        AudioFormat format=new AudioFormat(16000,16,1,true,false);
        TargetDataLine line=AudioSystem.getTargetDataLine(format);
        line.open(format);mic=line;line.start();
        new Thread(()->{byte[] b=new byte[1600];while(mic==line){
            int n=line.read(b,0,b.length);if(n>0)send.accept(Arrays.copyOf(b,n));
        }},"Mic").start();
    }
    public void endCapture(){TargetDataLine l=mic;mic=null;if(l!=null)l.close();hideAiCursor();}
    public static void main(String[] args)throws Exception{
        System.setProperty("sun.java2d.uiScale","1");
        com.formdev.flatlaf.FlatLightLaf.setup();
        UIManager.put("Component.arc",16);UIManager.put("Button.arc",24);UIManager.put("TextComponent.arc",16);
        UIManager.put("Component.focusWidth",1);UIManager.put("PopupMenu.borderCornerRadius",16);
        UIManager.put("MenuItem.selectionArc",12);UIManager.put("defaultFont",new Font("Segoe UI",Font.PLAIN,14));
        if(args.length>0&&args[0].equals("--smoke")){
            SwingUtilities.invokeAndWait(()->{
                Desktop d=new Desktop();
                if(d.asset("dot1",32).getIconWidth()!=32||d.monitors.getItemCount()==0)throw new AssertionError();
                d.open();d.snapshot("windows-ui.png");d.compact(false);d.notice("Waiting for approval");d.compact(true);d.window.dispose();d.session.dispose();
            });
            System.exit(0);
        }
        SwingUtilities.invokeLater(()->{
            Desktop d=new Desktop();
            if(d.prefs.getBoolean("autoStart",true))syncAutoStart(true);
            d.open();
        });
    }
}
