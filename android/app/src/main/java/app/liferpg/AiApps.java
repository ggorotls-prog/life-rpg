package app.liferpg;

import android.app.Activity;
import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

// 첫 화면 맨 아래 AI 줄(2026-12-25 룡): GPT · 코드(클로드) · 피클 · 듀엣. 폰에 깔린 진짜 앱 아이콘을 쓰고, 듀엣은 말을 걸었을 때 숫자를 붙인다.
final class AiApps {
    private AiApps() {}

    static final String DUET = "com.anthropic.aibo";

    private static String pkg(String key) {
        switch (key == null ? "" : key) {
            case "gpt": return "com.openai.chatgpt";
            case "code": return "com.anthropic.claude";
            case "pickle": return "com.pickle.client";
            case "duet": return DUET;
            case "life": return "app.liferpg";   // 이 앱 자신(위젯 맨 왼쪽 칸). 앱 아이콘을 누른 것과 같다
            default: return null;
        }
    }

    /** 폰에 깔린 그 앱의 아이콘(폰이 쓰는 모양 그대로, data 주소). 안 깔렸으면 "" */
    static String icon(Context c, String key) {
        Bitmap b = bitmap(c, key);
        if (b == null) return "";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        b.recycle();
        return "data:image/png;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    /** 같은 아이콘을 그림으로(홈 화면 위젯). 안 깔렸으면 null */
    static Bitmap bitmap(Context c, String key) {
        String p = pkg(key);
        if (p == null) return null;
        try {
            Drawable d = c.getPackageManager().getApplicationIcon(p);
            Bitmap b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 120, 120);
            d.draw(new Canvas(b));
            return b;
        } catch (Exception e) { return null; }
    }

