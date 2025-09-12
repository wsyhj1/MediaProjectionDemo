package com.example.myapplication;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class MainActivity extends Activity {

    private static final String TAG = "MainActivity";
    private static final int REQUEST_CODE_CAPTURE_PERM = 1000;
    private static final int REQUEST_CODE_PERMISSIONS = 2000;
    private static final int REQUEST_CODE_MANAGE_STORAGE = 3000;

    private static final String[] REQUIRED_PERMISSIONS;

    static {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            REQUIRED_PERMISSIONS = new String[]{
                    android.Manifest.permission.RECORD_AUDIO,
                    android.Manifest.permission.POST_NOTIFICATIONS
            };
        } else {
            REQUIRED_PERMISSIONS = new String[]{
                    android.Manifest.permission.RECORD_AUDIO,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            };
        }
    }

    private Button startButton;
    private Button stopButton;
    private boolean isRecording = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Log.d(TAG, "Activity created");

        startButton = findViewById(R.id.start_button);
        stopButton = findViewById(R.id.stop_button);

        // 初始状态：只有开始按钮可见
        updateButtonState();

        startButton.setOnClickListener(v -> {
            Log.d(TAG, "开始录屏按钮点击");
            checkAndRequestPermissions();
        });

        stopButton.setOnClickListener(v -> {
            Log.d(TAG, "停止录屏按钮点击");
            stopScreenRecording();
        });
    }

    /**
     * 更新按钮状态
     */
    private void updateButtonState() {
        if (isRecording) {
            startButton.setEnabled(false);
            startButton.setAlpha(0.5f);
            stopButton.setEnabled(true);
            stopButton.setAlpha(1.0f);
        } else {
            startButton.setEnabled(true);
            startButton.setAlpha(1.0f);
            stopButton.setEnabled(false);
            stopButton.setAlpha(0.5f);
        }
    }

    /**
     * 停止屏幕录制
     */
    // 移除这行
// import androidx.localbroadcastmanager.content.LocalBroadcastManager;

