package com.motor;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.SoundPool;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private static final int LANE_COUNT = 3;
    private static final long TICK_MS = 20L;

    private static final float PITCH_DEFAULT = 1.0f;
    private static final float PITCH_GAS_UP = 1.45f;

    private FrameLayout roadContainer;
    private View playerBike;
    private View obstacleView;
    private View stopLineView;
    private TextView hudText;
    private Button leftBtn;
    private Button rightBtn;
    private Button gasBtn;
    private Button brakeBtn;
    private Button restartButton;

    private final Handler gameHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private int screenWidth;
    private int screenHeight;
    private float laneWidth;
    private int playerLane = 1;
    private float playerY;
    private float stopLineY;

    // 0 = hijau, 1 = kuning, 2 = merah
    private int trafficLightState = 0;
    private long lastLightChangeMs = 0L;
    private boolean redLightViolationCharged = false;

    private int obstacleLane = 0;
    private float obstacleY = -220f;
    private float speed = 0f;
    private boolean isGasPressed = false;
    private boolean isBrakePressed = false;

    private int score = 0;
    private int lives = 3;
    private boolean isGameOver = false;

    // audio 2: suara motor (mediaplayer)
    private MediaPlayer motorPlayer;
    private int motorResId = 0;

    // audio 4: background (mediaplayer loop)
    private MediaPlayer bgmPlayer;
    private int bgmResId = 0;

    // audio 1 & audio 3: sfx ngerem & game over
    private SoundPool sfxPool;
    private boolean sfxLoaded = false;
    private int sfxRem = 0;      // audio 1
    private int sfxGameOver = 0; // audio 3

    private final Runnable gameLoopRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isGameOver) {
                updateGame();
                gameHandler.postDelayed(this, TICK_MS);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        DisplayMetrics metrics = getResources().getDisplayMetrics();
        screenWidth = metrics.widthPixels;
        screenHeight = metrics.heightPixels;
        laneWidth = screenWidth / (float) LANE_COUNT;
        stopLineY = screenHeight * 0.52f;

        buildUI();
        initAudio();
        resetGame();
    }

    private void buildUI() {
        FrameLayout root = new FrameLayout(this);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        roadContainer = new FrameLayout(this);
        roadContainer.setBackgroundColor(Color.parseColor("#23272E"));
        roadContainer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.addView(roadContainer);

        addLaneDivider(laneWidth);
        addLaneDivider(laneWidth * 2f);

        stopLineView = new View(this);
        stopLineView.setBackgroundColor(Color.parseColor("#CCFFFFFF"));
        disableAccessibility(stopLineView);
        FrameLayout.LayoutParams stopParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpToPx(6)
        );
        stopParams.topMargin = Math.round(stopLineY);
        stopLineView.setLayoutParams(stopParams);
        roadContainer.addView(stopLineView);

        int bikeWidth = (int) (laneWidth * 0.55f);
        int bikeHeight = dpToPx(92);
        playerY = screenHeight - dpToPx(270);

        playerBike = new View(this);
        playerBike.setBackground(createRoundedRect("#00E5FF", 16f));
        playerBike.setContentDescription("motor kamu");
        FrameLayout.LayoutParams playerParams = new FrameLayout.LayoutParams(bikeWidth, bikeHeight);
        playerParams.topMargin = Math.round(playerY);
        playerBike.setLayoutParams(playerParams);
        roadContainer.addView(playerBike);

        obstacleView = new View(this);
        obstacleView.setBackground(createRoundedRect("#FF5252", 16f));
        obstacleView.setContentDescription("kendaraan di depan");
        FrameLayout.LayoutParams obsParams = new FrameLayout.LayoutParams(bikeWidth, bikeHeight);
        obstacleView.setLayoutParams(obsParams);
        roadContainer.addView(obstacleView);

        hudText = new TextView(this);
        hudText.setTextColor(Color.WHITE);
        hudText.setTextSize(17f);
        hudText.setBackgroundColor(Color.parseColor("#CC000000"));
        int pad = dpToPx(12);
        hudText.setPadding(pad, pad, pad, pad);
        FrameLayout.LayoutParams hudParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hudParams.gravity = Gravity.TOP;
        hudText.setLayoutParams(hudParams);
        root.addView(hudText);

        LinearLayout controlPanel = new LinearLayout(this);
        controlPanel.setOrientation(LinearLayout.VERTICAL);
        controlPanel.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        panelParams.gravity = Gravity.BOTTOM;
        panelParams.bottomMargin = dpToPx(18);
        controlPanel.setLayoutParams(panelParams);

        LinearLayout steerRow = new LinearLayout(this);
        steerRow.setOrientation(LinearLayout.HORIZONTAL);
        steerRow.setGravity(Gravity.CENTER);

        leftBtn = new Button(this);
        leftBtn.setText("kiri");
        leftBtn.setTextSize(16f);
        leftBtn.setMinimumHeight(dpToPx(52));
        leftBtn.setContentDescription("belok ke jalur kiri");
        leftBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                moveLane(-1);
            }
        });

        rightBtn = new Button(this);
        rightBtn.setText("kanan");
        rightBtn.setTextSize(16f);
        rightBtn.setMinimumHeight(dpToPx(52));
        rightBtn.setContentDescription("belok ke jalur kanan");
        rightBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                moveLane(1);
            }
        });

        LinearLayout.LayoutParams steerParams = new LinearLayout.LayoutParams(
                dpToPx(130),
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        steerParams.setMargins(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4));
        leftBtn.setLayoutParams(steerParams);
        rightBtn.setLayoutParams(steerParams);

        steerRow.addView(leftBtn);
        steerRow.addView(rightBtn);

        LinearLayout pedalRow = new LinearLayout(this);
        pedalRow.setOrientation(LinearLayout.HORIZONTAL);
        pedalRow.setGravity(Gravity.CENTER);

        brakeBtn = new Button(this);
        brakeBtn.setText("rem");
        brakeBtn.setTextSize(16f);
        brakeBtn.setMinimumHeight(dpToPx(52));
        brakeBtn.setContentDescription("tekan dan tahan untuk mengerem");
        brakeBtn.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (isGameOver) return false;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    isBrakePressed = true;
                    isGasPressed = false;
                    setMotorPitch(PITCH_DEFAULT);
                    playRemSound();
                    announce("mengerem");
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_UP
                        || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    isBrakePressed = false;
                    v.performClick();
                    return true;
                }
                return false;
            }
        });

        gasBtn = new Button(this);
        gasBtn.setText("gas");
        gasBtn.setTextSize(16f);
        gasBtn.setMinimumHeight(dpToPx(52));
        gasBtn.setContentDescription("tekan dan tahan untuk menambah gas");
        gasBtn.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (isGameOver) return false;
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    isGasPressed = true;
                    isBrakePressed = false;
                    setMotorPitch(PITCH_GAS_UP);
                    announce("gas naik");
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_UP
                        || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    isGasPressed = false;
                    setMotorPitch(PITCH_DEFAULT);
                    v.performClick();
                    return true;
                }
                return false;
            }
        });

        LinearLayout.LayoutParams pedalParams = new LinearLayout.LayoutParams(
                dpToPx(130),
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pedalParams.setMargins(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4));
        brakeBtn.setLayoutParams(pedalParams);
        gasBtn.setLayoutParams(pedalParams);

        pedalRow.addView(brakeBtn);
        pedalRow.addView(gasBtn);

        controlPanel.addView(steerRow);
        controlPanel.addView(pedalRow);
        root.addView(controlPanel);

        restartButton = new Button(this);
        restartButton.setText("main lagi");
        restartButton.setTextSize(18f);
        restartButton.setMinimumHeight(dpToPx(56));
        restartButton.setContentDescription("main lagi setelah game over");
        restartButton.setVisibility(View.GONE);
        FrameLayout.LayoutParams restartParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        restartParams.gravity = Gravity.CENTER;
        restartButton.setLayoutParams(restartParams);
        restartButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetGame();
            }
        });
        root.addView(restartButton);

        setContentView(root);
    }

    private void disableAccessibility(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }

    private void addLaneDivider(float xPos) {
        View line = new View(this);
        line.setBackgroundColor(Color.parseColor("#66FFFFFF"));
        disableAccessibility(line);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dpToPx(4),
                ViewGroup.LayoutParams.MATCH_PARENT
        );
        params.leftMargin = Math.round(xPos) - dpToPx(2);
        line.setLayoutParams(params);
        roadContainer.addView(line);
    }

    private void moveLane(int delta) {
        if (isGameOver) return;
        int nextLane = Math.max(0, Math.min(LANE_COUNT - 1, playerLane + delta));
        if (nextLane != playerLane) {
            playerLane = nextLane;
            updatePlayerPosition();
            announce("jalur " + (playerLane + 1));
        } else {
            announce("sudah di batas jalur");
        }
    }

    private void updatePlayerPosition() {
        int bikeWidth = playerBike.getLayoutParams().width;
        float centerX = (playerLane * laneWidth) + (laneWidth / 2f) - (bikeWidth / 2f);
        playerBike.setX(centerX);
        playerBike.setY(playerY);
    }

    private void spawnObstacle() {
        obstacleLane = random.nextInt(LANE_COUNT);
        int obsWidth = obstacleView.getLayoutParams().width;
        float centerX = (obstacleLane * laneWidth) + (laneWidth / 2f) - (obsWidth / 2f);
        obstacleY = -obstacleView.getLayoutParams().height;
        obstacleView.setX(centerX);
        obstacleView.setY(obstacleY);
    }

    private void updateTrafficLight() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastLightChangeMs;

        int nextState = trafficLightState;
        if (trafficLightState == 0 && elapsed >= 5000L) {
            nextState = 1;
        } else if (trafficLightState == 1 && elapsed >= 2000L) {
            nextState = 2;
        } else if (trafficLightState == 2 && elapsed >= 4500L) {
            nextState = 0;
        }

        if (nextState != trafficLightState) {
            trafficLightState = nextState;
            lastLightChangeMs = now;
            if (trafficLightState == 2) {
                redLightViolationCharged = false;
                stopLineView.setBackgroundColor(Color.parseColor("#FF5252"));
                announce("lampu merah, berhenti di garis marka");
            } else if (trafficLightState == 1) {
                stopLineView.setBackgroundColor(Color.parseColor("#FFD740"));
                announce("lampu kuning");
            } else {
                stopLineView.setBackgroundColor(Color.parseColor("#69F0AE"));
                announce("lampu hijau, jalan");
            }
        }
    }

    private void updateGame() {
        updateTrafficLight();

        if (isBrakePressed) {
            speed = Math.max(0f, speed - 1.4f);
        } else if (isGasPressed) {
            speed = Math.min(24f, speed + 0.8f);
        } else {
            speed = Math.max(0f, speed - 0.35f);
        }

        if (trafficLightState == 2 && speed > 4f && !redLightViolationCharged) {
            float obsCenterY = obstacleY + (obstacleView.getLayoutParams().height / 2f);
            if (obsCenterY >= stopLineY && obsCenterY <= stopLineY + 80f) {
                redLightViolationCharged = true;
                lives--;
                announce("melanggar lampu merah! nyawa tersisa " + lives);
                if (lives <= 0) {
                    lives = 0;
                    triggerGameOver();
                    return;
                }
            }
        }

        obstacleY += speed;
        obstacleView.setY(obstacleY);

        float bikeBottom = playerY + playerBike.getLayoutParams().height;
        float obsBottom = obstacleY + obstacleView.getLayoutParams().height;
        boolean verticalOverlap = obsBottom >= playerY && obstacleY <= bikeBottom;

        if (playerLane == obstacleLane && verticalOverlap) {
            lives--;
            speed = 0f;
            isGasPressed = false;
            setMotorPitch(PITCH_DEFAULT);
            spawnObstacle();

            if (lives <= 0) {
                lives = 0;
                triggerGameOver();
                return;
            } else {
                announce("tertabrak! nyawa tersisa " + lives);
            }
        } else if (obstacleY > screenHeight) {
            if (speed > 0f) {
                score += (trafficLightState == 0) ? 15 : 10;
            }
            spawnObstacle();
        }

        updateHud();
    }

    private void triggerGameOver() {
        isGameOver = true;
        isGasPressed = false;
        isBrakePressed = false;
        speed = 0f;
        gameHandler.removeCallbacks(gameLoopRunnable);

        stopMotorSound();
        stopBackgroundSound();
        playGameOverSound();

        updateHud();
        restartButton.setVisibility(View.VISIBLE);
        announce("game over. skor akhir " + score + ". tekan main lagi untuk mengulang.");
    }

    private void resetGame() {
        gameHandler.removeCallbacks(gameLoopRunnable);
        score = 0;
        lives = 3;
        speed = 0f;
        isGasPressed = false;
        isBrakePressed = false;
        playerLane = 1;
        trafficLightState = 0;
        lastLightChangeMs = System.currentTimeMillis();
        redLightViolationCharged = false;
        isGameOver = false;

        stopLineView.setBackgroundColor(Color.parseColor("#69F0AE"));
        restartButton.setVisibility(View.GONE);
        updatePlayerPosition();
        spawnObstacle();
        updateHud();

        startMotorSound();
        setMotorPitch(PITCH_DEFAULT);
        startBackgroundSound();

        gameHandler.post(gameLoopRunnable);
        announce("simulasi motor dimulai. lampu hijau.");
    }

    private void updateHud() {
        String lightLabel;
        if (trafficLightState == 2) {
            lightLabel = "merah";
        } else if (trafficLightState == 1) {
            lightLabel = "kuning";
        } else {
            lightLabel = "hijau";
        }
        int kmh = Math.round(speed * 3f);
        String status = isGameOver ? " | game over" : "";
        hudText.setText("lampu: " + lightLabel + " | kecepatan: " + kmh + " km/j\nskor: " + score + " | nyawa: " + lives + status);
    }

    @SuppressWarnings("deprecation")
    private void initAudio() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            sfxPool = new SoundPool.Builder()
                    .setMaxStreams(4)
                    .setAudioAttributes(attrs)
                    .build();
        } else {
            sfxPool = new SoundPool(4, AudioManager.STREAM_MUSIC, 0);
        }

        sfxPool.setOnLoadCompleteListener(new SoundPool.OnLoadCompleteListener() {
            @Override
            public void onLoadComplete(SoundPool pool, int sampleId, int status) {
                if (status == 0) {
                    sfxLoaded = true;
                }
            }
        });

        int remRes = getResources().getIdentifier("audio_rem", "raw", getPackageName());
        motorResId = getResources().getIdentifier("audio_motor", "raw", getPackageName());
        int gameOverRes = getResources().getIdentifier("audio_gameover", "raw", getPackageName());
        bgmResId = getResources().getIdentifier("audio_background", "raw", getPackageName());

        if (remRes == 0 || motorResId == 0 || gameOverRes == 0 || bgmResId == 0) {
            Toast.makeText(
                    this,
                    "cek res/raw: audio_rem, audio_motor, audio_gameover, audio_background",
                    Toast.LENGTH_LONG
            ).show();
        }

        if (remRes != 0) {
            sfxRem = sfxPool.load(this, remRes, 1);
        }
        if (gameOverRes != 0) {
            sfxGameOver = sfxPool.load(this, gameOverRes, 1);
        }
        if (motorResId != 0) {
            prepareMotorPlayer();
        }
        if (bgmResId != 0) {
            prepareBackgroundPlayer();
        }
    }

    private void prepareMotorPlayer() {
        if (motorResId == 0) return;
        if (motorPlayer != null) {
            motorPlayer.release();
            motorPlayer = null;
        }
        motorPlayer = MediaPlayer.create(this, motorResId);
        if (motorPlayer != null) {
            motorPlayer.setLooping(true);
            motorPlayer.setVolume(0.85f, 0.85f);
        }
    }

    private void prepareBackgroundPlayer() {
        if (bgmResId == 0) return;
        if (bgmPlayer != null) {
            bgmPlayer.release();
            bgmPlayer = null;
        }
        bgmPlayer = MediaPlayer.create(this, bgmResId);
        if (bgmPlayer != null) {
            bgmPlayer.setLooping(true);
            bgmPlayer.setVolume(0.35f, 0.35f);
        }
    }

    private void setMotorPitch(float pitch) {
        if (motorPlayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                if (!motorPlayer.isPlaying() && !isGameOver) {
                    motorPlayer.start();
                }
                PlaybackParams params = new PlaybackParams();
                params.setPitch(pitch);
                params.setSpeed(1.0f);
                motorPlayer.setPlaybackParams(params);
            } catch (Exception ignored) {
            }
        }
    }

    private void startMotorSound() {
        if (motorResId == 0) return;
        if (motorPlayer == null) {
            prepareMotorPlayer();
        }
        if (motorPlayer != null) {
            try {
                if (!motorPlayer.isPlaying()) {
                    motorPlayer.seekTo(0);
                    motorPlayer.start();
                }
            } catch (Exception e) {
                prepareMotorPlayer();
                if (motorPlayer != null) {
                    motorPlayer.start();
                }
            }
        }
    }

    private void stopMotorSound() {
        if (motorPlayer != null) {
            try {
                if (motorPlayer.isPlaying()) {
                    motorPlayer.pause();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void startBackgroundSound() {
        if (bgmResId == 0) return;
        if (bgmPlayer == null) {
            prepareBackgroundPlayer();
        }
        if (bgmPlayer != null) {
            try {
                if (!bgmPlayer.isPlaying()) {
                    bgmPlayer.seekTo(0);
                    bgmPlayer.start();
                }
            } catch (Exception e) {
                prepareBackgroundPlayer();
                if (bgmPlayer != null) {
                    bgmPlayer.start();
                }
            }
        }
    }

    private void stopBackgroundSound() {
        if (bgmPlayer != null) {
            try {
                if (bgmPlayer.isPlaying()) {
                    bgmPlayer.pause();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void playRemSound() {
        if (sfxPool != null && sfxLoaded && sfxRem != 0) {
            sfxPool.play(sfxRem, 1.0f, 1.0f, 1, 0, 1.0f);
        }
    }

    private void playGameOverSound() {
        if (sfxPool != null && sfxLoaded && sfxGameOver != 0) {
            sfxPool.play(sfxGameOver, 1.0f, 1.0f, 1, 0, 1.0f);
        }
    }

    private void announce(String message) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            roadContainer.announceForAccessibility(message);
        }
    }

    private GradientDrawable createRoundedRect(String hexColor, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Color.parseColor(hexColor));
        drawable.setCornerRadius(dpToPx((int) radiusDp));
        return drawable;
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isGasPressed = false;
        isBrakePressed = false;
        gameHandler.removeCallbacks(gameLoopRunnable);
        stopMotorSound();
        stopBackgroundSound();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isGameOver) {
            gameHandler.post(gameLoopRunnable);
            startMotorSound();
            setMotorPitch(PITCH_DEFAULT);
            startBackgroundSound();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gameHandler.removeCallbacks(gameLoopRunnable);
        if (sfxPool != null) {
            sfxPool.release();
            sfxPool = null;
        }
        if (motorPlayer != null) {
            motorPlayer.release();
            motorPlayer = null;
        }
        if (bgmPlayer != null) {
            bgmPlayer.release();
            bgmPlayer = null;
        }
    }
}