    /** 그 앱을 여는 길들, 앞에서부터. 코드는 클로드 앱의 Code 화면, GPT는 챗GPT 앱의 코덱스 화면부터 해 보고, 안 깔렸으면 플레이스토어 */
    private static List<Intent> ways(Context c, String key) {
        List<Intent> tries = new ArrayList<>();
        String p = pkg(key);
        if (p == null) return tries;
        Intent launch = c.getPackageManager().getLaunchIntentForPackage(p);
        if (launch != null) {
            if ("code".equals(key)) {
                tries.add(new Intent(Intent.ACTION_VIEW, Uri.parse("claude://code")).setPackage(p));
                tries.add(new Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/code")).setPackage(p));
            }
            // GPT는 챗GPT 앱의 코덱스 화면부터(2026-12-26 룡 「gpt버튼 코덱스로 가는걸로 바꿔줘」, 물은 것이 노트북에 기록으로 남게). 옛 판이라 그 주소를 모르면 챗GPT 첫 화면
            if ("gpt".equals(key)) tries.add(new Intent(Intent.ACTION_VIEW, Uri.parse("com.openai.chat://codex/open")).setPackage(p));
            tries.add(launch);
        }
        tries.add(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + p)));
        tries.add(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + p)));
        for (Intent i : tries) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return tries;
    }

    /** 그 앱을 연다(첫 화면 AI 줄) */
    static boolean open(Activity a, String key) {
        for (Intent i : ways(a, key)) try { a.startActivity(i); return true; } catch (Exception ignored) {}   // 못 여는 길이면 다음 길
        return false;
    }

    /** 위젯 칸에 걸 길 하나. 위젯은 그 앱을 바로 연다(안 보이는 화면을 거치면, 앞에 누른 앱이 다시 열렸다. 2026-12-25 룡) */
    static Intent way(Context c, String key) {
        List<Intent> all = ways(c, key);
        for (Intent i : all) if (i.resolveActivity(c.getPackageManager()) != null) return i;
        return all.get(all.size() - 1);
    }

    // ── 듀엣 숫자: 지금 폰에 떠 있는 듀엣 알림의 개수만 센다(글은 읽지도 저장하지도 않는다) ──
    private static volatile int duet = -1;       // -1 = 아직 못 셈(알림 읽기가 안 붙음)
    private static volatile Notice live;         // 지금 붙어 있는 알림 읽기
    static volatile Runnable onDuet;             // 숫자가 바뀌면 화면에 알린다(첫 화면이 보일 때만 걸려 있다)

    /** 첫 화면을 그릴 때마다 불린다. AI 줄을 막 켰으면 듀엣을 바로 한 번 세고, 위젯은 늘 다시 그린다(AI 앱을 새로 깔거나 지운 것이 위젯에도 보이게, 2026-12-26) */
    static void show(Context c, boolean v, boolean chosen) {
        AiWidget.offer(c, v, chosen);
        Store s = Store.get(c);
        if (s.aiRow() != v) {
            s.setAiRow(v);
            Notice n = live;
            if (v && n != null) n.count();
        }
        AiWidget.draw(c);
    }

    /** 듀엣 알림 개수. 이 앱의 「알림 읽기」가 꺼져 있으면 -1, 켜져 있는데 아직 안 붙었으면 -2 */
    static int duet(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        ComponentName me = new ComponentName(c, app.recordkit.fin.FinNotice.class);
        if (s == null || !(s.contains(me.flattenToString()) || s.contains(me.flattenToShortString()))) return -1;
        if (live == null) try { NotificationListenerService.requestRebind(me); } catch (Exception ignored) {}   // 켜져 있는데 안 붙었으면 다시 붙인다
        return duet < 0 ? -2 : duet;
    }

    /** 위젯에 붙일 숫자. 아직 못 셌으면 0 */
    static int count() { return Math.max(0, duet); }

    private static void set(Context c, int n) {
        if (n == duet) return;
        duet = n;
        Log.i("LifeRpgDuet", "count " + n);
        Runnable r = onDuet;
        if (r != null) r.run();
        AiWidget.draw(c);
    }

    /** 은행·카드 알림 읽기(finkit FinNotice)에 듀엣 세기를 얹은 것. 폰에는 FinNotice 그대로 등록돼 있어 켜 둔 허락이 유지된다(Parts가 바꿔 끼운다) */
    public static final class Notice extends app.recordkit.fin.FinNotice {
        @Override public void onListenerConnected() {
            super.onListenerConnected(); live = this; count();
            try { for (StatusBarNotification n : getActiveNotifications()) hide(n); } catch (Exception ignored) {}
        }
        @Override public void onListenerDisconnected() { super.onListenerDisconnected(); live = null; set(this, -1); }
        @Override public void onNotificationPosted(StatusBarNotification n) { super.onNotificationPosted(n); if (n != null && DUET.equals(n.getPackageName())) count(); hide(n); }
        @Override public void onNotificationRemoved(StatusBarNotification n) { super.onNotificationRemoved(n); if (n != null && DUET.equals(n.getPackageName())) count(); }

        // 「잠금화면 앞에 첫 화면」을 지켜보는 동안 늘 떠 있던 알림을 감춘다(2026-12-25 룡 「이거 안뜨게 해줘」). 10년 미루기라 폰을 다시 켜도 안 뜨고, 지켜보기는 그대로 돈다
        private void hide(StatusBarNotification n) {
            try { if (n != null && n.getId() == LockFront.NOTE && getPackageName().equals(n.getPackageName())) snoozeNotification(n.getKey(), 3650L * 86400_000L); } catch (Exception ignored) {}
        }

        private void count() {
            try {
                if (!Store.get(this).aiRow()) return;   // AI 줄이 없는 사람의 폰에서는 세지 않는다
                StatusBarNotification[] on = getActiveNotifications();
                int each = 0, group = 0;
                if (on != null) for (StatusBarNotification n : on) {
                    if (!DUET.equals(n.getPackageName()) || n.isOngoing()) continue;   // 늘 떠 있는 것(통화·작업 중)은 말을 건 것이 아니다
                    if ((n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) group = 1; else each++;
                }
                set(this, each > 0 ? each : group);   // 묶음 표지는 낱개가 없을 때만 1로
            } catch (Exception ignored) {}
        }
    }
}
