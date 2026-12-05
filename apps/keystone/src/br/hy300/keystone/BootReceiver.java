package br.hy300.keystone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Sobe o servidor da página de controle a cada boot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        c.startForegroundService(new Intent(c, Servidor.class));
    }
}
