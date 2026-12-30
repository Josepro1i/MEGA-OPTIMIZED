package com.megaoptimizer.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final int VERDE = Color.rgb(46, 230, 140);
    private static final int AZUL = Color.rgb(40, 190, 255);
    private static final int FONDO = Color.rgb(10, 14, 22);
    private static final int TARJETA = Color.rgb(23, 30, 44);
    private static final int ELEGIR = 1;
    private FrameLayout raiz;
    private TextView resultado;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        if (getActionBar() != null) getActionBar().hide();
        getWindow().setStatusBarColor(FONDO);
        getWindow().setNavigationBarColor(FONDO);
        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(FONDO);
        setContentView(raiz);
        animarInicio();
    }

    private void animarInicio() {
        final LinearLayout intro = columna();
        intro.setGravity(Gravity.CENTER);
        final TextView rayo = texto("⚡", 90, Color.WHITE);
        TextView nombre = texto("MEGA OPTIMIZER", 30, VERDE);
        nombre.setTypeface(Typeface.DEFAULT_BOLD);
        intro.addView(rayo);
        intro.addView(nombre);
        raiz.addView(intro);

        rayo.setScaleX(0);
        rayo.setScaleY(0);
        rayo.setRotation(-180);
        rayo.animate().scaleX(1).scaleY(1).rotation(0).setDuration(900)
                .setInterpolator(new OvershootInterpolator());
        nombre.setAlpha(0);
        nombre.setTranslationY(dp(60));
        nombre.animate().alpha(1).translationY(0).setStartDelay(500).setDuration(700);
        intro.animate().alpha(0).setStartDelay(2000).setDuration(400)
                .withEndAction(new Runnable() {
                    public void run() {
                        raiz.removeView(intro);
                        mostrarMenu();
                    }
                });
    }

    private void mostrarMenu() {
        LinearLayout menu = columna();
        menu.setPadding(dp(24), dp(48), dp(24), dp(24));

        TextView titulo = texto("⚡ MEGA OPTIMIZER", 28, VERDE);
        titulo.setTypeface(Typeface.DEFAULT_BOLD);
        menu.addView(titulo);

        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memoria = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(memoria);
        double gb = memoria.totalMem / (1024.0 * 1024 * 1024);
        agregar(menu, tarjeta(String.format("RAM de tu teléfono\n%.1f GB", gb)));

        TextView boton = texto("Elegir modpack", 20, FONDO);
        boton.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable degradado = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{VERDE, AZUL});
        degradado.setCornerRadius(dp(30));
        boton.setBackground(degradado);
        boton.setPadding(dp(16), dp(18), dp(16), dp(18));
        boton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                startActivityForResult(i, ELEGIR);
            }
        });
        agregar(menu, boton);

        resultado = tarjeta("Ningún modpack elegido");
        agregar(menu, resultado);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(menu);
        raiz.addView(scroll);
        scroll.setAlpha(0);
        scroll.setTranslationY(dp(80));
        scroll.animate().alpha(1).translationY(0).setDuration(600);
    }

    @Override
    protected void onActivityResult(int codigo, int estado, Intent datos) {
        if (codigo != ELEGIR || estado != RESULT_OK || datos == null || resultado == null) return;
        final Uri uri = datos.getData();
        resultado.setText("Leyendo…");
        new Thread(new Runnable() {
            public void run() {
                                final String info = leerModpack(uri);
                runOnUiThread(new Runnable() {
                    public void run() {
                        resultado.setText(info);
                    }
                });
            }
        }).start();
    }

    private String leerModpack(Uri uri) {
        try (InputStream entrada = getContentResolver().openInputStream(uri);
             ZipInputStream zip = new ZipInputStream(entrada)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if (!e.getName().equals("modrinth.index.json")) continue;
                ByteArrayOutputStream salida = new ByteArrayOutputStream();
                byte[] trozo = new byte[8192];
                int n;
                while ((n = zip.read(trozo)) > 0) salida.write(trozo, 0, n);
                JSONObject indice = new JSONObject(salida.toString("UTF-8"));
                JSONArray archivos = indice.getJSONArray("files");
                int mods = 0;
                for (int i = 0; i < archivos.length(); i++) {
                    if (archivos.getJSONObject(i).getString("path").startsWith("mods/")) mods++;
                }
                return indice.getString("name")
                        + "\nMinecraft " + indice.getJSONObject("dependencies").getString("minecraft")
                        + "\nMods: " + mods;
            }
            return "Ese archivo no es un modpack .mrpack";
        } catch (Exception error) {
            return "No se pudo leer el archivo";
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout columna() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        return c;
    }

    private TextView texto(String s, int tamano, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(tamano);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private TextView tarjeta(String s) {
        TextView t = texto(s, 18, Color.WHITE);
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(TARJETA);
        fondo.setCornerRadius(dp(20));
        t.setBackground(fondo);
        t.setPadding(dp(16), dp(24), dp(16), dp(24));
        return t;
    }

    private void agregar(LinearLayout padre, View hijo) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(20);
        padre.addView(hijo, p);
    }
}
