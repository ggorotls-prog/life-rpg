package app.liferpg;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

// 「클로드에게」 적기 창(2026-12-26 룡 「입력하자마자 바로 실행까지 이어지는 버튼을 하나 만들어 달란 말이야」).
// 적고 「시키기」 → 서버(claude-ask)가 클라우드의 클로드를 부른다. 열쇠는 서버에만 있고 이 앱에는 없다.
// exported라 One hand 제스처에서 바로 열 수 있다. 다른 앱이 넣어 보낸 글은 읽지 않는다(룡이 직접 친 글만 보낸다).
// 보낸 글은 서버가 받았다고 할 때까지 폰에 남긴다. 못 보냈으면 알림으로 말하고, 첫 화면이 급히 적기로 옮긴다.
public class ClaudeAsk extends Activity {
    private static final String PREFS = "claude_ask", CHANNEL = "claude_ask";
    private static final int VOICE = 7, MAX = 2500;
    private static final Set<String> BUSY = new HashSet<>();
    private static String nextQ, nextCtx;   // 「답하기」로 열 때 물음과 앞 내용(앱 안에서만 넣는다)

    private EditText text;
    private String q, ctx;
    private boolean sent;

    static void open(Activity a, String question, String context) {
        nextQ = question; nextCtx = context;
        a.startActivity(new Intent(a, ClaudeAsk.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        q = b != null ? b.getString("q") : nextQ;
        ctx = b != null ? b.getString("ctx") : nextCtx;
        nextQ = nextCtx = null;
        if (Store.get(this).token().isEmpty()) {
            toast("마이 라이프에 먼저 로그인해 주세요");
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(14));
        card.setBackground(box("#ffffff", null, 18));

        TextView head = label(reply() ? "클로드가 물은 것" : "클로드에게", 15, "#1f1f1d");
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(head);
        if (reply()) card.addView(label(q, 15, "#6b6a64"));

        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackground(box("#f6f5f1", "#e4e2db", 12));
        text = new EditText(this);
        text.setHint(reply() ? "답을 적어 주세요" : "시킬 일을 적어 주세요");
        text.setTextSize(17);
        text.setTextColor(Color.parseColor("#1f1f1d"));
        text.setBackground(null);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMaxLines(6);
        text.setPadding(dp(12), dp(10), dp(12), dp(10));
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(MAX)});
        line.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView mic = label("🎤", 20, "#1f1f1d");
        mic.setGravity(Gravity.CENTER);
        mic.setPadding(dp(12), dp(8), dp(12), dp(8));
        mic.setContentDescription("말로 적기");
        mic.setOnClickListener(v -> voice());
        line.addView(mic);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        card.addView(line, lp);

        TextView go = label("시키기", 17, "#ffffff");
        go.setTypeface(null, android.graphics.Typeface.BOLD);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(12), dp(12), dp(12), dp(12));
        go.setBackground(box("#2f5d50", null, 12));
        go.setOnClickListener(v -> go());
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = dp(12);
        card.addView(go, gp);

        setContentView(card, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (b == null && !reply()) text.setText(prefs(this).getString("draft", ""));   // 안 보내고 닫은 글은 그대로
        text.setSelection(text.length());
        text.requestFocus();
    }

