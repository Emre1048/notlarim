package com.emre.gunluk;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Günlük: bağımsız uygulama. Notlarım'ın md klasörünü okur ve yazar, Notlarım uygulamasına dokunmaz. */
public class GunlukActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    WebView web; ValueCallback<Uri[]> fileCb; VoiceLoop voice;

    SharedPreferences sp() { return getSharedPreferences("g", MODE_PRIVATE); }
    void js(String s) { runOnUiThread(() -> { if (web != null) web.evaluateJavascript(s, null); }); }
    void ev(String name) { js("window.dispatchEvent(new Event('" + name + "'))"); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int bg = night ? 0xFF000000 : 0xFFF2F2F7;
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(night ? 0xFF1C1C1E : 0xFFFFFFFF);
        if (!night) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder().setDomain(HOST)
                .addPathHandler("/assets/ekler/", path -> {
                    try {
                        File dir = new File(sp().getString("root", ""), "ekler"), f = new File(dir, Uri.decode(path));
                        if (!f.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator) || !f.isFile()) return null;
                        String m = URLConnection.guessContentTypeFromName(f.getName());
                        return new WebResourceResponse(m == null ? "application/octet-stream" : m, null, new FileInputStream(f));
                    } catch (Exception e) { return null; }
                })
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web = new WebView(this); web.setBackgroundColor(bg);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return loader.shouldInterceptRequest(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception e) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null); fileCb = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(Intent.createChooser(i, "Fotoğraf seç"), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "AndroidFS");
        setContentView(web);
        web.loadUrl("https://" + HOST + "/assets/index.html");
    }
    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        super.onActivityResult(rq, rs, d);
        if (rq == 7 && fileCb != null) {
            Uri[] r = null;
            if (rs == RESULT_OK && d != null) {
                if (d.getClipData() != null) { r = new Uri[d.getClipData().getItemCount()]; for (int k = 0; k < r.length; k++) r[k] = d.getClipData().getItemAt(k).getUri(); }
                else if (d.getData() != null) r = new Uri[]{d.getData()};
            }
            fileCb.onReceiveValue(r); fileCb = null;
        }
        if (rq == 8 && rs == RESULT_OK && d != null && d.getData() != null) {
            try {
                String[] id = DocumentsContract.getTreeDocumentId(d.getData()).split(":", 2); String rel = id.length > 1 ? id[1] : "";
                File f = "primary".equals(id[0]) ? new File(Environment.getExternalStorageDirectory(), rel) : "raw".equals(id[0]) ? new File(rel) : new File("/storage/" + id[0], rel);
                if (f.isDirectory()) js("window.__root&&window.__root(" + JSONObject.quote(f.getAbsolutePath()) + ")");
                else android.widget.Toast.makeText(this, "Bu klasöre erişilemiyor, telefon hafızasından bir klasör seç", android.widget.Toast.LENGTH_LONG).show();
            } catch (Exception e) { }
        }
    }
    @Override protected void onPause() { super.onPause(); if (voice != null && voice.active()) voice.stop(false); ev("androidpause"); }
    @Override protected void onResume() { super.onResume(); ev("androidresume"); }
    @Override protected void onDestroy() { if (voice != null) voice.release(); if (web != null) { web.destroy(); web = null; } super.onDestroy(); }
    @Override public void onBackPressed() { if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    /** İçinde Pano klasörü olan yerleri bulur (en çok 4 kat derin). */
    static void find(File d, int depth, List<File> out) {
        if (depth > 4 || out.size() >= 8) return;
        File[] fs = d.listFiles(File::isDirectory); if (fs == null) return;
        for (File f : fs) if (f.getName().equals("Pano")) { String[] n = f.list((x, y) -> y.endsWith(".md")); if (n != null && n.length > 0) { out.add(d); return; } }
        for (File f : fs) { String n = f.getName(); if (n.startsWith(".") || n.equals("Android") || n.equals("DCIM")) continue; find(f, depth + 1, out); }
    }

    class Bridge {
        void voiceSay(JSONObject o) { js("window.__kpVoice&&window.__kpVoice(" + o + ")"); }
        @JavascriptInterface public String rootGet() { return sp().getString("root", ""); }
        @JavascriptInterface public void rootSet(String p) { sp().edit().putString("root", p).commit(); }
        @JavascriptInterface public String roots() {
            List<File> l = new ArrayList<>(); find(Environment.getExternalStorageDirectory(), 0, l); JSONArray a = new JSONArray();
            try { for (File f : l) { String[] n = new File(f, "Pano").list((x, y) -> y.endsWith(".md")); a.put(new JSONObject().put("p", f.getAbsolutePath()).put("n", n == null ? 0 : n.length)); } } catch (Exception e) { }
            return a.toString();
        }
        @JavascriptInterface public String pickFolder() { runOnUiThread(() -> { try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 8); } catch (Exception e) { } }); return null; }
        @JavascriptInterface public boolean hasAccess() { return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager() : checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED; }
        @JavascriptInterface public void requestAccess() { runOnUiThread(() -> {
            try { if (Build.VERSION.SDK_INT >= 30) startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); else requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } }); }
        @JavascriptInterface public String readText(String p) { try { return new String(Files.readAllBytes(new File(p).toPath()), StandardCharsets.UTF_8); } catch (Exception e) { return null; } }
        double put(String p, byte[] data) {
            try {
                File f = new File(p), d = f.getParentFile(); if (d != null && !d.isDirectory()) d.mkdirs();
                if (f.isFile() && f.length() == data.length && Arrays.equals(Files.readAllBytes(f.toPath()), data)) return f.lastModified();
                File tmp = new File(d, "." + f.getName() + ".tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(data); }
                if (!tmp.renameTo(f)) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); } tmp.delete(); }
                return f.lastModified();
            } catch (Exception e) { return -1; }
        }
        @JavascriptInterface public double writeText(String p, String t) { return put(p, t.getBytes(StandardCharsets.UTF_8)); }
        @JavascriptInterface public double writeBase64(String p, String b) { return put(p, Base64.decode(b, Base64.DEFAULT)); }
        @JavascriptInterface public String stat(String p) { File f = new File(p); if (!f.exists()) return null; try { return new JSONObject().put("dir", f.isDirectory()).put("size", f.length()).put("mtime", f.lastModified()).toString(); } catch (Exception e) { return null; } }
        @JavascriptInterface public String list(String p) {
            File[] fs = new File(p).listFiles(); if (fs == null) return null; JSONArray a = new JSONArray();
            try { for (File f : fs) if (!f.getName().endsWith(".tmp")) a.put(new JSONObject().put("name", f.getName()).put("dir", f.isDirectory()).put("mtime", f.lastModified())); } catch (Exception e) { }
            return a.toString();
        }
        /** Notlarım'ı (varsa ilgili notla) açar. */
        @JavascriptInterface public void openNote(String path) { runOnUiThread(() -> {
            Intent i = new Intent().setClassName("com.emre.notlarim", "com.emre.notlarim.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (path != null && !path.isEmpty()) i.putExtra("tab", "pano").putExtra("open", path);
            try { startActivity(i); } catch (Exception e) { android.widget.Toast.makeText(GunlukActivity.this, "Notlarım bulunamadı", android.widget.Toast.LENGTH_SHORT).show(); } }); }
        @JavascriptInterface public void voiceLiveStart() { runOnUiThread(() -> {
            try {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 9); voiceSay(new JSONObject().put("err", "izin")); return; }
                if (voice == null) voice = new VoiceLoop(GunlukActivity.this, new VoiceLoop.Cb() {
                    public void text(String t) { try { voiceSay(new JSONObject().put("text", t)); } catch (Exception e) { } }
                    public void done(String t, boolean send) { try { voiceSay(new JSONObject().put("done", true).put("send", send).put("text", t)); } catch (Exception e) { } }
                    public void error(String m) { try { voiceSay(new JSONObject().put("err", m.contains("izni") ? "izin" : "yok")); } catch (Exception e) { } }
                });
                voice.start("");
            } catch (Exception e) { } }); }
        @JavascriptInterface public void voiceStop(boolean send) { runOnUiThread(() -> { if (voice != null) voice.stop(send); }); }
    }
}
