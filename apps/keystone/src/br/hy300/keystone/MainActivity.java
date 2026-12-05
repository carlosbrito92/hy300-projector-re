package br.hy300.keystone;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/** Mostra na parede o endereço da página de controle, com o token. Também garante que o servidor está de pé. */
public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        startForegroundService(new Intent(this, Servidor.class));
        TextView t = new TextView(this);
        t.setTextSize(28);
        t.setGravity(Gravity.CENTER);
        t.setPadding(48, 48, 48, 48);
        t.setText("Controle pelo celular\n\nhttp://" + ip() + ":" + Servidor.PORTA + "/?t=" + Keystone.token(this)
            + "\n\nAbra no navegador do celular e salve como atalho.");
        setContentView(t);
    }

    private static String ip() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
        } catch (Exception ignored) { }
        return "?";
    }
}
