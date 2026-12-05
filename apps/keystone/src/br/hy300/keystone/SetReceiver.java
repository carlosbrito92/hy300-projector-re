package br.hy300.keystone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;
import java.lang.reflect.Method;

/**
 * Envia ao SurfaceFlinger a transação 1050 (os 8 cantos do keystone), como o app de Configurações.
 *
 * Ações (todas protegidas por DUMP no manifesto):
 *   SET     --es v "lbx,lby,ltx,lty,rtx,rty,rbx,rby"   valores soltos, em milésimos da tela (0 a 999)
 *   ROT90   guarda os 8 cantos e o tpryauto atuais, desliga o Auto e gira o conteúdo 90° (sentido horário)
 *   NORMAL  restaura o que o ROT90 guardou (cantos e Auto)
 *
 * O Auto do keystone (persist.sys.tpryauto=1) reescreve os cantos, por isso o ROT90 o desliga.
 * O SurfaceFlinger trunca float*1000 ao gravar as props, por isso somamos 0,5 antes de enviar.
 */
public class SetReceiver extends BroadcastReceiver {
    private static final String TAG = "hy300-keystone";
    private static final String[] NOMES = {"lbx", "lby", "ltx", "lty", "rtx", "rty", "rbx", "rby"};
    private static final int[] GIRO_90 = {342, 999, 658, 0, 342, 999, 658, 0};
    private static final String AUTO = "persist.sys.tpryauto";

    @Override
    public void onReceive(Context c, Intent i) {
        SharedPreferences sp = c.getSharedPreferences("estado", Context.MODE_PRIVATE);
        try {
            switch (i.getAction() == null ? "" : i.getAction()) {
                case "br.hy300.keystone.SET": {
                    String v = i.getStringExtra("v");
                    String[] p = v == null ? new String[0] : v.split(",");
                    if (p.length != 8) { Log.e(TAG, "esperava 8 valores em --es v, recebi: " + v); setResultCode(2); return; }
                    int[] vals = new int[8];
                    for (int k = 0; k < 8; k++) vals[k] = Integer.parseInt(p[k].trim());
                    enviar(vals);
                    break;
                }
                case "br.hy300.keystone.ROT90": {
                    if (!sp.getBoolean("girado", false)) {
                        // guarda o estado anterior só na primeira vez, para não sobrescrevê-lo com o já girado
                        SharedPreferences.Editor e = sp.edit().putBoolean("girado", true).putString("auto", prop(AUTO));
                        for (String n : NOMES) e.putString(n, prop("persist.display.keystone_" + n));
                        e.commit();
                    }
                    setProp(AUTO, "0");
                    enviar(GIRO_90);
                    break;
                }
                case "br.hy300.keystone.NORMAL": {
                    if (!sp.getBoolean("girado", false)) { Log.i(TAG, "NORMAL: nada a restaurar (não está girado)"); break; }
                    int[] vals = new int[8];
                    for (int k = 0; k < 8; k++) vals[k] = Integer.parseInt(sp.getString(NOMES[k], "0"));
                    enviar(vals);
                    setProp(AUTO, sp.getString("auto", "1"));
                    sp.edit().putBoolean("girado", false).commit();
                    break;
                }
                default:
                    Log.e(TAG, "ação desconhecida: " + i.getAction());
                    setResultCode(2);
                    return;
            }
            setResultCode(0);
        } catch (Exception e) {
            Log.e(TAG, "falhou", e);
            setResultCode(3);
        }
    }

    private static void enviar(int[] vals) throws Exception {
        Method get = Class.forName("android.os.ServiceManager").getMethod("getService", String.class);
        IBinder sf = (IBinder) get.invoke(null, "SurfaceFlinger");
        Parcel d = Parcel.obtain();
        try {
            d.writeInterfaceToken("android.ui.ISurfaceComposer");
            for (int v : vals) d.writeFloat((v + 0.5f) * 0.001f);
            boolean ok = sf.transact(1050, d, null, 0);
            Log.i(TAG, "transact(1050) " + java.util.Arrays.toString(vals) + " -> " + ok);
            if (!ok) throw new IllegalStateException("transact devolveu false");
        } finally {
            d.recycle();
        }
    }

    private static String prop(String k) throws Exception {
        Method m = Class.forName("android.os.SystemProperties").getMethod("get", String.class, String.class);
        return (String) m.invoke(null, k, "");
    }

    private static void setProp(String k, String v) throws Exception {
        Method m = Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class);
        m.invoke(null, k, v);
        Log.i(TAG, k + "=" + v);
    }
}
