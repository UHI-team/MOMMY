package mommy.client.ui;

import java.util.Random;

import javax.sound.sampled.AudioFormat;

/**
 * 효과음 합성기. 외부 소리 파일 없이 사인파·잡음을 직접 계산해서 소리를 만든다.
 * 결과는 16비트·모노·22050Hz PCM 바이트 배열(리틀 엔디언)이고, SoundManager 가 Clip 에 담아 재생한다.
 *
 * 만드는 법 요약
 *  - 사인파: sin(2π·f·t). 여러 개를 더하면 화음·배음이 된다.
 *  - 포락선(envelope): 소리 크기를 시간에 따라 곱해 준다 (예: exp(-t·k) 는 점점 작아짐).
 *  - 잡음: 난수. 앞 값과 섞으면(저역 통과) 바람 소리처럼 부드러워진다.
 *  - 반복(loop) 소리: 주파수를 "길이 동안 정확히 정수 번 도는 값"으로 골라 끝과 처음이 이어지게 했다.
 *
 * 담당: 연출·UI팀
 */
public final class SoundSynth {

    /** 표본 추출률 (초당 샘플 수) */
    public static final int SAMPLE_RATE = 22050;
    /** 모든 합성 소리의 형식: 22050Hz, 16비트, 모노, 부호 있음, 리틀 엔디언 */
    public static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

    private static final double TAU = Math.PI * 2;

    private SoundSynth() {
    }

    /** 초 → 샘플 개수 */
    public static int samples(double seconds) {
        return (int) Math.round(seconds * SAMPLE_RATE);
    }

    /** 이름으로 합성 (SoundManager 가 부름) */
    public static byte[] make(SoundManager.Sfx sfx) {
        return switch (sfx) {
            case DRONE -> drone();
            case HEARTBEAT -> heartbeat();
            case JUMPSCARE -> jumpscare();
            case MOMMY -> mommyMotif();
            case CHIME -> chime();
            case CLEAR -> clearJingle();
            case RING -> phoneRing();
        };
    }

    // ------------------------------------------------------------------
    // 소리들
    // ------------------------------------------------------------------

