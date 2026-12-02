package es.cosasbuenas;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Copia en ficheros de texto (un fichero por día) el tiempo de pantalla, para que otras
 * herramientas (p. ej. sincronización) puedan leerlo.
 * Se escribe en /vroddon/data/skyneta si Android lo permite y, siempre, en la carpeta propia
 * de la app (Android/data/es.cosasbuenas/files/skyneta), que no necesita permisos.
 */
public class Preservation {
    public static void saveScreenTimeToFile(Context context, int totalMinutes) {
        String fileName = Store.dayKey(System.currentTimeMillis()) + ".txt";
        byte[] content = String.valueOf(totalMinutes).getBytes();

        write(new File(Environment.getExternalStorageDirectory(), "vroddon/data/skyneta"), fileName, content);
        File own = context.getExternalFilesDir("skyneta");
        if (own != null) write(own, fileName, content);
    }

    private static void write(File folder, String fileName, byte[] content) {
        try {
            if (!folder.exists() && !folder.mkdirs()) return;
            try (FileOutputStream fos = new FileOutputStream(new File(folder, fileName))) {
                fos.write(content);
                fos.flush();
            }
        } catch (IOException | SecurityException e) {
            Log.w("Skyneta", "No se pudo escribir en " + folder + ": " + e.getMessage());
        }
    }
}
