package app.liferpg;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.RemoteViews;

// 홈 화면 위젯 = 맨 왼쪽 마이 라이프(2026-12-28 룡 「제일왼쪽에 마이라이프 앱으로 가는 버튼」) + 첫 화면 맨 아래 AI 줄과 같은 네 칸(2026-12-25 룡): GPT · 코드 · 피클 · 듀엣. 듀엣은 말을 걸었을 때 숫자를 붙인다.
public class AiWidget extends AppWidgetProvider {
    private static final String[] KEYS = {"gpt", "code", "pickle", "duet", "life"};
    private static final int[] CELL = {R.id.aiGpt, R.id.aiCode, R.id.aiPickle, R.id.aiDuet, R.id.aiLife};
    private static final int[] ICON = {R.id.aiGptIc, R.id.aiCodeIc, R.id.aiPickleIc, R.id.aiDuetIc, R.id.aiLifeIc};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c); }

    /** AI 줄을 끈 폰에서는 위젯 고르는 목록에서도 뺀다. 빼면 폰이 놓아 둔 위젯까지 치우므로, 설정에서 직접 끈 것(chosen)이 아니면 놓아 둔 위젯이 있는 동안 그대로 둔다(잠깐 다른 사람이 로그인한 때) */
    static void offer(Context c, boolean v, boolean chosen) {
        try {
            PackageManager pm = c.getPackageManager();
            ComponentName me = new ComponentName(c, AiWidget.class);
            boolean on = pm.getComponentEnabledSetting(me) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (!v && !chosen && AppWidgetManager.getInstance(c).getAppWidgetIds(me).length > 0) return;
            if (on != v) pm.setComponentEnabledSetting(me, v ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Exception ignored) {}
    }

    static synchronized void draw(Context c) {   // 한 번에 하나씩: 겹치면 옛 숫자가 나중에 그려질 수 있다
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, AiWidget.class));
            if (ids.length == 0) return;
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.ai_widget);
            for (int i = 0; i < KEYS.length; i++) {
                Bitmap b = AiApps.bitmap(c, KEYS[i]);
                if (b != null) v.setImageViewBitmap(ICON[i], b); else v.setImageViewResource(ICON[i], android.R.drawable.sym_def_app_icon);
                v.setOnClickPendingIntent(CELL[i], PendingIntent.getActivity(c, 90 + i, AiApps.way(c, KEYS[i]), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            int n = Store.get(c).aiRow() ? AiApps.count() : 0;   // AI 줄을 켠 폰에서만 센다
            v.setViewVisibility(R.id.aiN, n > 0 ? View.VISIBLE : View.GONE);
            v.setTextViewText(R.id.aiN, n > 99 ? "99+" : String.valueOf(n));
            v.setContentDescription(R.id.aiDuet, n > 0 ? "듀엣, 새 말 " + n + "개" : "듀엣");
            m.updateAppWidget(ids, v);
        } catch (Exception ignored) {}   // 위젯을 못 그려도 알림 읽기·로그아웃은 그대로 간다
    }
}
