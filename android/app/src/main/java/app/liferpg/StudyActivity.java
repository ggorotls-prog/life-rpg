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
    private boolean needLogin;             // 로그인이 끊겨 있음(다시 열 때 또 받아 본다)
    private int failed;                    // 0 = 정상, 1 = 방금 못 불러옴, 2 = 오류 안내가 떠 있음
    private long loadedAt;
    private ValueCallback<Uri[]> picked;   // 사이트가 녹음·사진·PDF 고르기를 열었을 때

    static Intent screen(Context c) { return new Intent(c, StudyActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);   // 긴 녹음을 올리는 중 화면이 꺼지지 않게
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
                if (res.getStatusCode() == 401 && path.startsWith("/api/") && !path.startsWith("/api/login")) { needLogin = true; signIn(); }
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (!req.isForMainFrame()) return;
                failed = 1;
                v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><body style='font-family:sans-serif;background:#f6f5f1;color:#333;text-align:center;padding:35vh 24px 0'>"
                        + "인터넷이 안 돼요.<br>연결을 확인하고 다시 열어 주세요.<p><a href='" + URL + "'>다시 열기</a>", "text/html", "utf-8", null);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (url == null || !url.startsWith(Work.BASE)) { if (failed == 1) failed = 2; return; }
                loadedAt = System.currentTimeMillis();
                if (failed == 2) { failed = 0; v.clearHistory(); }   // 뒤로 가기가 오류 안내로 돌아가지 않게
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
                // 책은 사진·PDF를 여러 장 고른다(사이트가 image/*를 청한다)
                boolean book = String.join(",", p.getAcceptTypes()).contains("image/");
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_MIME_TYPES, book ? new String[]{"image/*", "application/pdf"} : new String[]{"audio/*", "video/mp4"})
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try { startActivityForResult(Intent.createChooser(i, book ? "사진·PDF 고르기" : "녹음 고르기"), PICK); }
                catch (Exception e) { picked = null; return false; }
                return true;
            }
        });
        // 폰이 화면을 다시 만들었으면 보던 기록으로
        String was = saved == null ? null : saved.getString("url");
        web.loadUrl(was != null && was.startsWith(URL) ? was : URL);
    }

    private void signIn() { if (web != null) WorkApp.SignIn.again(this, web, () -> needLogin = false); }

    // 다시 열 때: 로그인이 끊겨 있으면 또 받아 보고, 30분 지났으면 지성 첫 화면일 때만 새로 불러온다(기록 화면에서는 올리던 녹음이 끊긴다)
    @Override
    protected void onResume() {
        super.onResume();
        if (web == null || loadedAt == 0) return;
        if (needLogin) { signIn(); return; }
        String u = web.getUrl();
        if (picked == null && System.currentTimeMillis() - loadedAt > 30 * 60_000 && (URL.equals(u) || (URL + "#").equals(u))) web.reload();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null && web.getUrl() != null) out.putString("url", web.getUrl());
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || picked == null) return;
        Uri[] all = null;
        ClipData c = result == RESULT_OK && data != null ? data.getClipData() : null;
        if (c != null && c.getItemCount() > 0) {
            all = new Uri[c.getItemCount()];
            for (int n = 0; n < all.length; n++) all[n] = c.getItemAt(n).getUri();
        } else if (result == RESULT_OK && data != null && data.getData() != null) all = new Uri[]{data.getData()};
        picked.onReceiveValue(all);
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
