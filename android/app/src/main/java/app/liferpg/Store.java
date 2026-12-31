package app.liferpg;

import android.content.Context;
import android.content.SharedPreferences;

// 폰 안에만 두는 것: 로그인 열쇠, 위젯에 보일 요약(화면이 계산해 넘겨 준 것).
final class Store {
    private static Store one;
    private final SharedPreferences p;

    private Store(Context c) { p = c.getApplicationContext().getSharedPreferences("rpg", Context.MODE_PRIVATE); }

    static synchronized Store get(Context c) {
        if (one == null) one = new Store(c);
        return one;
    }

    String token() { return p.getString("token", ""); }
    void setToken(String t) {
        SharedPreferences.Editor e = p.edit().putString("token", t == null ? "" : t);
        if (t == null || t.isEmpty()) e.remove("summary");
        e.apply();
    }

    // 가입 신청한 닉네임(승인 기다림, 화면이 넘겨 줌). 15분 확인이 승인·거절을 알림으로 알린 뒤 비운다
    String waitNick() { return p.getString("wait", ""); }
    void setWait(String n) { p.edit().putString("wait", n == null ? "" : n).apply(); }
    // 지난 확인 때 본 것: 주인의 기다리는 신청 수, 구성원의 확장팩 상태({팩: 상태}). 늘어난 것만 알린다
    int seenPending() { return p.getInt("seenPending", 0); }
    void setSeenPending(int n) { p.edit().putInt("seenPending", n).apply(); }
    String seenPacks() { return p.getString("seenPacks", "{}"); }
    void setSeenPacks(String json) { p.edit().putString("seenPacks", json == null ? "{}" : json).apply(); }

