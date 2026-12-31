package app.liferpg;

// 🏠 집 = 건강 기록 화면 그 자체(2026-11-15 룡 「기록 앱은 동일하고, 그걸 비추는 창인 라이프 알피지만 있고 없고」).
// 내용은 원본 한 벌: 건강 기록 저장소(life-room) android/healthkit의 HealthScreen(건강 기록 앱 MainActivity와 같은 것).
// 이 앱만의 것: RPG 로그인으로 건강 기록에도 바로 들어가기(rpg_life_token), 아침·밤 알림 걸기, 배터리 안내(열 때마다).
public class HealthActivity extends app.recordkit.health.HealthScreen {
    @Override
    protected void onCreate(android.os.Bundle saved) {
        String chat = app.recordkit.health.LifeSignal.chatOf(getIntent());
        // 최근 앱 목록에서 다시 열 때는 옛 알림의 방으로 또 가지 않는다(HealthScreen과 같게)
        if (saved != null || (getIntent().getFlags() & android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) chat = null;
        super.onCreate(saved);
        web.addJavascriptInterface(new app.recordkit.health.LifeSignal.Bridge(this, web), "LifePush");   // 🔔 바로 오는 알림 켜고 끄기(2026-12-29 룡)
        HealthReminder.schedule(this);
        openChat = chat;
    }

    private String openChat;   // 채팅 알림을 눌러 열었을 때 갈 방(화면이 다 열린 뒤에 간다)
    private boolean ready;
    private long left;         // 화면을 나간 때

    protected boolean keepOpen() { return Store.get(this).first(); }   // 뒤로 가도 창을 둔다: 룡 폰만 먼저

    private void goChat() {
        if (openChat == null || !ready) return;
        // 인터넷이 없어 안내 화면이면 그 함수가 없다 → 갈 방을 남겨 두고 다시 열린 뒤에 간다
        web.evaluateJavascript("window.openFromPush?(openFromPush('" + openChat + "'),1):0", v -> { if ("1".equals(v)) openChat = null; });
    }

    @Override
    protected void onNewIntent(android.content.Intent i) {
        String chat = app.recordkit.health.LifeSignal.chatOf(i);
        super.onNewIntent(i);
        if (chat != null) openChat = chat;   // 가는 것은 바로 뒤의 onResume이
    }

    @Override
    protected void onPause() {
        app.recordkit.health.LifeSignal.watching = false;
        left = System.currentTimeMillis();
        super.onPause();
    }

    @Override
    protected void onPageReady() {
        SignIn.once(this, web, "life_token", "rpg_life_token");
        ready = true;
        goChat();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (openChat != null && web != null) {
            // 10분 넘게 나가 있었으면 HealthScreen이 화면을 새로 연다 → 다 열린 뒤(onPageReady)에 간다. 적던 글이 있어 새로 안 열면 바로 간다
            if (left > 0 && System.currentTimeMillis() - left > 10 * 60 * 1000 - 2000) {
                ready = false;
                web.evaluateJavascript("typeof writing==='function'&&writing()", v -> { if ("true".equals(v)) { ready = true; goChat(); } });
            } else goChat();
        }
        // 두었던 창을 다시 볼 때(2026-12-31, 닫지 않고 두게 바꾼 뒤): 그사이 로그인이 풀렸으면 새로 연 것처럼 이어 준다. 화면이 서버 답을 받아 본 뒤(3초)에 본다
        if (left > 0) new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { if (!isDestroyed()) SignIn.once(this, web, "life_token", "rpg_life_token"); }, 3000);
        app.recordkit.health.LifeSignal.watching = true;
        app.recordkit.health.LifeSignal.clear(this);
        askBattery();
    }
}
