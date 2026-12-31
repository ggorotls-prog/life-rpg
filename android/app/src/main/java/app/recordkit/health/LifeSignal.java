package app.recordkit.health;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

// 건강 기록의 바로 오는 알림(2026-12-29 룡 「채팅과 조원 기록 알림이 마이 라이프로 바로」).
// 구글(FCM)로는 「새 소식 있음」 신호만 온다(이름·내용 없음). 신호를 받으면 앱이 건강 기록 서버에서 직접 읽어 알림을 띄운다.
// 마이 라이프에만 있다. 건강 기록(스토어) 앱과 같이 쓰는 healthkit은 고치지 않으려고, 같은 패키지 이름으로 여기에 둔다(Moments를 그대로 부른다).
// 켜고 끄기·서버에 주소 적기는 사이트(LifePush 다리)가 한다. 끄거나 로그아웃하면 신호가 와도 아무것도 안 띄운다.
public final class LifeSignal {
    private LifeSignal() {}

    static final String ON = "m_signal", ADDR = "m_signal_addr", CH_CHAT = "moment_chat", TAG = "life-chat";
    static final int N_CHAT = 22000;
    /** 건강 기록 화면을 보고 있나(보고 있으면 채팅 알림은 안 띄운다. 화면이 스스로 새 글을 보인다) */
    public static volatile boolean watching;

    /** 이 앱에서 건강 기록을 쓰고 있나(화면이 넘겨 준 열쇠가 있나) */
    public static boolean used(Context c) { return Moments.p(c).getString("m_token", null) != null; }

    /** 신호를 받았다. 서비스의 뒤쪽 줄에서 불려서 바로 서버를 읽는다. 겹쳐 와도 하나씩 */
    public static synchronized void receive(Context c, String kind) {
        String token = Moments.p(c).getString("m_token", null);
        if (token == null || !Moments.p(c).getBoolean(ON, false)) return;
        chat(c, token);   // 자는 동안 못 알린 채팅도 다음 신호 때 알린다(이미 알린 글은 건너뛴다)
        if (!"chat".equals(kind)) Moments.checkFeed(c);   // 지난번 뒤에 올라온 것을 한꺼번에: 15분 확인과 같은 길이라 두 번 울리지 않는다
    }

    /** 안 읽은 채팅이 있는 방마다 알림 하나. 채팅 내용은 넣지 않는다 */
    private static void chat(Context c, String token) {
        if (watching || SleepLock.isLocked(c)) return;
        try {
            String res = Moments.call("life_chat_news", new JSONObject().put("p_token", token));
            if (res == null) return;
            JSONArray rooms = new JSONArray(res);
            c.getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(CH_CHAT, "우리 조 채팅", NotificationManager.IMPORTANCE_HIGH));
            for (int i = 0; i < rooms.length(); i++) {
                JSONObject r = rooms.getJSONObject(i);
                long g = r.getLong("id"), last = r.getLong("last");
                String seen = "m_chat_" + g;
                if (Moments.p(c).getLong(seen, 0) >= last) continue;   // 이미 알린 글
                Moments.p(c).edit().putLong(seen, last).apply();
                int n = r.optInt("n", 1);
                Notification.Builder b = new Notification.Builder(c, CH_CHAT)
                        .setSmallIcon(Moments.icon(c)).setLargeIcon(Moments.chick(c))   // 힘내 병아리가 말한다(2026-12-31 룡). 말은 사이트 sw.js의 채팅 알림과 같게
                        .setContentTitle(r.optString("who") + "님이 채팅방에 글을 남기셨어요!")
                        .setContentText(n > 1 ? "안 읽은 글이 " + n + "개 있어요. 눌러서 읽어 보세요." : "제가 얼른 전하러 왔어요. 눌러서 읽어 보세요.")
                        .setSubText(r.optString("name"))
                        .setContentIntent(open(c, g))
                        .setAutoCancel(true);
                c.getSystemService(NotificationManager.class).notify(TAG, N_CHAT + (int) (g % 500), b.build());
            }
        } catch (Exception ignored) {}
    }

    private static android.app.PendingIntent open(Context c, long g) {
        Intent i = Moments.screenIntent(c).putExtra("lifeChat", g);
        return android.app.PendingIntent.getActivity(c, N_CHAT + (int) (g % 500), i, android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** 채팅 알림이 실어 보낸 방 → 사이트가 아는 꼴(?chat=번호). 숫자만 받고, 한 번 쓰면 지운다 */
    public static String chatOf(Intent i) {
        if (i == null) return null;
        long g = i.getLongExtra("lifeChat", 0);
        i.removeExtra("lifeChat");
        return g > 0 ? "?chat=" + g : null;
    }

    /** 마이 라이프에서 로그아웃하거나 다른 사람이 들어올 때: 끄고, 서버의 이 폰 주소와 폰에 둔 열쇠를 지운다 */
    public static void off(Context c) {
        android.content.SharedPreferences s = Moments.p(c);
        String token = s.getString("m_token", null), addr = s.getString(ADDR, null);
        boolean on = s.getBoolean(ON, false);
        s.edit().remove(ON).remove(ADDR).remove("m_token").remove("m_feed_since").apply();
        clear(c);
        if (on && token != null && addr != null) new Thread(() -> {
            try { Moments.call("life_push_off", new JSONObject().put("p_token", token).put("p_endpoint", "app:" + addr)); } catch (Exception ignored) {}
        }).start();
    }

    /** 건강 기록을 열면 떠 있던 채팅 알림을 치운다 */
    public static void clear(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            for (android.service.notification.StatusBarNotification s : nm.getActiveNotifications())
                if (TAG.equals(s.getTag())) nm.cancel(TAG, s.getId());
        } catch (Exception ignored) {}
    }

    /** 사이트가 부르는 다리(window.LifePush) */
    public static final class Bridge {
        private final Context c;
        private final WebView web;

        public Bridge(Context c, WebView web) { this.c = c.getApplicationContext(); this.web = web; }

        @JavascriptInterface
        public boolean on() { return Moments.p(c).getBoolean(ON, false); }

        @JavascriptInterface
        public void set(boolean on) {
            Moments.p(c).edit().putBoolean(ON, on).apply();
            if (on) new Thread(() -> { synchronized (LifeSignal.class) { Moments.checkFeed(c); } }).start();   // 처음이면 기준 시각을 잡는다
            else clear(c);
        }

        /** 폰에서 이 앱의 알림이 허락돼 있나 */
        @JavascriptInterface
        public boolean allowed() { return c.getSystemService(NotificationManager.class).areNotificationsEnabled(); }

        /** 이 폰의 알림 주소를 lifePushToken(주소)으로 돌려준다. 못 받으면 빈 글 */
        @JavascriptInterface
        public void get() {
            try {
                com.google.firebase.messaging.FirebaseMessaging.getInstance().getToken()
                        .addOnCompleteListener(t -> give(t.isSuccessful() ? t.getResult() : ""));
            } catch (Exception e) { give(""); }
        }

        private void give(String t) {
            String v = t != null && t.matches("[\\w:.-]{20,400}") ? t : "";
            if (!v.isEmpty()) Moments.p(c).edit().putString(ADDR, v).apply();
            web.post(() -> web.evaluateJavascript("window.lifePushToken && lifePushToken('" + v + "')", null));
        }
    }
}
