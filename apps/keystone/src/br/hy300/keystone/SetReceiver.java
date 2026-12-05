package br.hy300.keystone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Ações pelo ADB (protegidas por DUMP no manifesto):
 *   SET     --es v "lbx,lby,ltx,lty,rtx,rty,rbx,rby"   valores soltos, em milésimos da tela (0 a 999)
 *   ROT90   guarda cantos e Auto, desliga o Auto e gira 90° horário
 *   NORMAL  restaura o que o ROT90 guardou
 * O result do broadcast não prova que rodou (o processo pode ser morto na entrega): conferir as props.
 */
public class SetReceiver extends BroadcastReceiver {
    private static final String TAG = "hy300-keystone";

    @Override
    public void onReceive(Context c, Intent i) {
        try {
            switch (i.getAction() == null ? "" : i.getAction()) {
                case "br.hy300.keystone.SET": {
                    String v = i.getStringExtra("v");
                    String[] p = v == null ? new String[0] : v.split(",");
                    if (p.length != 8) { Log.e(TAG, "esperava 8 valores em --es v, recebi: " + v); setResultCode(2); return; }
                    int[] vals = new int[8];
                    for (int k = 0; k < 8; k++) vals[k] = Integer.parseInt(p[k].trim());
                    Keystone.set(vals);
                    break;
                }
                case "br.hy300.keystone.ROT90": Keystone.rot90(c); break;
                case "br.hy300.keystone.NORMAL": Keystone.normal(c); break;
                default: Log.e(TAG, "ação desconhecida: " + i.getAction()); setResultCode(2); return;
            }
            setResultCode(0);
        } catch (Exception e) {
            Log.e(TAG, "falhou", e);
            setResultCode(3);
        }
    }
}
