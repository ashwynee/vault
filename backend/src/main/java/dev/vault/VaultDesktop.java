package dev.vault;

import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native lifecycle window; the existing React UI opens in the user's default browser. */
final class VaultDesktop {
    private static final URI UI=URI.create("http://127.0.0.1:8765/");
    private final AtomicBoolean closing=new AtomicBoolean();
    private JFrame window;
    private JLabel status;
    private JButton open,exit;
    private volatile ConfigurableApplicationContext service;

    static void launch(String[] args){
        if(GraphicsEnvironment.isHeadless())throw new IllegalStateException("Vault needs a graphical desktop. Use the server launcher for headless development.");
        SwingUtilities.invokeLater(()->new VaultDesktop().start(args));
    }
    private void start(String[] args){
        window=new JFrame("Vault");
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter(){@Override public void windowClosing(WindowEvent e){shutdown();}});
        JPanel panel=new JPanel(new BorderLayout(0,16));
        panel.setBorder(BorderFactory.createEmptyBorder(24,24,24,24));
        JLabel title=new JLabel("Vault");
        title.setFont(title.getFont().deriveFont(Font.BOLD,28f));
        title.setForeground(new Color(31,85,69));
        panel.add(title,BorderLayout.NORTH);
        status=new JLabel("<html>Starting your local vault…</html>");
        status.setPreferredSize(new Dimension(360,68));
        panel.add(status,BorderLayout.CENTER);
        JPanel controls=new JPanel(new FlowLayout(FlowLayout.RIGHT,8,0));
        open=new JButton("Open Vault");
        open.setEnabled(false);
        open.addActionListener(e->browse());
        exit=new JButton("Lock and exit");
        exit.addActionListener(e->shutdown());
        controls.add(open);controls.add(exit);panel.add(controls,BorderLayout.SOUTH);
        window.setContentPane(panel);window.pack();window.setMinimumSize(window.getSize());window.setLocationRelativeTo(null);window.setVisible(true);
        Thread startup=new Thread(()->{
            try{
                // Force the installed launcher to use the existing loopback origin.
                var safe=new ArrayList<>(List.of(args));
                safe.add("--server.address=127.0.0.1");safe.add("--server.port=8765");
                SpringApplication app=new SpringApplication(VaultApplication.class);
                app.setHeadless(false);
                service=app.run(safe.toArray(String[]::new));
                if(closing.get()){service.close();return;}
                SwingUtilities.invokeLater(()->{
                    if(closing.get())return;
                    status.setText("<html>Vault is running locally.<br>Keep this window open while using the browser.<br>Lock and exit when finished.</html>");
                    open.setEnabled(true);browse();
                });
            }catch(Exception e){
                if(!closing.get())SwingUtilities.invokeLater(()->{
                    status.setText("<html>Vault could not start. Close any other Vault instance or program using port 8765, then try again. Your vault has not been reset.</html>");
                    open.setEnabled(false);exit.setText("Exit");
                });
            }
        },"vault-desktop-start");
        startup.start();
    }
    private void browse(){
        if(closing.get()||service==null||!service.isActive())return;
        try{
            if(!Desktop.isDesktopSupported()||!Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))throw new UnsupportedOperationException();
            Desktop.getDesktop().browse(UI);
        }catch(Exception e){
            status.setText("<html>Vault is running. Open http://127.0.0.1:8765 in your browser. Keep this window open.</html>");
        }
    }
    private void shutdown(){
        if(!closing.compareAndSet(false,true))return;
        open.setEnabled(false);exit.setEnabled(false);status.setText("Locking and stopping Vault…");
        Thread stop=new Thread(()->{
            try{
                ConfigurableApplicationContext current=service;
                if(current!=null&&current.isActive()){
                    current.getBean(VaultStore.class).lock();
                    current.close();
                }
            }finally{System.exit(0);}
        },"vault-desktop-stop");
        stop.start();
    }
}
