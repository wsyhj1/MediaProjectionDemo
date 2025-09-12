package com.example.myapplication;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Surface;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.io.File;
import java.io.IOException;

public class ScreenRecordService extends Service {

    private static final String TAG = "ScreenRecordService";
    private static final String CHANNEL_ID = "ScreenRecordServiceChannel";
    private static final String ACTION_STOP_RECORDING = "ACTION_STOP_RECORDING";

    private MediaProjection mediaProjection;
    private MediaRecorder mediaRecorder;
    private VirtualDisplay virtualDisplay;
    private int displayWidth, displayHeight, displayDensity;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        getDisplayMetrics();
        Log.d(TAG, "服务已创建");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "服务启动命令接收");

        // 检查是否是停止录制的指令
        if (intent != null && ACTION_STOP_RECORDING.equals(intent.getAction())) {
            Log.d(TAG, "接收到停止录制指令");
            stopRecording();
            return START_NOT_STICKY;
        }

        if (intent != null) {
            int resultCode = intent.getIntExtra("resultCode", -1);
            Intent data = intent.getParcelableExtra("data");

            startForeground(1, getNotification());

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && data != null) {
                MediaProjectionManager projectionManager =
                        (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);

                if (projectionManager != null) {
                    mediaProjection = projectionManager.getMediaProjection(resultCode, data);

                    if (mediaProjection != null) {
                        // 注册回调
                        mediaProjection.registerCallback(new MediaProjection.Callback() {
                            @Override
                            public void onStop() {
                                Log.d(TAG, "MediaProjection 已停止");
                                stopRecording();
                            }
                        }, null);

                        startRecording();
                    } else {
                        Log.e(TAG, "MediaProjection 创建失败");
                        stopSelf();
                    }
                }
            }
        } else {
            Log.e(TAG, "Intent 为 null");
            stopSelf();
        }
        return START_STICKY;
    }

    private void getDisplayMetrics() {
        DisplayMetrics metrics = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            wm.getDefaultDisplay().getMetrics(metrics);

            // 确保宽高都是偶数
            int[] evenDimensions = ensureEvenDimensions(metrics.widthPixels, metrics.heightPixels);

            displayWidth = evenDimensions[0];
            displayHeight = evenDimensions[1];
            displayDensity = metrics.densityDpi;

            Log.d(TAG, "显示参数: " + displayWidth + "x" + displayHeight + ", dpi: " + displayDensity);
        }
    }

    /**
     * 确保宽高都是偶数（MediaRecorder要求）
     */
    private int[] ensureEvenDimensions(int width, int height) {
        int evenWidth = width;
        int evenHeight = height;

        // 确保宽度是偶数
        if (evenWidth % 2 != 0) {
            evenWidth = evenWidth - 1;
            Log.d(TAG, "调整宽度为偶数: " + evenWidth);
        }

        // 确保高度是偶数
        if (evenHeight % 2 != 0) {
            evenHeight = evenHeight - 1;
            Log.d(TAG, "调整高度为偶数: " + evenHeight);
        }

        return new int[]{evenWidth, evenHeight};
    }

    /**
     * 获取安全的录制尺寸（确保宽高都是偶数，并且是合适的比例）
     */
    private int[] getSafeRecordingSize() {
        int width = displayWidth;
        int height = displayHeight;

        // 1. 首先确保宽高都是偶数
        if (width % 2 != 0) width--;
        if (height % 2 != 0) height--;

        // 2. 如果分辨率过高，使用1080p确保兼容性
        if (width > 1920 || height > 1080) {
            Log.d(TAG, "分辨率过高，使用1080p确保兼容性");
            width = 1920;
            height = 1080;
        }

        // 3. 再次确保宽高都是偶数
        if (width % 2 != 0) width--;
        if (height % 2 != 0) height--;

        Log.d(TAG, "安全录制尺寸: " + width + "x" + height);
        return new int[]{width, height};
    }

    private void startRecording() {
        try {
            Log.d(TAG, "开始初始化录制");
            initMediaRecorder();

            // 检查 MediaRecorder 状态
            if (mediaRecorder == null) {
                Log.e(TAG, "MediaRecorder 初始化失败");
                return;
            }

            createVirtualDisplay();
            mediaRecorder.start();
            Log.d(TAG, "录制已启动");

        } catch (IOException e) {
            Log.e(TAG, "录制失败 - IO异常", e);
            // 尝试使用更兼容的设置
            tryFallbackRecording();
        } catch (IllegalStateException e) {
            Log.e(TAG, "录制失败 - 状态异常", e);
            tryFallbackRecording();
        } catch (Exception e) {
            Log.e(TAG, "录制失败 - 其他异常", e);
            stopRecording();
        }
    }

    private void initMediaRecorder() throws IOException {
        mediaRecorder = new MediaRecorder();
        Log.d(TAG, "MediaRecorder 实例创建");

        try {
            // ✅ 第一步：设置音视频源（顺序很重要！）
            mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            Log.d(TAG, "设置视频源成功");

            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            Log.d(TAG, "设置音频源成功");

            // ✅ 第二步：设置输出格式
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            Log.d(TAG, "设置输出格式成功");

            // ✅ 第三步：设置编码器
            mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
            Log.d(TAG, "设置视频编码器成功");

            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            Log.d(TAG, "设置音频编码器成功");

            // ✅ 第四步：使用安全的录制尺寸（确保宽高都是偶数）
            int[] safeSize = getSafeRecordingSize();
            int recordWidth = safeSize[0];
            int recordHeight = safeSize[1];

            mediaRecorder.setVideoSize(recordWidth, recordHeight);
            Log.d(TAG, "设置录制分辨率: " + recordWidth + "x" + recordHeight);

            // ✅ 第五步：设置比特率和帧率（使用更保守的值）
            mediaRecorder.setVideoEncodingBitRate(2000000); // 2 Mbps
            mediaRecorder.setVideoFrameRate(24); // 24 fps
            Log.d(TAG, "设置视频参数成功");

            // ✅ 第六步：设置输出文件
            mediaRecorder.setOutputFile(getOutputFilePath());
            Log.d(TAG, "设置输出文件成功");

            // ✅ 第七步：设置方向提示
            mediaRecorder.setOrientationHint(getDisplayRotation());
            Log.d(TAG, "设置方向提示成功");

        } catch (Exception e) {
            Log.e(TAG, "MediaRecorder 配置失败", e);
            throw new IOException("MediaRecorder 配置失败", e);
        }

        Log.d(TAG, "开始准备 MediaRecorder");
        mediaRecorder.prepare();
        Log.d(TAG, "MediaRecorder 准备完成");
    }

    private void tryFallbackRecording() {
        Log.d(TAG, "尝试备用录制方案");
        try {
            // 释放当前资源
            if (mediaRecorder != null) {
                mediaRecorder.release();
                mediaRecorder = null;
            }

            // 创建新的 MediaRecorder
            mediaRecorder = new MediaRecorder();

            // 使用最简配置（兼容性最好）
            mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);

            // 使用720p分辨率确保兼容性
            mediaRecorder.setVideoSize(1280, 720);
            mediaRecorder.setVideoEncodingBitRate(1000000); // 1 Mbps
            mediaRecorder.setVideoFrameRate(15); // 低帧率

            mediaRecorder.setOutputFile(getOutputFilePath());

            mediaRecorder.prepare();
            createVirtualDisplay();
            mediaRecorder.start();
            Log.d(TAG, "备用录制方案启动成功");

        } catch (Exception e) {
            Log.e(TAG, "备用录制方案也失败", e);
            stopRecording();
        }
    }

    private String getOutputFilePath() {
        File directory;

        // 优先使用应用专属目录
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            directory = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "ScreenRecords");
        } else {
            directory = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_MOVIES), "ScreenRecords");
        }

        if (!directory.exists()) {
            if (directory.mkdirs()) {
                Log.d(TAG, "创建目录成功: " + directory.getAbsolutePath());
            } else {
                Log.e(TAG, "创建目录失败，使用缓存目录");
                directory = getCacheDir(); // 备用方案
            }
        }

        // 使用时间戳避免文件名冲突
        String fileName = "screen_record_" + System.currentTimeMillis() + ".mp4";
        File outputFile = new File(directory, fileName);

        Log.d(TAG, "最终输出文件路径: " + outputFile.getAbsolutePath());
        return outputFile.getAbsolutePath();
    }

    private int getDisplayRotation() {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            switch (wm.getDefaultDisplay().getRotation()) {
                case Surface.ROTATION_0: return 0;
                case Surface.ROTATION_90: return 90;
                case Surface.ROTATION_180: return 180;
                case Surface.ROTATION_270: return 270;
            }
        }
        return 0;
    }

    private void createVirtualDisplay() {
        if (mediaProjection == null) {
            Log.e(TAG, "mediaProjection is null");
            return;
        }

        // 使用安全的录制尺寸创建虚拟显示
        int[] safeSize = getSafeRecordingSize();
        int virtualWidth = safeSize[0];
        int virtualHeight = safeSize[1];

        virtualDisplay = mediaProjection.createVirtualDisplay(
                "ScreenRecordService",
                virtualWidth,
                virtualHeight,
                displayDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mediaRecorder.getSurface(),
                null,
                null
        );

        if (virtualDisplay == null) {
            Log.e(TAG, "创建 VirtualDisplay 失败");
        } else {
            Log.d(TAG, "VirtualDisplay 创建成功，分辨率: " + virtualWidth + "x" + virtualHeight);
        }
    }

    private void stopRecording() {
        Log.d(TAG, "停止录制");
        try {
            if (mediaRecorder != null) {
                try {
                    // 先检查状态再停止
                    mediaRecorder.stop();
                } catch (IllegalStateException e) {
                    Log.w(TAG, "MediaRecorder 状态异常，直接释放", e);
                }
                mediaRecorder.reset();
            }
        } catch (Exception e) {
            Log.e(TAG, "停止录制失败", e);
        } finally {
            releaseResources();
        }
    }

    private void releaseResources() {
        Log.d(TAG, "释放资源");

        if (virtualDisplay != null) {
            virtualDisplay.release();
            virtualDisplay = null;
            Log.d(TAG, "VirtualDisplay 已释放");
        }

        if (mediaRecorder != null) {
            mediaRecorder.release();
            mediaRecorder = null;
            Log.d(TAG, "MediaRecorder 已释放");
        }

        if (mediaProjection != null) {
            mediaProjection.stop();
            mediaProjection = null;
            Log.d(TAG, "MediaProjection 已释放");
        }

        stopForeground(true);
        stopSelf();
        Log.d(TAG, "服务已停止");
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification getNotification() {
        // 创建停止录制的PendingIntent
        Intent stopIntent = new Intent(this, ScreenRecordService.class);
        stopIntent.setAction(ACTION_STOP_RECORDING);
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 0, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("屏幕录制服务")
                .setContentText("录制中...")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(android.R.drawable.ic_media_pause, "停止录制", stopPendingIntent)
                .build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "屏幕录制服务",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("屏幕录制服务正在运行");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
                Log.d(TAG, "通知渠道已创建");
            }
        }
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "服务销毁");
        stopRecording();
        super.onDestroy();
    }
}