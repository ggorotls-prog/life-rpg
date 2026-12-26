package app.liferpg;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import app.recordkit.work.Work;

// 📖 지성 기록(2026-12-26 룡 「지성기록이 마이라이프에 뜨도록」) = 지성 기록 사이트 그대로. 사이트를 고치면 여기도 바로 바뀐다.
// 업무 기록과 같은 사이트의 /study라 로그인(쿠키 hs=)도 하나다. 없거나 끊겼으면 RPG 로그인으로 받아 다시 연다(WorkApp.SignIn).
public class StudyActivity extends Activity {
    private static final String URL = Work.BASE + "/study";
    private static final int PICK = 9;
    private FrameLayout root;
    private WebView web;
    private ValueCallback<Uri[]> picked;   // 사이트가 녹음 고르기를 열었을 때

    static Intent screen(Context c) { return new Intent(c, StudyActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#f6f5f1"));
        web = new WebView(this);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.addView(web);
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(light, light);
            root.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets bars = in.getInsets(WindowInsets.Type.systemBars()), ime = in.getInsets(WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                return WindowInsets.CONSUMED;
            });
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                if (Uri.parse(Work.BASE).getHost().equals(req.getUrl().getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, req.getUrl())); } catch (Exception ignored) {}
                return true;
            }

            // 로그인이 없거나 끊겼을 때(401)만 RPG 로그인으로 다시 받는다
            @Override
            public void onReceivedHttpError(WebView v, WebResourceRequest req, WebResourceResponse res) {
                String path = String.valueOf(req.getUrl().getPath());
                if (res.getStatusCode() == 401 && path.startsWith("/api/") && !path.startsWith("/api/login")) WorkApp.SignIn.again(StudyActivity.this, web);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (!req.isForMainFrame()) return;
                v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><body style='font-family:sans-serif;background:#f6f5f1;color:#333;text-align:center;padding:35vh 24px 0'>"
                        + "인터넷이 안 돼요.<br>연결을 확인하고 다시 열어 주세요.<p><a href='" + URL + "'>다시 열기</a>", "text/html", "utf-8", null);
            }

            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                root.removeView(v);
                v.destroy();
                web = null;
                recreate();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picked != null) picked.onReceiveValue(null);
                picked = cb;
                // 삼성 녹음 파일(m4a)이 폰에 따라 영상으로 적혀 있기도 해 둘 다 보인다
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/mp4"});
                try { startActivityForResult(Intent.createChooser(i, "녹음 고르기"), PICK); }
                catch (Exception e) { picked = null; return false; }
                return true;
            }
        });
        web.loadUrl(URL);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || picked == null) return;
        Uri u = result == RESULT_OK && data != null ? data.getData() : null;
        ClipData c = u == null && result == RESULT_OK && data != null ? data.getClipData() : null;
        if (c != null && c.getItemCount() > 0) u = c.getItemAt(0).getUri();
        picked.onReceiveValue(u == null ? null : new Uri[]{u});
        picked = null;
    }

    // 뒤로 = 사이트 안에서 한 칸, 처음이면 첫 화면으로. 닫지 않는다(적던 글·올리던 녹음이 남게)
    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else moveTaskToBack(true);
    }

    @Override
    protected void onDestroy() {
        if (web != null) { root.removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
