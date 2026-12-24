package it.tuttostream.tv;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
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
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.Normalizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    static final String URL = "file:///android_asset/www/index.html";
    static final String JWQ = "query($s:String!){popularTitles(country:IT,first:8,filter:{searchQuery:$s}){edges{node{objectType content(country:IT,language:it){title originalReleaseYear} offers(country:IT,platform:WEB){package{shortName} standardWebURL}}}}}";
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
        public void lookup(final int id, final String p, final String t, final int year, final String country, final String lang) {
            new Thread(new Runnable() { public void run() {
                String out;
                try { out = jw(p, t, year, country, lang); } catch (Exception e) { out = "{\"error\":\"rete\"}"; }
                final String js = "window.__jwDone(" + id + "," + JSONObject.quote(out) + ")";
                runOnUiThread(new Runnable() { public void run() { web.evaluateJavascript(js, null); } });
            } }).start();
        }

        @JavascriptInterface
        public void web(final String url) {
            runOnUiThread(new Runnable() { public void run() {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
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

    static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s.toLowerCase(), Normalizer.Form.NFD)
            .replaceAll("[\\u0300-\\u036f]", "").replaceAll("[^a-z0-9]+", " ").trim();
    }

    static String find(String re, String in) {
        Matcher m = Pattern.compile(re).matcher(in);
        if (!m.find()) { return null; }
        return m.groupCount() > 0 ? m.group(1) : m.group();
    }

    String jw(String p, String t, int year, String country, String lang) throws Exception {
        if (country == null || !country.matches("[A-Z]{2}")) { country = "IT"; }
        if (lang == null || !lang.matches("[a-z]{2}")) { lang = "it"; }
        if (t.length() > 120) { t = t.substring(0, 120); }
        JSONObject body = new JSONObject();
        body.put("query", JWQ.replace("country:IT", "country:" + country).replace("language:it", "language:" + lang));
        body.put("variables", new JSONObject().put("s", t));
        HttpURLConnection c = (HttpURLConnection) new URL("https://apis.justwatch.com/graphql").openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setDoOutput(true);
        c.setRequestProperty("content-type", "application/json");
        OutputStream os = c.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.close();
        InputStream is = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) > 0) { bo.write(buf, 0, n); }
        JSONObject j = new JSONObject(bo.toString("UTF-8"));
        JSONObject d = j.optJSONObject("data");
        JSONObject pt = d == null ? null : d.optJSONObject("popularTitles");
        JSONArray edges = pt == null ? null : pt.optJSONArray("edges");
        String want = norm(t);
        JSONObject res = null;
        int bestScore = -1;
        for (int i = 0; edges != null && i < edges.length(); i++) {
            JSONObject node = edges.getJSONObject(i).optJSONObject("node");
            if (node == null) { continue; }
            JSONArray offs = node.optJSONArray("offers");
            String url = null;
            for (int k = 0; offs != null && k < offs.length(); k++) {
                JSONObject o = offs.getJSONObject(k);
                JSONObject pk = o.optJSONObject("package");
                String u = o.optString("standardWebURL", "");
                if (pk != null && p.equals(pk.optString("shortName")) && u.length() > 0) { url = u; break; }
            }
            if (url == null) { continue; }
            JSONObject ct = node.optJSONObject("content");
            String title = ct == null ? "" : ct.optString("title", "");
            int y = ct == null ? 0 : ct.optInt("originalReleaseYear", 0);
            int score = 0;
            if (norm(title).equals(want)) { score += 10; }
            if (year > 0 && y == year) { score += 5; }
            if (score > bestScore) {
                bestScore = score;
                res = new JSONObject();
                res.put("found", true);
                res.put("title", title);
                res.put("year", y);
                res.put("type", node.optString("objectType", ""));
                res.put("url", url);
                res.put("rid", find("R_\\d+_HD", url));
                res.put("serie", find("sky[a-z0-9]+_[0-9a-f]{16,}", url));
                res.put("slug", find("/streaming/([a-z0-9-]+)/", url));
                res.put("nid", find("netflix\\.com/(?:[a-z-]+/)?title/(\\d+)", url));
                res.put("uuid", find("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", url));
            }
        }
        if (res == null) { return "{\"found\":false}"; }
        return res.toString();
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
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(0xFF12121A);
        getWindow().setNavigationBarColor(0xFF12121A);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30 ? 3 : 1;
            getWindow().setAttributes(lp);
        }
        web = new WebView(this);
        final android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(0xFF12121A);
        root.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in.consumeSystemWindowInsets();
            }
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        web.setBackgroundColor(0xFF12121A);
        getWindow().getDecorView().setBackgroundColor(0xFF12121A);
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
