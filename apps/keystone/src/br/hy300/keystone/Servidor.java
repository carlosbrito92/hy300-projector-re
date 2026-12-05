package br.hy300.keystone;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Servidor HTTP mínimo da página de controle do celular (porta 8300, um cliente por vez).
 * Toda requisição exige o token (?t=); só existem GET / (página), GET /status, POST /rot90 e POST /normal.
 * Roda como uid de sistema, por isso não serve arquivos, não executa comandos e ignora corpo e cabeçalhos.
 */
public class Servidor extends Service {
    static final int PORTA = 8300;
    private static final String TAG = "hy300-keystone";
    private static final String PAGINA =
        "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>HY300</title>"
        + "<style>body{font:20px sans-serif;background:#111;color:#eee;margin:0;padding:24px}"
        + "button{display:block;width:100%;font-size:26px;padding:28px;margin:16px 0;border:0;border-radius:16px;background:#2d6cdf;color:#fff}"
        + "pre{white-space:pre-wrap;color:#9c9}</style><h1>HY300</h1>"
        + "<button onclick=\"a('rot90')\">Girar 90°</button><button onclick=\"a('normal')\">Normal</button><pre id=s></pre>"
        + "<script>const q=location.search;async function a(x){s.textContent='...';try{const r=await fetch('/'+x+q,{method:'POST'});"
        + "s.textContent=r.status+' '+await r.text()}catch(e){s.textContent='erro: '+e}}"
        + "fetch('/status'+q).then(r=>r.text()).then(t=>s.textContent=t)</script>";

    private Thread fio;
    private String token;

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        NotificationChannel ch = new NotificationChannel("srv", "Servidor de controle", NotificationManager.IMPORTANCE_MIN);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        startForeground(1, new Notification.Builder(this, "srv").setSmallIcon(android.R.drawable.ic_menu_manage)
            .setContentTitle("HY300 keystone: página de controle na porta " + PORTA).build());
        if (fio == null) {
            token = Keystone.token(this);
            fio = new Thread(this::atende, "http");
            fio.start();
            Thread botao = new Thread(new BotaoProjecao(this), "ir");
            botao.setDaemon(true);
            botao.start();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    private void atende() {
        try (ServerSocket ss = new ServerSocket(PORTA, 4)) {
            while (true) {
                try (Socket s = ss.accept()) {
                    s.setSoTimeout(3000);
                    trata(s);
                } catch (Exception e) {
                    Log.w(TAG, "requisição falhou: " + e);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "servidor parou", e);
            fio = null;
        }
    }

    private void trata(Socket s) throws IOException {
        InputStream in = s.getInputStream();
        OutputStream out = s.getOutputStream();
        String linha = leLinha(in);
        for (int n = 0; n < 64; n++) { String h = leLinha(in); if (h == null || h.isEmpty()) break; }
        String[] p = linha == null ? new String[0] : linha.split(" ");
        if (p.length < 2) { resp(out, 400, "text/plain", "pedido inválido"); return; }
        int q = p[1].indexOf('?');
        String caminho = q < 0 ? p[1] : p[1].substring(0, q);
        String t = q < 0 ? "" : param(p[1].substring(q + 1), "t");
        if (!MessageDigest.isEqual(t.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            resp(out, 403, "text/plain", "token inválido");
            return;
        }
        boolean get = p[0].equals("GET"), post = p[0].equals("POST");
        try {
            if (get && caminho.equals("/")) resp(out, 200, "text/html; charset=utf-8", PAGINA);
            else if (get && caminho.equals("/status")) resp(out, 200, "application/json", Keystone.status(this));
            else if (post && caminho.equals("/rot90")) { Keystone.rot90(this); resp(out, 200, "application/json", Keystone.status(this)); }
            else if (post && caminho.equals("/normal")) { Keystone.normal(this); resp(out, 200, "application/json", Keystone.status(this)); }
            else resp(out, 404, "text/plain", "não encontrado");
        } catch (Exception e) {
            Log.e(TAG, "ação falhou", e);
            resp(out, 500, "text/plain", "falhou: " + e.getMessage());
        }
    }

    private static String param(String query, String nome) {
        for (String kv : query.split("&"))
            if (kv.startsWith(nome + "=")) return kv.substring(nome.length() + 1);
        return "";
    }

    /** Lê uma linha (até \n, sem \r); devolve null no fim do fluxo ou se passar de 4 KB. */
    private static String leLinha(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') return b.toString("UTF-8").replace("\r", "");
            if (b.size() > 4096) return null;
            b.write(c);
        }
        return b.size() == 0 ? null : b.toString("UTF-8");
    }

    private static void resp(OutputStream out, int codigo, String tipo, String corpo) throws IOException {
        byte[] c = corpo.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + codigo + " X\r\nContent-Type: " + tipo + "\r\nContent-Length: " + c.length
            + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(c);
        out.flush();
    }
}
