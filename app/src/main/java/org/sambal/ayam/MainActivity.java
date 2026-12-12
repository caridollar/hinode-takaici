package org.sambal.ayam;

// Sesuaikan dengan package name project kamu

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final float PITCH_DEFAULT = 1.0f;
    private static final float PITCH_GAS = 1.5f;

    private MediaPlayer bgmPlayer;
    private SoundPool enginePool;
    private int motorSoundId = 0;
    private int motorStreamId = 0;
    private boolean isMotorLoaded = false;
    private boolean isGasPressed = false;

    private TextView statusText;
    private Button gasButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setupUI();
        setupBackgroundMusic();
        setupEngineSound();
    }

    private void setupUI() {
        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setGravity(Gravity.CENTER);
        rootLayout.setBackgroundColor(Color.parseColor("#12161F"));
        int pad = dpToPx(24);
        rootLayout.setPadding(pad, pad, pad, pad);

        TextView titleText = new TextView(this);
        titleText.setText("CITY MOTOR AUDIO TEST");
        titleText.setTextColor(Color.parseColor("#F8FAFC"));
        titleText.setTextSize(22f);
        titleText.setGravity(Gravity.CENTER);

        statusText = new TextView(this);
        statusText.setText("RPM: IDLE (Pitch 1.0x) | Kota: Aktif");
        statusText.setTextColor(Color.parseColor("#94A3B8"));
        statusText.setTextSize(15f);
        statusText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = dpToPx(12);
        statusParams.bottomMargin = dpToPx(36);
        statusText.setLayoutParams(statusParams);

        gasButton = new Button(this);
        gasButton.setText("TAHAN GAS");
        gasButton.setTextColor(Color.WHITE);
        gasButton.setTextSize(18f);
        gasButton.setAllCaps(false);
        gasButton.setBackground(createButtonDrawable("#EF4444"));

        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                dpToPx(220),
                dpToPx(84)
        );
        gasButton.setLayoutParams(btnParams);

        gasButton.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        isGasPressed = true;
                        setEngineGas(true);
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        isGasPressed = false;
                        setEngineGas(false);
                        v.performClick();
                        return true;
                }
                return false;
            }
        });

        rootLayout.addView(titleText);
        rootLayout.addView(statusText);
        rootLayout.addView(gasButton);

        setContentView(rootLayout);
    }

    private void setupBackgroundMusic() {
        bgmPlayer = MediaPlayer.create(this, R.raw.kota);
        if (bgmPlayer != null) {
            bgmPlayer.setLooping(true);
            bgmPlayer.setVolume(0.55f, 0.55f);
            bgmPlayer.start();
        }
    }

    private void setupEngineSound() {
        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        enginePool = new SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(audioAttributes)
                .build();

        enginePool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool soundPool, int sampleId, int status) {
                if (status == 0 && sampleId == motorSoundId) {
                    isMotorLoaded = true;
                    float initialRate = isGasPressed ? PITCH_GAS : PITCH_DEFAULT;
                    motorStreamId = enginePool.play(
                            motorSoundId,
                            0.9f,
                            0.9f,
                            1,
                            -1, // -1 = loop tanpa henti
                            initialRate
                    );
                }
            }
        });

        motorSoundId = enginePool.load(this, R.raw.motor, 1);
    }

    private void setEngineGas(boolean gasOn) {
        float targetRate = gasOn ? PITCH_GAS : PITCH_DEFAULT;

        if (isMotorLoaded && enginePool != null && motorStreamId != 0) {
            enginePool.setRate(motorStreamId, targetRate);
        }

        if (gasOn) {
            gasButton.setText("NGEGAS! (1.5x)");
            gasButton.setBackground(createButtonDrawable("#F59E0B"));
            statusText.setText("RPM: TINGGI (Pitch 1.5x) | Kota: Aktif");
        } else {
            gasButton.setText("TAHAN GAS");
            gasButton.setBackground(createButtonDrawable("#EF4444"));
            statusText.setText("RPM: IDLE (Pitch 1.0x) | Kota: Aktif");
        }
    }

    private GradientDrawable createButtonDrawable(String hexColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dpToPx(16));
        drawable.setColor(Color.parseColor(hexColor));
        return drawable;
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bgmPlayer != null && !bgmPlayer.isPlaying()) {
            bgmPlayer.start();
        }
        if (isMotorLoaded && enginePool != null && motorStreamId != 0) {
            enginePool.resume(motorStreamId);
            enginePool.setRate(motorStreamId, isGasPressed ? PITCH_GAS : PITCH_DEFAULT);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        isGasPressed = false;
        setEngineGas(false);

        if (bgmPlayer != null && bgmPlayer.isPlaying()) {
            bgmPlayer.pause();
        }
        if (enginePool != null && motorStreamId != 0) {
            enginePool.pause(motorStreamId);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bgmPlayer != null) {
            bgmPlayer.stop();
            bgmPlayer.release();
            bgmPlayer = null;
        }
        if (enginePool != null) {
            enginePool.release();
            enginePool = null;
        }
    }
}
