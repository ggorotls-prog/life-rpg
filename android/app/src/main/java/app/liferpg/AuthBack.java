package app.liferpg;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import app.recordkit.rel.GoogleAuth;

// 구글 로그인에서 돌아오는 앱 전용 주소(app.liferpg://auth)를 받아 알맞은 화면에 넘기고 바로 닫힌다(2026-12-24).
// RPG에 아직 안 들어왔고 첫 화면에서 구글로 갔으면(짝이 남아 있음) 첫 화면, 그 밖에는 건강 기록 화면(전과 같음).
public class AuthBack extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent from = getIntent();
        if (from != null && from.getData() != null) {
            boolean mine = Store.get(this).token().isEmpty() && GoogleAuth.pending(this);
            startActivity(new Intent(this, mine ? MainActivity.class : HealthActivity.class).setData(from.getData())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }
}
