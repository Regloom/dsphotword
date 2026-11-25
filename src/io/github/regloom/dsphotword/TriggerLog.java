package io.github.regloom.dsphotword;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Journal of the last DSP triggers in files/triggers.log, one line per trigger: when it fired,
 * what the checks measured and what was decided. Logcat rotates within hours, so this is what
 * tells a false trigger apart afterwards (`adb shell su -c cat .../files/triggers.log`).
 */
final class TriggerLog {
    private static final String TAG = "DspHotword";
    static final String FILE = "triggers.log";
    private static final int KEEP_LINES = 200;
    /** The file is cut back to KEEP_LINES once it reaches this many lines. */
    private static final int TRIM_AT = 250;

    private TriggerLog() {}

    /** One trigger being decided; fields are filled in as the checks run. */
    static final class Entry {
        final long wallMs = System.currentTimeMillis();
        final long startMs;
        private final StringBuilder mFields = new StringBuilder();

        Entry(long startElapsedMs) {
            startMs = startElapsedMs;
        }

        Entry put(String key, Object value) {
            mFields.append(' ').append(key).append('=').append(value);
            return this;
        }

        Entry putFloat(String key, float value) {
            return put(key, (Object) String.format(Locale.ROOT, "%.3f", value));
        }
    }

    /**
     * Writes the entry with its decision.
     * @param decision "launch" or "reject"
     * @param reason the branch that decided, e.g. "owner", "not-speech", "no-capture"
     */
    static synchronized void write(Context context, Entry entry, String decision, String reason) {
        long ms = android.os.SystemClock.elapsedRealtime() - entry.startMs;
        String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
                .format(new Date(entry.wallMs))
                + " " + decision + " reason=" + reason + entry.mFields + " ms=" + ms;
        Log.i(TAG, "trigger: " + line);
        File file = new File(context.getFilesDir(), FILE);
        try {
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
            List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            if (lines.size() >= TRIM_AT) {
                List<String> tail = new ArrayList<>(
                        lines.subList(lines.size() - KEEP_LINES, lines.size()));
                Files.write(file.toPath(), tail, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            Log.w(TAG, "Can't write " + FILE, e);
        }
    }

    /** @return the timestamp used to name the capture files of an entry */
    static String captureName(Entry entry, String kind) {
        return new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT)
                .format(new Date(entry.wallMs)) + "-" + kind + ".wav";
    }
}
