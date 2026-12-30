package com.megaoptimizer.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);

        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memoria = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(memoria);
        double gb = memoria.totalMem / (1024.0 * 1024 * 1024);

        TextView texto = new TextView(this);
        texto.setText(String.format("MEGA OPTIMIZER\n\nRAM de tu teléfono: %.1f GB", gb));
        texto.setTextSize(24);
        texto.setTextColor(Color.GREEN);
        texto.setBackgroundColor(Color.BLACK);
        texto.setGravity(Gravity.CENTER);
        setContentView(texto);
    }
}
