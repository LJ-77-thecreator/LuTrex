package io.github.lj77.lutrex;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {

    /** The LuTrex web app. The phone app always shows the newest version of it. */
    static final String APP_URL = "https://lj-77-thecreator.github.io/LuTrex/";
    static final String APP_HOST = "lj-77-thecreator.github.io";
    static final String APP_PATH = "/LuTrex";

    private static final int REQ_FILE = 1;
    private static final int REQ_NOTIFY = 2;
    private static final String CHANNEL = "lutrex-alerts";

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private String bridgeJs;
    private boolean docStartScript;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Draw behind the system bars on every Android version, then pad below.
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }

        // Keep the app clear of the status bar, navigation bar and keyboard
        // (Android 15 draws apps edge to edge by default).
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                l = s.left; t = s.top; r = s.right; b = Math.max(s.bottom, ime.bottom);
            } else {
                l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight(); b = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(l, t, r, b);
            return insets;
        });

        bridgeJs = readAsset("android-bridge.js");
        createChannel();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " LuTrexAndroid/" + BuildConfigLite.versionName(this));

        web.addJavascriptInterface(new Bridge(), "LuTrexAndroid");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, bridgeJs, Collections.singleton("https://" + APP_HOST));
            docStartScript = true;
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (isAppUrl(u)) return false;
                openOutside(u);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (!docStartScript) view.evaluateJavascript(bridgeJs, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!docStartScript) view.evaluateJavascript(bridgeJs, null);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) showOffline();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                String[] types = mimeTypes(p.getAcceptTypes());
                if (types.length == 1) {
                    i.setType(types[0]);
                } else {
                    i.setType("*/*");
                    if (types.length > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, types);
                }
                if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    startActivityForResult(Intent.createChooser(i, "Choose a file"), REQ_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    toast("No file app found");
                    return false;
                }
                return true;
            }
        });

        // Links with a "download" attribute are handled by the bridge script;
        // anything else that turns into a download is opened outside.
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            if (url.startsWith("http")) openOutside(Uri.parse(url));
        });

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(APP_URL);
    }

    static boolean isAppUrl(Uri u) {
        if (u == null) return false;
        String scheme = u.getScheme();
        if ("blob".equals(scheme) || "data".equals(scheme) || "about".equals(scheme)) return true;
        return "https".equals(scheme) && APP_HOST.equalsIgnoreCase(u.getHost())
                && u.getPath() != null && u.getPath().startsWith(APP_PATH);
    }

    void openOutside(Uri u) {
        try {
            Intent i;
            if ("intent".equals(u.getScheme())) {
                i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME);
                i.addCategory(Intent.CATEGORY_BROWSABLE);
                i.setComponent(null);
                i.setSelector(null);
            } else {
                i = new Intent(Intent.ACTION_VIEW, u);
            }
            startActivity(i);
        } catch (Exception e) {
            toast("No app can open this link");
        }
    }

    void showOffline() {
        String html = "<html><body style='background:#000;color:#fff;font-family:sans-serif;"
                + "display:flex;align-items:center;justify-content:center;height:100vh;margin:0;text-align:center'>"
                + "<div style='padding:24px'><div style='font-size:28px;color:#39ff14;font-weight:bold'>LuTrex</div>"
                + "<p>LuTrex needs internet the first time it opens.<br>After that it also works offline.</p>"
                + "<a href='" + APP_URL + "' style='display:inline-block;margin-top:12px;padding:12px 22px;"
                + "border-radius:12px;background:#39ff14;color:#000;text-decoration:none;font-weight:bold'>Try again</a>"
                + "</div></body></html>";
        web.loadDataWithBaseURL(APP_URL + "offline", html, "text/html", "utf-8", null);
    }

    static String[] mimeTypes(String[] accept) {
        List<String> out = new ArrayList<>();
        if (accept != null) {
            for (String a : accept) {
                if (a == null) continue;
                for (String part : a.split(",")) {
                    String t = part.trim().toLowerCase();
                    if (t.isEmpty()) continue;
                    if (t.startsWith(".")) {
                        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(t.substring(1));
                        if (m == null && t.equals(".json")) m = "application/json";
                        if (m == null) return new String[]{"*/*"};
                        t = m;
                    }
                    if (!out.contains(t)) out.add(t);
                }
            }
        }
        // JSON backups sometimes show up as plain text or "unknown" in file apps.
        if (out.contains("application/json")) {
            if (!out.contains("text/plain")) out.add("text/plain");
            if (!out.contains("application/octet-stream")) out.add("application/octet-stream");
        }
        if (out.isEmpty()) return new String[]{"*/*"};
        return out.toArray(new String[0]);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        if (req == REQ_FILE) {
            Uri[] uris = null;
            if (result == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null && clip.getItemCount() > 0) {
                    uris = new Uri[clip.getItemCount()];
                    for (int i = 0; i < uris.length; i++) uris[i] = clip.getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    uris = new Uri[]{data.getData()};
                }
            }
            if (fileCallback != null) fileCallback.onReceiveValue(uris);
            fileCallback = null;
            return;
        }
        super.onActivityResult(req, result, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_NOTIFY) {
            prefs().edit().putBoolean("askedNotify", true).apply();
            String p = permissionState();
            web.evaluateJavascript("window.__lutrexPerm&&window.__lutrexPerm('" + p + "')", null);
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    // ---------- helpers ----------

    SharedPreferences prefs() {
        return getSharedPreferences("lutrex", MODE_PRIVATE);
    }

    void toast(String msg) {
        runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
    }

    String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString(StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return "";
        }
    }

    void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Trip reminders", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Reminders from LuTrex while the app is open");
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    String permissionState() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                return NotificationManagerCompat.from(this).areNotificationsEnabled() ? "granted" : "denied";
            }
            return prefs().getBoolean("askedNotify", false) ? "denied" : "default";
        }
        return NotificationManagerCompat.from(this).areNotificationsEnabled() ? "granted" : "denied";
    }

    static String safeName(String name) {
        String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\n\\r]", "_").trim();
        return n.isEmpty() ? "LuTrex-file" : n;
    }

    static String guessMime(String name, String mime) {
        if (mime != null && !mime.isEmpty() && !mime.equals("application/octet-stream")) {
            int semi = mime.indexOf(';');
            return semi > 0 ? mime.substring(0, semi).trim() : mime;
        }
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            String ext = name.substring(dot + 1).toLowerCase();
            if (ext.equals("ics")) return "text/calendar";
            if (ext.equals("json")) return "application/json";
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (m != null) return m;
        }
        return "application/octet-stream";
    }

    /** Saves a file to the phone's Downloads folder, and opens calendar files right away. */
    void saveFile(String rawName, String rawMime, byte[] bytes) {
        String name = safeName(rawName);
        String mime = guessMime(name, rawMime);
        try {
            // A private copy, used to hand the file to other apps.
            File dir = new File(getCacheDir(), "shared");
            dir.mkdirs();
            File f = new File(dir, name);
            try (OutputStream o = new FileOutputStream(f)) { o.write(bytes); }
            Uri shareUri = FileProvider.getUriForFile(this, getPackageName() + ".files", f);

            boolean inDownloads = false;
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                v.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri dl = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (dl != null) {
                    try (OutputStream o = cr.openOutputStream(dl)) { o.write(bytes); }
                    v.clear();
                    v.put(MediaStore.Downloads.IS_PENDING, 0);
                    cr.update(dl, v, null, null);
                    inDownloads = true;
                }
            }

            final boolean saved = inDownloads;
            runOnUiThread(() -> {
                if (name.toLowerCase().endsWith(".ics")) {
                    // Hand reminders straight to the Calendar app.
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(shareUri, "text/calendar");
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        startActivity(i);
                        return;
                    } catch (ActivityNotFoundException ignored) { }
                }
                if (saved) {
                    Toast.makeText(this, "Saved to Downloads: " + name, Toast.LENGTH_LONG).show();
                } else {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType(mime);
                    send.putExtra(Intent.EXTRA_STREAM, shareUri);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(send, "Save or share " + name));
                }
            });
        } catch (Exception e) {
            toast("Could not save " + name);
        }
    }

    void showNotification(String title, String body, String tag) {
        if (!"granted".equals(permissionState())) return;
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder nb = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setColor(0xff39ff14)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .setAutoCancel(true);
        try {
            NotificationManagerCompat.from(this).notify(tag == null || tag.isEmpty() ? "lutrex" : tag,
                    (int) (System.currentTimeMillis() & 0xfffffff), nb.build());
        } catch (SecurityException ignored) { }
    }

    /** Small helpers the web app can call. */
    class Bridge {
        @JavascriptInterface
        public void saveFile(String name, String mime, String base64) {
            byte[] bytes;
            try {
                bytes = Base64.decode(base64, Base64.DEFAULT);
            } catch (Exception e) {
                toast("Could not save the file");
                return;
            }
            MainActivity.this.saveFile(name, mime, bytes);
        }

        @JavascriptInterface
        public void toast(String msg) {
            MainActivity.this.toast(msg);
        }

        @JavascriptInterface
        public String notifyPermission() {
            return permissionState();
        }

        @JavascriptInterface
        public void requestNotify() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && !"granted".equals(permissionState())
                        && !prefs().getBoolean("askedNotify", false)) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
                } else {
                    if (!"granted".equals(permissionState())) {
                        // Already refused once: send the user to the app's notification settings.
                        try {
                            Intent i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                            i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(i);
                        } catch (Exception ignored) { }
                    }
                    web.evaluateJavascript("window.__lutrexPerm&&window.__lutrexPerm('" + permissionState() + "')", null);
                }
            });
        }

        @JavascriptInterface
        public void notify(String title, String body, String tag) {
            showNotification(title, body, tag);
        }
    }

    /** Version name without depending on generated BuildConfig. */
    static class BuildConfigLite {
        static String versionName(Context c) {
            try {
                return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            } catch (Exception e) {
                return "1";
            }
        }
    }
}
