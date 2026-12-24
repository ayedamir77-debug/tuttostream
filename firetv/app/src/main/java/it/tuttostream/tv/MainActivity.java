package it.tuttostream.tv;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

public class MainActivity extends Activity {
    static final String URL = "https://ayedamir77-debug.github.io/tuttostream/";
    WebView web;

    class Bridge {
        @JavascriptInterface
        public void warm(final String pkg) {
            runOnUiThread(new Runnable() { public void run() {
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (i == null) { i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg); }
                    if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
                } catch (Exception e) { }
            } });
        }

        @JavascriptInterface
        public String installed(String csv) {
            StringBuilder out = new StringBuilder();
            for (String pkg : csv.split(",")) {
                pkg = pkg.trim();
                if (pkg.length() == 0) { continue; }
                try {
                    getPackageManager().getPackageInfo(pkg, 0);
                    if (out.length() > 0) { out.append(','); }
                    out.append(pkg);
                } catch (Exception e) { }
            }
            return out.toString();
        }

        @JavascriptInterface
        public void open(final String uri) {
            runOnUiThread(new Runnable() { public void run() { launch(uri); } });
        }
    }

    void launch(String uri) {
        try {
            Intent i = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Non riesco ad aprire l'app", Toast.LENGTH_LONG).show();
        }
    }

    boolean isTv() {
        try {
            android.app.UiModeManager um = (android.app.UiModeManager) getSystemService(UI_MODE_SERVICE);
            if (um != null && um.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION) { return true; }
        } catch (Exception e) { }
        return getPackageManager().hasSystemFeature("android.software.leanback")
            || getPackageManager().hasSystemFeature("amazon.hardware.fire_tv");
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        web.setBackgroundColor(0xFF12121A);
        getWindow().getDecorView().setBackgroundColor(0xFF12121A);
        web.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in;
            }
        });
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.addJavascriptInterface(new Bridge(), "FireTV");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url.startsWith("intent:")) { launch(url); return true; }
                return false;
            }
        });
        web.loadUrl(URL + (isTv() ? "?tv=1" : "?app=1"));
        web.requestFocus();
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && web.canGoBack()) { web.goBack(); return true; }
        return super.onKeyDown(code, e);
    }
}
