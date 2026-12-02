package es.cosasbuenas;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.widget.RemoteViews;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DesconectarWidget extends AppWidgetProvider {
    static final String ACTION_REFRESH = "es.cosasbuenas.REFRESH";
    private static final long REFRESH_INTERVAL_MS = AlarmManager.INTERVAL_FIFTEEN_MINUTES;
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private static final int GREEN = 0xFF7CDB8A;
    private static final int AMBER = 0xFFFFC107;
    private static final int RED = 0xFFFF6B6B;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        schedule(context);
        refresh(context, goAsync());
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_REFRESH.equals(intent.getAction())) {
            refresh(context, goAsync());
        } else {
            super.onReceive(context, intent);
        }
    }

    @Override
    public void onEnabled(Context context) {
        schedule(context);
    }

    @Override
    public void onDisabled(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(refreshIntent(context));
    }

    private static PendingIntent refreshIntent(Context context) {
        Intent i = new Intent(context, DesconectarWidget.class).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(context, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Alarma inexacta cada 15 min: updatePeriodMillis por sí solo se queda corto. */
    private static void schedule(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + REFRESH_INTERVAL_MS, REFRESH_INTERVAL_MS, refreshIntent(context));
    }

    /** Refresca todos los widgets en segundo plano (primero con datos locales, luego con red). */
    public static void refresh(Context context, final BroadcastReceiver.PendingResult pending) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    render(app, false);
                    render(app, true);
                } catch (Exception e) {
                    Log.e("Skyneta", "Error actualizando el widget", e);
                } finally {
                    if (pending != null) pending.finish();
                }
            }
        });
    }

    private static void render(Context context, boolean network) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, DesconectarWidget.class));
        if (ids == null || ids.length == 0) return;

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_hello);
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.widget_container, open);

        Servidor.Datos server = network ? Servidor.fetchAll(context) : Servidor.cached(context);
        views.setTextViewText(R.id.text_message, server.motto != null ? server.motto : "");

        if (!ScreenTimeCalculator.hasUsageStatsPermission(context)) {
            views.setTextViewText(R.id.text_screen_on, "Falta el acceso de uso");
            views.setTextColor(R.id.text_screen_on, AMBER);
            views.setTextViewText(R.id.text_goal, "Toca para concederlo");
            views.setTextViewText(R.id.text_apps, "");
        } else {
            ScreenTimeCalculator.DayStats today = ScreenTimeCalculator.updateHistory(context);
            int minutes = today.totalMinutes();
            int limit = Store.getLimit(context);
            Preservation.saveScreenTimeToFile(context, minutes);

            // Solo el tiempo de móvil lleva el color del objetivo.
            String mobile = "📱 " + Fmt.minutes(minutes);
            SpannableString line = new SpannableString(
                    mobile + "  🔓 " + today.unlocks + "  💻 " + Fmt.minutes(server.pcMinutes));
            line.setSpan(new ForegroundColorSpan(colorFor(minutes, limit)),
                    0, mobile.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            views.setTextViewText(R.id.text_screen_on, line);
            views.setTextColor(R.id.text_screen_on, 0xFFFFFFFF);

            String goal = minutes <= limit
                    ? "Objetivo " + Fmt.minutes(limit) + " · quedan " + Fmt.minutes(limit - minutes)
                    : "Objetivo " + Fmt.minutes(limit) + " · superado en " + Fmt.minutes(minutes - limit);
            int streak = Store.streak(context);
            if (streak > 0) goal += " · racha " + streak + (streak == 1 ? " día" : " días");
            views.setTextViewText(R.id.text_goal, goal);

            views.setTextViewText(R.id.text_apps, topApps(today.apps, 3));
        }

        for (int id : ids) manager.updateAppWidget(id, views);
    }

    private static int colorFor(int minutes, int limit) {
        if (minutes > limit) return RED;
        if (minutes >= limit * 0.75) return AMBER;
        return GREEN;
    }

    private static String topApps(List<ScreenTimeCalculator.AppUsage> apps, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < apps.size() && i < n; i++) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(apps.get(i).label).append(' ').append(Fmt.millis(apps.get(i).millis));
        }
        return sb.toString();
    }
}
