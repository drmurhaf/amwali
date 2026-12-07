package om.masroofati.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Shows the existing Masroofati page and gives it file open / save and bank messages. */
public class MainActivity extends Activity {
    // fixed origin: the page's saved data belongs to it, so never change it
    private static final String HOST = "appassets.androidplatform.net";
    private static final String HOME = "https://" + HOST + "/index.html";
    private static final int PICK = 1;
    private static final int SAVE = 2;
    private static final int SMS = 3;

    private WebView web;
    private ValueCallback<Uri[]> picker;

    // held in a field: Android keeps preference listeners only weakly
    private final SharedPreferences.OnSharedPreferenceChangeListener newSms =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences p, String key) {
                    tellPage();
                }
            };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                if ("/index.html".equals(u.getPath())) {
                    try {
                        return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
                    } catch (IOException ignored) {
                        // falls through to the empty response
                    }
                }
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !HOST.equals(r.getUrl().getHost()); // never leave the app's page
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> callback, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = callback;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(i, PICK);
                } catch (ActivityNotFoundException e) {
                    picker = null;
                    return false;
                }
                return true;
            }
        });

        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        Updater.listener = new Updater.Listener() {
            @Override
            public void onUpdate(final String json) {
                web.post(new Runnable() {
                    @Override
                    public void run() {
                        web.evaluateJavascript("window.onUpdate&&window.onUpdate(" + json + ")", null);
                    }
                });
            }
        };
        setContentView(web);
        web.loadUrl(HOME);
        getSharedPreferences(SmsReceiver.PREFS, Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(newSms);
    }

    @Override
    protected void onResume() {
        super.onResume();
        tellPage();
    }

    private void tellPage() {
        web.post(new Runnable() {
            @Override
            public void run() {
                web.evaluateJavascript("window.onBankSms&&window.onBankSms()", null);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request != SMS) return;
        if (results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED) toast(R.string.sms_denied);
        // closes the settings window so that it shows the new state when reopened
        web.evaluateJavascript("(function(){var b=document.querySelector('[data-a=\"sclose\"]');if(b)b.click()})()", null);
    }

    private File pending() {
        return new File(getCacheDir(), "pending-export");
    }

    private class Bridge {
        @JavascriptInterface
        public String appVersion() {
            return "1." + Updater.installedBuild(MainActivity.this);
        }

        @JavascriptInterface
        public boolean hasToken() {
            return Updater.hasToken(MainActivity.this);
        }

        @JavascriptInterface
        public boolean setToken(String token) {
            return Updater.setToken(MainActivity.this, token);
        }

        @JavascriptInterface
        public void update(boolean install) {
            Updater.run(MainActivity.this, install);
        }

        @JavascriptInterface
        public boolean smsAllowed() {
            return checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void askSms() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    requestPermissions(new String[]{Manifest.permission.RECEIVE_SMS}, SMS);
                }
            });
        }

        @JavascriptInterface
        public String smsList() {
            return SmsReceiver.list(MainActivity.this);
        }

        @JavascriptInterface
        public void smsDone(String ids) {
            SmsReceiver.done(MainActivity.this, ids);
        }

        @JavascriptInterface
        public void saveFile(final String name, final String type, String text) {
            try (OutputStream out = new FileOutputStream(pending())) {
                out.write(text.getBytes("UTF-8"));
            } catch (IOException e) {
                toast(R.string.save_failed);
                return;
            }
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType(type);
                    i.putExtra(Intent.EXTRA_TITLE, name);
                    try {
                        startActivityForResult(i, SAVE);
                    } catch (ActivityNotFoundException e) {
                        toast(R.string.save_failed);
                    }
                }
            });
        }
    }

    private void toast(final int message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (request == PICK && picker != null) {
            picker.onReceiveValue(uri == null ? null : new Uri[]{uri});
            picker = null;
        } else if (request == SAVE && uri != null) {
            try (InputStream in = new FileInputStream(pending());
                 OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                toast(R.string.saved);
            } catch (IOException | RuntimeException e) {
                toast(R.string.save_failed);
            }
            pending().delete();
        }
    }

    // back button closes the open window first, then leaves the app
    @Override
    public void onBackPressed() {
        web.evaluateJavascript(
                "(function(){var b=document.querySelector('.md:not(.wide) [data-a=\"x\"]')"
                        + "||document.querySelector('[data-a=\"sclose\"]');if(b){b.click();return true}return false})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String closed) {
                        if (!"true".equals(closed)) finish();
                    }
                });
    }
}
