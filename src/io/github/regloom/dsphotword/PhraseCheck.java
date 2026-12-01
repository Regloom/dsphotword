package io.github.regloom.dsphotword;

import android.content.Context;
import android.util.Log;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.KeywordSpotter;
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

/**
 * Checks <em>what</em> was said in a trigger capture: a small keyword spotter (sherpa-onnx,
 * zipformer transducer trained on GigaSpeech, assets/kws) looks for "GOOGLE" in it. The DSP
 * fires on many phrases that only sound like "OK Google", and when the owner says them the
 * voice check passes too ("OK" in a conversation).
 *
 * <p>Only "GOOGLE" is searched, not "OK GOOGLE": the DSP history buffer often starts in the
 * middle of "OK", and the whole phrase was then found in 7 of 10 real keyphrases, "GOOGLE" in
 * 10 of 10. Offline tests on 65 captures from the phone, threshold 0.15 and boost 2.5: 10/10
 * real keyphrases accepted; all 4 false triggers that passed the voice check rejected; 1 of 51
 * other false triggers accepted (it failed the voice check). Results were the same for
 * thresholds 0.05-0.20 and boosts 2.5-3.0.
 *
 * <p>The spotter (~5 MB) is loaded at start or on first use and kept, like {@link
 * SpeakerEmbedding}.
 */
final class PhraseCheck {
    private static final String TAG = "DspHotword";
    private static final String DIR = "kws/";
    private static final float THRESHOLD = 0.15f;
    private static final float BOOST = 2.5f;
    /** Silence around the capture: the spotter needs some after the keyword to emit it. */
    private static final int PAD_BEFORE = HotwordAudio.SAMPLE_RATE / 4;
    private static final int PAD_AFTER = HotwordAudio.SAMPLE_RATE;

    private static KeywordSpotter sSpotter;

    private PhraseCheck() {}

    private static synchronized KeywordSpotter spotter(Context context) {
        if (sSpotter == null) {
            long start = System.currentTimeMillis();
            OnlineTransducerModelConfig transducer = new OnlineTransducerModelConfig();
            transducer.setEncoder(DIR + "encoder.int8.onnx");
            transducer.setDecoder(DIR + "decoder.int8.onnx");
            transducer.setJoiner(DIR + "joiner.int8.onnx");
            OnlineModelConfig model = new OnlineModelConfig();
            model.setTransducer(transducer);
            model.setTokens(DIR + "tokens.txt");
            model.setNumThreads(1);
            model.setProvider("cpu");
            FeatureConfig feat = new FeatureConfig();
            feat.setSampleRate(HotwordAudio.SAMPLE_RATE);
            feat.setFeatureDim(80);
            KeywordSpotterConfig config = new KeywordSpotterConfig();
            config.setFeatConfig(feat);
            config.setModelConfig(model);
            config.setKeywordsFile(DIR + "keywords.txt");
            config.setKeywordsThreshold(THRESHOLD);
            config.setKeywordsScore(BOOST);
            sSpotter = new KeywordSpotter(context.getAssets(), config);
            Log.i(TAG, "keyword model loaded in " + (System.currentTimeMillis() - start) + " ms");
        }
        return sSpotter;
    }

    static void preload(Context context) {
        spotter(context);
    }

    static synchronized void release() {
        if (sSpotter != null) {
            sSpotter.release();
            sSpotter = null;
            Log.i(TAG, "keyword model released");
        }
    }

    /** @return the keyword found in 16 kHz PCM16 audio, or null if there is none */
    static synchronized String find(Context context, short[] pcm) {
        KeywordSpotter spotter = spotter(context);
        float[] samples = new float[PAD_BEFORE + pcm.length + PAD_AFTER];
        for (int i = 0; i < pcm.length; i++) {
            samples[PAD_BEFORE + i] = pcm[i] / 32768f;
        }
        OnlineStream stream = spotter.createStream("");
        try {
            stream.acceptWaveform(samples, HotwordAudio.SAMPLE_RATE);
            stream.inputFinished();
            while (spotter.isReady(stream)) {
                spotter.decode(stream);
                String keyword = spotter.getResult(stream).getKeyword();
                if (keyword != null && !keyword.isEmpty()) {
                    return keyword;
                }
            }
            return null;
        } finally {
            stream.release();
        }
    }
}
