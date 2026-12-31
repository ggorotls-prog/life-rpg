package app.liferpg;

// 👛 지갑 장부 = 재정 기록 화면 그 자체(2026-11-15 룡 2단계, 1단계 🏠 집과 같은 틀).
// 내용은 원본 한 벌: 재정 기록 저장소(faith-budget) android/finkit의 FinScreen(재정 기록 앱 MainActivity와 같은 것).
// 이 앱만의 것: RPG 로그인으로 재정 기록에도 바로 들어가기(rpg_fin_token).
public class WalletActivity extends app.recordkit.fin.FinScreen {
    @Override
    protected void onPageReady() {
        SignIn.once(this, web, "fin_session", "rpg_fin_token");
    }

    // 두었던 창을 다시 볼 때(2026-12-31, 닫지 않고 두게 바꾼 뒤): 그사이 로그인이 풀렸으면 새로 연 것처럼 이어 준다. 화면이 서버 답을 받아 본 뒤(3초)에 본다
    protected boolean keepOpen() { return Store.get(this).first(); }   // 뒤로 가도 창을 둔다: 룡 폰만 먼저
    private boolean left;
    @Override
    protected void onPause() { left = true; super.onPause(); }
    @Override
    protected void onResume() { super.onResume(); if (left) { left = false; new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { if (!isDestroyed()) onPageReady(); }, 3000); } }
}
