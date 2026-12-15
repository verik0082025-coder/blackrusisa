package ru.verzu.launcher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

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
        status.setText("Клиент ещё не подключён");
        status.setTextColor(Color.rgb(210, 218, 230));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, 0, 0, 24);

        Button play = new Button(this);
        play.setText("ИГРАТЬ");
        play.setEnabled(false);
        play.setTextSize(16);

        TextView note = new TextView(this);
        note.setText("Сначала подключим игровой клиент и загрузку кэша.");
        note.setTextColor(Color.rgb(125, 139, 160));
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, 24, 0, 0);

        root.addView(brand, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(subtitle);
        root.addView(status);
        root.addView(play, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(note);

        setContentView(root);
    }
}
