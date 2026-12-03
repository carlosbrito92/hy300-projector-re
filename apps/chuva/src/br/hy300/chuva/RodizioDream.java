package br.hy300.chuva;

import android.service.dreams.DreamService;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.res.AssetManager;
import android.content.SharedPreferences;
import android.provider.Settings;
import java.io.IOException;
import java.util.Arrays;
import java.io.InputStream;

/**
 * Protetor de tela único: a cada boot mostra a próxima cena de assets/cenas/*.html (ordem
 * alfabética, volta ao início no fim). Todas saem do APK, sem rede. Para acrescentar uma cena,
 * basta pôr outro .html em assets/cenas/; ele importa o three.js de "/three.module.min.js".
 */
public class RodizioDream extends DreamService {
    private static final String CENAS = "cenas";
    private WebView web;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);   // qualquer tecla ou toque encerra o protetor
        setFullscreen(true);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setBlockNetworkLoads(true);
        web.setWebViewClient(new Assets(getAssets()));
        setContentView(web);
        web.loadUrl("https://appassets.local/" + CENAS + "/" + cenaDesteBoot());
    }

    /** Cena deste boot: avança uma posição quando o contador de boots do sistema muda. */
    private String cenaDesteBoot() {
        String[] cenas;
        try { cenas = getAssets().list(CENAS); } catch (IOException e) { cenas = null; }
        if (cenas == null || cenas.length == 0) return "";
        Arrays.sort(cenas);
        SharedPreferences p = getSharedPreferences("rodizio", MODE_PRIVATE);
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        int i = p.getInt("indice", -1);
        if (p.getInt("boot", -1) != boot || i < 0) {
            i = (i + 1) % cenas.length;
            p.edit().putInt("boot", boot).putInt("indice", i).apply();
        }
        android.util.Log.i("Rodizio", "boot=" + boot + " indice=" + i + " de " + cenas.length + " -> " + cenas[i % cenas.length]);
        return cenas[i % cenas.length];
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (web != null) web.onResume();
    }

    @Override
    public void onDreamingStopped() {
        if (web != null) web.onPause();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (web != null) { web.destroy(); web = null; }
        super.onDetachedFromWindow();
    }

    // Classe estática: o d8 deste ambiente falha com classe interna não estática (ver documentação).
    static class Assets extends WebViewClient {
        private final AssetManager am;
        Assets(AssetManager am) { this.am = am; }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            if (!"appassets.local".equals(r.getUrl().getHost())) return null;
            String path = r.getUrl().getPath();
            if (path == null) return null;
            try {
                InputStream in = am.open(path.substring(1));
                String mime = path.endsWith(".js") ? "text/javascript"
                        : path.endsWith(".html") ? "text/html" : "application/octet-stream";
                return new WebResourceResponse(mime, "utf-8", in);
            } catch (IOException e) {
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                        new java.util.HashMap<String, String>(), new java.io.ByteArrayInputStream(new byte[0]));
            }
        }
    }
}
