package app.liferpg;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Set;

// 홈 화면 위젯 = 마을 첫 화면을 줄인 것(2026-11-12 룡 「위젯으로 먼저 써 보자」).
// 맨 위: Lv · 막대 · 오늘 n칸 · 🏠 👛 ⛪ 버튼(누르면 앱에서 그 기록 창).
// 그 아래: 오늘 일정 + 할 일(업무 기록 캘린더 위젯과 같은 나누기, TodayService). 동그라미 = 완료 확인 창(WidgetAction).
public class Widget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager m, int[] ids) {
        draw(ctx);
        new Thread(() -> Daily.fetchToday(ctx.getApplicationContext())).start();
    }

    // 서버에서 받은 오늘 기록 영역으로 요약의 「on」을 고친다(날이 바뀌면 모두 꺼짐)
    static void markToday(Context ctx, String day, Set<String> areas) {
        try {
            String s = Store.get(ctx).summary();
            if (!s.isEmpty()) {
                JSONObject o = new JSONObject(s);
                JSONArray on = o.optJSONArray("on");
                for (int i = 0; i < Daily.AREAS.length && on != null; i++) {
                    if (on.optInt(i) < 0) continue; // 준비 중은 그대로
                    on.put(i, areas.contains(Daily.AREAS[i]) ? 1 : 0);
                }
                o.put("today", day);
                Store.get(ctx).setSummary(o.toString());
            }
        } catch (Exception ignored) {}
        draw(ctx);
    }

    static void draw(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        int[] ids = m.getAppWidgetIds(new ComponentName(ctx, Widget.class));
        if (ids.length == 0) return;
        for (int id : ids) {
            RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget);
            String s = Store.get(ctx).summary();
            if (s.isEmpty()) {
                v.setTextViewText(R.id.lv, "라이프 RPG");
                v.setTextViewText(R.id.sub, "눌러서 로그인");
                v.setProgressBar(R.id.bar, 100, 0, false);
            } else {
                try {
                    JSONObject o = new JSONObject(s);
                    v.setTextViewText(R.id.lv, "오늘");   // 2026-12-15 룡 「레벨 빼자」: Lv·막대 대신
                    v.setViewVisibility(R.id.bar, View.GONE);
                    JSONArray on = o.optJSONArray("on");
                    int n = 0, act = 0;
                    for (int i = 0; on != null && i < on.length(); i++) {
                        if (on.optInt(i) >= 0) act++;
                        if (on.optInt(i) > 0) n++;
                    }
                    v.setTextViewText(R.id.sub, "오늘 " + n + "/" + act + "칸");
                } catch (Exception ignored) {}
            }
            // 안 연 기록의 버튼은 숨김(2026-11-17): 🏠 건강 · 👛 재정 · ⛪ 영성 · 업무 줄
            v.setViewVisibility(R.id.bHome, packOpen(ctx, "home") ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.bWallet, packOpen(ctx, "wallet") ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.bFather, packOpen(ctx, "father") ? View.VISIBLE : View.GONE);
            v.setViewVisibility(R.id.todoBar, packOpen(ctx, "work") ? View.VISIBLE : View.GONE);
            // 버튼: 앱을 열고 그 창
            v.setOnClickPendingIntent(R.id.head, openApp(ctx, null, 70));
            v.setOnClickPendingIntent(R.id.bHome, openApp(ctx, "home", 71));
            v.setOnClickPendingIntent(R.id.bWallet, PendingIntent.getActivity(ctx, 72, walletIntent(ctx), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            v.setOnClickPendingIntent(R.id.bFather, openApp(ctx, "father", 73));
            // 업무 기록 줄: ＋ 할 일(업무 기록 할 일 적기 창) · 맡기기 · 요청받은 일 · 확인할 일(업무 기록 앱)
            todoBar(ctx, v);
            // 목록
            Intent svc = new Intent(ctx, TodayService.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            svc.setData(Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME)));
            v.setRemoteAdapter(R.id.list, svc);
            v.setEmptyView(R.id.list, R.id.empty);
            PendingIntent tpl = PendingIntent.getActivity(ctx, 74, new Intent(ctx, WidgetAction.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            v.setPendingIntentTemplate(R.id.list, tpl);
            v.setOnClickPendingIntent(R.id.empty, openApp(ctx, null, 75));
            m.updateAppWidget(id, v);
        }
        m.notifyAppWidgetViewDataChanged(ids, R.id.list);
    }

    // 연 기록인지: 화면이 넘겨 준 요약의 packs(동의 전이면 모두 false). 요약이 없으면(로그인 전·로그아웃) 숨김(2026-11-18), 옛 요약이면 보인다
    static boolean packOpen(Context ctx, String k) {
        String s = Store.get(ctx).summary();
        if (s.isEmpty()) return false;
        try {
            JSONObject p = new JSONObject(s).optJSONObject("packs");
            return p == null || p.optBoolean(k, true);
        } catch (Exception e) { return true; }
    }

    // 업무 기록 위젯과 같은 버튼(2026-11-12 룡 「할 일 추가·맡기기·확인할 일·요청받은 일 개수」). 숫자는 TodayService가 받아 둔 것
    static void todoBar(Context ctx, RemoteViews v) {
        android.content.SharedPreferences p = ctx.getSharedPreferences("rpg-widget", Context.MODE_PRIVATE);
        v.setTextViewText(R.id.tAsked, "요청 " + p.getInt("asked", 0));
        v.setTextViewText(R.id.tCheck, "확인 " + p.getInt("check", 0));
        // 2026-11-16: 업무 기록 앱이 없어도 되게 이 앱 안의 같은 창(원본 한 벌 workkit)
        Intent add = WorkApp.quick(ctx);
        Intent assign = WorkApp.screen(ctx, true);
        Intent app = WorkApp.screen(ctx, false);
        int f = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.tPlus, PendingIntent.getActivity(ctx, 80, add, f));
        v.setOnClickPendingIntent(R.id.tAssign, PendingIntent.getActivity(ctx, 81, assign, f));
        v.setOnClickPendingIntent(R.id.tAsked, PendingIntent.getActivity(ctx, 82, app, f));
        v.setOnClickPendingIntent(R.id.tCheck, PendingIntent.getActivity(ctx, 83, app, f));
    }

    // 지갑 = 재정 기록 빠른 기록 창(재정 위젯 − 지출과 같은 창: 금액 → 가정/기업 → 항목 → 저장, 2026-11-12 룡 「재정기록 위젯이랑 동일하게」).
    // 2026-11-15: 재정 기록 앱이 없어도 되게 이 앱 안의 같은 창(원본 한 벌 finkit의 FinQuick)을 연다.
    static Intent walletIntent(Context ctx) {
        return app.recordkit.fin.FinWidget.quickIntent(ctx, WalletQuickActivity.class, "지출");
    }

    static PendingIntent openApp(Context ctx, String what, int code) {
        Intent i = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (what != null) i.putExtra(MainActivity.EXTRA_OPEN, what);
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
