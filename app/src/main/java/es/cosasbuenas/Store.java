package es.cosasbuenas;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Preferencias, histórico diario y caché de los datos del servidor. */
public class Store {
    public static final int DEFAULT_LIMIT_MINUTES = 180;

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences("skyneta", Context.MODE_PRIVATE);
    }

    // ---- fechas ----
    /** Milisegundos de las 00:00 de hace daysAgo días. */
    public static long dayStart(int daysAgo) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_YEAR, -daysAgo);
        return c.getTimeInMillis();
    }

    public static String dayKey(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(millis));
    }

    // ---- objetivo diario ----
    public static int getLimit(Context c) {
        return p(c).getInt("limit", DEFAULT_LIMIT_MINUTES);
    }

    public static void setLimit(Context c, int minutes) {
        p(c).edit().putInt("limit", Math.max(1, minutes)).apply();
    }

    private static final int HISTORY_VERSION = 2; // 2: el launcher ya no cuenta como uso

    /** Si cambió la forma de calcular, descarta el histórico para que se recalcule. */
    public static void migrate(Context c) {
        SharedPreferences sp = p(c);
        if (sp.getInt("history_version", 1) >= HISTORY_VERSION) return;
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith("m_") || k.startsWith("u_")) e.remove(k);
        }
        e.putInt("history_version", HISTORY_VERSION).apply();
    }

    // ---- histórico ----
    public static void saveDay(Context c, String key, int minutes, int unlocks) {
        p(c).edit().putInt("m_" + key, minutes).putInt("u_" + key, unlocks).apply();
    }

    public static int getMinutes(Context c, String key) {
        return p(c).getInt("m_" + key, -1);
    }

    public static int getUnlocks(Context c, String key) {
        return p(c).getInt("u_" + key, -1);
    }

    /** Días consecutivos (sin contar hoy) en los que se estuvo dentro del objetivo. */
    public static int streak(Context c) {
        int limit = getLimit(c);
        int n = 0;
        for (int i = 1; i <= 365; i++) {
            int m = getMinutes(c, dayKey(dayStart(i)));
            if (m < 0 || m > limit) break;
            n++;
        }
        return n;
    }

    // ---- caché del servidor ----
    public static void saveServer(Context c, String motto, int pcMinutes) {
        SharedPreferences.Editor e = p(c).edit();
        if (motto != null) e.putString("motto", motto);
        if (pcMinutes >= 0) {
            e.putInt("pc", pcMinutes);
            e.putString("pc_day", dayKey(System.currentTimeMillis()));
        }
        e.apply();
    }

    public static String getMotto(Context c) {
        return p(c).getString("motto", null);
    }

    /** Minutos de PC cacheados, solo si son de hoy; -1 si no se sabe. */
    public static int getPc(Context c) {
        String day = p(c).getString("pc_day", "");
        if (!dayKey(System.currentTimeMillis()).equals(day)) return -1;
        return p(c).getInt("pc", -1);
    }
}
