package es.cosasbuenas;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Cliente de cosasbuenas.es (motto y tiempo de PC). */
public class Servidor {
    private static final String BASE = "https://cosasbuenas.es/api/";
    private static final int TIMEOUT_MS = 5000;

    public static class Datos {
        public String motto;     // null si no se conoce
        public int pcMinutes = -1; // -1 si no se conoce
        public boolean fresh;    // true si vienen de una respuesta real del servidor
    }

    /** GET de un endpoint; null si falla (red, timeout o código distinto de 200). */
    static String get(String path) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE + path).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            if (conn.getResponseCode() != 200) return null;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = in.readLine()) != null) sb.append(line);
                String s = sb.toString().trim();
                return s.isEmpty() ? null : s;
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Pide motto y PC en paralelo, guarda en caché lo que llegue y rellena el resto con la caché. */
    public static Datos fetchAll(Context context) {
        final String[] motto = new String[1];
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                motto[0] = get("motto");
            }
        });
        t.start();
        String pcRaw = get("computertoday");
        try {
            t.join(TIMEOUT_MS * 2L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }

        int pc = -1;
        if (pcRaw != null) {
            try {
                pc = Integer.parseInt(pcRaw.trim());
            } catch (NumberFormatException ignored) {
                pc = -1;
            }
        }

        Datos d = new Datos();
        d.fresh = motto[0] != null || pc >= 0;
        Store.saveServer(context, motto[0], pc);
        d.motto = motto[0] != null ? motto[0] : Store.getMotto(context);
        d.pcMinutes = pc >= 0 ? pc : Store.getPc(context);
        return d;
    }

    /** Datos cacheados sin tocar la red. */
    public static Datos cached(Context context) {
        Datos d = new Datos();
        d.motto = Store.getMotto(context);
        d.pcMinutes = Store.getPc(context);
        return d;
    }
}