    private boolean reply() { return q != null && !q.isEmpty(); }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("q", q);
        b.putString("ctx", ctx);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (text != null && !sent && !reply()) prefs(this).edit().putString("draft", text.getText().toString()).apply();
    }

    private void voice() {
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR"), VOICE);
        } catch (Exception e) {
            toast("말로 적기를 열지 못했어요. 자판의 마이크를 써 주세요");
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != VOICE || result != RESULT_OK || data == null || text == null) return;
        ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty()) return;
        String had = text.getText().toString().trim();
        text.setText(had.isEmpty() ? r.get(0) : had + " " + r.get(0));
        text.setSelection(text.length());
    }

    private void go() {
        if (sent) return;   // 두 번 눌러도 한 번만
        String t = text.getText().toString().trim();
        if (t.isEmpty()) { toast("시킬 일을 적어 주세요"); return; }
        sent = true;
        String id = Long.toString(System.currentTimeMillis(), 36);
        String full = reply() && ctx != null ? ctx + "\n\n[이어서 룡이 한 답]\n" + t : t;
        add(this, id, t, full);
        if (!reply()) prefs(this).edit().remove("draft").apply();
        post(getApplicationContext(), id);
        toast("클로드에게 보내는 중이에요");
        finish();
    }

    // ── 폰에 남긴 줄: {id, t(친 글), full(보낼 글), at, s(보냄·실패), e(까닭)} ──
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, MODE_PRIVATE); }

    static synchronized String items(Context c) { return prefs(c).getString("items", "[]"); }

    private static synchronized void edit(Context c, String id, JSONObject now) {
        JSONArray out = new JSONArray();
        try {
            JSONArray a = new JSONArray(items(c));
            for (int i = 0; i < a.length(); i++) if (!id.equals(a.getJSONObject(i).optString("id"))) out.put(a.getJSONObject(i));
        } catch (Exception ignored) {}
        if (now != null) out.put(now);
        prefs(c).edit().putString("items", out.toString()).commit();   // 창이 닫히기 전에 꼭 적는다
    }

    private static void add(Context c, String id, String t, String full) {
        try {
            edit(c, id, new JSONObject().put("id", id).put("t", t).put("full", full).put("at", System.currentTimeMillis()).put("s", "보냄"));
        } catch (Exception ignored) {}
    }

    static void drop(Context c, String id) { edit(c, id, null); }

    static void wipe(Context c) { prefs(c).edit().clear().apply(); }

    private static synchronized JSONObject find(Context c, String id) {
        try {
            JSONArray a = new JSONArray(items(c));
            for (int i = 0; i < a.length(); i++) if (id.equals(a.getJSONObject(i).optString("id"))) return a.getJSONObject(i);
        } catch (Exception ignored) {}
        return null;
    }

    /** 서버로 보낸다. 같은 id로 다시 보내도 서버가 한 번만 시킨다 */
    static void post(Context c, String id) {
        synchronized (BUSY) { if (!BUSY.add(id)) return; }
        new Thread(() -> {
            try { send(c, id); } finally { synchronized (BUSY) { BUSY.remove(id); } }
        }).start();
    }

    private static void send(Context c, String id) {
        JSONObject it = find(c, id);
        if (it == null) return;
        String err = "인터넷이 안 돼요";
        for (int n = 0; n < 3; n++) {
            try {
                if (n > 0) Thread.sleep(3000L * n);
                JSONObject r = new JSONObject(Net.claudeAsk(new JSONObject().put("a", "ask").put("token", Store.get(c).token())
                    .put("id", id).put("text", it.getString("full")).toString()).body);
                if (r.optBoolean("ok") && !"실패".equals(r.optString("state"))) { drop(c, id); return; }
                err = r.optString("error", "클로드가 안 받았어요");
                break;
            } catch (Exception ignored) {}   // 답을 못 받음: 같은 id로 다시
        }
        try { edit(c, id, it.put("s", "실패").put("e", err)); } catch (Exception ignored) {}
        failed(c, err);
    }

    // 잠금화면에도 뜨므로 친 글은 넣지 않는다
    private static void failed(Context c, String err) {
        try {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            m.createNotificationChannel(new NotificationChannel(CHANNEL, "클로드에게", NotificationManager.IMPORTANCE_DEFAULT));
            m.notify(CHANNEL, 1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("클로드에게 못 보냈어요").setContentText(err + " · 누르면 급히 적기에 남겨요")
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 71, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .build());
        } catch (Exception ignored) {}
    }

    // ── 모양 ──
    private TextView label(String s, int sp, String color) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(Color.parseColor(color));
        return v;
    }
    private GradientDrawable box(String fill, String line, int r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor(fill));
        if (line != null) d.setStroke(dp(1), Color.parseColor(line));
        d.setCornerRadius(dp(r));
        return d;
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private void toast(String s) { Toast.makeText(getApplicationContext(), s, Toast.LENGTH_SHORT).show(); }
}
