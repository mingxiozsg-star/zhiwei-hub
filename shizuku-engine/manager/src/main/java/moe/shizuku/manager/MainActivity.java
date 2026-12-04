package moe.shizuku.manager;

import android.content.ComponentName;
import android.content.Intent;

import moe.shizuku.manager.home.HomeActivity;

/**
 * 兼容壳：官方骨架里 {@code MainActivity extends HomeActivity}，会被
 * LegacyIsNotSupportedActivity 等内部页面以类名直接引用。知微中心已把主入口迁移到
 * Compose 版 {@code com.zhiwei.hub.MainActivity}，这里仅作跳板，保证遗留调用不会崩。
 */
public class MainActivity extends HomeActivity {

    @Override
    protected void onStart() {
        super.onStart();
        try {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName(this, "com.zhiwei.hub.MainActivity"));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
        } catch (Throwable ignored) {
        }
        finish();
    }
}
