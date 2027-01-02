package app.liferpg;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;

// 잠금화면 「앞」에 마을(2026-11-18 룡 「잠금화면으로 만들어서 한번 해보자」, 안내서 「다음」의 룡 구상).
// 화면이 꺼지는 순간 마을 화면(MainActivity)을 잠금화면 위에 올려 둔다 → 폰을 켜면 잠금 풀기 전에 마을이 먼저 보인다.
// 잠금을 안 푼 동안에는 보기만(마을·Lv·다음 일정). 화면을 누르면 잠금을 풀고, 푼 뒤에 건물을 눌러 기록한다.
// 화면 꺼짐은 앱이 켜져 있을 때만 받을 수 있어서 늘 떠 있는 작은 알림(조용한 칸)이 하나 생긴다.
// 전화·통화 중과 자는 중(건강 기록 취침 잠금)에는 띄우지 않는다. 기본은 꺼짐, ⚙ 설정 → 「켜야 할 것」에서 켠다.
public class LockFront extends Service {
    static final String EXTRA = "lock_front";      // 이 표시로 열린 마을 화면은 잠금화면 위에 뜬다
    static final String EXTRA_ON = "lock_front_on"; // 가상 폰 시험: 이 표시를 붙여 열면 기능을 켠다
    private static final String CH = "lock_front";
    static final int NOTE = 41;   // 늘 떠 있는 알림. 「알림 읽기」가 켜진 폰에서는 AiApps.Notice가 감춘다

