package app.liferpg;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

// 홈 화면 위젯 = 첫 화면 맨 아래 AI 줄과 같은 네 칸(2026-12-25 룡): GPT · 코드 · 피클 · 듀엣. 듀엣은 말을 걸었을 때 숫자를 붙인다.
public class AiWidget extends AppWidgetProvider {
    private static final String[] KEYS = {"gpt", "code", "pickle", "duet"};
    private static final int[] CELL = {R.id.aiGpt, R.id.aiCode, R.id.aiPickle, R.id.aiDuet};
    private static final int[] ICON = {R.id.aiGptIc, R.id.aiCodeIc, R.id.aiPickleIc, R.id.aiDuetIc};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { draw(c); }

    /** AI 줄을 끈 폰에서는 위젯 고르는 목록에서도 뺀다. 놓아 둔 위젯이 있으면 폰이 치우므로 로그아웃에서는 부르지 않는다 */
    static void offer(Context c, boolean v) {
        try {
            PackageManager pm = c.getPackageManager();
            ComponentName me = new ComponentName(c, AiWidget.class);
            boolean on = pm.getComponentEnabledSetting(me) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            if (on != v) pm.setComponentEnabledSetting(me, v ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Exception ignored) {}
    }

    static void draw(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            int[] ids = m.getAppWidgetIds(new ComponentName(c, AiWidget.class));
            if (ids.length == 0) return;
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.ai_widget);
            for (int i = 0; i < KEYS.length; i++) {
                Bitmap b = AiApps.bitmap(c, KEYS[i]);
                if (b != null) v.setImageViewBitmap(ICON[i], b); else v.setImageViewResource(ICON[i], android.R.drawable.sym_def_app_icon);
                Intent go = new Intent(c, Open.class).setAction("ai." + KEYS[i]).putExtra("key", KEYS[i]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                v.setOnClickPendingIntent(CELL[i], PendingIntent.getActivity(c, 90 + i, go, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            int n = Store.get(c).aiRow() ? AiApps.count() : 0;   // AI 줄을 켠 폰에서만 센다
            v.setViewVisibility(R.id.aiN, n > 0 ? View.VISIBLE : View.GONE);
            v.setTextViewText(R.id.aiN, n > 99 ? "99+" : String.valueOf(n));
            v.setContentDescription(R.id.aiDuet, n > 0 ? "듀엣, 새 말 " + n + "개" : "듀엣");
            m.updateAppWidget(ids, v);
        } catch (Exception ignored) {}   // 위젯을 못 그려도 알림 읽기·로그아웃은 그대로 간다
    }

    /** 위젯을 누르면 잠깐 거쳐 가는 안 보이는 화면. 여는 길은 첫 화면 AI 줄과 같다(AiApps.open) */
    public static class Open extends Activity {
        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            AiApps.open(this, getIntent().getStringExtra("key"));
            finish();
        }
    }
}
