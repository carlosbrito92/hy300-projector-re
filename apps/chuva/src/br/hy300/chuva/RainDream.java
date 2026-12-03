package br.hy300.chuva;

import android.service.dreams.DreamService;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.res.AssetManager;
import java.io.IOException;
import java.io.InputStream;

/** Protetor de tela: cena three.js "Janela na chuva" servida de assets/, sem rede. */
public class RainDream extends DreamService {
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
        web.loadUrl("https://appassets.local/" + page());
    }

    /** Página em assets/ que este protetor mostra; subclasses trocam a cena. */
    protected String page() { return "index.html"; }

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
            if (path == null || path.equals("/")) path = "/index.html";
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
