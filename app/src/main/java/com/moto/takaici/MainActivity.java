package com.moto.takaici;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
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

    private static final float PITCH_IDLE = 1.0f;
    private static final float PITCH_GAS = 1.45f;

    private FrameLayout roadContainer;
    private View playerBike;
    private View obstacleView;
    private TextView hudText;
    private Button leftBtn;
    private Button rightBtn;
    private Button gasBtn;
    private Button restartButton;

    private final Handler gameHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

    private int screenWidth;
    private int screenHeight;
    private float laneWidth;
    private int playerLane = 1; // 0 = kiri, 1 = tengah, 2 = kanan
    private float playerY;

    private int obstacleLane = 0;
    private float obstacleY = -200f;
    private float baseSpeed = 10f;
    private float currentSpeed = 10f;
    private boolean isGasPressed = false;

    private int score = 0;
    private int lives = 3;
    private boolean isGameOver = false;

    // Audio 1: suara motor (loop saat balapan)
    private MediaPlayer motorPlayer;
    private int motorResId = 0;

    // Audio 2 & Audio 3: SFX lewat SoundPool
    private SoundPool soundPool;
    private boolean soundPoolLoaded = false;
    private int sfxGameOver = 0; // Audio 2
    private int sfxTombol = 0;   // Audio 3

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

        // 1. Area jalan
        roadContainer = new FrameLayout(this);
        roadContainer.setBackgroundColor(Color.parseColor("#26292E"));
        roadContainer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        root.addView(roadContainer);

        addLaneDivider(laneWidth);
        addLaneDivider(laneWidth * 2f);

        // 2. Motor pemain
        int bikeWidth = (int) (laneWidth * 0.55f);
        int bikeHeight = dpToPx(90);
        playerY = screenHeight - dpToPx(230);

        playerBike = new View(this);
        playerBike.setBackground(createRoundedRect("#00E5FF", 16f));
        FrameLayout.LayoutParams playerParams = new FrameLayout.LayoutParams(bikeWidth, bikeHeight);
        playerParams.topMargin = Math.round(playerY);
        playerBike.setLayoutParams(playerParams);
        roadContainer.addView(playerBike);

        // 3. Rintangan
        obstacleView = new View(this);
        obstacleView.setBackground(createRoundedRect("#FF5252", 16f));
        FrameLayout.LayoutParams obsParams = new FrameLayout.LayoutParams(bikeWidth, bikeHeight);
        obstacleView.setLayoutParams(obsParams);
        roadContainer.addView(obstacleView);

        // 4. HUD Skor & Nyawa
        hudText = new TextView(this);
        hudText.setTextColor(Color.WHITE);
        hudText.setTextSize(18f);
        hudText.setBackgroundColor(Color.parseColor("#99000000"));
        int pad = dpToPx(12);
        hudText.setPadding(pad, pad, pad, pad);
        FrameLayout.LayoutParams hudParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hudParams.gravity = Gravity.TOP;
        hudText.setLayoutParams(hudParams);
        root.addView(hudText);

        // 5. Tombol kontrol KIRI, GAS (tahan), dan KANAN
        LinearLayout controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.HORIZONTAL);
        controlBar.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams ctrlParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        ctrlParams.gravity = Gravity.BOTTOM;
        ctrlParams.bottomMargin = dpToPx(24);
        controlBar.setLayoutParams(ctrlParams);

        leftBtn = new Button(this);
        leftBtn.setText("KIRI");
        leftBtn.setTextSize(16f);
        leftBtn.setOnClickListener(v -> {
            playButtonSound();
            moveLane(-1);
        });

        gasBtn = new Button(this);
        gasBtn.setText("GAS");
        gasBtn.setTextSize(16f);
        gasBtn.setOnTouchListener((v, event) -> {
            if (isGameOver) return false;
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                isGasPressed = true;
                playButtonSound();
                setMotorPitch(PITCH_GAS);
                return true;
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                isGasPressed = false;
                setMotorPitch(PITCH_IDLE);
                v.performClick();
                return true;
            }
            return false;
        });

        rightBtn = new Button(this);
        rightBtn.setText("KANAN");
        rightBtn.setTextSize(16f);
        rightBtn.setOnClickListener(v -> {
            playButtonSound();
            moveLane(1);
        });

        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        btnParams.setMargins(dpToPx(8), 0, dpToPx(8), 0);
        leftBtn.setLayoutParams(btnParams);
        gasBtn.setLayoutParams(btnParams);
        rightBtn.setLayoutParams(btnParams);

        controlBar.addView(leftBtn);
        controlBar.addView(gasBtn);
        controlBar.addView(rightBtn);
        root.addView(controlBar);

        // 6. Tombol Restart saat Game Over
        restartButton = new Button(this);
        restartButton.setText("MAIN LAGI");
        restartButton.setTextSize(18f);
        restartButton.setVisibility(View.GONE);
        FrameLayout.LayoutParams restartParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        restartParams.gravity = Gravity.CENTER;
        restartButton.setLayoutParams(restartParams);
        restartButton.setOnClickListener(v -> {
            playButtonSound();
            resetGame();
        });
        root.addView(restartButton);

        setContentView(root);
    }

    private void addLaneDivider(float xPos) {
        View line = new View(this);
        line.setBackgroundColor(Color.parseColor("#66FFFFFF"));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dpToPx(4), ViewGroup.LayoutParams.MATCH_PARENT);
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

    private void updateGame() {
        float targetSpeed = isGasPressed ? (baseSpeed * 2.2f) : (baseSpeed * 0.2f);
        currentSpeed += (targetSpeed - currentSpeed) * 0.25f;

        obstacleY += currentSpeed;
        obstacleView.setY(obstacleY);

        float bikeBottom = playerY + playerBike.getLayoutParams().height;
        float obsBottom = obstacleY + obstacleView.getLayoutParams().height;
        boolean verticalOverlap = obsBottom >= playerY && obstacleY <= bikeBottom;

        if (playerLane == obstacleLane && verticalOverlap) {
            lives--;
            spawnObstacle();

            if (lives <= 0) {
                lives = 0;
                triggerGameOver();
                return;
            }
        } else if (obstacleY > screenHeight) {
            score += isGasPressed ? 20 : 10;
            baseSpeed = Math.min(20f, baseSpeed + 0.4f);
            spawnObstacle();
        }

        updateHud();
    }

    private void triggerGameOver() {
        isGameOver = true;
        isGasPressed = false;
        gameHandler.removeCallbacks(gameLoopRunnable);

        stopMotorSound();
        playSfx(sfxGameOver);

        updateHud();
        restartButton.setVisibility(View.VISIBLE);
    }

    private void resetGame() {
        gameHandler.removeCallbacks(gameLoopRunnable);
        score = 0;
        lives = 3;
        baseSpeed = 10f;
        currentSpeed = 2f;
        isGasPressed = false;
        playerLane = 1;
        isGameOver = false;

        restartButton.setVisibility(View.GONE);
        updatePlayerPosition();
        spawnObstacle();
        updateHud();

        startMotorSound();
        setMotorPitch(PITCH_IDLE);

        gameHandler.post(gameLoopRunnable);
    }

    private void updateHud() {
        String mode = isGasPressed ? "GAS!" : "Diam/Pelan";
        String status = isGameOver ? " | GAME OVER!" : " | " + mode;
        hudText.setText("Skor: " + score + "  |  Nyawa: " + lives + status);
    }

    private void initAudio() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        soundPool = new SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build();

        soundPool.setOnLoadCompleteListener((pool, sampleId, status) -> {
            if (status == 0) {
                soundPoolLoaded = true;
            }
        });

        motorResId = getResources().getIdentifier("audio_motor", "raw", getPackageName());
        int gameOverRes = getResources().getIdentifier("audio_gameover", "raw", getPackageName());
        int tombolRes = getResources().getIdentifier("audio_tombol", "raw", getPackageName());

        if (motorResId == 0 || gameOverRes == 0 || tombolRes == 0) {
            Toast.makeText(
                    this,
                    "Cek res/raw: pastikan audio_motor, audio_gameover, audio_tombol ada",
                    Toast.LENGTH_LONG
            ).show();
        }

        if (motorResId != 0) {
            prepareMotorPlayer();
        }
        if (gameOverRes != 0) {
            sfxGameOver = soundPool.load(this, gameOverRes, 1);
        }
        if (tombolRes != 0) {
            sfxTombol = soundPool.load(this, tombolRes, 1);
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
            motorPlayer.setVolume(0.8f, 0.8f);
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

    private void playButtonSound() {
        playSfx(sfxTombol);
    }

    private void playSfx(int soundId) {
        if (soundPool != null && soundPoolLoaded && soundId != 0) {
            soundPool.play(soundId, 1.0f, 1.0f, 1, 0, 1.0f);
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
        gameHandler.removeCallbacks(gameLoopRunnable);
        stopMotorSound();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isGameOver) {
            gameHandler.post(gameLoopRunnable);
            startMotorSound();
            setMotorPitch(PITCH_IDLE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gameHandler.removeCallbacks(gameLoopRunnable);
        if (soundPool != null) {
            soundPool.release();
            soundPool = null;
        }
        if (motorPlayer != null) {
            motorPlayer.release();
            motorPlayer = null;
        }
    }
}