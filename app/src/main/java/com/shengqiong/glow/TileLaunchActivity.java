package com.shengqiong.glow;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.widget.Toast;

import java.util.List;

public final class TileLaunchActivity extends Activity {

    private static final int REQ_MIC = 4101;
    private static final int REQ_PROJECTION = 4102;
    private static final String PREFS = "shengqiong";
    private static final String PREF_SOURCE_MODE = "last_source_mode";

    private List<DeviceScanner.Device> devices;
    private int sourceMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        devices = LastCastStore.load(this);
        if (devices.isEmpty()) {
            toast("先在响投里选择并连接一次 HomePod");
            dismiss();
            return;
        }
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        sourceMode = Math.max(0, Math.min(2, prefs.getInt(PREF_SOURCE_MODE, 0)));

        if (sourceMode != 2
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        if (sourceMode == 0) {
            requestProjection();
            return;
        }
        startAndFinish(0, null);
    }

    private void requestProjection() {
        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
            toast("当前系统不支持内录授权");
            dismiss();
            return;
        }
        try {
            startActivityForResult(manager.createScreenCaptureIntent(), REQ_PROJECTION);
        } catch (Exception e) {
            toast("无法打开录屏授权：" + e.getMessage());
            dismiss();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_MIC) {
            return;
        }
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            toast("未授予麦克风权限，已取消投送");
            dismiss();
            return;
        }
        if (sourceMode == 0) {
            requestProjection();
        } else {
            startAndFinish(0, null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PROJECTION) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            toast("已取消录屏授权");
            dismiss();
            return;
        }
        startAndFinish(resultCode, data);
    }

    private void startAndFinish(int resultCode, Intent data) {
        CastTileService.startCasting(this, devices, sourceMode, resultCode, data);
        dismiss();
    }

    private void dismiss() {
        finishAndRemoveTask();
        overridePendingTransition(0, 0);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
