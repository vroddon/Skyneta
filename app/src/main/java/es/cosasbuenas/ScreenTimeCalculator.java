package es.cosasbuenas;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Calcula el uso del móvil a partir de los eventos de UsageStats (sin servicios de Google).
 * A diferencia de queryUsageStats(INTERVAL_DAILY), que mezcla ventanas y puede duplicar tiempo,
 * aquí se reconstruyen las sesiones en primer plano evento a evento.
 */
public class ScreenTimeCalculator {

    // Valores literales para poder compilar con minSdk 21.
    private static final int EV_RESUMED = 1;            // MOVE_TO_FOREGROUND / ACTIVITY_RESUMED
    private static final int EV_PAUSED = 2;             // MOVE_TO_BACKGROUND / ACTIVITY_PAUSED
    private static final int EV_SCREEN_INTERACTIVE = 15;
    private static final int EV_SCREEN_NON_INTERACTIVE = 16;
    private static final int EV_KEYGUARD_HIDDEN = 18;   // API 28+

    public static class AppUsage {
        public String pkg;
        public String label;
        public long millis;
    }

    public static class DayStats {
        public long totalMillis;
        public int unlocks;
        public List<AppUsage> apps = new ArrayList<>(); // ordenadas de mayor a menor

        public int totalMinutes() {
            return (int) (totalMillis / 60000L);
        }
    }

    public static boolean hasUsageStatsPermission(Context context) {
        AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        int mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), context.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    public static void requestUsageStatsPermission(Context context) {
        Intent intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /** Estadísticas de hoy (desde las 00:00 hasta ahora). */
    public static DayStats getTodayStats(Context context) {
        return getStats(context, Store.dayStart(0), System.currentTimeMillis());
    }

    /** Estadísticas de un intervalo [start, end). */
    public static DayStats getStats(Context context, long start, long end) {
        DayStats result = new DayStats();
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null) return result;
        long now = System.currentTimeMillis();
        long limit = Math.min(end, now);

        UsageEvents events = usm.queryEvents(start, limit);
        if (events == null) return result;

        Map<String, Long> open = new HashMap<>();
        Map<String, Long> total = new HashMap<>();
        int keyguardHidden = 0;
        int screenOn = 0;

        UsageEvents.Event e = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            int type = e.getEventType();
            long ts = e.getTimeStamp();
            String pkg = e.getPackageName();
            switch (type) {
                case EV_RESUMED:
                    if (!open.containsKey(pkg)) open.put(pkg, ts);
                    break;
                case EV_PAUSED:
                    Long since = open.remove(pkg);
                    if (since != null && ts > since) add(total, pkg, ts - since);
                    break;
                case EV_SCREEN_NON_INTERACTIVE:
                    // Pantalla apagada: cerrar todo lo que quedara abierto.
                    for (Map.Entry<String, Long> en : open.entrySet()) {
                        if (ts > en.getValue()) add(total, en.getKey(), ts - en.getValue());
                    }
                    open.clear();
                    break;
                case EV_SCREEN_INTERACTIVE:
                    screenOn++;
                    break;
                case EV_KEYGUARD_HIDDEN:
                    keyguardHidden++;
                    break;
                default:
                    break;
            }
        }
        // Lo que siga abierto cuenta hasta el final del intervalo.
        for (Map.Entry<String, Long> en : open.entrySet()) {
            if (limit > en.getValue()) add(total, en.getKey(), limit - en.getValue());
        }

        // Desbloqueos: KEYGUARD_HIDDEN (API 28+). Si no hay (sin bloqueo o Android antiguo), pantalla encendida.
        result.unlocks = (Build.VERSION.SDK_INT >= 28 && keyguardHidden > 0) ? keyguardHidden : screenOn;

        PackageManager pm = context.getPackageManager();
        String home = homePackage(pm);
        for (Map.Entry<String, Long> en : total.entrySet()) {
            String pkg = en.getKey();
            // El launcher (pantalla de inicio) no cuenta como uso, igual que en Bienestar Digital.
            if (pkg.equals(home)) continue;
            // Solo apps con icono de lanzador: descarta SystemUI, servicios, etc.
            if (pm.getLaunchIntentForPackage(pkg) == null) continue;
            AppUsage u = new AppUsage();
            u.pkg = pkg;
            u.millis = en.getValue();
            u.label = labelOf(pm, pkg);
            result.apps.add(u);
            result.totalMillis += u.millis;
        }
        Collections.sort(result.apps, new Comparator<AppUsage>() {
            @Override
            public int compare(AppUsage a, AppUsage b) {
                return Long.compare(b.millis, a.millis);
            }
        });
        return result;
    }

    /**
     * Guarda hoy en el histórico y rellena los últimos 7 días que falten.
     * Devuelve las estadísticas de hoy.
     */
    public static DayStats updateHistory(Context context) {
        Store.migrate(context);
        DayStats today = getTodayStats(context);
        Store.saveDay(context, Store.dayKey(Store.dayStart(0)), today.totalMinutes(), today.unlocks);
        for (int i = 1; i <= 7; i++) {
            long s = Store.dayStart(i);
            String k = Store.dayKey(s);
            if (Store.getMinutes(context, k) < 0) {
                DayStats d = getStats(context, s, Store.dayStart(i - 1));
                // Si no hay datos (el sistema ya los purgó) no se guarda nada.
                if (d.totalMillis > 0 || d.unlocks > 0) {
                    Store.saveDay(context, k, d.totalMinutes(), d.unlocks);
                }
            }
        }
        return today;
    }

    private static String homePackage(PackageManager pm) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null ? ri.activityInfo.packageName : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void add(Map<String, Long> map, String key, long value) {
        Long cur = map.get(key);
        map.put(key, (cur == null ? 0L : cur) + value);
    }

    private static String labelOf(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception ex) {
            int i = pkg.lastIndexOf('.');
            return i >= 0 ? pkg.substring(i + 1) : pkg;
        }
    }
}
