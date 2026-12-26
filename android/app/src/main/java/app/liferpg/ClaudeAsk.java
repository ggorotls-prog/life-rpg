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
// 보낸 글은 서버가 받았다고 할 때까지 폰에 남긴다. 못 보냈으면 알림으로 말하고, 첫 화면이 서버 목록과 견준 뒤 급히 적기로 옮긴다.
public class ClaudeAsk extends Activity {
    private static final String PREFS = "claude_ask", CHANNEL = "claude_ask";
    private static final int VOICE = 7, MAX = 2000;   // 급히 적기로 옮겨도 안 잘리는 길이
    private static final String KEY = java.util.UUID.randomUUID().toString();   // 앱 안에서 연 것만 아는 값. 다른 앱이 넣은 물음은 버린다
    private static final Set<String> BUSY = new HashSet<>();

    private EditText text;
    private String q, ctx, re;   // 「답하기」로 열 때 물음 · 앞 내용 · 앞 일의 번호
    private boolean sent;

    static void open(Activity a, String question, String context, String prev) {
        a.startActivity(new Intent(a, ClaudeAsk.class).putExtra("k", KEY).putExtra("q", question).putExtra("ctx", context).putExtra("re", prev).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) { q = b.getString("q"); ctx = b.getString("ctx"); re = b.getString("re"); } else take(getIntent());
        boolean in = !Store.get(this).token().isEmpty();
        if (!in || !prefs(this).getBoolean("own", false)) {
            toast(!in ? "마이 라이프에 먼저 로그인해 주세요" : prefs(this).contains("own") ? "이 계정은 쓸 수 없어요" : "마이 라이프를 한 번 열면 쓸 수 있어요");
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        build();
    }

    // 창이 열려 있는데 또 열면(제스처 · 답하기): 적던 글을 남기고 새로 연 것에 맞게 다시 그린다. 옛 물음이 새 지시에 붙지 않게
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (text == null || sent) return;
        keep();
        take(i);
        build();
    }

    private void take(Intent i) {
        boolean mine = i != null && KEY.equals(i.getStringExtra("k"));
        q = mine ? i.getStringExtra("q") : null;
        ctx = mine ? i.getStringExtra("ctx") : null;
        re = mine ? i.getStringExtra("re") : null;
    }

    private void build() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(16), dp(18), dp(14));
        card.setBackground(box("#ffffff", null, 18));

        TextView head = label(reply() ? "클로드가 물은 것" : "클로드에게", 15, "#1f1f1d");
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(head);
        if (reply()) {
            TextView ask = label(q, 15, "#6b6a64");
            ask.setMaxLines(6);   // 물음이 길어도 「시키기」가 자판에 안 가리게
            ask.setMovementMethod(new android.text.method.ScrollingMovementMethod());
            card.addView(ask);
        }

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
        // 안 보내고 닫은 글은 그대로. 폰이 창을 다시 만들어도(어두운 화면·글자 크기) 여기서 되살린다
        if (!reply()) text.setText(prefs(this).getString("draft", ""));
        else if (q.equals(prefs(this).getString("replyQ", ""))) text.setText(prefs(this).getString("reply", ""));
        text.setSelection(text.length());
        text.requestFocus();
    }

    private boolean reply() { return q != null && !q.isEmpty(); }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("q", q);
        b.putString("ctx", ctx);
        b.putString("re", re);
    }

    @Override
    protected void onPause() {
        super.onPause();
        keep();
    }

    private void keep() {
        if (text == null || sent) return;
        String t = text.getText().toString();
        SharedPreferences.Editor e = prefs(this).edit();
        if (reply()) e.putString("replyQ", q).putString("reply", t); else e.putString("draft", t);
        e.apply();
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
        add(this, id, t, full, reply() ? re : null);
        if (reply()) prefs(this).edit().remove("replyQ").remove("reply").apply(); else prefs(this).edit().remove("draft").apply();
        post(getApplicationContext(), id);
        toast("클로드에게 보내는 중이에요");
        finish();
    }

    // ── 폰에 남긴 줄: {id, t(친 글), full(보낼 글), re(답한 앞 일), at, s(보냄·실패), e(까닭)} ──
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

    private static void add(Context c, String id, String t, String full, String re) {
        try {
            edit(c, id, new JSONObject().put("id", id).put("t", t).put("full", full).put("re", re == null ? "" : re).put("at", System.currentTimeMillis()).put("s", "보냄"));
        } catch (Exception ignored) {}
    }

    static void drop(Context c, String id) { edit(c, id, null); }

    static void wipe(Context c) { prefs(c).edit().clear().apply(); }

    /** 주인 계정인지(첫 화면이 로그인을 확인하고 알려 준다). 주인만 창이 열린다 */
    static void allow(Context c, boolean on) { prefs(c).edit().putBoolean("own", on).apply(); }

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
        String err = null, token = Store.get(c).token();   // 보내는 사이 다른 사람이 로그인해도 그 사람 열쇠로 보내지 않게 한 번만 읽는다
        for (int n = 0; n < 3; n++) {
            try {
                if (n > 0) Thread.sleep(3000L * n);
                if (find(c, id) == null) return;
                JSONObject r = new JSONObject(Net.claudeAsk(new JSONObject().put("a", "ask").put("token", token)
                    .put("id", id).put("re", it.optString("re")).put("text", it.getString("full")).toString()).body);
                if (r.optBoolean("ok") && !"실패".equals(r.optString("state"))) { drop(c, id); return; }
                err = r.optString("error", "클로드가 안 받았어요");
                break;
            } catch (Exception ignored) {}   // 답을 못 받음: 같은 id로 다시
        }
        if (find(c, id) == null) return;   // 그사이 첫 화면이 옮겼거나 다른 사람이 로그인해 지웠다. 되살리지 않는다
        try { edit(c, id, it.put("s", "실패").put("e", err == null ? "인터넷이 안 돼요" : err)); } catch (Exception ignored) {}
        failed(c, err);
    }

    // 잠금화면에도 뜨므로 친 글은 넣지 않는다
    private static void failed(Context c, String err) {
        try {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            m.createNotificationChannel(new NotificationChannel(CHANNEL, "클로드에게", NotificationManager.IMPORTANCE_DEFAULT));
            m.notify(CHANNEL, 1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(err == null ? "클로드에게 갔는지 몰라요" : "클로드에게 못 보냈어요")
                .setContentText(err == null ? "누르면 확인하고, 안 갔으면 급히 적기에 남겨요" : err + " · 누르면 급히 적기에 남겨요")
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
