package es.cosasbuenas;

import java.util.Locale;

public class Fmt {
    /** 613 -> "10h13m", 45 -> "45m", 60 -> "1h00m"; negativo -> "?". */
    public static String minutes(int total) {
        if (total < 0) return "?";
        if (total < 60) return total + "m";
        return (total / 60) + "h" + String.format(Locale.US, "%02d", total % 60) + "m";
    }

    public static String millis(long ms) {
        return minutes((int) (ms / 60000L));
    }
}
