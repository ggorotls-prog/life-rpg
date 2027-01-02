package app.liferpg;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.webkit.WebView;

import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

// ⛪ 아빠 집의 영성 기록 = 영성 기록 앱 그 자체(2026-11-16 룡 「기록 앱은 늘 내용물이 똑같다」, 설계안 11절 3단계).
// 내용은 원본 한 벌: 영성 기록 저장소(personal-record) android/spiritkit(영성 기록 앱과 같이 씀, 빌드 때 받아 씀).
// 여기는 manifest에 올릴 이어받기 클래스만(manifest 이름 .SpiritApp$Screen 처럼). 이름은 바꾸지 않는다(위젯·바로가기 설정이 이 이름에 붙는다).
// 이 앱만의 것: RPG 로그인으로 영성 기록에도 바로 들어가기(SignIn), 새 버전 확인 없음(RPG 것이 따로 있음).
// 영성 기록 앱이 같이 깔려 있으면 묵상 알림은 그 앱만 울린다(원본 Spirit.quiet).
public final class SpiritApp {
    private SpiritApp() {}

    /** 영성 기록 화면(묵상·SOC·일기·가정예배·감사·칭찬). 영성 기록 앱 MainActivity와 같은 것 */
    public static class Screen extends app.recordkit.spirit.SpiritScreen {
        @Override
        protected void onPageReady() { SignIn.check(this, web); }

        // 두었던 창을 다시 볼 때(2026-12-31, 닫지 않고 두게 바꾼 뒤): 그사이 로그인이 풀렸으면 새로 연 것처럼 이어 준다
        protected boolean keepOpen() { return true; }   // 뒤로 가도 창을 둔다(2026-12-31 룡, 모두에게)
        private boolean left;
        @Override
        protected void onPause() { left = true; super.onPause(); }
        @Override
        protected void onResume() { super.onResume(); if (left) { left = false; SignIn.check(this, web); } }

        // 앱 성경 「읽기」를 누른 때부터 글이 보일 때까지(2026-12-29 룡 「여는속도 0.1초로」). 「🩺 진단 보내기」에 남는다
        @Override
        protected void onBibleShown(long ms, boolean warm) { Diag.log(this, "앱 성경 글 보임 " + ms + "ms " + (warm ? "(미리 펴 둠)" : "(새로 엶)")); }
    }

    /** 감사·칭찬·SOC·기도제목 작은 적기 창(One hand에서도 바로 열게 exported) */
    public static class Quick extends app.recordkit.spirit.QuickAddActivity {}
    /** 🎤 아빠 집 ＋ = 말로 적는 나눌거리(2026-11-26 룡: 누르면 바로 마이크, 말한 뒤 종류 고르기) */
    public static class Voice extends app.recordkit.spirit.VoiceAddActivity {}
    /** 잠금화면 앞 마을의 아빠 집 ＋: 같은 창을 잠금 위에. 적기만 하고 다른 화면은 열지 않는다 */
    public static class LockVoice extends app.recordkit.spirit.VoiceAddActivity {
        @Override
        protected void onCreate(android.os.Bundle b) {
            setShowWhenLocked(true);
            super.onCreate(b);
        }

        @Override
        protected void onResume() { super.onResume(); LockFront.adding(this, true); }

        @Override
        protected void onPause() { LockFront.adding(this, false); super.onPause(); }

        @Override
        protected boolean onLock() {
            android.app.KeyguardManager k = getSystemService(android.app.KeyguardManager.class);
            return k != null && k.isKeyguardLocked();
        }

        @Override
        public void startActivityForResult(Intent i, int code, android.os.Bundle opts) {
            if (onLock()) return; // 잠금 중에는 다른 화면(로그인 등)을 잠금 뒤에 열지 않는다
            super.startActivityForResult(i, code, opts);
        }
    }

    /** 📖 잠금화면 앞 첫 화면의 「앱 성경」(2027-01-02 룡 「누르면 잠금화면 안풀고 열리게 해주고 팝업으로」): 잠금을 안 풀고 성경만. 읽던 자리는 사이트가 폰에 적어 둔다.
     *  읽다가 화면이 꺼지면 그대로 두어 다시 켜면 이어 읽고, 10분이 지났으면 닫고 첫 화면을 보인다 */
    public static class LockBible extends app.recordkit.spirit.SpiritScreen {
        private static final long KEEP_MS = 10 * 60_000L;
        private long away;

        @Override
        protected boolean lockOnly() { return true; }

        @Override
        protected void onCreate(android.os.Bundle b) {
            setShowWhenLocked(true);
            super.onCreate(b);
        }

        @Override
        protected void onPageReady() { SignIn.check(this, web); }

        @Override
        protected void onBibleShown(long ms, boolean warm) { Diag.log(this, "앱 성경 글 보임 " + ms + "ms (잠금 위)"); }

        @Override
        protected void onStart() {
            super.onStart();
            if (away == 0 || System.currentTimeMillis() - away < KEEP_MS) return;
            finish();
            first();
        }

        @Override
        protected void onStop() { away = System.currentTimeMillis(); super.onStop(); }

        @Override
        protected void onResume() { super.onResume(); LockFront.adding(this, true); }

        @Override
        protected void onPause() {
            LockFront.adding(this, false);
            super.onPause();
            if (isFinishing()) { first(); return; }
            // 플립을 접어 꺼진 것이면 커버 화면에 남지 않게 닫는다(경첩 각도가 늦게 와서 0.6초 뒤에 본다, 첫 화면과 같음)
            android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
            if (pm != null && !pm.isInteractive()) getWindow().getDecorView().postDelayed(() -> { if (LockFront.folded()) finish(); }, 600);
        }

