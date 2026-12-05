package br.hy300.keystone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;
import java.lang.reflect.Method;

/**
 * Envia ao SurfaceFlinger a transação 1050 (os 8 cantos do keystone), como o app de Configurações.
 * Uso: am broadcast -n br.hy300.keystone/.SetReceiver -a br.hy300.keystone.SET --es v "lbx,lby,ltx,lty,rtx,rty,rbx,rby"
 * Os valores são inteiros em milésimos da tela, na ordem que o SurfaceFlinger lê.
 * O SurfaceFlinger grava as props persist.display.keystone_* (truncando float*1000), por isso somamos 0,5.
 */
public class SetReceiver extends BroadcastReceiver {
    private static final String TAG = "hy300-keystone";

    @Override
    public void onReceive(Context c, Intent i) {
        String v = i.getStringExtra("v");
        String[] p = v == null ? new String[0] : v.split(",");
        if (p.length != 8) {
            Log.e(TAG, "esperava 8 valores em --es v, recebi: " + v);
            setResultCode(2);
            return;
        }
        try {
            Method get = Class.forName("android.os.ServiceManager").getMethod("getService", String.class);
            IBinder sf = (IBinder) get.invoke(null, "SurfaceFlinger");
            Parcel d = Parcel.obtain();
            try {
                d.writeInterfaceToken("android.ui.ISurfaceComposer");
                for (String s : p) d.writeFloat((Integer.parseInt(s.trim()) + 0.5f) * 0.001f);
                boolean ok = sf.transact(1050, d, null, 0);
                Log.i(TAG, "transact(1050) " + v + " -> " + ok);
                setResultCode(ok ? 0 : 1);
            } finally {
                d.recycle();
            }
        } catch (Exception e) {
            Log.e(TAG, "falhou", e);
            setResultCode(3);
        }
    }
}
