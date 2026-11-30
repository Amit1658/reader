package com.example.gametranslator;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;

import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.Locale;

public class OverlayService extends Service {

    private WindowManager windowManager;
    private FrameLayout overlayBox;
    private WindowManager.LayoutParams params;

    private boolean isTranslateOn = true;
    private boolean isSpeechOn = true;
    private String lastSpokenText = "";

    private TextToSpeech tts;
    private TextRecognizer recognizer;
    private Translator translator;
    private TextProcessor textProcessor;

    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private int screenWidth, screenHeight, screenDensity;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int SCAN_INTERVAL_MS = 1800;

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundNotification();

        textProcessor = new TextProcessor(this);
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.HINDI)
                .build();
        translator = Translation.getClient(options);
        translator.downloadModelIfNeeded()
        .addOnSuccessListener(unused -> {
            // हिंदी मॉडल तैयार है
        })
        .addOnFailureListener(e -> {
            e.printStackTrace();
        });

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("hi", "IN"));
            }
        });

        setupTransparentOverlayWindow();
    }

    private void startForegroundNotification() {
        String channelId = "overlay_translator_channel";
        NotificationChannel channel = new NotificationChannel(
                channelId, "Game Translator", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);

        Notification notification = new Notification.Builder(this, channelId)
                .setContentTitle("Game Translator Active")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, notification);
        }
    }

    private void setupTransparentOverlayWindow() {
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        screenWidth = metrics.widthPixels;
        screenHeight = metrics.heightPixels;
        screenDensity = metrics.densityDpi;

        overlayBox = new FrameLayout(this);
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.TRANSPARENT);
        border.setStroke(6, Color.GREEN);
        overlayBox.setBackground(border);

        LinearLayout controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.HORIZONTAL);
        controlBar.setBackgroundColor(Color.argb(180, 0, 0, 0));
        controlBar.setPadding(10, 5, 10, 5);

        Switch switchTranslate = new Switch(this);
        switchTranslate.setText("Trans ");
        switchTranslate.setTextColor(Color.WHITE);
        switchTranslate.setChecked(true);
        switchTranslate.setOnCheckedChangeListener((btn, isChecked) -> isTranslateOn = isChecked);

        Switch switchSpeech = new Switch(this);
        switchSpeech.setText("Read ");
        switchSpeech.setTextColor(Color.WHITE);
        switchSpeech.setChecked(true);
        switchSpeech.setOnCheckedChangeListener((btn, isChecked) -> {
            isSpeechOn = isChecked;
            if (!isChecked && tts != null) tts.stop();
        });

        Button btnClose = new Button(this);
        btnClose.setText("X");
        btnClose.setOnClickListener(v -> stopSelf());

        controlBar.addView(switchTranslate);
        controlBar.addView(switchSpeech);
        controlBar.addView(btnClose);

        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        overlayBox.addView(controlBar, barParams);

        View resizeHandle = new View(this);
        resizeHandle.setBackgroundColor(Color.YELLOW);
        FrameLayout.LayoutParams resizeParams = new FrameLayout.LayoutParams(45, 45, Gravity.BOTTOM | Gravity.END);
        overlayBox.addView(resizeHandle, resizeParams);

        params = new WindowManager.LayoutParams(
                600, 250,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 100;
        params.y = 300;

        overlayBox.setOnTouchListener(new View.OnTouchListener() {
            private int initialX, initialY;
            private float initialTouchX, initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + (int) (event.getRawX() - initialTouchX);
                        params.y = initialY + (int) (event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(overlayBox, params);
                        return true;
                }
                return false;
            }
        });

        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            private int initialWidth, initialHeight;
            private float initialTouchX, initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialWidth = params.width;
                        initialHeight = params.height;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.width = Math.max(250, initialWidth + (int) (event.getRawX() - initialTouchX));
                        params.height = Math.max(120, initialHeight + (int) (event.getRawY() - initialTouchY));
                        windowManager.updateViewLayout(overlayBox, params);
                        return true;
                }
                return false;
            }
        });

        windowManager.addView(overlayBox, params);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            int resultCode = intent.getIntExtra("RESULT_CODE", -1);
            Intent data = intent.getParcelableExtra("DATA");

            if (resultCode == -1 || data == null) {
                stopSelf();
                return START_NOT_STICKY;
            }

            MediaProjectionManager mpManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            mediaProjection = mpManager.getMediaProjection(resultCode, data);

            if (mediaProjection != null) {
                // Android 14+ ke liye Callback register karna mandatory hai
                mediaProjection.registerCallback(new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        super.onStop();
                        stopSelf();
                    }
                }, handler);

                imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2);
                virtualDisplay = mediaProjection.createVirtualDisplay(
                        "ScreenCapture",
                        screenWidth, screenHeight, screenDensity,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        imageReader.getSurface(), null, handler);

                startScanningLoop();
            }
        }
        return START_NOT_STICKY;
    }

    private void startScanningLoop() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isTranslateOn || isSpeechOn) {
                    captureAndProcessBoxArea();
                }
                handler.postDelayed(this, SCAN_INTERVAL_MS);
            }
        }, SCAN_INTERVAL_MS);
    }

    private void captureAndProcessBoxArea() {
        if (imageReader == null) return;
        Image image = null;
        try {
            image = imageReader.acquireLatestImage();
            if (image == null) return;

            Image.Plane[] planes = image.getPlanes();
            ByteBuffer buffer = planes[0].getBuffer();
            int pixelStride = planes[0].getPixelStride();
            int rowStride = planes[0].getRowStride();
            int rowPadding = rowStride - pixelStride * screenWidth;

            Bitmap fullBitmap = Bitmap.createBitmap(
                    screenWidth + rowPadding / pixelStride, screenHeight, Bitmap.Config.ARGB_8888);
            fullBitmap.copyPixelsFromBuffer(buffer);

            int cropX = Math.max(0, Math.min(params.x, fullBitmap.getWidth() - 1));
            int cropY = Math.max(0, Math.min(params.y + 60, fullBitmap.getHeight() - 1));
            int cropW = Math.min(fullBitmap.getWidth() - cropX, params.width);
            int cropH = Math.min(fullBitmap.getHeight() - cropY, Math.max(50, params.height - 60));

            if (cropW > 10 && cropH > 10) {
                Bitmap croppedBitmap = Bitmap.createBitmap(fullBitmap, cropX, cropY, cropW, cropH);
                runOCR(croppedBitmap);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (image != null) {
                image.close();
            }
        }
    }

   private void runOCR(Bitmap bitmap) {
    InputImage inputImage = InputImage.fromBitmap(bitmap, 0);
    recognizer.process(inputImage)
            .addOnSuccessListener(visionText -> {
                String rawText = visionText.getText();
                String cleanText = textProcessor.cleanText(rawText);

                if (cleanText.isEmpty() || cleanText.equals(lastSpokenText)) {
                    return;
                }
                lastSpokenText = cleanText;

                if (isTranslateOn && translator != null) {
                    String protectedText = textProcessor.applyCustomRulesBeforeTranslation(cleanText);
                    translator.translate(protectedText)
                            .addOnSuccessListener(translated -> {
                                String finalOutput = textProcessor.restoreCustomWordsAfterTranslation(translated);
                                speakOut(finalOutput);
                            })
                            .addOnFailureListener(e -> {
                                // अगर ट्रांसलेशन मॉडल अभी तैयार नहीं है तो साफ़ टेक्स्ट बोलें
                                speakOut(cleanText);
                            });
                } else {
                    speakOut(cleanText);
                }
            })
            .addOnFailureListener(e -> e.printStackTrace());
}

    private void speakOut(String textToSpeak) {
        if (isSpeechOn && tts != null && !textToSpeak.isEmpty()) {
            tts.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, null, "GAME_TEXT_ID");
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        try {
            if (overlayBox != null && windowManager != null) windowManager.removeView(overlayBox);
        } catch (Exception ignored) {}
        if (tts != null) tts.shutdown();
        if (virtualDisplay != null) virtualDisplay.release();
        if (mediaProjection != null) mediaProjection.stop();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