    private static SharedPreferences sp(Context c) { return c.getApplicationContext().getSharedPreferences("rpg", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return sp(c).getBoolean("lockFront", false); }

    /** 「다른 앱 위에 표시」가 허용돼 있어야 화면이 꺼질 때 마을을 올릴 수 있다 */
    static boolean allowed(Context c) { return Settings.canDrawOverlays(c); }

    /** 가상 폰인가(시험용 표시는 가상 폰에서만 받는다) */
    static boolean emulator() {
        String f = String.valueOf(Build.FINGERPRINT), h = String.valueOf(Build.HARDWARE), mo = String.valueOf(Build.MODEL);
        return f.contains("generic") || f.contains("emulator") || h.contains("ranchu") || h.contains("goldfish") || mo.contains("sdk_gphone") || mo.contains("Emulator");
    }

    // 잠금 위 창(LockQuick·LockVoice·앱 성경 LockBible)이 떠 있는 채로 화면이 꺼졌나. 그 창이 이미 잠금화면 위에 있으니 첫 화면을 다시 띄워 닫지 않는다.
    // 2026-12-25 룡 「앱이 열려 있든 안 열려 있든 항상」: 전에는 첫 화면 위에 건강·재정 화면이 남아 있으면(홈으로 나간 뒤에도) 안 띄웠다.
    // 이제 그 화면들은 따로 된 묶음(taskAffinity)이라, 첫 화면을 띄워도 적던 글이 그대로 있다
    private static volatile boolean addFront;   // 적기 창이 지금 맨 앞
    private static volatile long addOff;        // 적기 창이 떠 있는 채로 화면이 꺼진 때(0 = 아님)

    /** 잠금 위 적기 창이 앞에 옴 / 뒤로 감 */
    static void adding(android.app.Activity a, boolean front) {
        android.os.PowerManager pm = a.getSystemService(android.os.PowerManager.class);
        addFront = front;
        addOff = !front && !a.isFinishing() && pm != null && !pm.isInteractive() ? android.os.SystemClock.elapsedRealtime() : 0;
    }

    // 이번에 꺼질 때 적는 중이었나. 5초가 지난 표시는 옛것으로 보고 버린다(표시가 남아 계속 안 뜨는 일이 없게)
    private static boolean adding() {
        return addFront || (addOff > 0 && android.os.SystemClock.elapsedRealtime() - addOff < 5000);
    }

    static void set(Context c, boolean v) {
        sp(c).edit().putBoolean("lockFront", v).apply();
        if (v) start(c);
        else c.stopService(new Intent(c, LockFront.class));
    }

    private static volatile boolean told;   // 15분마다 같은 줄이 쌓이지 않게 한 번만

    static void start(Context c) {
        if (!on(c)) return;
        try { c.startForegroundService(new Intent(c, LockFront.class)); }
        catch (Exception e) { if (!told) { told = true; Diag.log(c, "잠금 앞 지켜보기를 못 켬(배터리 「제한 없음」 확인): " + e.getClass().getSimpleName()); } }
    }

    private android.os.PowerManager.WakeLock awake;

    private final BroadcastReceiver off = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            // 0.5초 뒤에 띄운다: 플립을 접을 때 화면 꺼짐 신호가 경첩 각도보다 먼저 올 수 있어서(접힘을 놓치지 않게)
            if (!Intent.ACTION_SCREEN_OFF.equals(i.getAction())) return;
            // 화면이 꺼지면 폰이 바로 잠들어, 0.5초 뒤 일이 다음에 켤 때로 밀릴 수 있다 → 그동안만 깨어 있게(2초 뒤 저절로 풀림)
            try {
                if (awake == null) awake = c.getSystemService(android.os.PowerManager.class).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "liferpg:lockfront");
                awake.setReferenceCounted(false);
                awake.acquire(2000);
            } catch (Exception ignored) {}
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> show(c), 500);
        }
    };

    static void show(Context c) {
        try {
            if (!on(c)) return;
            if (!allowed(c)) { skip(c, "「다른 앱 위에 표시」 꺼짐"); return; }
            if (LockService.isLocked(c)) { skip(c, "취침 잠금 중"); return; }   // 자는 중에는 건강 기록 취침 잠금이 화면을 맡는다
            if (adding()) { skip(c, "잠금 위 적기 창이 떠 있음"); return; }
            // 꺼지자마자 다시 켜서 쓰는 중이면(아직 안 잠김) 쓰던 화면을 가리지 않는다
            android.os.PowerManager pm = c.getSystemService(android.os.PowerManager.class);
            android.app.KeyguardManager km = c.getSystemService(android.app.KeyguardManager.class);
            if (pm != null && pm.isInteractive() && km != null && !km.isKeyguardLocked()) { skip(c, "다시 켜서 쓰는 중"); return; }
            AudioManager am = c.getSystemService(AudioManager.class);
            int mode = am == null ? AudioManager.MODE_NORMAL : am.getMode();
            if (mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) { skip(c, "통화 중(소리 상태 " + mode + ")"); return; }
            // 접는 폰(플립)을 접어서 꺼진 것이면 안 띄운다(2026-11-24 룡 「닫힌 화면에선 안 뜨게」): 커버 화면에 마을이 뜨고,
            // 그 뒤 펼친 화면의 실행중인 앱 창에서 눌러도 안 들어가지는 일이 생겼다(아내 플립7, 룡 S26은 정상)
            if (folded()) { skip(c, "접힘"); return; }
            Intent go = new Intent(c, MainActivity.class).putExtra(EXTRA, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            // 늘 큰 화면(기본 화면)에 띄운다: 마을 창이 커버 화면에 묶이지 않게
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            o.setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY);
            try { c.startActivity(go, o.toBundle()); } catch (Exception e) { android.util.Log.w("LockFront", "큰 화면 지정 실패, 그냥 띄움", e); c.startActivity(go); }
        } catch (Exception e) { android.util.Log.w("LockFront", "마을 못 띄움", e); skip(c, "오류 " + e.getClass().getSimpleName()); }
    }

    // 안 띄운 까닭을 🩺 진단에 남긴다(2026-12-25 「어떨 때는 안 뜬다」를 다음에는 기록으로 찾게)
    private static void skip(Context c, String why) { Diag.log(c, "잠금 앞에 안 띄움: " + why); }

    // ── 접힘 확인: 경첩 각도 센서(안드로이드 11+, 접는 폰에만 있음). 센서가 없는 폰은 늘 「안 접힘」 ──
    private static volatile float hinge = -1;   // 마지막 경첩 각도(도). -1 = 모름(센서 없음·아직 값 없음)
    static final float FOLDED_BELOW = 90f;      // 이보다 작으면 접힘으로 본다(활짝 = 180)

    static boolean folded() { return hinge >= 0 && hinge < FOLDED_BELOW; }

    private final android.hardware.SensorEventListener hingeListen = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) { if (e.values != null && e.values.length > 0) hinge = e.values[0]; }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int a) {}
    };

    private void watchHinge() {
        try {
            android.hardware.SensorManager sm = getSystemService(android.hardware.SensorManager.class);
            if (sm == null) return;
            // 폰을 깨우지 않는 종류를 먼저(화면이 꺼진 동안 여닫을 때마다 깨지 않게), 없으면 기본
            android.hardware.Sensor s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_HINGE_ANGLE, false);
            if (s == null) s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_HINGE_ANGLE);
            android.util.Log.i("LockFront", "경첩 센서: " + (s == null ? "없음" : s.getName()));
            if (s != null) sm.registerListener(hingeListen, s, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
        } catch (Exception e) { android.util.Log.w("LockFront", "경첩 센서 못 씀", e); }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "잠금화면 앞에 첫 화면", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        Notification n = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("잠금화면 앞에 첫 화면 켜짐")
                .setContentText("이 알림만 숨기려면 누르고 「알림 표시」를 꺼 주세요")
                .setContentIntent(android.app.PendingIntent.getActivity(this, NOTE, new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID, CH), android.app.PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(NOTE, n);
        } catch (Exception e) { stopSelf(); return; }
        registerReceiver(off, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        watchHinge();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (!on(this)) { stopSelf(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(off); } catch (Exception ignored) {}
        try { getSystemService(android.hardware.SensorManager.class).unregisterListener(hingeListen); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    // 폰을 다시 켜거나 앱이 업데이트된 뒤 다시 지켜보기
    public static class Boot extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) start(c);
        }
    }
}
