package es.cosasbuenas;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final int MAX_APPS = 15;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextView summaryText, goalText, mottoText;
    private LinearLayout appsContainer;
    private BarChartView chart;
    private boolean permissionAsked = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        summaryText = findViewById(R.id.summaryText);
        goalText = findViewById(R.id.goalText);
        mottoText = findViewById(R.id.mottoText);
        appsContainer = findViewById(R.id.appsContainer);
        chart = findViewById(R.id.chart);
        goalText.setOnClickListener(v -> editLimit());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!ScreenTimeCalculator.hasUsageStatsPermission(this)) {
            summaryText.setText("Falta el acceso de uso");
            goalText.setText("Concédelo en Ajustes y vuelve a abrir la app.");
            if (!permissionAsked) {
                permissionAsked = true;
                ScreenTimeCalculator.requestUsageStatsPermission(this);
            }
            return;
        }
        load();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void load() {
        final android.content.Context ctx = getApplicationContext();
        executor.execute(() -> {
            // Primero lo local (rápido), luego lo que dependa de la red.
            final ScreenTimeCalculator.DayStats today = ScreenTimeCalculator.updateHistory(ctx);
            Preservation.saveScreenTimeToFile(ctx, today.totalMinutes());
            final int limit = Store.getLimit(ctx);
            final int streak = Store.streak(ctx);
            final String[] labels = new String[7];
            final int[] mins = new int[7];
            SimpleDateFormat df = new SimpleDateFormat("EEE", new Locale("es"));
            for (int i = 0; i < 7; i++) {
                long s = Store.dayStart(6 - i);
                labels[i] = df.format(new Date(s));
                mins[i] = Store.getMinutes(ctx, Store.dayKey(s));
            }
            final Servidor.Datos cached = Servidor.cached(ctx);
            runOnUiThread(() -> show(today, limit, streak, labels, mins, cached));

            final Servidor.Datos fresh = Servidor.fetchAll(ctx);
            runOnUiThread(() -> show(today, limit, streak, labels, mins, fresh));
            DesconectarWidget.refresh(ctx, null);
        });
    }

    private void show(ScreenTimeCalculator.DayStats today, int limit, int streak,
                      String[] labels, int[] mins, Servidor.Datos server) {
        if (isFinishing() || isDestroyed()) return;
        int minutes = today.totalMinutes();
        summaryText.setText("📱 " + Fmt.minutes(minutes) + "   🔓 " + today.unlocks
                + "   💻 " + Fmt.minutes(server.pcMinutes));

        String goal = minutes <= limit
                ? "Objetivo " + Fmt.minutes(limit) + " · quedan " + Fmt.minutes(limit - minutes)
                : "Objetivo " + Fmt.minutes(limit) + " · superado en " + Fmt.minutes(minutes - limit);
        if (streak > 0) goal += " · racha " + streak + (streak == 1 ? " día" : " días");
        goalText.setText(goal + "  (toca para cambiar)");
        mottoText.setText(server.motto != null ? server.motto : "");

        chart.setData(labels, mins, limit);

        appsContainer.removeAllViews();
        long max = today.apps.isEmpty() ? 1 : today.apps.get(0).millis;
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < today.apps.size() && i < MAX_APPS; i++) {
            ScreenTimeCalculator.AppUsage u = today.apps.get(i);
            TextView name = new TextView(this);
            name.setText(u.label + " — " + Fmt.millis(u.millis));
            name.setPadding(0, (int) (8 * d), 0, 0);
            ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgress((int) (1000L * u.millis / max));
            appsContainer.addView(name);
            appsContainer.addView(bar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (8 * d)));
        }
        if (today.apps.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("Aún no hay uso registrado hoy.");
            appsContainer.addView(none);
        }
    }

    private void editLimit() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(Store.getLimit(this)));
        input.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle("Objetivo diario (minutos)")
                .setView(input)
                .setPositiveButton("Guardar", (dlg, w) -> {
                    try {
                        int m = Integer.parseInt(input.getText().toString().trim());
                        if (m > 0) {
                            Store.setLimit(this, m);
                            load();
                        }
                    } catch (NumberFormatException ignored) {
                        // valor no válido: se ignora
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
