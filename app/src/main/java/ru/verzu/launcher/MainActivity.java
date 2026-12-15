package ru.verzu.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView status;
    private ProgressBar progress;
    private Button cacheButton;
    private CacheManager cacheManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cacheManager = new CacheManager(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(28, 32, 28, 32);
        root.setBackgroundColor(Color.rgb(13, 16, 23));

        TextView brand = new TextView(this);
        brand.setText("VERZU");
        brand.setTextColor(Color.WHITE);
        brand.setTextSize(34);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setGravity(Gravity.CENTER);

        TextView subtitle = new TextView(this);
        subtitle.setText("CRMP  •  MOBILE LAUNCHER");
        subtitle.setTextColor(Color.rgb(145, 158, 180));
        subtitle.setTextSize(12);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 8, 0, 36);

        status = new TextView(this);
        status.setText("Кэш ещё не проверен");
        status.setTextColor(Color.rgb(210, 218, 230));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 0, 0, 18);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        root.addView(brand, matchWrap());
        root.addView(subtitle);
        root.addView(status, matchWrap());

        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        cacheButton = new Button(this);
        cacheButton.setText("ПРОВЕРИТЬ / СКАЧАТЬ КЭШ");
        cacheButton.setOnClickListener(v -> startCacheCheck());
        LinearLayout.LayoutParams buttonParams = matchWrap();
        buttonParams.topMargin = 24;
        root.addView(cacheButton, buttonParams);

        TextView note = new TextView(this);
        note.setText("Игровые файлы подключим после подготовки разрешённого клиента.");
        note.setTextColor(Color.rgb(125, 139, 160));
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, 24, 0, 0);
        root.addView(note);

        setContentView(root);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void startCacheCheck() {
        cacheButton.setEnabled(false);
        progress.setProgress(0);
        status.setText("Подключаемся…");
        cacheManager.checkAndDownload(new CacheManager.Listener() {
            @Override public void onStatus(String message) { status.setText(message); }
            @Override public void onProgress(int percent) { progress.setProgress(percent); }
            @Override public void onComplete(String message) {
                status.setText(message);
                cacheButton.setEnabled(true);
            }
            @Override public void onError(String message) {
                status.setText("Ошибка: " + message);
                cacheButton.setEnabled(true);
            }
        });
    }
}
