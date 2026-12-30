package dev.gamadive;

import javax.swing.*;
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
    final JLabel status=new JLabel("Ready • Ctrl + Shift + F12 to stop");
    final JTextField prompt=new JTextField();
    final JTextArea transcript=new JTextArea(6,35);
    final JCheckBox voice=new JCheckBox("Mic"), screen=new JCheckBox("Screen");
    final JPanel more=new JPanel(new BorderLayout());
    final JLabel dot=new JLabel();
    final JComboBox<GraphicsDevice> monitors=new JComboBox<>(GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices());
    volatile TargetDataLine mic;
    volatile SourceDataLine speaker;
    final BlockingQueue<byte[]> output=new ArrayBlockingQueue<>(150);
    final Color ink=new Color(17,32,67),blue=new Color(40,83,209);
    JButton button(String title,Runnable action){
        JButton b=new JButton(title);b.setFocusable(false);b.setMargin(new Insets(6,9,6,9));
        b.setBackground(title.equals("Stop")?new Color(178,44,70):blue);b.setForeground(Color.WHITE);
        b.addActionListener(e->action.run());return b;
    }
    ImageIcon asset(String name,int n){return new ImageIcon(new ImageIcon(getClass().getResource("/"+name+".png")).getImage().getScaledInstance(n,n,Image.SCALE_SMOOTH));}
    void open(){
        window.setAlwaysOnTop(true);window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        window.setIconImage(asset("logo",96).getImage());
        JPanel card=new JPanel(new BorderLayout(6,6));card.setBorder(BorderFactory.createEmptyBorder(10,12,10,12));
        JPanel row=new JPanel(new BorderLayout(6,0));
        dot.setIcon(asset("dot1",44));row.add(dot,"West");
        prompt.setToolTipText("Type in English, Hindi or Hinglish");
        prompt.addActionListener(e->send());row.add(prompt);
        JPanel right=new JPanel(new FlowLayout(0,4,3));
        right.add(button("Send",this::send));right.add(button("History",()->{more.setVisible(!more.isVisible());window.pack();}));
        right.add(button("Settings",this::settings));row.add(right,"East");
        JPanel control=new JPanel(new FlowLayout(0,5,3));
        control.add(voice);control.add(screen);control.add(button("Start",this::start));
        control.add(button("Pause",session::pause));control.add(button("Stop",()->session.stop("Stopped")));
        control.add(button("Correct",()->{session.pause();prompt.requestFocusInWindow();}));
        JPanel info=new JPanel(new BorderLayout());info.add(control,"North");
        status.setForeground(ink);info.add(status,"South");
        transcript.setEditable(false);transcript.setLineWrap(true);transcript.setWrapStyleWord(true);
        more.add(new JScrollPane(transcript));more.add(button("Clear transcript",session::clear),"South");more.setVisible(false);
        card.add(row,"North");card.add(info);card.add(more,"South");
        window.setContentPane(card);window.setPreferredSize(null);prompt.setColumns(21);
        window.pack();window.setLocationByPlatform(true);window.setVisible(true);
        window.addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){session.dispose();}});
        new javax.swing.Timer(50,e->{if(down(17)&&down(16)&&down(123))session.stop("Emergency stop");}).start();
        Thread sound=new Thread(this::audioLoop);sound.setDaemon(true);sound.start();
    }
    void send(){if(session.submit(prompt.getText()))prompt.setText("");}
    String read(String id){
        try{byte[] b=prefs.getByteArray(id,null);return b==null?"":new String(Crypt32Util.cryptUnprotectData(b),java.nio.charset.StandardCharsets.UTF_8);}
        catch(Exception e){return "";}
    }
    void save(String id,String value){
        if(value.isEmpty())prefs.remove(id);
        else prefs.putByteArray(id,Crypt32Util.cryptProtectData(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    void settings(){
        if(session.active()){status.setText("Stop session before opening settings");return;}
        JPasswordField secret=new JPasswordField();
        JTextField model=new JTextField(prefs.get("model",Session.MODEL));
        JTextField note=new JTextField(read("note"));
        JCheckBox forget=new JCheckBox("Delete saved key and notes");
        monitors.setRenderer(new DefaultListCellRenderer(){
            public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){
                GraphicsDevice d=(GraphicsDevice)v;
                return super.getListCellRendererComponent(l,d.getIDstring()+" "+d.getDefaultConfiguration().getBounds(),i,s,f);
            }});
        Object[] fields={asset("logo",85),"AI Studio key • leave empty to keep",secret,"Live model",model,
            "Shared display • entire monitor sent to Google",monitors,"Private local note (max 500)",note,forget,
            "Audio and frames use quota. Network delay varies. No local recording."};
        if(JOptionPane.showConfirmDialog(window,fields,"GamaDive • Settings",JOptionPane.OK_CANCEL_OPTION)==0){
            try{
                String k=new String(secret.getPassword()).trim();
                if(forget.isSelected()){prefs.remove("key");prefs.remove("note");}
                else{if(!k.isEmpty())save("key",k);save("note",note.getText().substring(0,Math.min(500,note.getText().length())));}
                prefs.put("model",model.getText().trim());prefs.flush();status.setText("Settings saved");
            }catch(Exception e){status.setText("Secure storage unavailable");}
        }
        secret.setText("");
    }
    void start(){
        if(session.active())return;
        String k=read("key");if(k.isBlank()){settings();return;}
        display=(GraphicsDevice)monitors.getSelectedItem();
        if((voice.isSelected()||screen.isSelected())&&JOptionPane.showConfirmDialog(window,
            "Stream "+(voice.isSelected()?"microphone ":"")+(screen.isSelected()?"entire "+display.getIDstring():"")+" to Google? Close sensitive windows first.",
            "Start GamaDive",JOptionPane.OK_CANCEL_OPTION)!=0)return;
        session.start(k,prefs.get("model",Session.MODEL),voice.isSelected(),screen.isSelected());
    }
    public void show(String s,String t){SwingUtilities.invokeLater(()->{
        status.setText(s);transcript.setText(t);transcript.setCaretPosition(t.length());
        voice.setEnabled(!session.active());screen.setEnabled(!session.active());
    });}
    public void mic(Consumer<byte[]> send)throws Exception{
        AudioFormat format=new AudioFormat(16000,16,1,true,false);
        TargetDataLine line=AudioSystem.getTargetDataLine(format);
        line.open(format);mic=line;line.start();
        new Thread(()->{byte[] b=new byte[1600];while(mic==line){
            int n=line.read(b,0,b.length);if(n>0)send.accept(Arrays.copyOf(b,n));
        }},"Mic").start();
    }
    void audioLoop(){
        try{
            AudioFormat format=new AudioFormat(24000,16,1,true,false);
            SourceDataLine line=AudioSystem.getSourceDataLine(format);line.open(format,4800);speaker=line;line.start();
            while(true){byte[] data=output.take();long id=playId;
                for(int i=0;i<data.length&&id==playId;i+=960)line.write(data,i,Math.min(960,data.length-i));}
        }catch(Exception e){SwingUtilities.invokeLater(()->status.setText("Audio unavailable • see History"));}
    }
    volatile long playId;
    public void play(byte[] b){output.offer(b);}
    public void silence(){playId++;output.clear();if(speaker!=null)speaker.flush();}
    public void endCapture(){TargetDataLine l=mic;mic=null;if(l!=null)l.close();}
    public static void main(String[] args)throws Exception{
        System.setProperty("sun.java2d.uiScale","1");
        if(args.length>0&&args[0].equals("--smoke")){
            SwingUtilities.invokeAndWait(()->{
                Desktop d=new Desktop();
                if(d.asset("dot1",32).getIconWidth()!=32||d.monitors.getItemCount()==0)throw new AssertionError();
                d.open();d.window.dispose();d.session.dispose();
            });
            System.exit(0);
        }
        SwingUtilities.invokeLater(()->new Desktop().open());
    }
}