    // 로그아웃·탈퇴(2026-11-18): 앞사람 것을 이 폰에서 모두 지운다. UI 줄에서 부른다(쿠키·웹 저장소).
    // 지우는 것: RPG 열쇠·위젯 요약·지난 확인 기록, 위젯 할 일 목록(rpg-widget),
    //   앱 안 업무 기록(todohub* = 로그인 쿠키·내 정보·위젯 목록·안 보낸 할 일)·관계 기록(rel = 열쇠·통화 확인 위치) 저장,
    //   모든 쿠키(업무 hs= · 영성 pr=), 건강·재정 기록 화면의 웹 저장소(ggorotls-prog.github.io = 로그인 열쇠 life_token·fin_session).
    // 남기는 것: 가입 승인 기다리는 닉네임(wait) = 로그인 전 상태. 묵상 알림 시각·잠금 등 이 폰 설정.
    // 둘로 나눈다: wipePrefs는 부른 줄에서 바로(뒤따르는 새 로그인 열쇠를 지우지 않게), wipeWeb은 UI 줄에서.
    // 아직 못 보낸 할 일(todohub-outbox)은 all일 때만 지운다 = 탈퇴했거나 다른 사람이 로그인했을 때.
    //   같은 사람이 로그아웃·로그인 풀림 뒤 다시 들어오면 못 보낸 것이 그대로 보내진다(2026-11-18 프로그래머 점검).
    static void wipePrefs(Context c, boolean all) {
        Context ac = c.getApplicationContext();   // 이름 app은 쓰지 않는다(패키지 app.recordkit과 겹침)
        get(ac).p.edit().putString("token", "").remove("summary").remove("seenPending").remove("seenPacks").remove("aiRow").apply();
        for (String f : new String[]{"rpg-widget", "todohub", "todohub-notify", "todohub-widget", "todohub-cal", "rel"})
            ac.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().apply();
        // 건강 기록의 바로 오는 알림(2026-12-29): 로그아웃만 해도 끄고 서버의 폰 주소와 열쇠 사본을 지운다
        app.recordkit.health.LifeSignal.off(ac);
        if (!all) return;
        ac.getSharedPreferences("todohub-outbox", Context.MODE_PRIVATE).edit().clear().apply();
        // 앞사람이 영성 ＋에 적다 만 글 · 은행 알림에서 온 「안 적은 것」도 다음 사람에게 보이지 않게(2026-12-26).
        // 이미 본 알림 표시(seen)는 남긴다: 지우면 아직 떠 있는 옛 알림을 다시 훑어 다음 사람 목록에 또 담는다
        ac.getSharedPreferences("spirit_draft", Context.MODE_PRIVATE).edit().clear().apply();
        ac.getSharedPreferences("fin_pending", Context.MODE_PRIVATE).edit().remove("list").apply();
        // 앞사람의 「금액 · 가게 / 기록할까요?」 같은 알림도 치우고, 재정 위젯의 「안 적은 것」 수도 다시 그린다
        try { ac.getSystemService(android.app.NotificationManager.class).cancelAll(); } catch (Exception ignored) {}
        app.recordkit.fin.FinWidget.refresh(ac);
    }
    // all = 탈퇴했거나 다른 사람이 로그인했을 때
    static void wipeWeb(Context c, boolean all) {
        Context ac = c.getApplicationContext();
        app.recordkit.spirit.SpiritScreen.dropWarm();   // 미리 펴 둔 앞사람의 앱 성경
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) {}
        String records = "https://ggorotls-prog.github.io";
        if (all) {
            // 이 폰 설정인 「취침 잠금 켬」만 남긴다
            wipeSite(ac, records, "for(const k of Object.keys(localStorage))if(k!=='life_lock_on')localStorage.removeItem(k)");
            // 업무 화면이 기억해 둔 앞사람 이름·목록·적다 만 글(그 화면의 로그아웃이 지우는 것과 같다)
            wipeSite(ac, app.recordkit.work.Api.BASE, "for(const k of Object.keys(localStorage))if(k.startsWith('cache:')||k==='study-who')localStorage.removeItem(k);caches.delete('study-kept')");
            // 영성 화면이 인터넷 없을 때 보여 주려고 받아 둔 앞사람 기록. 쓰다 만 글은 사람마다 따로 두어 그대로 둔다
            wipeSite(ac, app.recordkit.spirit.Net.BASE, "localStorage.removeItem('pr:bible-now');caches.keys().then(a=>a.forEach(k=>caches.delete(k)))");
        } else wipeSite(ac, records, "for(const k of ['life_token','life_token_op','fin_session','fin_token','fin_cache'])localStorage.removeItem(k)");
        AiWidget.draw(ac);
        try { app.recordkit.work.Work.refresh(ac); } catch (Exception ignored) {}   // 업무 기록 위젯도 비운 상태로 다시 그림
    }

    // 그 주소의 빈 화면을 잠깐 열어(인터넷은 안 쓴다) 그 안에서 지운다(2026-12-27).
    // 전에 쓰던 WebStorage.deleteOrigin은 이 저장소(localStorage)를 지우지 않아, 로그아웃해도 재정·건강 로그인 열쇠가 남고 다음 사람에게 앞사람 장부가 열렸다
    private static void wipeSite(Context ac, String site, String js) {
        try {
            android.webkit.WebView w = new android.webkit.WebView(ac);
            w.getSettings().setJavaScriptEnabled(true);
            w.getSettings().setDomStorageEnabled(true);
            android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            Runnable end = w::destroy;
            // 그사이 폰이 화면 엔진을 닫으면 이 화면도 받아 줘야 한다. 하나라도 안 받으면 안드로이드가 앱을 통째로 끈다
            w.setWebViewClient(new android.webkit.WebViewClient() {
                @Override public boolean onRenderProcessGone(android.webkit.WebView v, android.webkit.RenderProcessGoneDetail d) { h.removeCallbacks(end); end.run(); return true; }
            });
            w.loadDataWithBaseURL(site + "/", "<script>" + js + "</script>", "text/html", "utf-8", null);
            h.postDelayed(end, 10_000);
        } catch (Exception ignored) {}
    }

    // 맨 아래 AI 줄을 보이는 사람(룡)의 폰인가(2026-12-25). 아니면 듀엣 알림을 세지 않는다. 로그아웃하면 지운다
    boolean aiRow() { return p.getBoolean("aiRow", false); }
    void setAiRow(boolean v) { p.edit().putBoolean("aiRow", v).apply(); }

    // 주인(룡) 폰인가: 건강 알림 쉬기(HealthReminder)가 보고, 새로 만든 것을 먼저 켜 볼 때도 쓴다. 첫 화면이 그려질 때마다 다시 적는다
    boolean first() { return p.getBoolean("first", false); }
    void setFirst(boolean v) { if (v != first()) p.edit().putBoolean("first", v).apply(); }
}
