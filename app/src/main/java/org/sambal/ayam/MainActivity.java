package org.sambal.ayam;

// Sesuaikan dengan package name project kamu

import android.animation.ValueAnimator;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private static final float PITCH_DEFAULT = 1.0f;
    private static final float PITCH_GAS = 1.5f;
    private static final float ENGINE_TARGET_VOLUME = 0.9f;
    private static final float SIREN_TARGET_VOLUME = 0.85f;
    private static final float BRAKE_SCREECH_MIN_SPEED_MPS = 8f;
    private static final long BRAKE_SCREECH_COOLDOWN_MS = 950L;

    // Overlap masuknya suara motor utama sebelum nyala.wav selesai
    private static final long STARTER_OVERLAP_LEAD_MS = 160L;
    private static final long ENGINE_FADE_IN_MS = 180L;

    // Transisi pitch mesin motor bertahap saat gas ditekan/dilepas
    private static final float PITCH_RISE_PER_SEC = 0.556f;
    private static final float PITCH_FALL_PER_SEC = 0.435f;

    // Jarak lampu merah & pengumuman narator 100m
    private static final float LIGHT_INTERVAL_METERS = 350f;
    private static final float ANNOUNCE_DISTANCE_METERS = 100f;

    // Pengendara motor lain di depan (peringatan 100m, maksimal 3x nabrak -> game over)
    private static final float RIDER_INTERVAL_METERS = 260f;
    private static final float RIDER_ANNOUNCE_DISTANCE_METERS = 100f;
    private static final float RIDER_ACTION_WINDOW_METERS = 35f;
    private static final float SAFE_PASS_MAX_SPEED_MPS = 6f;
    private static final int MAX_CRASHES = 3;

    // Jarak titik gang & warung makan
    private static final float ALLEY_INTERVAL_METERS = 220f;
    private static final float ALLEY_ANNOUNCE_DISTANCE_METERS = 55f;
    private static final float ALLEY_TURN_WINDOW_METERS = 25f;

    private static final float WARUNG_INTERVAL_METERS = 140f;
    private static final float WARUNG_ANNOUNCE_DISTANCE_METERS = 35f;

    // Durasi tiap lampu: 10 detik (total siklus 30 detik)
    private static final long LIGHT_PHASE_DURATION_MS = 10_000L;
    private static final long FULL_CYCLE_DURATION_MS = LIGHT_PHASE_DURATION_MS * 3L;

    // Waktu kejaran polisi: 50 detik
    private static final long POLICE_ESCAPE_LIMIT_MS = 50_000L;

    private static final String[] ALLEY_NAMES = {
            "Gang Melati",
            "Gang Kenanga",
            "Gang Mawar",
            "Gang Anggrek",
            "Gang Dahlia",
            "Gang Cempaka",
            "Gang Teratai",
            "Gang Flamboyan",
            "Gang Kamboja",
            "Gang Wijaya Kusuma",
            "Gang Bougenville",
            "Gang Seruni",
            "Gang Sakura",
            "Gang Edelweis",
            "Gang Asoka",
            "Gang Lavender",
            "Gang Kemuning",
            "Gang Nusa Indah",
            "Gang Alamanda",
            "Gang Tanjung"
    };

    private static final String[] WARUNG_NAMES = {
            "Warung Makan Bunda Sari",
            "Warung Makan Dapur Nusantara",
            "Warung Makan Mampir Rasa",
            "Warung Makan Kencana Jaya",
            "Warung Makan Pagi Ceria",
            "Warung Makan Bu Tini",
            "Warung Makan Sambal Legit",
            "Warung Makan Simpang Raya",
            "Warung Makan Rumah Kita",
            "Warung Makan Surya Pagi",
            "Warung Makan Nikmat Abadi",
            "Warung Makan Ombak Laut",
            "Warung Makan Taman Indah",
            "Warung Makan Bang Kumis",
            "Warung Makan Selera Bunda",
            "Warung Makan Tanjung Mas",
            "Warung Makan Mba Ratna",
            "Warung Makan Harmoni Rasa",
            "Warung Makan Senja Ceria",
            "Warung Makan Berkah Melimpah"
    };

    private enum MotorSlot {
        MOTOR_1("Motor 1"),
        MOTOR_2("Motor 2");

        final String label;

        MotorSlot(String label) {
            this.label = label;
        }
    }

    private enum LightState {
        GREEN("hijau", "HIJAU", "#22C55E"),
        YELLOW("kuning", "KUNING", "#EAB308"),
        RED("merah", "MERAH", "#EF4444");

        final String spokenWord;
        final String displayLabel;
        final String hexColor;

        LightState(String spokenWord, String displayLabel, String hexColor) {
            this.spokenWord = spokenWord;
            this.displayLabel = displayLabel;
            this.hexColor = hexColor;
        }
    }

    private enum SideDirection {
        LEFT("kiri", "KIRI"),
        RIGHT("kanan", "KANAN");

        final String spokenWord;
        final String displayLabel;

        SideDirection(String spokenWord, String displayLabel) {
            this.spokenWord = spokenWord;
            this.displayLabel = displayLabel;
        }
    }

    private final Random random = new Random();

    private MediaPlayer bgmPlayer;
    private AudioTrack starterTrack;
    private AudioTrack engineTrack1;
    private AudioTrack engineTrack2;
    private AudioTrack sirenTrack;
    private AudioTrack gameOverTrack;
    private AudioTrack policeEngineSynthTrack;
    private volatile boolean isPoliceSynthRunning = false;
    private Thread policeSynthThread;
    private long lastBrakeScreechMs = 0L;

    private TextToSpeech tts;
    private boolean isTtsReady = false;

    private final Handler gameHandler = new Handler(Looper.getMainLooper());
    private ValueAnimator engineFadeAnimator;
    private long lastTickMs = 0L;

    // Status 2 motor dari file audio kamu
    private MotorSlot activeMotorSlot = MotorSlot.MOTOR_1;
    private boolean isEngine1Ready = false;
    private boolean isEngine2Ready = false;
    private float currentPitch = PITCH_DEFAULT;

    // Status audio starter, mesin, sirine & game over
    private boolean isStarterReady = false;
    private long starterDurationMs = 500L;
    private boolean isStartingEngine = false;
    private boolean isEngineStarted = false;
    private boolean isSirenReady = false;
    private boolean isGameOverAudioReady = false;
    private boolean isGasPressed = false;
    private boolean isBrakePressed = false;

    // Status game & lampu merah
    private float distanceMeters = 0f;
    private float speedMps = 0f;
    private float nextLightDistance = LIGHT_INTERVAL_METERS;
    private boolean announcedCurrentLight = false;
    private LightState currentLightState = LightState.GREEN;
    private long lightCycleStartMs = 0L;
    private int score = 0;
    private int violations = 0;

    // Status pengendara motor lain & batas 3x nabrak
    private float nextRiderDistance = RIDER_INTERVAL_METERS;
    private SideDirection overtakeSide = SideDirection.RIGHT;
    private boolean announcedCurrentRider = false;
    private boolean turnedToOvertake = false;
    private int crashCount = 0;
    private boolean isGameOverByCrash = false;

    // Status 20 gang (arah kiri/kanan acak)
    private float nextAlleyDistance = ALLEY_INTERVAL_METERS;
    private String currentAlleyName = ALLEY_NAMES[0];
    private SideDirection currentAlleySide = SideDirection.RIGHT;
    private boolean announcedCurrentAlley = false;
    private boolean turnedIntoCurrentAlley = false;

    // Status 20 warung makan (hiasan narator saja)
    private float nextWarungDistance = WARUNG_INTERVAL_METERS;
    private String currentWarungName = WARUNG_NAMES[0];
    private boolean announcedCurrentWarung = false;

    // Status kejaran polisi
    private boolean isBeingChased = false;
    private boolean isCaught = false;
    private long chaseStartMs = 0L;

    private TextView lightBanner;
    private TextView policeBanner;
    private TextView infoBanner;
    private TextView telemetryText;
    private TextView statusText;
    private Button switchMotorButton;
    private Button starterButton;
    private Button gasButton;
    private Button brakeButton;
    private Button turnLeftButton;
    private Button turnRightButton;
    private LinearLayout endGameRow;
    private Button restartButton;
    private Button exitGameButton;

    private final Runnable startEngineOverlapRunnable = new Runnable() {
        @Override
        public void run() {
            if (isEnded() || !isStartingEngine) return;

            isStartingEngine = false;
            isEngineStarted = true;
            currentPitch = isGasPressed ? PITCH_GAS : PITCH_DEFAULT;

            starterButton.setEnabled(true);
            starterButton.setText("MATIKAN MESIN");
            starterButton.setBackground(createRoundedDrawable("#475569", 14));

            AudioTrack targetTrack = getActiveEngineTrack();
            if (isActiveEngineReady() && targetTrack != null) {
                applyPitchToTrack(targetTrack, currentPitch);
                setTrackVolume(targetTrack, 0f);
                if (targetTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                    targetTrack.play();
                }
                fadeEngineVolumeTo(ENGINE_TARGET_VOLUME, ENGINE_FADE_IN_MS);
            }
        }
    };

    private final Runnable gameLoopRunnable = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            if (lastTickMs == 0L) {
                lastTickMs = now;
            }
            float dt = (now - lastTickMs) / 1000f;
            lastTickMs = now;

            if (dt > 0f && dt <= 0.5f) {
                updateTrafficLightCycle(now);
                updatePoliceChase(now);
                updateMovement(dt);
                updateEnginePitchGradual(dt);
                if (!isEnded() && isEngineStarted) {
                    checkNarratorAndRoadEvents();
                }
                updateUI(now);
            }

            gameHandler.postDelayed(this, 20L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        lightCycleStartMs = System.currentTimeMillis();
        randomizeNextRider();
        randomizeNextAlley();
        randomizeNextWarung();

        setupUI();
        setupNarratorTts();
        setupBackgroundMusic();
        prepareAudioTracksInBackground();
    }

    private AudioTrack getActiveEngineTrack() {
        return (activeMotorSlot == MotorSlot.MOTOR_1) ? engineTrack1 : engineTrack2;
    }

    private boolean isActiveEngineReady() {
        return (activeMotorSlot == MotorSlot.MOTOR_1) ? isEngine1Ready : isEngine2Ready;
    }

    private void pauseAllEngineTracks() {
        if (isEngine1Ready && engineTrack1 != null && engineTrack1.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            setTrackVolume(engineTrack1, 0f);
            engineTrack1.pause();
        }
        if (isEngine2Ready && engineTrack2 != null && engineTrack2.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            setTrackVolume(engineTrack2, 0f);
            engineTrack2.pause();
        }
    }

    private boolean isEnded() {
        return isCaught || isGameOverByCrash;
    }

    private void randomizeNextRider() {
        overtakeSide = random.nextBoolean() ? SideDirection.RIGHT : SideDirection.LEFT;
        announcedCurrentRider = false;
        turnedToOvertake = false;
    }

    private void randomizeNextAlley() {
        currentAlleyName = ALLEY_NAMES[random.nextInt(ALLEY_NAMES.length)];
        currentAlleySide = random.nextBoolean() ? SideDirection.LEFT : SideDirection.RIGHT;
        announcedCurrentAlley = false;
        turnedIntoCurrentAlley = false;
    }

    private void randomizeNextWarung() {
        currentWarungName = WARUNG_NAMES[random.nextInt(WARUNG_NAMES.length)];
        announcedCurrentWarung = false;
    }

    private void setupUI() {
        LinearLayout rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setGravity(Gravity.CENTER);
        rootLayout.setBackgroundColor(Color.parseColor("#12161F"));
        int pad = dpToPx(18);
        rootLayout.setPadding(pad, pad, pad, pad);

        TextView titleText = new TextView(this);
        titleText.setText("CITY MOTOR AUDIO GAME");
        titleText.setTextColor(Color.parseColor("#F8FAFC"));
        titleText.setTextSize(20f);
        titleText.setGravity(Gravity.CENTER);

        lightBanner = new TextView(this);
        lightBanner.setText("LAMPU: HIJAU (10s)");
        lightBanner.setTextColor(Color.WHITE);
        lightBanner.setTextSize(15f);
        lightBanner.setGravity(Gravity.CENTER);
        lightBanner.setBackground(createRoundedDrawable(currentLightState.hexColor, 12));
        int bannerPad = dpToPx(8);
        lightBanner.setPadding(bannerPad, bannerPad, bannerPad, bannerPad);
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bannerParams.topMargin = dpToPx(8);
        bannerParams.bottomMargin = dpToPx(5);
        lightBanner.setLayoutParams(bannerParams);

        policeBanner = new TextView(this);
        policeBanner.setText("POLISI: AMAN | NABRAK: 0/3");
        policeBanner.setTextColor(Color.parseColor("#CBD5E1"));
        policeBanner.setTextSize(13f);
        policeBanner.setGravity(Gravity.CENTER);
        policeBanner.setBackground(createRoundedDrawable("#1E293B", 12));
        policeBanner.setPadding(bannerPad, bannerPad, bannerPad, bannerPad);
        LinearLayout.LayoutParams policeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        policeParams.bottomMargin = dpToPx(5);
        policeBanner.setLayoutParams(policeParams);

        infoBanner = new TextView(this);
        infoBanner.setText("Gang: " + currentAlleyName + " (" + currentAlleySide.displayLabel + ")");
        infoBanner.setTextColor(Color.parseColor("#BAE6FD"));
        infoBanner.setTextSize(12.5f);
        infoBanner.setGravity(Gravity.CENTER);
        infoBanner.setBackground(createRoundedDrawable("#0F172A", 12));
        infoBanner.setPadding(bannerPad, bannerPad, bannerPad, bannerPad);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        infoParams.bottomMargin = dpToPx(6);
        infoBanner.setLayoutParams(infoParams);

        telemetryText = new TextView(this);
        telemetryText.setText("Lampu: 350m | Kec: 0 km/j | Poin: 0");
        telemetryText.setTextColor(Color.parseColor("#E2E8F0"));
        telemetryText.setTextSize(13f);
        telemetryText.setGravity(Gravity.CENTER);

        statusText = new TextView(this);
        statusText.setText(activeMotorSlot.label + " | Mesin: MATI");
        statusText.setTextColor(Color.parseColor("#94A3B8"));
        statusText.setTextSize(13f);
        statusText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = dpToPx(3);
        statusParams.bottomMargin = dpToPx(10);
        statusText.setLayoutParams(statusParams);

        LinearLayout topActionRow = new LinearLayout(this);
        topActionRow.setOrientation(LinearLayout.HORIZONTAL);
        topActionRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams topRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        topRowParams.bottomMargin = dpToPx(8);
        topActionRow.setLayoutParams(topRowParams);

        switchMotorButton = new Button(this);
        switchMotorButton.setText("GANTI MOTOR");
        switchMotorButton.setTextColor(Color.WHITE);
        switchMotorButton.setTextSize(14f);
        switchMotorButton.setAllCaps(false);
        switchMotorButton.setBackground(createRoundedDrawable("#7C3AED", 14));
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(
                dpToPx(125),
                dpToPx(54)
        );
        switchParams.rightMargin = dpToPx(8);
        switchMotorButton.setLayoutParams(switchParams);
        switchMotorButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchMotorImmediately();
            }
        });

        starterButton = new Button(this);
        starterButton.setText("STARTER MESIN");
        starterButton.setTextColor(Color.WHITE);
        starterButton.setTextSize(14f);
        starterButton.setAllCaps(false);
        starterButton.setBackground(createRoundedDrawable("#16A34A", 14));
        LinearLayout.LayoutParams starterParams = new LinearLayout.LayoutParams(
                dpToPx(135),
                dpToPx(54)
        );
        starterButton.setLayoutParams(starterParams);
        starterButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isEnded() || isStartingEngine) return;
                if (!isEngineStarted) {
                    beginStarterTransition();
                } else {
                    stopEngine();
                }
            }
        });

        topActionRow.addView(switchMotorButton);
        topActionRow.addView(starterButton);

        gasButton = new Button(this);
        gasButton.setText("TAHAN GAS");
        gasButton.setTextColor(Color.WHITE);
        gasButton.setTextSize(17f);
        gasButton.setAllCaps(false);
        gasButton.setBackground(createRoundedDrawable("#EF4444", 14));
        LinearLayout.LayoutParams gasParams = new LinearLayout.LayoutParams(
                dpToPx(240),
                dpToPx(66)
        );
        gasParams.bottomMargin = dpToPx(8);
        gasButton.setLayoutParams(gasParams);

        gasButton.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (isEnded()) return false;
                if (!isEngineStarted) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        speakNarration("Tekan tombol starter dulu untuk menyalakan mesin.");
                    }
                    return false;
                }
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        setGasState(true);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        setGasState(false);
                        v.performClick();
                        return true;
                }
                return false;
            }
        });

        brakeButton = new Button(this);
        brakeButton.setText("TAHAN REM");
        brakeButton.setTextColor(Color.WHITE);
        brakeButton.setTextSize(15f);
        brakeButton.setAllCaps(false);
        brakeButton.setBackground(createRoundedDrawable("#334155", 14));
        LinearLayout.LayoutParams brakeParams = new LinearLayout.LayoutParams(
                dpToPx(240),
                dpToPx(52)
        );
        brakeParams.bottomMargin = dpToPx(8);
        brakeButton.setLayoutParams(brakeParams);

        brakeButton.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (isEnded()) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        isBrakePressed = true;
                        brakeButton.setBackground(createRoundedDrawable("#DC2626", 14));
                        triggerBrakeScreechIfMovingFast();
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        isBrakePressed = false;
                        brakeButton.setBackground(createRoundedDrawable("#334155", 14));
                        v.performClick();
                        return true;
                }
                return false;
            }
        });

        LinearLayout steerRow = new LinearLayout(this);
        steerRow.setOrientation(LinearLayout.HORIZONTAL);
        steerRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams steerRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        steerRowParams.bottomMargin = dpToPx(10);
        steerRow.setLayoutParams(steerRowParams);

        turnLeftButton = new Button(this);
        turnLeftButton.setText("BELOK KIRI");
        turnLeftButton.setTextColor(Color.WHITE);
        turnLeftButton.setTextSize(14f);
        turnLeftButton.setAllCaps(false);
        turnLeftButton.setBackground(createRoundedDrawable("#1D4ED8", 14));
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(
                dpToPx(115),
                dpToPx(50)
        );
        leftParams.rightMargin = dpToPx(10);
        turnLeftButton.setLayoutParams(leftParams);
        turnLeftButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleTurn(SideDirection.LEFT);
            }
        });

        turnRightButton = new Button(this);
        turnRightButton.setText("BELOK KANAN");
        turnRightButton.setTextColor(Color.WHITE);
        turnRightButton.setTextSize(14f);
        turnRightButton.setAllCaps(false);
        turnRightButton.setBackground(createRoundedDrawable("#1D4ED8", 14));
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(
                dpToPx(115),
                dpToPx(50)
        );
        turnRightButton.setLayoutParams(rightParams);
        turnRightButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleTurn(SideDirection.RIGHT);
            }
        });

        steerRow.addView(turnLeftButton);
        steerRow.addView(turnRightButton);

        endGameRow = new LinearLayout(this);
        endGameRow.setOrientation(LinearLayout.HORIZONTAL);
        endGameRow.setGravity(Gravity.CENTER);
        endGameRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams endRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        endGameRow.setLayoutParams(endRowParams);

        restartButton = new Button(this);
        restartButton.setText("MAIN LAGI");
        restartButton.setTextColor(Color.WHITE);
        restartButton.setTextSize(14f);
        restartButton.setAllCaps(false);
        restartButton.setBackground(createRoundedDrawable("#2563EB", 14));
        LinearLayout.LayoutParams restartParams = new LinearLayout.LayoutParams(
                dpToPx(125),
                dpToPx(50)
        );
        restartParams.rightMargin = dpToPx(10);
        restartButton.setLayoutParams(restartParams);
        restartButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetGame();
            }
        });

        exitGameButton = new Button(this);
        exitGameButton.setText("KELUAR GAME");
        exitGameButton.setTextColor(Color.WHITE);
        exitGameButton.setTextSize(14f);
        exitGameButton.setAllCaps(false);
        exitGameButton.setBackground(createRoundedDrawable("#991B1B", 14));
        LinearLayout.LayoutParams exitParams = new LinearLayout.LayoutParams(
                dpToPx(125),
                dpToPx(50)
        );
        exitGameButton.setLayoutParams(exitParams);
        exitGameButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitApplication();
            }
        });

        endGameRow.addView(restartButton);
        endGameRow.addView(exitGameButton);

        rootLayout.addView(titleText);
        rootLayout.addView(lightBanner);
        rootLayout.addView(policeBanner);
        rootLayout.addView(infoBanner);
        rootLayout.addView(telemetryText);
        rootLayout.addView(statusText);
        rootLayout.addView(topActionRow);
        rootLayout.addView(gasButton);
        rootLayout.addView(brakeButton);
        rootLayout.addView(steerRow);
        rootLayout.addView(endGameRow);

        setContentView(rootLayout);
    }

    private void exitApplication() {
        stopPolicePursuitAudio();
        if (tts != null) {
            tts.stop();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            finishAffinity();
        } else {
            finish();
        }
    }

    private void switchMotorImmediately() {
        if (isEnded()) return;

        AudioTrack oldTrack = getActiveEngineTrack();
        activeMotorSlot = (activeMotorSlot == MotorSlot.MOTOR_1) ? MotorSlot.MOTOR_2 : MotorSlot.MOTOR_1;
        AudioTrack newTrack = getActiveEngineTrack();

        if (oldTrack != null && oldTrack != newTrack) {
            setTrackVolume(oldTrack, 0f);
            if (oldTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                oldTrack.pause();
            }
        }

        if (isEngineStarted && isActiveEngineReady() && newTrack != null) {
            applyPitchToTrack(newTrack, currentPitch);
            setTrackVolume(newTrack, ENGINE_TARGET_VOLUME);
            if (newTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                newTrack.play();
            }
        }

        speakNarration("Ganti ke " + activeMotorSlot.label);
    }

    private void triggerBrakeScreechIfMovingFast() {
        if (!isEngineStarted || isEnded() || speedMps < BRAKE_SCREECH_MIN_SPEED_MPS) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBrakeScreechMs < BRAKE_SCREECH_COOLDOWN_MS) {
            return;
        }
        lastBrakeScreechMs = now;
        final float speedRatio = Math.min(1f, speedMps / 28f);
        playBrakeScreechSynth(speedRatio);
    }

    private void playBrakeScreechSynth(final float speedRatio) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int sampleRate = 22050;
                final int durationSamples = (int) (sampleRate * 0.34);
                final int bufferBytes = durationSamples * 2;

                AudioTrack screechTrack = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build())
                        .setBufferSizeInBytes(bufferBytes)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();

                short[] samples = new short[durationSamples];
                double phaseA = 0.0;
                double phaseB = 0.0;
                double vibratoPhase = 0.0;
                float prevNoise = 0f;

                double baseFreq = 1180.0 + (260.0 * speedRatio);
                double harmonicFreq = 1695.0 + (340.0 * speedRatio);
                double gainScale = 0.55 + (0.45 * speedRatio);

                for (int i = 0; i < durationSamples; i++) {
                    double t = (double) i / durationSamples;
                    double attack = Math.min(1.0, t / 0.06);
                    double release = Math.pow(Math.max(0.0, 1.0 - t), 1.45);
                    double env = attack * release;

                    double vib = Math.sin(vibratoPhase) * 38.0;
                    double pitchDrop = 1.0 - (0.24 * t);
                    double f1 = (baseFreq + vib) * pitchDrop;
                    double f2 = (harmonicFreq - vib * 0.7) * pitchDrop;

                    double tone1 = Math.sin(phaseA);
                    double tone2 = Math.sin(phaseB) * 0.65;

                    double white = (random.nextDouble() * 2.0 - 1.0);
                    double bandNoise = (white - 0.62 * prevNoise);
                    prevNoise = (float) white;

                    double mixed = ((tone1 + tone2) * 0.55 + bandNoise * 0.9) * env * gainScale;
                    double shaped = Math.tanh(mixed * 1.9);
                    samples[i] = (short) (shaped * 11500.0);

                    phaseA += (2.0 * Math.PI * f1) / sampleRate;
                    phaseB += (2.0 * Math.PI * f2) / sampleRate;
                    vibratoPhase += (2.0 * Math.PI * 24.0) / sampleRate;

                    if (phaseA > 2.0 * Math.PI * 1000.0) phaseA %= (2.0 * Math.PI);
                    if (phaseB > 2.0 * Math.PI * 1000.0) phaseB %= (2.0 * Math.PI);
                    if (vibratoPhase > 2.0 * Math.PI * 1000.0) vibratoPhase %= (2.0 * Math.PI);
                }

                screechTrack.write(samples, 0, durationSamples);
                screechTrack.play();

                try {
                    Thread.sleep(370L);
                } catch (InterruptedException ignored) {
                }

                try {
                    screechTrack.stop();
                } catch (IllegalStateException ignored) {
                }
                screechTrack.release();
            }
        }).start();
    }

    private void playCrashSynth() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final int sampleRate = 22050;
                final int durationSamples = (int) (sampleRate * 0.52);
                final int bufferBytes = durationSamples * 2;

                AudioTrack crashTrack = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build())
                        .setBufferSizeInBytes(bufferBytes)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();

                short[] samples = new short[durationSamples];
                double subPhase = 0.0;
                double metalPhaseA = 0.0;
                double metalPhaseB = 0.0;
                double scrapeLfoPhase = 0.0;
                float lastNoise = 0f;

                for (int i = 0; i < durationSamples; i++) {
                    double t = (double) i / durationSamples;

                    double subEnv = Math.pow(Math.max(0.0, 1.0 - t * 1.45), 2.4);
                    double subFreq = 165.0 * Math.pow(0.16, Math.min(1.0, t * 1.6)) + 26.0;
                    double subWave = Math.sin(subPhase) * subEnv;

                    double metalEnv = Math.pow(Math.max(0.0, 1.0 - t * 1.05), 1.35);
                    double freqA = 320.0 * (1.0 - 0.62 * t) + 45.0;
                    double freqB = 517.0 * (1.0 - 0.68 * t) + 72.0;
                    double rawMetal = Math.sin(metalPhaseA) * Math.cos(metalPhaseB);
                    double foldedMetal = Math.sin(rawMetal * 4.5) * metalEnv;

                    double white = (random.nextDouble() * 2.0 - 1.0);
                    double harshNoise = (white - 0.45 * lastNoise);
                    lastNoise = (float) white;

                    double scrapePulse = 0.55 + 0.45 * Math.sin(scrapeLfoPhase);
                    double noiseEnv = Math.pow(1.0 - t, 1.2) * scrapePulse;
                    double debrisWave = (harshNoise * 0.85 + white * 0.45) * noiseEnv;

                    double mix = (subWave * 1.35) + (foldedMetal * 1.15) + (debrisWave * 1.10);
                    double crushed = Math.tanh(mix * 3.2);

                    double tailFade = (t > 0.96) ? ((1.0 - t) / 0.04) : 1.0;
                    samples[i] = (short) (crushed * tailFade * 22000.0);

                    subPhase += (2.0 * Math.PI * subFreq) / sampleRate;
                    metalPhaseA += (2.0 * Math.PI * freqA) / sampleRate;
                    metalPhaseB += (2.0 * Math.PI * freqB) / sampleRate;
                    scrapeLfoPhase += (2.0 * Math.PI * 28.0) / sampleRate;

                    if (subPhase > 2.0 * Math.PI * 1000.0) subPhase %= (2.0 * Math.PI);
                    if (metalPhaseA > 2.0 * Math.PI * 1000.0) metalPhaseA %= (2.0 * Math.PI);
                    if (metalPhaseB > 2.0 * Math.PI * 1000.0) metalPhaseB %= (2.0 * Math.PI);
                    if (scrapeLfoPhase > 2.0 * Math.PI * 1000.0) scrapeLfoPhase %= (2.0 * Math.PI);
                }

                crashTrack.write(samples, 0, durationSamples);
                crashTrack.play();

                try {
                    Thread.sleep(560L);
                } catch (InterruptedException ignored) {
                }

                try {
                    crashTrack.stop();
                } catch (IllegalStateException ignored) {
                }
                crashTrack.release();
            }
        }).start();
    }

    private void playGameOverSound() {
        if (isGameOverAudioReady && gameOverTrack != null) {
            if (gameOverTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                gameOverTrack.stop();
            }
            gameOverTrack.reloadStaticData();
            setTrackVolume(gameOverTrack, 0.95f);
            gameOverTrack.play();
        }
    }

    private void handleTurn(SideDirection chosenSide) {
        if (isEnded()) return;
        if (!isEngineStarted) {
            speakNarration("Nyalakan mesin dulu sebelum berbelok.");
            return;
        }

        float distToRider = Math.abs(nextRiderDistance - distanceMeters);
        float distToAlley = Math.abs(nextAlleyDistance - distanceMeters);

        if (distToRider <= RIDER_ACTION_WINDOW_METERS && !turnedToOvertake) {
            if (chosenSide == overtakeSide) {
                turnedToOvertake = true;
                score += 60;
                speakNarration("Menyalip ke " + chosenSide.spokenWord);
                return;
            }
        }

        if (distToAlley <= ALLEY_TURN_WINDOW_METERS && !turnedIntoCurrentAlley) {
            if (chosenSide == currentAlleySide) {
                turnedIntoCurrentAlley = true;
                score += 75;
                speakNarration("Berhasil belok " + chosenSide.spokenWord + " menuju " + currentAlleyName);
                return;
            } else {
                speakNarration("Arah belok salah, " + currentAlleyName + " ada di " + currentAlleySide.spokenWord);
                return;
            }
        }

        speakNarration("Belok " + chosenSide.spokenWord);
    }

    private void beginStarterTransition() {
        isStartingEngine = true;
        starterButton.setEnabled(false);
        starterButton.setText("STARTER...");
        starterButton.setBackground(createRoundedDrawable("#D97706", 14));

        long overlapDelayMs;
        if (isStarterReady && starterTrack != null) {
            if (starterTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                starterTrack.stop();
            }
            starterTrack.reloadStaticData();
            setTrackVolume(starterTrack, 0.95f);
            starterTrack.play();
            overlapDelayMs = Math.max(80L, starterDurationMs - STARTER_OVERLAP_LEAD_MS);
        } else {
            overlapDelayMs = 250L;
        }

        gameHandler.removeCallbacks(startEngineOverlapRunnable);
        gameHandler.postDelayed(startEngineOverlapRunnable, overlapDelayMs);
    }

    private void stopEngine() {
        isStartingEngine = false;
        isEngineStarted = false;
        gameHandler.removeCallbacks(startEngineOverlapRunnable);
        if (engineFadeAnimator != null && engineFadeAnimator.isRunning()) {
            engineFadeAnimator.cancel();
        }
        setGasState(false);
        currentPitch = PITCH_DEFAULT;
        starterButton.setEnabled(true);
        starterButton.setText("STARTER MESIN");
        starterButton.setBackground(createRoundedDrawable("#16A34A", 14));

        if (isStarterReady && starterTrack != null && starterTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            starterTrack.pause();
        }
        pauseAllEngineTracks();
    }

    private void fadeEngineVolumeTo(final float targetVol, long durationMs) {
        if (engineFadeAnimator != null && engineFadeAnimator.isRunning()) {
            engineFadeAnimator.cancel();
        }
        engineFadeAnimator = ValueAnimator.ofFloat(0f, targetVol);
        engineFadeAnimator.setDuration(durationMs);
        engineFadeAnimator.setInterpolator(new LinearInterpolator());
        engineFadeAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float vol = (float) animation.getAnimatedValue();
                AudioTrack targetTrack = getActiveEngineTrack();
                if (isActiveEngineReady() && targetTrack != null && isEngineStarted && !isEnded()) {
                    setTrackVolume(targetTrack, vol);
                }
            }
        });
        engineFadeAnimator.start();
    }

    private void setTrackVolume(AudioTrack track, float volume) {
        if (track == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            track.setVolume(volume);
        } else {
            track.setStereoVolume(volume, volume);
        }
    }

    private void triggerPoliceChase(long nowMs) {
        if (!isBeingChased) {
            isBeingChased = true;
            chaseStartMs = nowMs;
            startPolicePursuitAudio();
        }
        speakNarration("Peringatan, kamu dikejar polisi karena melanggar lalu lintas, berhenti sekarang.");
    }

    private void startPolicePursuitAudio() {
        if (isSirenReady && sirenTrack != null) {
            setTrackVolume(sirenTrack, SIREN_TARGET_VOLUME);
            if (sirenTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                sirenTrack.play();
            }
        }
        startPoliceEngineSynthesizer();
    }

    private void stopPolicePursuitAudio() {
        if (isSirenReady && sirenTrack != null && sirenTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            sirenTrack.pause();
        }
        stopPoliceEngineSynthesizer();
    }

    private void startPoliceEngineSynthesizer() {
        if (isPoliceSynthRunning) return;
        isPoliceSynthRunning = true;

        policeSynthThread = new Thread(new Runnable() {
            @Override
            public void run() {
                final int sampleRate = 22050;
                final int minBuf = AudioTrack.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                );
                int bufferSize = Math.max(minBuf, 2048);

                AudioTrack synth = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build())
                        .setBufferSizeInBytes(bufferSize)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();

                policeEngineSynthTrack = synth;
                synth.play();

                short[] pcmBuffer = new short[512];
                double phaseFundamental = 0.0;
                double phaseSub = 0.0;
                double phaseLfo = 0.0;

                while (isPoliceSynthRunning && !Thread.currentThread().isInterrupted()) {
                    for (int i = 0; i < pcmBuffer.length; i++) {
                        double lfo = 0.5 + 0.5 * Math.sin(phaseLfo);
                        double baseFreq = 68.0 + (28.0 * lfo);
                        double subFreq = baseFreq * 0.5;

                        double fundamental = Math.sin(phaseFundamental);
                        double harmonic2 = 0.45 * Math.sin(2.0 * phaseFundamental);
                        double subGrowl = 0.55 * Math.sin(phaseSub);
                        double combined = (fundamental + harmonic2 + subGrowl) / 2.0;

                        double shaped = Math.tanh(combined * 1.45);
                        pcmBuffer[i] = (short) (shaped * 7500.0);

                        phaseFundamental += (2.0 * Math.PI * baseFreq) / sampleRate;
                        phaseSub += (2.0 * Math.PI * subFreq) / sampleRate;
                        phaseLfo += (2.0 * Math.PI * 2.4) / sampleRate;

                        if (phaseFundamental > 2.0 * Math.PI * 1000.0) phaseFundamental %= (2.0 * Math.PI);
                        if (phaseSub > 2.0 * Math.PI * 1000.0) phaseSub %= (2.0 * Math.PI);
                        if (phaseLfo > 2.0 * Math.PI * 1000.0) phaseLfo %= (2.0 * Math.PI);
                    }

                    if (!isPoliceSynthRunning) break;
                    try {
                        synth.write(pcmBuffer, 0, pcmBuffer.length);
                    } catch (RuntimeException ignored) {
                        break;
                    }
                }

                try {
                    synth.stop();
                } catch (IllegalStateException ignored) {
                }
                synth.release();
                if (policeEngineSynthTrack == synth) {
                    policeEngineSynthTrack = null;
                }
            }
        });
        policeSynthThread.start();
    }

    private void stopPoliceEngineSynthesizer() {
        isPoliceSynthRunning = false;
        if (policeSynthThread != null) {
            policeSynthThread.interrupt();
            policeSynthThread = null;
        }
    }

    private void updatePoliceChase(long nowMs) {
        if (isEnded() || !isBeingChased) {
            return;
        }

        if (isSirenReady && sirenTrack != null && sirenTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
            setTrackVolume(sirenTrack, SIREN_TARGET_VOLUME);
            sirenTrack.play();
        }
        if (!isPoliceSynthRunning) {
            startPoliceEngineSynthesizer();
        }

        long elapsedChase = nowMs - chaseStartMs;
        if (elapsedChase >= POLICE_ESCAPE_LIMIT_MS) {
            isCaught = true;
            isBeingChased = false;
            lockControlsAndStopEngine("Waktu habis, kamu tertangkap polisi dan motor tidak bisa jalan lagi.");
        }
    }

    private void triggerCrashGameOver() {
        isGameOverByCrash = true;
        isBeingChased = false;
        lockControlsAndStopEngine("Nabrak tiga kali, game over.");
    }

    private void lockControlsAndStopEngine(String finalNarration) {
        isStartingEngine = false;
        isEngineStarted = false;
        gameHandler.removeCallbacks(startEngineOverlapRunnable);
        setGasState(false);
        isBrakePressed = false;
        speedMps = 0f;

        switchMotorButton.setEnabled(false);
        starterButton.setEnabled(false);
        starterButton.setText("MESIN TERKUNCI");
        starterButton.setBackground(createRoundedDrawable("#334155", 14));
        gasButton.setEnabled(false);
        brakeButton.setEnabled(false);
        brakeButton.setBackground(createRoundedDrawable("#1E293B", 14));
        turnLeftButton.setEnabled(false);
        turnRightButton.setEnabled(false);
        endGameRow.setVisibility(View.VISIBLE);

        pauseAllEngineTracks();
        stopPolicePursuitAudio();
        playGameOverSound();
        speakNarration(finalNarration);
    }

    private void resetGame() {
        isCaught = false;
        isGameOverByCrash = false;
        isBeingChased = false;
        isStartingEngine = false;
        isEngineStarted = false;
        gameHandler.removeCallbacks(startEngineOverlapRunnable);
        if (engineFadeAnimator != null && engineFadeAnimator.isRunning()) {
            engineFadeAnimator.cancel();
        }
        stopPolicePursuitAudio();
        if (isGameOverAudioReady && gameOverTrack != null && gameOverTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            gameOverTrack.stop();
        }

        chaseStartMs = 0L;
        lastBrakeScreechMs = 0L;
        distanceMeters = 0f;
        speedMps = 0f;
        currentPitch = PITCH_DEFAULT;
        nextLightDistance = LIGHT_INTERVAL_METERS;
        announcedCurrentLight = false;
        nextRiderDistance = RIDER_INTERVAL_METERS;
        nextAlleyDistance = ALLEY_INTERVAL_METERS;
        nextWarungDistance = WARUNG_INTERVAL_METERS;
        randomizeNextRider();
        randomizeNextAlley();
        randomizeNextWarung();
        score = 0;
        violations = 0;
        crashCount = 0;
        lightCycleStartMs = System.currentTimeMillis();

        setGasState(false);
        isBrakePressed = false;
        switchMotorButton.setEnabled(true);
        starterButton.setEnabled(true);
        starterButton.setText("STARTER MESIN");
        starterButton.setBackground(createRoundedDrawable("#16A34A", 14));
        gasButton.setEnabled(true);
        brakeButton.setEnabled(true);
        brakeButton.setBackground(createRoundedDrawable("#334155", 14));
        turnLeftButton.setEnabled(true);
        turnRightButton.setEnabled(true);
        endGameRow.setVisibility(View.GONE);

        pauseAllEngineTracks();

        speakNarration("Permainan direset. Suara kota aktif, tekan starter untuk menyalakan mesin.");
    }

    private void setGasState(boolean pressed) {
        if (isEnded()) {
            isGasPressed = false;
            gasButton.setText("MOTOR TERKUNCI");
            gasButton.setBackground(createRoundedDrawable("#475569", 14));
            return;
        }
        isGasPressed = pressed && isEngineStarted;
        if (isGasPressed) {
            gasButton.setText("GAS DITAHAN -> NAIK");
            gasButton.setBackground(createRoundedDrawable("#F59E0B", 14));
        } else {
            gasButton.setText("TAHAN GAS");
            gasButton.setBackground(createRoundedDrawable("#EF4444", 14));
        }
    }

    private void updateEnginePitchGradual(float dt) {
        if (isStartingEngine) {
            statusText.setText(activeMotorSlot.label + " | TRANSISI NYALA.WAV...");
            return;
        }

        if (!isEngineStarted || isEnded()) {
            currentPitch = PITCH_DEFAULT;
            if (isGameOverByCrash) {
                statusText.setText("GAME OVER (3x NABRAK)");
            } else if (isCaught) {
                statusText.setText("Mesin: MATI (TERTANGKAP)");
            } else {
                statusText.setText(activeMotorSlot.label + " | Mesin: MATI");
            }
            return;
        }

        float targetPitch = isGasPressed ? PITCH_GAS : PITCH_DEFAULT;

        if (currentPitch < targetPitch) {
            currentPitch = Math.min(targetPitch, currentPitch + PITCH_RISE_PER_SEC * dt);
        } else if (currentPitch > targetPitch) {
            currentPitch = Math.max(targetPitch, currentPitch - PITCH_FALL_PER_SEC * dt);
        }

        AudioTrack activeTrack = getActiveEngineTrack();
        if (isActiveEngineReady() && activeTrack != null) {
            applyPitchToTrack(activeTrack, currentPitch);
        }

        String rpmLabel;
        if (currentPitch >= 1.42f) {
            rpmLabel = "TINGGI";
        } else if (currentPitch > 1.05f) {
            rpmLabel = isGasPressed ? "MENANJAK" : "MENURUN";
        } else {
            rpmLabel = "IDLE";
        }

        statusText.setText(String.format(
                Locale.getDefault(),
                "%s | %s (%.2fx)",
                activeMotorSlot.label,
                rpmLabel,
                currentPitch
        ));
    }

    private void setupNarratorTts() {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status == TextToSpeech.SUCCESS) {
                    Locale indo = new Locale("id", "ID");
                    int langResult = tts.setLanguage(indo);
                    if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts.setLanguage(Locale.getDefault());
                    }
                    tts.setSpeechRate(1.05f);
                    isTtsReady = true;
                }
            }
        });
    }

    private void speakNarration(String text) {
        if (isTtsReady && tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "motor_narrator");
        }
    }

    private void updateTrafficLightCycle(long nowMs) {
        long elapsed = nowMs - lightCycleStartMs;
        long cyclePos = elapsed % FULL_CYCLE_DURATION_MS;

        LightState nextState;
        if (cyclePos < LIGHT_PHASE_DURATION_MS) {
            nextState = LightState.GREEN;
        } else if (cyclePos < LIGHT_PHASE_DURATION_MS * 2L) {
            nextState = LightState.YELLOW;
        } else {
            nextState = LightState.RED;
        }

        if (nextState != currentLightState) {
            currentLightState = nextState;
            lightBanner.setBackground(createRoundedDrawable(currentLightState.hexColor, 12));
        }
    }

    private void updateMovement(float dt) {
        if (isEnded() || !isEngineStarted) {
            speedMps = 0f;
            return;
        }

        float targetSpeed;
        if (isBrakePressed) {
            targetSpeed = 0f;
        } else if (isGasPressed) {
            targetSpeed = 28f;
        } else {
            targetSpeed = 10f;
        }

        float accelRate = isBrakePressed ? 35f : (isGasPressed ? 16f : 10f);
        if (speedMps < targetSpeed) {
            speedMps = Math.min(targetSpeed, speedMps + accelRate * dt);
        } else if (speedMps > targetSpeed) {
            speedMps = Math.max(targetSpeed, speedMps - accelRate * dt);
        }

        distanceMeters += speedMps * dt;
    }

    private void checkNarratorAndRoadEvents() {
        float remainingToRider = nextRiderDistance - distanceMeters;
        if (!announcedCurrentRider && remainingToRider <= RIDER_ANNOUNCE_DISTANCE_METERS && remainingToRider > 0f) {
            announcedCurrentRider = true;
            speakNarration("Sekitar seratus meter lagi ada pengendara motor lain di depan. Belok "
                    + overtakeSide.spokenWord + " untuk menyalip.");
        }

        if (distanceMeters >= nextRiderDistance) {
            boolean passedSafely = turnedToOvertake || speedMps <= SAFE_PASS_MAX_SPEED_MPS;
            if (!passedSafely) {
                crashCount++;
                score = Math.max(0, score - 50);
                speedMps = Math.max(4f, speedMps * 0.4f);
                playCrashSynth();

                if (crashCount >= MAX_CRASHES) {
                    nextRiderDistance += RIDER_INTERVAL_METERS;
                    randomizeNextRider();
                    triggerCrashGameOver();
                    return;
                } else {
                    speakNarration("Kamu menabrak pengendara motor lain. Tabrakan ke " + crashCount
                            + " dari " + MAX_CRASHES + ".");
                }
            }
            nextRiderDistance += RIDER_INTERVAL_METERS;
            randomizeNextRider();
        }

        float remainingToWarung = nextWarungDistance - distanceMeters;
        if (!announcedCurrentWarung && remainingToWarung <= WARUNG_ANNOUNCE_DISTANCE_METERS && remainingToWarung > 0f) {
            announcedCurrentWarung = true;
            speakNarration("Ada warung makan, namanya " + currentWarungName);
        }
        if (distanceMeters >= nextWarungDistance) {
            nextWarungDistance += WARUNG_INTERVAL_METERS;
            randomizeNextWarung();
        }

        float remainingToAlley = nextAlleyDistance - distanceMeters;
        if (!announcedCurrentAlley && remainingToAlley <= ALLEY_ANNOUNCE_DISTANCE_METERS && remainingToAlley > 0f) {
            announcedCurrentAlley = true;
            speakNarration("Di " + currentAlleySide.spokenWord + " ada " + currentAlleyName
                    + ". Tekan belok " + currentAlleySide.spokenWord + " untuk menuju " + currentAlleyName);
        }
        if (distanceMeters >= nextAlleyDistance) {
            nextAlleyDistance += ALLEY_INTERVAL_METERS;
            randomizeNextAlley();
        }

        float remainingToLight = nextLightDistance - distanceMeters;
        if (!announcedCurrentLight && remainingToLight <= ANNOUNCE_DISTANCE_METERS && remainingToLight > 0f) {
            announcedCurrentLight = true;
            String kalimat = "Sekitar seratus meter lagi ada lampu merah, lampunya sedang "
                    + currentLightState.spokenWord;
            speakNarration(kalimat);
        }

        if (distanceMeters >= nextLightDistance) {
            if (currentLightState == LightState.RED) {
                violations++;
                score = Math.max(0, score - 50);
                triggerPoliceChase(System.currentTimeMillis());
            } else {
                score += 100;
            }
            nextLightDistance += LIGHT_INTERVAL_METERS;
            announcedCurrentLight = false;
        }
    }

    private void updateUI(long nowMs) {
        long elapsed = nowMs - lightCycleStartMs;
        long cyclePos = elapsed % FULL_CYCLE_DURATION_MS;
        long phaseElapsed = cyclePos % LIGHT_PHASE_DURATION_MS;
        long secondsLeftInPhase = Math.max(1L, (LIGHT_PHASE_DURATION_MS - phaseElapsed + 999L) / 1000L);

        lightBanner.setText(String.format(
                Locale.getDefault(),
                "LAMPU: %s (%ds)",
                currentLightState.displayLabel,
                secondsLeftInPhase
        ));

        if (isGameOverByCrash) {
            policeBanner.setText(String.format(
                    Locale.getDefault(),
                    "GAME OVER! NABRAK %d/%d KALI",
                    crashCount, MAX_CRASHES
            ));
            policeBanner.setBackground(createRoundedDrawable("#7F1D1D", 12));
            policeBanner.setTextColor(Color.WHITE);
        } else if (isCaught) {
            policeBanner.setText("TERTANGKAP POLISI! (0 / 50s - Tidak Bisa Jalan)");
            policeBanner.setBackground(createRoundedDrawable("#7F1D1D", 12));
            policeBanner.setTextColor(Color.WHITE);
        } else if (isBeingChased) {
            long chaseSec = Math.min(50L, (nowMs - chaseStartMs) / 1000L);
            policeBanner.setText(String.format(
                    Locale.getDefault(),
                    "SIRINE + POLISI: %ds/50s | NABRAK: %d/%d",
                    chaseSec, crashCount, MAX_CRASHES
            ));
            policeBanner.setBackground(createRoundedDrawable("#B91C1C", 12));
            policeBanner.setTextColor(Color.WHITE);
        } else {
            policeBanner.setText(String.format(
                    Locale.getDefault(),
                    "POLISI: AMAN | NABRAK: %d/%d",
                    crashCount, MAX_CRASHES
            ));
            policeBanner.setBackground(createRoundedDrawable("#1E293B", 12));
            policeBanner.setTextColor(Color.parseColor("#CBD5E1"));
        }

        float distRiderLeft = Math.max(0f, nextRiderDistance - distanceMeters);
        infoBanner.setText(String.format(
                Locale.getDefault(),
                "Motor lain: %.0fm (%s) | %s",
                distRiderLeft,
                overtakeSide.displayLabel,
                currentAlleyName
        ));

        float remainingLight = Math.max(0f, nextLightDistance - distanceMeters);
        int kmh = Math.round(speedMps * 3.6f);
        telemetryText.setText(String.format(
                Locale.getDefault(),
                "Lampu: %.0fm | Kec: %d km/j | Poin: %d",
                remainingLight, kmh, score
        ));
    }

    private void setupBackgroundMusic() {
        bgmPlayer = MediaPlayer.create(this, R.raw.kota);
        if (bgmPlayer != null) {
            bgmPlayer.setLooping(true);
            bgmPlayer.setVolume(0.55f, 0.55f);
            bgmPlayer.start();
        }
    }

    private AudioTrack buildLoopingEngineTrack(int resId) {
        DecodedAudio motorPcm = decodeRawToPcm16(resId);
        if (motorPcm == null || motorPcm.data.length == 0 || motorPcm.sampleRate <= 0) {
            return null;
        }

        int mChannel = (motorPcm.channels == 1)
                ? AudioFormat.CHANNEL_OUT_MONO
                : AudioFormat.CHANNEL_OUT_STEREO;
        int mFrameSize = motorPcm.channels * 2;
        int mFrames = motorPcm.data.length / mFrameSize;
        int mAligned = mFrames * mFrameSize;

        AudioTrack eTrack = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(motorPcm.sampleRate)
                        .setChannelMask(mChannel)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build())
                .setBufferSizeInBytes(mAligned)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();

        eTrack.write(motorPcm.data, 0, mAligned);
        eTrack.setLoopPoints(0, mFrames, -1);
        setTrackVolume(eTrack, 0f);
        applyPitchToTrack(eTrack, PITCH_DEFAULT);
        return eTrack;
    }

    private void prepareAudioTracksInBackground() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                DecodedAudio starterPcm = decodeRawToPcm16(R.raw.nyala);
                if (starterPcm != null && starterPcm.data.length > 0 && starterPcm.sampleRate > 0) {
                    int sChannel = (starterPcm.channels == 1)
                            ? AudioFormat.CHANNEL_OUT_MONO
                            : AudioFormat.CHANNEL_OUT_STEREO;
                    int sFrameSize = starterPcm.channels * 2;
                    int sFrames = starterPcm.data.length / sFrameSize;
                    int sAligned = sFrames * sFrameSize;

                    AudioTrack sTrack = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setSampleRate(starterPcm.sampleRate)
                                    .setChannelMask(sChannel)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .build())
                            .setBufferSizeInBytes(sAligned)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();

                    sTrack.write(starterPcm.data, 0, sAligned);
                    setTrackVolume(sTrack, 0.95f);

                    starterTrack = sTrack;
                    starterDurationMs = (sFrames * 1000L) / starterPcm.sampleRate;
                    isStarterReady = true;
                }

                AudioTrack eTrack1 = buildLoopingEngineTrack(R.raw.motor);
                if (eTrack1 != null) {
                    engineTrack1 = eTrack1;
                    isEngine1Ready = true;
                }

                AudioTrack eTrack2 = buildLoopingEngineTrack(R.raw.motor2);
                if (eTrack2 != null) {
                    engineTrack2 = eTrack2;
                    isEngine2Ready = true;
                }

                if (isEngineStarted && !isEnded() && isActiveEngineReady()) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            AudioTrack active = getActiveEngineTrack();
                            if (active != null && active.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                                setTrackVolume(active, ENGINE_TARGET_VOLUME);
                                applyPitchToTrack(active, currentPitch);
                                active.play();
                            }
                        }
                    });
                }

                DecodedAudio sirenPcm = decodeRawToPcm16(R.raw.sirena);
                if (sirenPcm != null && sirenPcm.data.length > 0 && sirenPcm.sampleRate > 0) {
                    int pChannel = (sirenPcm.channels == 1)
                            ? AudioFormat.CHANNEL_OUT_MONO
                            : AudioFormat.CHANNEL_OUT_STEREO;
                    int pFrameSize = sirenPcm.channels * 2;
                    int pFrames = sirenPcm.data.length / pFrameSize;
                    int pAligned = pFrames * pFrameSize;

                    AudioTrack pTrack = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setSampleRate(sirenPcm.sampleRate)
                                    .setChannelMask(pChannel)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .build())
                            .setBufferSizeInBytes(pAligned)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();

                    pTrack.write(sirenPcm.data, 0, pAligned);
                    pTrack.setLoopPoints(0, pFrames, -1);
                    setTrackVolume(pTrack, SIREN_TARGET_VOLUME);

                    sirenTrack = pTrack;
                    isSirenReady = true;

                    if (isBeingChased && !isEnded()) {
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (sirenTrack != null && sirenTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                                    sirenTrack.play();
                                }
                            }
                        });
                    }
                }

                DecodedAudio gameOverPcm = decodeRawToPcm16(R.raw.gameover);
                if (gameOverPcm != null && gameOverPcm.data.length > 0 && gameOverPcm.sampleRate > 0) {
                    int gChannel = (gameOverPcm.channels == 1)
                            ? AudioFormat.CHANNEL_OUT_MONO
                            : AudioFormat.CHANNEL_OUT_STEREO;
                    int gFrameSize = gameOverPcm.channels * 2;
                    int gFrames = gameOverPcm.data.length / gFrameSize;
                    int gAligned = gFrames * gFrameSize;

                    AudioTrack gTrack = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_GAME)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setSampleRate(gameOverPcm.sampleRate)
                                    .setChannelMask(gChannel)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .build())
                            .setBufferSizeInBytes(gAligned)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();

                    gTrack.write(gameOverPcm.data, 0, gAligned);
                    setTrackVolume(gTrack, 0.95f);

                    gameOverTrack = gTrack;
                    isGameOverAudioReady = true;
                }
            }
        }).start();
    }

    private void applyPitchToTrack(AudioTrack track, float pitch) {
        if (track == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                PlaybackParams params = track.getPlaybackParams();
                params.setSpeed(pitch);
                params.setPitch(pitch);
                track.setPlaybackParams(params);
            } catch (IllegalArgumentException ignored) {
            }
        } else {
            track.setPlaybackRate((int) (track.getSampleRate() * pitch));
        }
    }

    private DecodedAudio decodeRawToPcm16(int resId) {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        AssetFileDescriptor afd = null;

        try {
            afd = getResources().openRawResourceFd(resId);
            if (afd == null) return null;

            extractor.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());

            int audioTrackIndex = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat trackFormat = extractor.getTrackFormat(i);
                String mime = trackFormat.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrackIndex = i;
                    format = trackFormat;
                    break;
                }
            }

            if (audioTrackIndex == -1 || format == null) return null;

            extractor.selectTrack(audioTrackIndex);
            String mime = format.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            ByteArrayOutputStream pcmOut = new ByteArrayOutputStream();
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;

            int sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);

            while (!outputDone) {
                if (!inputDone) {
                    int inIndex = codec.dequeueInputBuffer(10000);
                    if (inIndex >= 0) {
                        ByteBuffer inputBuffer = codec.getInputBuffer(inIndex);
                        if (inputBuffer != null) {
                            int sampleSize = extractor.readSampleData(inputBuffer, 0);
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                long presentationTimeUs = extractor.getSampleTime();
                                codec.queueInputBuffer(inIndex, 0, sampleSize, presentationTimeUs, 0);
                                extractor.advance();
                            }
                        }
                    }
                }

                int outIndex = codec.dequeueOutputBuffer(bufferInfo, 10000);
                if (outIndex >= 0) {
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                    ByteBuffer outputBuffer = codec.getOutputBuffer(outIndex);
                    if (outputBuffer != null && bufferInfo.size > 0) {
                        byte[] chunk = new byte[bufferInfo.size];
                        outputBuffer.get(chunk);
                        pcmOut.write(chunk);
                    }
                    codec.releaseOutputBuffer(outIndex, false);
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat newFormat = codec.getOutputFormat();
                    sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
            }

            return new DecodedAudio(pcmOut.toByteArray(), sampleRate, channels);
        } catch (IOException | IllegalStateException e) {
            return null;
        } finally {
            try {
                if (codec != null) {
                    codec.stop();
                    codec.release();
                }
            } catch (IllegalStateException ignored) {
            }
            extractor.release();
            if (afd != null) {
                try {
                    afd.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static class DecodedAudio {
        final byte[] data;
        final int sampleRate;
        final int channels;

        DecodedAudio(byte[] data, int sampleRate, int channels) {
            this.data = data;
            this.sampleRate = sampleRate;
            this.channels = channels;
        }
    }

    private GradientDrawable createRoundedDrawable(String hexColor, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dpToPx(radiusDp));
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
        lastTickMs = System.currentTimeMillis();
        gameHandler.removeCallbacks(gameLoopRunnable);
        gameHandler.post(gameLoopRunnable);

        if (bgmPlayer != null && !bgmPlayer.isPlaying()) {
            bgmPlayer.start();
        }
        AudioTrack activeTrack = getActiveEngineTrack();
        if (isEngineStarted && !isEnded() && isActiveEngineReady() && activeTrack != null
                && activeTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
            setTrackVolume(activeTrack, ENGINE_TARGET_VOLUME);
            activeTrack.play();
        }
        if (isBeingChased && !isEnded()) {
            startPolicePursuitAudio();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        gameHandler.removeCallbacks(gameLoopRunnable);
        gameHandler.removeCallbacks(startEngineOverlapRunnable);
        if (engineFadeAnimator != null && engineFadeAnimator.isRunning()) {
            engineFadeAnimator.cancel();
        }
        isStartingEngine = false;
        setGasState(false);
        isBrakePressed = false;
        currentPitch = PITCH_DEFAULT;
        brakeButton.setBackground(createRoundedDrawable("#334155", 14));

        stopPolicePursuitAudio();
        if (tts != null) {
            tts.stop();
        }
        if (bgmPlayer != null && bgmPlayer.isPlaying()) {
            bgmPlayer.pause();
        }
        if (isStarterReady && starterTrack != null && starterTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
            starterTrack.pause();
        }
        pauseAllEngineTracks();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        gameHandler.removeCallbacks(gameLoopRunnable);
        gameHandler.removeCallbacks(startEngineOverlapRunnable);
        if (engineFadeAnimator != null) {
            engineFadeAnimator.cancel();
            engineFadeAnimator = null;
        }
        stopPolicePursuitAudio();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        if (bgmPlayer != null) {
            bgmPlayer.stop();
            bgmPlayer.release();
            bgmPlayer = null;
        }
        if (starterTrack != null) {
            try {
                starterTrack.stop();
            } catch (IllegalStateException ignored) {
            }
            starterTrack.release();
            starterTrack = null;
        }
        if (engineTrack1 != null) {
            try {
                engineTrack1.stop();
            } catch (IllegalStateException ignored) {
            }
            engineTrack1.release();
            engineTrack1 = null;
        }
        if (engineTrack2 != null) {
            try {
                engineTrack2.stop();
            } catch (IllegalStateException ignored) {
            }
            engineTrack2.release();
            engineTrack2 = null;
        }
        if (sirenTrack != null) {
            try {
                sirenTrack.stop();
            } catch (IllegalStateException ignored) {
            }
            sirenTrack.release();
            sirenTrack = null;
        }
        if (gameOverTrack != null) {
            try {
                gameOverTrack.stop();
            } catch (IllegalStateException ignored) {
            }
            gameOverTrack.release();
            gameOverTrack = null;
        }
    }
}
