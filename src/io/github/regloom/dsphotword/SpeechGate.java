package io.github.regloom.dsphotword;

/**
 * Cheap check that a trigger capture contains speech, not snoring, noise or silence. It runs
 * before the speaker model, and works without an enrolled voice profile.
 *
 * <p>The capture is cut into 25 ms frames (10 ms step). A frame is voiced when its log-energy is
 * well above the capture's own floor. The keyphrase is the voiced segment (pauses of up to
 * ~150 ms merged) with the most energy above that gate; the capture is speech when this segment
 * has enough voiced frames.
 */
final class SpeechGate {
    private static final int FRAME_LEN = 400;   // 25 ms at 16 kHz
    private static final int FRAME_STEP = 160;  // 10 ms
    /** A frame counts as voiced if its log-energy is this far above the capture's own floor. */
    private static final double VOICED_MARGIN = 1.0;
    static final int MIN_VOICED_FRAMES = 12;    // ~120 ms of speech
    private static final int MAX_GAP_FRAMES = 15; // pauses inside the phrase, ~150 ms

    private SpeechGate() {}

    /** @return true if the capture plausibly contains spoken speech */
    static boolean looksLikeSpeech(short[] pcm) {
        return voicedFrames(pcm) >= MIN_VOICED_FRAMES;
    }

    /** @return the number of voiced frames in the loudest voiced segment of the capture */
    static int voicedFrames(short[] pcm) {
        if (pcm == null || pcm.length < FRAME_LEN) return 0;
        int frames = (pcm.length - FRAME_LEN) / FRAME_STEP + 1;
        double[] logEnergy = new double[frames];
        for (int f = 0; f < frames; f++) {
            int start = f * FRAME_STEP;
            double energy = 0;
            double prev = 0;
            for (int i = 0; i < FRAME_LEN; i++) {
                double sample = pcm[start + i] / 32768.0;
                double pre = sample - 0.97 * prev; // pre-emphasis
                prev = sample;
                energy += pre * pre;
            }
            logEnergy[f] = Math.log(energy + 1e-10);
        }

        double floor = percentile(logEnergy, 0.2);
        double peak = percentile(logEnergy, 0.98);
        double gate = floor + Math.max(VOICED_MARGIN, (peak - floor) * 0.3);
        int bestStart = -1, bestEnd = -1;
        double bestScore = 0;
        int segStart = -1, lastVoiced = -1;
        double segScore = 0;
        for (int i = 0; i <= frames; i++) {
            boolean voiced = i < frames && logEnergy[i] >= gate;
            if (voiced) {
                if (segStart < 0 || i - lastVoiced > MAX_GAP_FRAMES) {
                    if (segStart >= 0 && segScore > bestScore) {
                        bestScore = segScore; bestStart = segStart; bestEnd = lastVoiced;
                    }
                    segStart = i;
                    segScore = 0;
                }
                segScore += logEnergy[i] - gate;
                lastVoiced = i;
            }
        }
        if (segStart >= 0 && segScore > bestScore) {
            bestStart = segStart; bestEnd = lastVoiced;
        }
        int count = 0;
        for (int i = Math.max(0, bestStart); bestStart >= 0 && i <= bestEnd; i++) {
            if (logEnergy[i] >= gate) count++;
        }
        return count;
    }

    /** @return the peak absolute sample value, 0..32768 */
    static int peak(short[] pcm) {
        int peak = 0;
        if (pcm == null) return 0;
        for (short s : pcm) peak = Math.max(peak, Math.abs((int) s));
        return peak;
    }

    private static double percentile(double[] a, double p) {
        if (a.length == 0) return 0;
        double[] c = a.clone();
        java.util.Arrays.sort(c);
        return c[Math.max(0, Math.min(c.length - 1, (int) (p * c.length)))];
    }
}
