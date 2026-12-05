package br.hy300.keystone;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;
import java.lang.reflect.Method;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Lógica do keystone: manda ao SurfaceFlinger a transação 1050 (os 8 cantos, como o app de Configurações),
 * gira 90° permutando os cantos e restaura. Usada pelo receptor do ADB e pelo servidor HTTP.
 *
 * O Auto do keystone (persist.sys.tpryauto=1) reescreve os cantos, por isso girar o desliga.
 * O SurfaceFlinger trunca float*1000 ao gravar as props, por isso somamos 0,5 antes de enviar.
 */
final class Keystone {
    private static final String TAG = "hy300-keystone";
    static final String[] NOMES = {"lbx", "lby", "ltx", "lty", "rtx", "rty", "rbx", "rby"};
    /** Conteúdo girado 90° no sentido horário, em milésimos da tela, na ordem de NOMES. */
    static final int[] GIRO_90 = {342, 999, 658, 0, 342, 999, 658, 0};
    private static final String AUTO = "persist.sys.tpryauto";
    private static final String PFX = "persist.display.keystone_";

    private Keystone() {}

    static synchronized void set(int[] vals) throws Exception {
        Method get = Class.forName("android.os.ServiceManager").getMethod("getService", String.class);
        IBinder sf = (IBinder) get.invoke(null, "SurfaceFlinger");
        Parcel d = Parcel.obtain();
        try {
            d.writeInterfaceToken("android.ui.ISurfaceComposer");
            for (int v : vals) d.writeFloat((v + 0.5f) * 0.001f);
            boolean ok = sf.transact(1050, d, null, 0);
            Log.i(TAG, "transact(1050) " + Arrays.toString(vals) + " -> " + ok);
            if (!ok) throw new IllegalStateException("transact devolveu false");
        } finally {
            d.recycle();
        }
    }

    static synchronized void rot90(Context c) throws Exception {
        SharedPreferences sp = prefs(c);
        if (!sp.getBoolean("girado", false)) {
            // guarda o estado anterior só na primeira vez, para não sobrescrevê-lo com o já girado
            SharedPreferences.Editor e = sp.edit().putBoolean("girado", true).putString("auto", prop(AUTO));
            for (String n : NOMES) e.putString(n, vazioZero(prop(PFX + n)));
            e.commit();
        }
        setProp(AUTO, "0");
        aplicaEConfere(GIRO_90, "0");
    }

    static synchronized void normal(Context c) throws Exception {
        SharedPreferences sp = prefs(c);
        if (!sp.getBoolean("girado", false)) { Log.i(TAG, "normal: nada a restaurar"); return; }
        int[] vals = new int[8];
        for (int k = 0; k < 8; k++) vals[k] = Integer.parseInt(sp.getString(NOMES[k], "0"));
        String auto = sp.getString("auto", "1");
        aplicaEConfere(vals, null);
        setProp(AUTO, auto);
        sp.edit().putBoolean("girado", false).commit();
    }

    static synchronized void alterna(Context c) throws Exception {
        if (prefs(c).getBoolean("girado", false)) normal(c); else rot90(c);
    }

    /** Envia, espera o SurfaceFlinger gravar as props, confere e repete uma vez se não bateu. */
    private static void aplicaEConfere(int[] vals, String auto) throws Exception {
        for (int tentativa = 0; tentativa < 2; tentativa++) {
            set(vals);
            Thread.sleep(300);
            if (confere(vals, auto)) return;
            Log.w(TAG, "props não bateram, repetindo");
        }
        throw new IllegalStateException("props não conferem depois de 2 tentativas");
    }

    private static boolean confere(int[] vals, String auto) throws Exception {
        for (int k = 0; k < 8; k++)
            if (!String.valueOf(vals[k]).equals(vazioZero(prop(PFX + NOMES[k])))) return false;
        return auto == null || auto.equals(prop(AUTO));
    }

    static String status(Context c) throws Exception {
        StringBuilder b = new StringBuilder("{\"girado\":").append(prefs(c).getBoolean("girado", false))
            .append(",\"auto\":\"").append(prop(AUTO)).append("\",\"cantos\":{");
        for (int k = 0; k < 8; k++)
            b.append(k > 0 ? "," : "").append('"').append(NOMES[k]).append("\":").append(vazioZero(prop(PFX + NOMES[k])));
        return b.append("}}").toString();
    }

    /** Token do servidor HTTP: gerado na primeira vez e guardado. */
    static synchronized String token(Context c) {
        SharedPreferences sp = prefs(c);
        String t = sp.getString("token", null);
        if (t == null) {
            byte[] r = new byte[16];
            new SecureRandom().nextBytes(r);
            StringBuilder h = new StringBuilder();
            for (byte x : r) h.append(String.format("%02x", x));
            t = h.toString();
            sp.edit().putString("token", t).commit();
        }
        return t;
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("estado", Context.MODE_PRIVATE); }

    private static String vazioZero(String v) { return v == null || v.isEmpty() ? "0" : v; }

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
