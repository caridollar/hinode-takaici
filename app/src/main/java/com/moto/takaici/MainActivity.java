package com.moto.takaici;

import android.graphics.Color;
            import android.os.Bundle;
            import android.view.Gravity;
            import android.widget.Button;
            import android.widget.LinearLayout;
            import android.widget.TextView;
            import android.widget.Toast;
            import androidx.appcompat.app.AppCompatActivity;
import android.media.MediaPlayer;

            public class MainActivity extends AppCompatActivity {
                @Override
                protected void onCreate(Bundle savedInstanceState) {
                    super.onCreate(savedInstanceState);

                    LinearLayout root = new LinearLayout(this);
                    root.setOrientation(LinearLayout.VERTICAL);
                    root.setGravity(Gravity.CENTER);
                    root.setPadding(48, 48, 48, 48);
                    root.setBackgroundColor(Color.parseColor("#0D1117"));

                    TextView title = new TextView(this);
                    title.setText(getString(R.string.app_name));
                    title.setTextSize(24f);
                    title.setTextColor(Color.WHITE);
                    title.setPadding(0, 0, 0, 32);
                    root.addView(title);

                    Button btnPlay = new Button(this);
btnPlay.setText("Putar Audio (lv_0_20261123150234)");
btnPlay.setOnClickListener(v -> {
    MediaPlayer mp = MediaPlayer.create(this, R.raw.lv_0_20261123150234);
    if (mp != null) {
        mp.setOnCompletionListener(MediaPlayer::release);
        mp.start();
    }
});
root.addView(btnPlay);

                    setContentView(root);
                }
            }