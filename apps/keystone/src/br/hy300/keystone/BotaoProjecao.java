package br.hy300.keystone;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Lê os eventos do controle IR direto do kernel e alterna o giro de 90° a cada aperto do botão de projeção
 * (comando 0x93, KEY_OPEN no kernel, F4 no Android; o sistema não faz nada com ele).
 * O app só observa: a tecla continua chegando ao Android. Procura o dispositivo pelo nome, porque o
 * número do eventN muda entre boots; se a leitura falhar, tenta de novo depois de alguns segundos.
 */
final class BotaoProjecao implements Runnable {
    private static final String TAG = "hy300-keystone";
    private static final String DISPOSITIVO = "sunxi-ir-uinput";
    private static final int EV_KEY = 1, KEY_OPEN = 134;
    private final Context ctx;

    BotaoProjecao(Context ctx) { this.ctx = ctx; }

    @Override
    public void run() {
        while (true) {
            try {
                File dev = acha();
                if (dev == null) throw new IOException("dispositivo " + DISPOSITIVO + " não encontrado");
                Log.i(TAG, "lendo o botão de projeção em " + dev);
                le(dev);
            } catch (Exception e) {
                Log.w(TAG, "botão de projeção: " + e);
            }
            try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
        }
    }

    private static File acha() throws IOException {
        for (int n = 0; n < 32; n++) {
            File nome = new File("/sys/class/input/event" + n + "/device/name");
            if (nome.exists() && new String(Files.readAllBytes(nome.toPath()), StandardCharsets.UTF_8).trim().equals(DISPOSITIVO))
                return new File("/dev/input/event" + n);
        }
        return null;
    }

    /** struct input_event: timeval (2×4 bytes em processo de 32 bits, 2×8 em 64), type u16, code u16, value s32. */
    private void le(File dev) throws Exception {
        int tv = android.os.Process.is64Bit() ? 16 : 8;
        byte[] b = new byte[tv + 8];
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        try (FileInputStream in = new FileInputStream(dev)) {
            while (true) {
                int lido = 0;
                while (lido < b.length) {
                    int r = in.read(b, lido, b.length - lido);
                    if (r < 0) throw new IOException("fim do fluxo");
                    lido += r;
                }
                // value 1 = apertou; 0 = soltou; 2 = repetição de quem segura o botão (ignorados)
                if (bb.getShort(tv) == EV_KEY && bb.getShort(tv + 2) == KEY_OPEN && bb.getInt(tv + 4) == 1) {
                    try {
                        Keystone.alterna(ctx);
                    } catch (Exception e) {
                        Log.e(TAG, "alternar o giro falhou", e);
                    }
                }
            }
        }
    }
}
