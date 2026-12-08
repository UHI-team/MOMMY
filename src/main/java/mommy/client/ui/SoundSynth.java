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
            case SHOVE -> shove();
            case GAMEOVER -> gameOver();
            case SLAM -> doorSlam();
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

    /** 인형을 밀어냄: 묵직한 "쿵" 두 번 + 올라가는 "휙" (0.8초) */
    public static byte[] shove() {
        int n = samples(0.8);
        double[] out = new double[n];
        addThump(out, 0.0, 1.0);
        addThump(out, 0.09, 0.6);
        Random rnd = new Random(23);
        double v = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double k = Math.min(1, t / 0.7);
            double smooth = 0.03 + 0.3 * k;
            v += smooth * ((rnd.nextDouble() * 2 - 1) - v);
            out[i] += 0.6 * v * Math.sin(Math.PI * k) * Math.min(1, t / 0.05);
        }
        return toBytes(out, 0.85);
    }

    /** 게임오버: 쿵 + 낮게 미끄러져 내려가는 두 음과 떨리는 웅웅거림 (2.2초) */
    public static byte[] gameOver() {
        int n = samples(2.2);
        double[] out = new double[n];
        addThump(out, 0.0, 1.0);
        double p1 = 0, p2 = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double k = t / 2.2;
            double f1 = 164.8 * Math.pow(0.5, k * 1.2), f2 = 155.6 * Math.pow(0.5, k * 1.2); // 부딪히는 두 음이 함께 내려감
            p1 += f1 / SAMPLE_RATE;
            p2 += f2 / SAMPLE_RATE;
            double trem = 0.75 + 0.25 * Math.sin(TAU * 6 * t);
            double env = Math.min(1, t / 0.06) * Math.pow(1 - k, 1.4);
            out[i] += 0.5 * trem * env * (Math.sin(TAU * p1) + 0.8 * Math.sin(TAU * p2) + 0.25 * Math.sin(TAU * 2 * p1));
        }
        return toBytes(echo(out, 0.3, 0.3, 2), 0.8);
    }

    // ------------------------------------------------------------------
    // 조작 소리 (망치·항아리). 진짜 녹음(sound/<이름>.wav)이 오기 전까지 쓰는 임시 소리
    // ------------------------------------------------------------------

    /**
     * 조작 소리 하나를 합성한다. 이름은 게임플레이의 ClimbSounds 와 같다.
     * variant(0~3)마다 높낮이를 조금씩 바꿔서 같은 소리가 연달아 나도 덜 단조롭게 한다.
     */
    public static byte[] game(String name, int variant) {
        if ("catch".equals(name)) return jumpscare(); // 붙잡힘 비명 파일(catch1~3.wav)이 없을 때
        byte[] escape3d = escapeGame(name, variant);
        if (escape3d != null) return escape3d;
        int us = name.indexOf('_');
        if (us > 0 && !name.startsWith("btn") && !name.startsWith("gate") && !name.startsWith("lift") && !name.startsWith("bridge")
                && !name.startsWith("hammer") && !name.startsWith("pot")) {
            name = name.substring(0, us); // 재질 소리 파일이 없으면 원래 소리 (hit_metal → hit)
        }
        Random rnd = new Random(name.hashCode() * 31L + variant);
        double pitch = 1 + (variant - 1.5) * 0.07;
        return switch (name) {
            case "hit" -> knock(0.09, 520 * pitch, rnd, 0.55);
            case "hardhit" -> hardKnock(pitch, rnd);
            case "clunk" -> potClunk(pitch, rnd);
            case "scrape" -> scrape(0.32, rnd, 0.35);
            case "impact" -> scrape(0.14, rnd, 0.40);
            case "whoosh" -> whoosh(rnd);
            case "jump" -> grunt(pitch);
            case "fall" -> fallCry();
            case "splash" -> splash(rnd);
            // 대개편: 정상의 큰 망치·항아리 깨기
            case "hammer_pick" -> hammerPick(pitch, rnd);
            case "hammer_drop" -> hammerDrop(pitch, rnd);
            case "pot_crack" -> potCrack(pitch, rnd);
            case "pot_break" -> potBreak(rnd);
            default -> knock(0.08, 400 * pitch, rnd, 0.45);
        };
    }

    // ------------------------------------------------------------------
    // 3D 탈출: 발소리·착지·휘두르기·주먹 (step_재질, land_재질, swing, punch_분류 파일이 오기 전 임시. 3D 팀)
    // ------------------------------------------------------------------

    /** 3D 탈출 소리면 합성해서, 아니면 null */
    private static byte[] escapeGame(String name, int variant) {
        Random rnd = new Random(name.hashCode() * 31L + variant);
        double pitch = 1 + (variant - 1.5) * 0.06;
        if (name.startsWith("step_")) return footstep(name.substring(5), false, pitch, rnd);
        if (name.startsWith("land_")) return footstep(name.substring(5), true, pitch, rnd);
        if (name.equals("swing")) return swish(pitch, rnd);
        if (name.startsWith("punch_")) return punch(name.substring(6), pitch, rnd);
        return switch (name) {
            case "hb" -> heartBeatOnce(pitch);
            case "breath" -> breath(pitch, rnd);
            case "doll_step" -> dollStep(pitch, rnd);
            case "giggle" -> giggle(pitch, rnd);
            case "snip" -> snip(pitch, rnd);
            case "stinger" -> stinger(pitch, rnd);
            case "whisper" -> whisper(pitch, rnd);
            case "creak" -> creak(pitch, rnd);
            case "distant_bang" -> distantBang(pitch, rnd);
            case "buzz" -> buzz(rnd);
            case "key_insert" -> keyInsert(pitch, rnd);
            default -> null;
        };
    }

    // ------------------------------------------------------------------
    // 3D 탈출 공포 연출 (파일이 없을 때 합성)
    // ------------------------------------------------------------------

    /** 심장 한 번: 쿵-쿵 (lub-dub), 아주 낮게 */
    private static byte[] heartBeatOnce(double pitch) {
        double[] out = new double[samples(0.55)];
        addThump(out, 0, 1.0 * pitch);
        addThump(out, 0.16, 0.65);
        return toBytes(echo(out, 0.03, 0.25, 2), 0.95);
    }

    /** 헐떡임: 숨 들이쉬고 내쉬는 거친 잡음 두 번 */
    private static byte[] breath(double pitch, Random rnd) {
        double dur = 0.95 / pitch;
        int n = samples(dur);
        double[] out = new double[n];
        double lo = 0, bp = 0;
        for (int i = 0; i < n; i++) {
            double k = i / (double) n;
            double x = rnd.nextDouble() * 2 - 1;
            lo += 0.18 * (x - lo);
            bp += 0.6 * ((x - lo) - bp);
            // 들숨(짧고 높게) 0~0.35, 날숨(길고 낮게) 0.42~1
            double in = k < 0.35 ? Math.sin(Math.PI * k / 0.35) : 0;
            double ex = k > 0.42 ? Math.sin(Math.PI * (k - 0.42) / 0.58) : 0;
            out[i] = in * 0.55 * bp + ex * (0.6 * lo + 0.35 * bp);
        }
        return toBytes(out, 0.5);
    }

    /** 인형 발소리: 작은 나무·도자기 딸깍 + 삐걱 */
    private static byte[] dollStep(double pitch, Random rnd) {
        int n = samples(0.18);
        double[] out = new double[n];
        double hi = 0;
        double f = (900 + rnd.nextDouble() * 500) * pitch;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            hi += 0.6 * (x - hi);
            out[i] = 0.6 * Math.sin(TAU * f * t) * Math.exp(-t * 70) + 0.4 * hi * Math.exp(-t * 160)
                    + 0.35 * Math.sin(TAU * 140 * pitch * t) * Math.exp(-t * 45);
        }
        return toBytes(out, 0.55);
    }

    /** 아이 같은 킥킥 웃음: 높은 목소리 짧게 서너 번, 메아리 */
    private static byte[] giggle(double pitch, Random rnd) {
        double[] out = new double[samples(1.4)];
        int count = 3 + rnd.nextInt(2);
        double f = (520 + rnd.nextDouble() * 120) * pitch;
        for (int i = 0; i < count; i++) {
            double st = i * (0.13 + rnd.nextDouble() * 0.03);
            addVoice(out, st, 0.1, f * (1.06 - i * 0.04), f * (0.92 - i * 0.04), 0.7 - i * 0.1);
        }
        return toBytes(echo(out, 0.21, 0.35, 3), 0.55);
    }

    /** 큰 가위가 싹둑: 쇠 스치는 소리 + 날카로운 딱 */
    private static byte[] snip(double pitch, Random rnd) {
        int n = samples(0.45);
        double[] out = new double[n];
        double hi = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            hi += 0.7 * (x - hi);
            double scrape = t < 0.22 ? hi * 0.35 * Math.sin(Math.PI * t / 0.22) * (0.6 + 0.4 * Math.sin(TAU * 3100 * pitch * t)) : 0;
            double clack = t > 0.22 ? (0.8 * Math.sin(TAU * 2350 * pitch * t) + 0.5 * Math.sin(TAU * 4100 * pitch * t)) * Math.exp(-(t - 0.22) * 55) : 0;
            out[i] = scrape + clack;
        }
        return toBytes(echo(out, 0.09, 0.3, 2), 0.7);
    }

    /** 스팅어: 날카로운 현이 긁히는 불협화음이 확 커졌다 사라짐 (놀람) */
    private static byte[] stinger(double pitch, Random rnd) {
        double dur = 1.6;
        int n = samples(dur);
        double[] out = new double[n];
        double[] fs = {880 * pitch, 932 * pitch, 1245 * pitch, 1318 * pitch, 466 * pitch};
        double[] ph = new double[fs.length];
        double hi = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double env = Math.min(1, t / 0.015) * Math.exp(-t * 2.2);
            double v = 0;
            for (int k = 0; k < fs.length; k++) {
                double vib = 1 + 0.02 * Math.sin(TAU * (6 + k) * t);
                ph[k] += fs[k] * vib / SAMPLE_RATE;
                double saw = 2 * (ph[k] - Math.floor(ph[k] + 0.5));
                v += saw * (k == fs.length - 1 ? 0.6 : 0.3);
            }
            double x = rnd.nextDouble() * 2 - 1;
            hi += 0.5 * (x - hi);
            out[i] = env * (v + 0.5 * hi * Math.exp(-t * 9));
        }
        addThump(out, 0, 1.4);
        return toBytes(echo(out, 0.17, 0.3, 3), 0.95);
    }

    /** 속삭임: 숨소리 섞인 짧은 음절들 (알아들을 수 없게) */
    private static byte[] whisper(double pitch, Random rnd) {
        double dur = 1.8;
        int n = samples(dur);
        double[] out = new double[n];
        double lo = 0, bp = 0;
        int syll = 4 + rnd.nextInt(3);
        double[] starts = new double[syll];
        for (int k = 0; k < syll; k++) starts[k] = 0.1 + k * (dur - 0.3) / syll + rnd.nextDouble() * 0.05;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            lo += 0.25 * (x - lo);
            bp += 0.45 * ((x - lo) - bp);
            double env = 0;
            for (double st : starts) {
                double u = (t - st) / 0.17;
                if (u > 0 && u < 1) env = Math.max(env, Math.sin(Math.PI * u));
            }
            double formant = 1 + 0.6 * Math.sin(TAU * (330 + 90 * Math.sin(t * 7)) * pitch * t);
            out[i] = env * bp * formant;
        }
        return toBytes(echo(out, 0.25, 0.4, 3), 0.42);
    }

    /** 문 삐걱: 느리게 떨리는 마찰음 */
    private static byte[] creak(double pitch, Random rnd) {
        double dur = 1.1 + rnd.nextDouble() * 0.6;
        int n = samples(dur);
        double[] out = new double[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double k = t / dur;
            double f = (180 + 140 * Math.sin(Math.PI * k) + 30 * Math.sin(TAU * 3 * t)) * pitch;
            ph += f / SAMPLE_RATE;
            double stick = 0.5 + 0.5 * Math.sin(TAU * 23 * t + Math.sin(TAU * 5 * t) * 2); // 끼익끼익 끊김
            double saw = 2 * (ph - Math.floor(ph + 0.5));
            out[i] = saw * stick * Math.sin(Math.PI * k) * 0.6 + (rnd.nextDouble() - 0.5) * 0.05;
        }
        return toBytes(echo(out, 0.19, 0.35, 2), 0.4);
    }

    /** 먼 데서 쿵: 낮고 둔한 충격 + 긴 울림 */
    private static byte[] distantBang(double pitch, Random rnd) {
        double[] out = new double[samples(1.6)];
        addThump(out, 0, 1.0);
        if (rnd.nextBoolean()) addThump(out, 0.32 + rnd.nextDouble() * 0.2, 0.6);
        double lo = 0;
        for (int i = 0; i < samples(0.4); i++) {
            double t = i / (double) SAMPLE_RATE;
            lo += 0.05 * ((rnd.nextDouble() * 2 - 1) - lo);
            out[i] += lo * 2.5 * Math.exp(-t * 9);
        }
        return toBytes(echo(out, 0.27 / pitch, 0.45, 4), 0.7);
    }

    /** 형광등 지지직 (전등이 나갈 때) */
    private static byte[] buzz(Random rnd) {
        int n = samples(0.7);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double hum = Math.sin(TAU * 120 * t) + 0.5 * Math.sin(TAU * 240 * t) + 0.3 * Math.sin(TAU * 360 * t);
            double crackle = rnd.nextDouble() < 0.02 ? (rnd.nextDouble() * 2 - 1) * 3 : 0;
            double gate = rnd.nextDouble() < 0.5 ? 1 : 0.3;
            out[i] = (hum * 0.3 * gate + crackle) * Math.exp(-t * 3);
        }
        return toBytes(out, 0.4);
    }

    /** 열쇠를 자물쇠에 꽂고 돌림: 사각 + 철컥 */
    private static byte[] keyInsert(double pitch, Random rnd) {
        int n = samples(0.6);
        double[] out = new double[n];
        double hi = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            hi += 0.6 * (x - hi);
            double slide = t < 0.18 ? hi * 0.3 * Math.sin(Math.PI * t / 0.18) : 0;
            double clunk = t > 0.3 ? (0.8 * Math.sin(TAU * 1250 * pitch * t) + 0.5 * Math.sin(TAU * 2900 * pitch * t)) * Math.exp(-(t - 0.3) * 40)
                    + 0.6 * Math.sin(TAU * 160 * t) * Math.exp(-(t - 0.3) * 30) : 0;
            out[i] = slide + clunk;
        }
        return toBytes(out, 0.75);
    }

    /**
     * 발소리: 낮은 쿵(무게) + 재질 색(나무 통통, 타일 딱, 카펫 퍽, 콘크리트 싹, 쇠 땡, 자갈 사각사각).
     * 착지(land)는 더 길고 묵직하게.
     */
    private static byte[] footstep(String floor, boolean land, double pitch, Random rnd) {
        double dur = land ? 0.3 : 0.16;
        int n = samples(dur);
        double[] out = new double[n];
        double thump = land ? 1.0 : 0.55;
        double lo = 0, hi = 0, ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            lo += 0.08 * (x - lo);          // 낮은 잡음
            hi += 0.5 * (x - hi);           // 밝은 잡음
            double f = (land ? 70 : 95) * pitch * (1 + 0.6 * Math.exp(-t * 40));
            ph += f / SAMPLE_RATE;
            double body = Math.sin(TAU * ph) * Math.exp(-t * (land ? 18 : 34)) * thump;
            double color = switch (floor) {
                case "wood" -> 0.55 * Math.sin(TAU * 210 * pitch * t) * Math.exp(-t * 38) + 0.25 * hi * Math.exp(-t * 90);
                case "tile" -> 0.5 * hi * Math.exp(-t * 140) + 0.3 * Math.sin(TAU * 1450 * pitch * t) * Math.exp(-t * 70);
                case "carpet" -> 0.45 * lo * Math.exp(-t * 30);
                case "metal" -> 0.35 * (Math.sin(TAU * 620 * pitch * t) + 0.6 * Math.sin(TAU * 1370 * pitch * t)) * Math.exp(-t * 14)
                        + 0.2 * hi * Math.exp(-t * 120);
                case "gravel" -> {
                    double grains = rnd.nextDouble() < 0.05 ? 1.0 : 0.25;
                    yield 0.6 * (hi - lo) * grains * Math.exp(-t * (land ? 9 : 16));
                }
                default -> 0.4 * (hi - lo) * Math.exp(-t * 60) + 0.15 * lo * Math.exp(-t * 25); // concrete
            };
            double attack = Math.min(1, t / 0.003);
            out[i] = attack * (body * (floor.equals("carpet") ? 0.7 : 1) + color);
        }
        return toBytes(out, land ? 0.75 : 0.5);
    }

    /** 휙: 짧은 바람 소리 (팔 휘두르기) */
    private static byte[] swish(double pitch, Random rnd) {
        double dur = 0.2 / pitch;
        int n = samples(dur);
        double[] out = new double[n];
        double v = 0, w = 0;
        for (int i = 0; i < n; i++) {
            double k = i / (double) n;
            double bright = 0.05 + 0.4 * Math.sin(Math.PI * Math.min(1, k * 1.3));
            v += bright * ((rnd.nextDouble() * 2 - 1) - v);
            w += 0.02 * (v - w);
            out[i] = (v - w) * Math.pow(Math.sin(Math.PI * k), 1.5);
        }
        return toBytes(out, 0.45);
    }

    /** 주먹이 닿는 소리: 둔탁한 퍽 + 분류 색 (나무 똑, 쇠 땡, 상자 툭, 벽 퍽, 천 푹, 플라스틱 딱) */
    private static byte[] punch(String kind, double pitch, Random rnd) {
        double dur = kind.equals("metal") ? 0.4 : 0.2;
        int n = samples(dur);
        double[] out = new double[n];
        addThump(out, 0, kind.equals("soft") ? 0.6 : 0.9);
        double lo = 0, hi = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            lo += 0.06 * (x - lo);
            hi += 0.5 * (x - hi);
            out[i] += switch (kind) {
                case "wood" -> 0.6 * Math.sin(TAU * 330 * pitch * t) * Math.exp(-t * 30) + 0.3 * hi * Math.exp(-t * 150);
                case "metal" -> 0.45 * (Math.sin(TAU * 540 * pitch * t) + 0.7 * Math.sin(TAU * 1180 * pitch * t)
                        + 0.4 * Math.sin(TAU * 2210 * pitch * t)) * Math.exp(-t * 9) + 0.3 * hi * Math.exp(-t * 200);
                case "box" -> 0.5 * (hi - lo) * Math.exp(-t * 45) + 0.4 * Math.sin(TAU * 160 * pitch * t) * Math.exp(-t * 35);
                case "soft" -> 0.5 * lo * Math.exp(-t * 28);
                case "plastic" -> 0.5 * Math.sin(TAU * 820 * pitch * t) * Math.exp(-t * 60) + 0.35 * hi * Math.exp(-t * 180);
                default -> 0.35 * (hi - lo) * Math.exp(-t * 70) + 0.25 * lo * Math.exp(-t * 30); // wall
            };
        }
        return toBytes(out, 0.7);
    }

    /** 톡: 짧게 꺾이며 사라지는 음 + 처음 몇 ms 딸깍하는 잡음 (망치가 바위에 가볍게 닿음) */
    private static byte[] knock(double dur, double f, Random rnd, double peak) {
        int n = samples(dur);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double click = t < 0.008 ? (rnd.nextDouble() * 2 - 1) * (1 - t / 0.008) : 0;
            out[i] = Math.exp(-t * 45) * Math.sin(TAU * f * t * (1 - 0.3 * t)) + 0.6 * click;
        }
        return toBytes(out, peak);
    }

    /** 쿵·깡: 낮은 쿵 + 쇠붙이가 울리는 소리 (망치가 세게 부딪힘) */
    private static byte[] hardKnock(double pitch, Random rnd) {
        int n = samples(0.32);
        double[] out = new double[n];
        addThump(out, 0, 1.0);
        double[] ring = {760 * pitch, 1310 * pitch, 2050 * pitch};
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double metal = 0;
            for (int k = 0; k < ring.length; k++) metal += Math.sin(TAU * ring[k] * t) / (k + 1);
            double noise = t < 0.015 ? (rnd.nextDouble() * 2 - 1) * (1 - t / 0.015) : 0;
            out[i] += 0.5 * metal * Math.exp(-t * 14) + 0.5 * noise;
        }
        return toBytes(out, 0.8);
    }

    /** 둔탁한 도자기 소리: 낮게 떨어지는 음 + 항아리 몸통 울림 (착지) */
    private static byte[] potClunk(double pitch, Random rnd) {
        int n = samples(0.26);
        double[] out = new double[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double f = (70 + 40 * Math.exp(-t * 30)) * pitch;
            phase += f / SAMPLE_RATE;
            double body = Math.sin(TAU * 265 * pitch * t) * Math.exp(-t * 32);
            double noise = t < 0.02 ? (rnd.nextDouble() * 2 - 1) * (1 - t / 0.02) : 0;
            out[i] = Math.sin(TAU * phase) * Math.exp(-t * 17) + 0.45 * body + 0.35 * noise;
        }
        return toBytes(out, 0.75);
    }

    /** 긁힘: 높은 잡음을 거칠게 끊어서(알갱이) 도자기가 바닥을 긁는 느낌 */
    private static byte[] scrape(double dur, Random rnd, double peak) {
        int n = samples(dur);
        double[] out = new double[n];
        double lo = 0, hi = 0, grain = 1;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double x = rnd.nextDouble() * 2 - 1;
            lo += 0.35 * (x - lo);
            hi += 0.06 * (x - hi);
            if (i % samples(0.012) == 0) grain = 0.4 + 0.6 * rnd.nextDouble();
            double env = Math.min(1, t / 0.015) * Math.min(1, (dur - t) / 0.08);
            out[i] = (lo - hi) * grain * env;
        }
        return toBytes(out, peak);
    }

    /** 휙: 잡음의 밝기가 올라갔다 내려감 (세게 밀어 날아감) */
    private static byte[] whoosh(Random rnd) {
        double dur = 0.38;
        int n = samples(dur);
        double[] out = new double[n];
        double v = 0;
        for (int i = 0; i < n; i++) {
            double k = i / (double) n;
            double smooth = 0.02 + 0.25 * Math.sin(Math.PI * k);
            v += smooth * ((rnd.nextDouble() * 2 - 1) - v);
            out[i] = v * Math.sin(Math.PI * k);
        }
        return toBytes(out, 0.4);
    }

    /** 짧은 기합 "흡" (가까이 짚고 뛰어오름) */
    private static byte[] grunt(double pitch) {
        int n = samples(0.2);
        double[] out = new double[n];
        addVoice(out, 0, 0.18, 210 * pitch, 290 * pitch, 1.0);
        return toBytes(out, 0.35);
    }

    /** 길게 떨어질 때의 "으아아" (메아리) */
    private static byte[] fallCry() {
        int n = samples(1.9);
        double[] out = new double[n];
        addVoice(out, 0, 1.2, 520, 170, 1.0);
        return toBytes(echo(out, 0.23, 0.35, 3), 0.55);
    }

    /** 첨벙 (원본의 물에 빠짐. 지금 맵에는 물이 없지만 이름은 남겨 둔다) */
    private static byte[] splash(Random rnd) {
        int n = samples(0.5);
        double[] out = new double[n];
        double v = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            v += 0.2 * ((rnd.nextDouble() * 2 - 1) - v);
            out[i] = v * Math.exp(-t * 7) * Math.min(1, t / 0.01);
        }
        return toBytes(out, 0.5);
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

    // ------------------------------------------------------------------
    // 대개편: 정상의 큰 망치·항아리 깨기, DOOR 철문 (파일이 없을 때 합성)
    // ------------------------------------------------------------------

    /** 철문이 쾅: 아주 낮은 쿵 + 쇠 울림 + 복도 메아리 */
    public static byte[] doorSlam() {
        int n = samples(1.6);
        double[] out = new double[n];
        addThump(out, 0, 1.0);
        addThump(out, 0.012, 0.8);
        java.util.Random rnd = new java.util.Random(77);
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double metal = Math.sin(TAU * 96 * t) * 0.6 + Math.sin(TAU * 187 * t) * 0.3 + Math.sin(TAU * 431 * t) * 0.15;
            double noise = t < 0.05 ? (rnd.nextDouble() * 2 - 1) * (1 - t / 0.05) : 0;
            out[i] += 0.55 * metal * Math.exp(-t * 4.5) + 0.6 * noise;
        }
        return toBytes(echo(out, 0.21, 0.35, 3), 0.9);
    }

    /** 큰 쇠망치를 듦: 묵직한 쇠 끌림 + 짧은 쨍 */
    private static byte[] hammerPick(double pitch, Random rnd) {
        int n = samples(0.45);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double drag = t < 0.25 ? (rnd.nextDouble() * 2 - 1) * 0.35 * Math.sin(Math.PI * t / 0.25) : 0;
            double ring = t > 0.22 ? Math.sin(TAU * 610 * pitch * (t - 0.22)) * Math.exp(-(t - 0.22) * 12) : 0;
            out[i] = drag + 0.6 * ring;
        }
        addThump(out, 0.22, 0.5);
        return toBytes(out, 0.7);
    }

    /** 큰 쇠망치를 내려놓음: 쿵 + 낮게 울리는 쇠 */
    private static byte[] hammerDrop(double pitch, Random rnd) {
        int n = samples(0.5);
        double[] out = new double[n];
        addThump(out, 0, 1.0);
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double metal = Math.sin(TAU * 330 * pitch * t) + 0.5 * Math.sin(TAU * 845 * pitch * t);
            double noise = t < 0.02 ? (rnd.nextDouble() * 2 - 1) * (1 - t / 0.02) : 0;
            out[i] += 0.45 * metal * Math.exp(-t * 9) + 0.4 * noise;
        }
        return toBytes(out, 0.8);
    }

    /** 항아리에 금이 감: 둔탁한 쿵 + 쩍 갈라지는 높은 잡음 */
    private static byte[] potCrack(double pitch, Random rnd) {
        int n = samples(0.42);
        double[] out = new double[n];
        addThump(out, 0, 0.9);
        for (int i = 0; i < n; i++) {
            double t = i / (double) SAMPLE_RATE;
            double body = Math.sin(TAU * 240 * pitch * t) * Math.exp(-t * 22);
            // 쩍: 0.03 초 뒤 잘게 끊기는 잡음 몇 번
            double crack = 0;
            for (int k = 0; k < 4; k++) {
                double s = 0.03 + k * 0.035;
                if (t > s && t < s + 0.012) crack += (rnd.nextDouble() * 2 - 1) * (1 - (t - s) / 0.012);
            }
            out[i] += 0.5 * body + 0.8 * crack;
        }
        return toBytes(out, 0.85);
    }

    /** 항아리가 산산이 깨짐: 큰 쿵 + 옹기 조각들이 흩어지며 부딪히는 소리 */
    private static byte[] potBreak(Random rnd) {
        int n = samples(1.2);
        double[] out = new double[n];
        addThump(out, 0, 1.0);
        for (int i = 0; i < samples(0.08); i++) {
            out[i] += (rnd.nextDouble() * 2 - 1) * (1 - i / (double) samples(0.08)) * 0.9;
        }
        for (int k = 0; k < 22; k++) {
            double start = 0.05 + rnd.nextDouble() * 0.9;
            double f = 900 + rnd.nextDouble() * 1800;
            double amp = 0.25 + rnd.nextDouble() * 0.35 * (1 - start);
            int s0 = samples(start);
            for (int i = 0; i < samples(0.06) && s0 + i < n; i++) {
                double t = i / (double) SAMPLE_RATE;
                out[s0 + i] += amp * Math.sin(TAU * f * t) * Math.exp(-t * 70);
            }
        }
        return toBytes(out, 0.9);
    }
}