    /** 등반 배경음: 8초짜리 낮은 웅웅거림 + 바람 (반복 재생용) */
    public static byte[] drone() {
        double len = 8.0;
        int n = samples(len);
        double[] wind = loopedNoise(n, samples(0.5), 0.015, 11);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            // 8초 동안 정수 번 도는 주파수만 써서 반복할 때 끊기지 않게 한다 (예: 55Hz × 8초 = 440번)
            double lfo = 0.65 + 0.35 * Math.sin(TAU * 0.125 * t);
            double tone = 0.45 * Math.sin(TAU * 55.0 * t)
                    + 0.25 * Math.sin(TAU * 82.5 * t + 0.4 * Math.sin(TAU * 0.25 * t))
                    + 0.16 * Math.sin(TAU * 110.25 * t)
                    + 0.07 * Math.sin(TAU * 164.875 * t);
            double gust = 0.5 + 0.5 * Math.sin(TAU * 0.375 * t);
            out[i] = 0.30 * tone * lfo + 0.9 * wind[i] * gust;
        }
        return toBytes(out, 0.55);
    }

    /** 심장 박동 한 번(쿵-쿵), 0.95초. 위협 동안 반복 재생 */
    public static byte[] heartbeat() {
        int n = samples(0.95);
        double[] out = new double[n];
        addThump(out, 0.00, 1.0);
        addThump(out, 0.26, 0.7);
        return toBytes(out, 0.95);
    }

    /** 점프스케어: 갑자기 터지는 잡음 + 긁는 듯한 높은 소리, 1.4초 */
    public static byte[] jumpscare() {
        int n = samples(1.4);
        double[] out = new double[n];
        Random rnd = new Random(7);
        double screechPhase = 0;
        double[] chordPhase = new double[3];
        double[] chord = {311.1, 329.6, 466.2}; // 서로 부딪히는 음
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double env = Math.min(1, t / 0.004) * Math.exp(-t * 1.7);
            double noise = rnd.nextDouble() * 2 - 1;
            double f = 900 - 420 * t + 70 * Math.sin(TAU * 7 * t);
            screechPhase += f / SAMPLE_RATE;
            double screech = 2 * (screechPhase % 1.0) - 1; // 톱니파
            double c = 0;
            for (int k = 0; k < 3; k++) {
                chordPhase[k] += chord[k] / SAMPLE_RATE;
                c += 2 * (chordPhase[k] % 1.0) - 1;
            }
            double v = 0.45 * noise + 0.35 * screech + 0.25 * c / 3;
            out[i] = Math.tanh(1.8 * v) * env; // tanh 로 부드럽게 찌그러뜨림
        }
        return toBytes(out, 1.0);
    }

    /**
     * "마미~" 대신 쓰는 섬뜩한 두 음 모티프 (약 2.6초).
     * 짧은 높은 음("마") 다음, 떨리며 내려가는 긴 음("미~"). 메아리를 더했다.
     */
    public static byte[] mommyMotif() {
        int n = samples(2.6);
        double[] dry = new double[n];
        addVoice(dry, 0.00, 0.40, 659.3, 659.3, 0.9);  // E5 "마"
        addVoice(dry, 0.48, 1.30, 698.5, 587.3, 1.0);  // F5 → D5 로 미끄러지는 "미~"
        double[] out = echo(dry, 0.23, 0.42, 3);
        return toBytes(out, 0.8);
    }

    /** 체크포인트 차임: 종소리 두 번, 1.6초 */
    public static byte[] chime() {
        int n = samples(1.6);
        double[] out = new double[n];
        addBell(out, 0.00, 880.0, 0.8);
        addBell(out, 0.18, 1318.5, 0.6);
        return toBytes(out, 0.7);
    }

    /** 클리어: 부드럽게 올라가는 아르페지오, 2.6초 */
    public static byte[] clearJingle() {
        int n = samples(2.6);
        double[] out = new double[n];
        double[] notes = {523.3, 659.3, 784.0, 1046.5}; // 도 미 솔 도
        for (int k = 0; k < notes.length; k++) {
            addSoftNote(out, k * 0.18, 2.6 - k * 0.18, notes[k], 0.55);
        }
        return toBytes(out, 0.75);
    }

    /** 옛날 전화벨 (따르릉 두 번), 2.4초 */
    public static byte[] phoneRing() {
        int n = samples(2.4);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            boolean on = (t < 0.4) || (t >= 0.6 && t < 1.0);
            if (!on) continue;
            double clapper = (Math.sin(TAU * 20 * t) > 0) ? 1.0 : 0.55; // 종을 두드리는 떨림
            out[i] = 0.5 * (Math.sin(TAU * 440 * t) + Math.sin(TAU * 480 * t)) * clapper;
        }
        return toBytes(out, 0.6);
    }

    // ------------------------------------------------------------------
    // 부품
    // ------------------------------------------------------------------

    /** 낮게 "쿵" 하는 소리 하나 (주파수가 빠르게 내려감) */
    private static void addThump(double[] out, double start, double amp) {
        int s0 = samples(start);
        int len = samples(0.22);
        double phase = 0;
        for (int i = 0; i < len && s0 + i < out.length; i++) {
            double t = i / (double) SAMPLE_RATE;
            double env = Math.exp(-t * 26) * (1 - Math.exp(-t * 450));
            double f = 46 + 34 * Math.exp(-t * 24);
            phase += f / SAMPLE_RATE;
            out[s0 + i] += amp * env * Math.sin(TAU * phase);
        }
    }

    /** 떨림(비브라토)이 있는 목소리 비슷한 음. 시작 주파수 f0 에서 f1 로 미끄러진다 */
    private static void addVoice(double[] out, double start, double dur, double f0, double f1, double amp) {
        int s0 = samples(start);
        int len = samples(dur);
        double p1 = 0, p2 = 0;
        for (int i = 0; i < len && s0 + i < out.length; i++) {
            double t = i / (double) SAMPLE_RATE;
            double k = t / dur;
            double f = f0 + (f1 - f0) * k * k;
            double vib = 1 + 0.012 * k * Math.sin(TAU * 5.5 * t);
            p1 += f * vib / SAMPLE_RATE;
            p2 += f * vib * 1.0035 / SAMPLE_RATE; // 살짝 어긋난 두 번째 목소리 (서늘한 느낌)
            double wave = Math.sin(TAU * p1) + 0.3 * Math.sin(TAU * 2 * p1) + 0.12 * Math.sin(TAU * 3 * p1)
                    + 0.6 * Math.sin(TAU * p2);
            double env = Math.min(1, t / 0.04) * Math.min(1, (dur - t) / 0.25);
            out[s0 + i] += amp * 0.45 * wave * env;
        }
    }

    /** 종소리: 정수배가 아닌 배음을 섞고, 높은 배음일수록 빨리 사라지게 */
    private static void addBell(double[] out, double start, double f, double amp) {
        double[] ratio = {1.0, 2.0, 2.76, 5.4};
        double[] gain = {1.0, 0.5, 0.35, 0.15};
        int s0 = samples(start);
        for (int i = 0; s0 + i < out.length; i++) {
            double t = i / (double) SAMPLE_RATE;
            double v = 0;
            for (int k = 0; k < ratio.length; k++) {
                v += gain[k] * Math.exp(-t * (3.0 + k * 2.0)) * Math.sin(TAU * f * ratio[k] * t);
            }
            out[s0 + i] += amp * 0.5 * v * Math.min(1, t / 0.002);
        }
    }

    /** 부드럽게 울리다 사라지는 음 */
    private static void addSoftNote(double[] out, double start, double dur, double f, double amp) {
        int s0 = samples(start);
        int len = samples(dur);
        for (int i = 0; i < len && s0 + i < out.length; i++) {
            double t = i / (double) SAMPLE_RATE;
            double env = Math.min(1, t / 0.02) * Math.exp(-t * 1.6);
            double v = Math.sin(TAU * f * t) + 0.25 * Math.sin(TAU * 2 * f * t);
            out[s0 + i] += amp * 0.5 * v * env;
        }
    }

    /**
     * 끝과 처음이 자연스럽게 이어지는 저역 통과 잡음 (바람 소리).
     * 길이보다 fade 만큼 더 만들고, 넘친 꼬리를 앞부분에 겹쳐 섞어서 이음매를 없앤다.
     */
    private static double[] loopedNoise(int n, int fade, double smooth, long seed) {
        Random rnd = new Random(seed);
        double[] raw = new double[n + fade];
        double v = 0;
        for (int i = 0; i < raw.length; i++) {
            v += smooth * ((rnd.nextDouble() * 2 - 1) - v);
            raw[i] = v * 6;
        }
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            if (i < fade) {
                double k = i / (double) fade;
                out[i] = raw[i] * k + raw[n + i] * (1 - k);
            } else {
                out[i] = raw[i];
            }
        }
        return out;
    }

    /** 메아리: delay 초 뒤에 feedback 배 크기로 repeats 번 더한다 */
    private static double[] echo(double[] in, double delay, double feedback, int repeats) {
        double[] out = in.clone();
        int d = samples(delay);
        double gain = 1;
        for (int r = 1; r <= repeats; r++) {
            gain *= feedback;
            for (int i = 0; i + r * d < out.length; i++) {
                out[i + r * d] += in[i] * gain;
            }
        }
        return out;
    }

    /**
     * -1~1 실수 배열을 16비트 PCM 바이트로 바꾼다.
     * 가장 큰 값이 peak 가 되도록 크기를 맞추고(정규화), 범위를 넘으면 자른다.
     */
    static byte[] toBytes(double[] samples, double peak) {
        double max = 1e-9;
        for (double s : samples) max = Math.max(max, Math.abs(s));
        double scale = peak / max;
        byte[] out = new byte[samples.length * 2];
        for (int i = 0; i < samples.length; i++) {
            double s = Math.max(-1, Math.min(1, samples[i] * scale));
            short v = (short) Math.round(s * 32767);
            out[2 * i] = (byte) (v & 0xff);
            out[2 * i + 1] = (byte) ((v >> 8) & 0xff);
        }
        return out;
    }
}
