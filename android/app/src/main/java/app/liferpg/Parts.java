package app.liferpg;

import android.app.AppComponentFactory;
import android.app.Service;
import android.content.Intent;

// 폰이 이 앱의 부품을 만들 때 거치는 곳(2026-12-25). 은행·카드 알림 읽기 하나만 듀엣 숫자도 세는 것(AiApps.Notice)으로 바꿔 끼운다.
// 원본(finkit)과 등록 이름은 그대로라 재정 기록 앱은 안 바뀌고, 폰에서 켜 둔 「알림 읽기」도 다시 켤 필요가 없다.
public class Parts extends AppComponentFactory {
    @Override
    public Service instantiateService(ClassLoader cl, String name, Intent intent) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        if ("app.recordkit.fin.FinNotice".equals(name)) return new AiApps.Notice();
        return super.instantiateService(cl, name, intent);
    }
}