// 修改 stopScreenRecording 方法
    private void stopScreenRecording() {
        Log.d(TAG, "发送停止录制指令");

        // 直接启动服务并传递停止指令
        Intent stopIntent = new Intent(this, ScreenRecordService.class);
        stopIntent.setAction("ACTION_STOP_RECORDING");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(stopIntent);
        } else {
            startService(stopIntent);
        }

        isRecording = false;
        updateButtonState();
        Toast.makeText(this, "正在停止录制...", Toast.LENGTH_SHORT).show();
    }

    /**
     * 检查并请求所有必要权限
     */
    private void checkAndRequestPermissions() {
        Log.d(TAG, "检查权限");

        // 1. 首先检查常规权限
        if (!hasRegularPermissions()) {
            Log.d(TAG, "缺少常规权限，请求权限");
            requestRegularPermissions();
            return;
        }

        // 2. 检查 Android 11+ 的所有文件访问权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                !Environment.isExternalStorageManager()) {
            Log.d(TAG, "需要所有文件访问权限");
            showManageStorageDialog();
            return;
        }

        // 3. 所有权限都已授予，开始录屏
        Log.d(TAG, "所有权限都已授予，开始录屏");
        startScreenCapture();
    }

    /**
     * 检查常规权限
     */
    private boolean hasRegularPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            for (String permission : REQUIRED_PERMISSIONS) {
                if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    Log.d(TAG, "缺少权限: " + permission);
                    return false;
                }
            }
        }
        Log.d(TAG, "常规权限已授予");
        return true;
    }

    /**
     * 请求常规权限
     */
    private void requestRegularPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Log.d(TAG, "请求常规权限");
            requestPermissions(REQUIRED_PERMISSIONS, REQUEST_CODE_PERMISSIONS);
        }
    }

    /**
     * 显示所有文件访问权限对话框
     */
    private void showManageStorageDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("需要文件访问权限")
                .setMessage("为了保存屏幕录制视频，需要授予「所有文件访问权限」。\n\n请点击「去设置」并在系统设置中开启「允许管理所有文件」选项。")
                .setPositiveButton("去设置", (dialog, which) -> {
                    Log.d(TAG, "用户点击去设置");
                    requestManageExternalStoragePermission();
                })
                .setNegativeButton("取消", (dialog, which) -> {
                    Log.d(TAG, "用户取消权限请求");
                    Toast.makeText(this, "需要文件权限才能录屏", Toast.LENGTH_SHORT).show();
                })
                .setCancelable(false)
                .show();
    }

    /**
     * 请求管理所有文件权限（Android 11+）
     */
    private void requestManageExternalStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Log.d(TAG, "打开所有文件访问权限设置");
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, REQUEST_CODE_MANAGE_STORAGE);
            } catch (Exception e) {
                Log.e(TAG, "打开设置失败", e);
                Toast.makeText(this, "无法打开设置页面", Toast.LENGTH_SHORT).show();
            }
        }
    }

    /**
     * 启动录屏权限请求
     */
    private void startScreenCapture() {
        Log.d(TAG, "启动屏幕捕获");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            MediaProjectionManager projectionManager =
                    (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);

            if (projectionManager != null) {
                startActivityForResult(
                        projectionManager.createScreenCaptureIntent(),
                        REQUEST_CODE_CAPTURE_PERM
                );
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Log.d(TAG, "onActivityResult: requestCode=" + requestCode + ", resultCode=" + resultCode);

        if (requestCode == REQUEST_CODE_CAPTURE_PERM) {
            if (resultCode == RESULT_OK && data != null) {
                Log.d(TAG, "屏幕捕获权限已授予");

                // 再次确认所有文件权限
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                        !Environment.isExternalStorageManager()) {
                    Log.d(TAG, "屏幕捕获权限已给，但文件权限未给");
                    showManageStorageDialog();
                    return;
                }

                startScreenRecordService(resultCode, data);

                // 更新UI状态
                isRecording = true;
                updateButtonState();

            } else {
                Log.d(TAG, "用户拒绝了屏幕捕获权限");
                Toast.makeText(this, "需要屏幕录制权限", Toast.LENGTH_SHORT).show();
            }

        } else if (requestCode == REQUEST_CODE_MANAGE_STORAGE) {
            // 用户从文件权限设置页面返回
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (Environment.isExternalStorageManager()) {
                    Log.d(TAG, "用户授予了所有文件访问权限");
                    Toast.makeText(this, "文件权限已授予，请重新点击录屏", Toast.LENGTH_SHORT).show();
                } else {
                    Log.d(TAG, "用户未授予所有文件访问权限");
                    Toast.makeText(this, "需要文件权限才能保存录屏", Toast.LENGTH_LONG).show();
                }
            }
        }
    }

    /**
     * 启动录屏服务
     */
    private void startScreenRecordService(int resultCode, Intent data) {
        try {
            Log.d(TAG, "启动录屏服务");
            Intent serviceIntent = new Intent(this, ScreenRecordService.class);
            serviceIntent.putExtra("resultCode", resultCode);
            serviceIntent.putExtra("data", data);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }

            Toast.makeText(this, "录屏开始...", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e(TAG, "启动服务失败", e);
            Toast.makeText(this, "启动失败: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * 权限申请回调
     */
    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Log.d(TAG, "onRequestPermissionsResult: requestCode=" + requestCode);

        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            boolean allGranted = true;
            for (int i = 0; i < permissions.length; i++) {
                if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                    Log.d(TAG, "权限被拒绝: " + permissions[i]);
                    allGranted = false;
                } else {
                    Log.d(TAG, "权限已授予: " + permissions[i]);
                }
            }

            if (allGranted) {
                Log.d(TAG, "所有常规权限已授予");
                // 继续检查文件权限
                checkAndRequestPermissions();
            } else {
                Log.d(TAG, "有权限被拒绝");
                Toast.makeText(this, "需要所有权限才能录屏", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "Activity resumed");
    }
}