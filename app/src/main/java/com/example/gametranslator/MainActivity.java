package com.example.gametranslator;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final int OVERLAY_PERMISSION_REQ = 101;
    private static final int SCREEN_CAPTURE_REQ = 102;
    private MediaProjectionManager projectionManager;
    private boolean isSingleAppMode = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(50, 80, 50, 50);

        RadioGroup modeGroup = new RadioGroup(this);
        android.widget.RadioButton rbSingle = new android.widget.RadioButton(this);
        rbSingle.setText("Single App Window");
        rbSingle.setId(1);
        rbSingle.setChecked(true);

        android.widget.RadioButton rbFull = new android.widget.RadioButton(this);
        rbFull.setText("Entire Screen");
        rbFull.setId(2);

        modeGroup.addView(rbSingle);
        modeGroup.addView(rbFull);
        modeGroup.setOnCheckedChangeListener((group, checkedId) -> isSingleAppMode = (checkedId == 1));

        Button btnStart = new Button(this);
        btnStart.setText("Start Floating Translator");
        btnStart.setOnClickListener(v -> checkPermissionsAndStart());

        layout.addView(modeGroup);
        layout.addView(btnStart);
        setContentView(layout);

        projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
    }

    private void checkPermissionsAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, OVERLAY_PERMISSION_REQ);
        } else {
            startActivityForResult(projectionManager.createScreenCaptureIntent(), SCREEN_CAPTURE_REQ);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OVERLAY_PERMISSION_REQ) {
            if (Settings.canDrawOverlays(this)) {
                checkPermissionsAndStart();
            } else {
                Toast.makeText(this, "Overlay permission is required", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == SCREEN_CAPTURE_REQ && resultCode == Activity.RESULT_OK) {
            Intent serviceIntent = new Intent(this, OverlayService.class);
            serviceIntent.putExtra("RESULT_CODE", resultCode);
            serviceIntent.putExtra("DATA", data);
            startForegroundService(serviceIntent);
            moveTaskToBack(true);
        }
    }
}