        // 읽는 사이 폰을 풀었다가 다시 잠겼으면 아래의 첫 화면은 잠금 위 모습이 아니다 → 그때만 다시 올린다
        private void first() { if (onLock() && !MainActivity.lockUp) LockFront.show(this); }

        private boolean onLock() {
            android.app.KeyguardManager k = getSystemService(android.app.KeyguardManager.class);
            return k != null && k.isKeyguardLocked();
        }

        @Override
        public void startActivityForResult(Intent i, int code, android.os.Bundle opts) {
            if (onLock()) return; // 잠금 중에는 다른 화면을 잠금 뒤에 열지 않는다
            super.startActivityForResult(i, code, opts);
        }
    }

    static Intent lockBible(Context c) {
        return new Intent(c, LockBible.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(app.recordkit.spirit.SpiritScreen.EXTRA_TAB, "성경").putExtra(app.recordkit.spirit.SpiritScreen.EXTRA_TAPPED, android.os.SystemClock.elapsedRealtime());
    }

    static Intent voice(Context c, boolean lock) {
        return new Intent(c, lock ? LockVoice.class : Voice.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }
    /** 홈 화면 위젯: 감사 · 칭찬 · SOC · 기도제목 */
    public static class Widget extends app.recordkit.spirit.RecordWidget {}
    /** 묵상 알림 시각·7분 타이머·폰 켤 때 다시 맞추기 */
    public static class Reminder extends app.recordkit.spirit.ReminderReceiver {}
    /** 7up 7분 타이머 알람 소리 */
    public static class TimerRing extends app.recordkit.spirit.TimerService {}

    /** 그 탭(묵상·SOC·일기·가정예배·감사·칭찬)으로 영성 기록 화면을 연다 */
    static Intent screen(Context c, String tab) {
        Intent i = new Intent(c, Screen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (tab != null && !tab.isEmpty()) i.putExtra(app.recordkit.spirit.SpiritScreen.EXTRA_TAB, tab);
        // 앱 성경은 바로 보이게: 화면이 밀려 들어오는 움직임을 빼고, 누른 때를 같이 넘긴다(2026-12-29)
        if ("성경".equals(tab)) i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(app.recordkit.spirit.SpiritScreen.EXTRA_TAPPED, android.os.SystemClock.elapsedRealtime());
        return i;
    }

    // RPG 로그인으로 영성 기록 로그인 쿠키(pr=) 받기(사이트 /api/login?rpg=1, DB 함수 rpg_work_token이 RPG 열쇠를 확인한다)
    static final class SignIn {
        private SignIn() {}
        private static long last;

        /** 영성 기록 로그인이 없거나 끊겼으면 받아 둔다(작은 적기 창·위젯용). 마을을 열 때 부른다 */
        static void ensure(Context c) {
            Context app = c.getApplicationContext();
            new Thread(() -> renew(app)).start();
        }

        // 화면이 열릴 때마다: 로그인이 없거나 끊겼으면 다시 받아 새로 연다(룡 「로그인은 한 번만」). 20초에 한 번만.
        static void check(Activity a, WebView web) {
            if (web == null) return;
            Context c = a.getApplicationContext();
            new Thread(() -> {
                if (renew(c)) a.runOnUiThread(() -> web.reload());
            }).start();
        }

        private static boolean renew(Context c) {
            if (Store.get(c).token().isEmpty()) return false;
            synchronized (SignIn.class) {
                if (System.currentTimeMillis() - last < 20_000) return false;
                last = System.currentTimeMillis();
            }
            try {
                if (app.recordkit.spirit.Spirit.signedIn() && me(c) != 401) return false;
            } catch (Exception e) {
                return false; // 인터넷이 안 되면 다음에
            }
            return fetch(c);
        }

        // 지금 쿠키로 /api/me를 부른 결과(401 = 로그인 끊김)
        private static int me(Context c) throws Exception {
            HttpURLConnection h = (HttpURLConnection) new URL(app.recordkit.spirit.Spirit.BASE + "/api/me").openConnection();
            try {
                h.setConnectTimeout(10_000);
                h.setReadTimeout(15_000);
                String ck = android.webkit.CookieManager.getInstance().getCookie(app.recordkit.spirit.Spirit.BASE);
                if (ck != null) h.setRequestProperty("Cookie", ck);
                int code = h.getResponseCode();
                if (code == 200) {
                    java.io.InputStream in = h.getInputStream();
                    String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    if (!new JSONObject(body).optBoolean("loggedIn", false)) return 401;
                }
                return code;
            } finally {
                h.disconnect();
            }
        }

        private static boolean fetch(Context c) {
            String rpg = Store.get(c).token();
            if (rpg.isEmpty()) return false;
            HttpURLConnection h = null;
            try {
                h = (HttpURLConnection) new URL(app.recordkit.spirit.Spirit.BASE + "/api/login?rpg=1").openConnection();
                h.setRequestMethod("POST");
                h.setConnectTimeout(10_000);
                h.setReadTimeout(15_000);
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (java.io.OutputStream o = h.getOutputStream()) {
                    o.write(new JSONObject().put("token", rpg).toString().getBytes(StandardCharsets.UTF_8));
                }
                if (h.getResponseCode() != 200) return false;
                java.util.List<String> set = h.getHeaderFields().get("Set-Cookie");
                if (set == null) return false;
                for (String s : set) {
                    if (s.startsWith("pr=")) { app.recordkit.spirit.Spirit.useCookie(s.split(";")[0]); return true; }
                }
            } catch (Exception ignored) {
            } finally {
                if (h != null) h.disconnect();
            }
            return false;
        }
    }
}
