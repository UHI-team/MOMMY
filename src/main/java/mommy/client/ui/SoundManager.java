package mommy.client.ui;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;

/**
 * 효과음·배경음 재생 (javax.sound.sampled).
 *
 * - 소리는 SoundSynth 가 코드로 합성한다. 단, src/main/resources/mommy/client/ui/sound/<이름>.wav 가
 *   있으면 그 파일을 먼저 쓴다(나중에 진짜 "마미~" 녹음을 넣을 수 있게). 이름은 Sfx 의 fileName.
 * - 재생 준비(Clip 열기)는 수십 ms 걸릴 수 있어서 "sound" 스레드 하나에서 처리한다. 그래서 EDT 가 멈추지 않는다.
 * - 오디오 장치가 없거나 실패해도 예외를 밖으로 던지지 않는다(게임은 소리 없이 계속).
 * - [M] 음소거: 반복 소리는 멈추되 "틀어야 하는 반복 소리" 목록은 기억했다가 음소거를 풀면 다시 튼다.
 * - 조작 소리(playGame): 망치가 닿거나 항아리가 착지할 때 게임에서 오는 소리 신호(hit, clunk 등).
 *   sound/<이름>1~9.wav 가 있으면 그중 하나를 무작위로, 없으면 sound/<이름>.wav, 그것도 없으면 합성 소리 4가지 중 하나.
 *   (3D 탈출 발소리는 재질마다 6개라서 4개에서 9개까지로 늘렸다)
 *   세기(0~1)에 따라 크기를 줄이고, 한꺼번에 너무 많이 울리면(8개 넘게) 건너뛴다.
 *
 * 담당: 연출·UI팀
 */
public class SoundManager {

    /** 소리 목록. fileName 은 덮어쓸 wav 파일 이름 */
    public enum Sfx {
        DRONE("drone"),         // 등반 배경음 (반복)
        HEARTBEAT("heartbeat"), // 인형 위협 동안 심장 박동 (반복)
        JUMPSCARE("jumpscare"), // 추락 컷신 점프스케어
        MOMMY("mommy"),         // "마미~" 모티프
        CHIME("chime"),         // 체크포인트 도착
        CLEAR("clear"),         // 정상 도착
        RING("ring"),           // 프롤로그 전화벨
        SHOVE("shove"),         // 인형을 밀어냄 (연타 성공, 12주차)
        GAMEOVER("gameover"),   // 떨어져서 게임오버 (12주차)
        SLAM("slam");           // 대개편: DOOR 컷신에서 철문이 쾅 닫힘

        public final String fileName;

        Sfx(String fileName) {
            this.fileName = fileName;
        }
    }

    /** 재생할 소리 한 개 (형식 + PCM 바이트) */
    private record Sound(AudioFormat format, byte[] data) {
    }

    private final boolean enabled;
    private final ExecutorService worker;

    // 아래 셋은 sound 스레드에서만 만진다
    private final Map<Sfx, Sound> cache = new EnumMap<>(Sfx.class);
    private final Map<Sfx, Clip> loops = new EnumMap<>(Sfx.class);
    private final Set<Sfx> wantedLoops = EnumSet.noneOf(Sfx.class);
    // 조작 소리 (sound 스레드에서만)
    private final Map<String, List<Sound>> gameCache = new HashMap<>();
    private int activeGameClips;
    private final Random random = new Random();
    /** 동시에 울릴 수 있는 조작 소리 수 */
    private static final int MAX_GAME_CLIPS = 16;
    /** 조작 소리 변형 파일 <이름>1 ~ <이름>9 */
    static final int MAX_VARIANTS = 9;
    // 배경음악 (sound 스레드에서만). 한 번에 한 곡만 반복한다
    private String musicRequest;   // 마지막으로 받은 요청 (같은 요청이 또 오면 무시)
    private Sound musicSound;      // 지금 고른 곡 (null = 조용히)
    private Clip musicClip;        // 지금 울리는 곡 (음소거 중이면 null)
    private final Map<String, Sound> musicCache = new HashMap<>(); // 이름 → wav (파일이 없으면 NO_FILE)
    private static final Sound NO_FILE = new Sound(null, new byte[0]);

    private volatile boolean muted;
    private volatile boolean broken;   // 오디오 장치를 못 쓰는 환경이면 true (다시 시도하지 않음)

    public SoundManager() {
        this(true);
    }

    private SoundManager(boolean enabled) {
        this.enabled = enabled;
        if (enabled) {
            worker = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "sound");
                t.setDaemon(true);
                return t;
            });
        } else {
            worker = null;
        }
    }

    /** 아무 소리도 내지 않는 버전 (테스트용) */
    public static SoundManager silent() {
        return new SoundManager(false);
    }

    /** 한 번 재생 */
    public void play(Sfx sfx) {
        run(() -> startClip(sfx, false));
    }

    /**
     * 조작 소리 한 번 (게임 루프 스레드에서 바로 불러도 된다. 실제 재생은 sound 스레드).
     * @param name     ClimbSounds 의 이름 (hit, hardhit, clunk, scrape, impact, whoosh, jump, fall, splash)
     * @param strength 세기 0~1 (클수록 크게)
     */
    public void playGame(String name, double strength) {
        if (name == null || name.isBlank()) return;
        double s = Math.max(0, Math.min(1, strength));
        run(() -> startGameClip(name, s, 1, 0));
    }

    /**
     * 3D 탈출: 거리·방향이 있는 조작 소리 (상대 발소리, 멀리서 난 타격음 등).
     * @param volume 거리에 따른 크기 0~1 (세기로 정한 크기에 곱한다. 0 이면 안 낸다)
     * @param pan    좌우 -1(왼쪽) ~ 1(오른쪽). 장치가 지원할 때만 (모노 파일 PAN, 스테레오 파일 BALANCE)
     */
    public void playGame(String name, double strength, double volume, double pan) {
        if (name == null || name.isBlank() || !(volume > 0.001)) return;
        double s = Math.max(0, Math.min(1, strength));
        double v = Math.min(1, volume);
        double p = Math.max(-1, Math.min(1, pan));
        run(() -> startGameClip(name, s, v, p));
    }

    /**
     * 배경음악 (한 번에 한 곡, 반복). names 순서대로 sound/<이름>.wav 를 찾아 처음 있는 것을 튼다.
     * 하나도 없으면 synthFallback 소리(그 Sfx 의 wav, 없으면 합성)를, synthFallback 이 null 이면 조용히 있는다.
     * 고른 곡이 지금 울리는 곡과 같으면 처음부터 다시 틀지 않는다(예: chase.wav 가 없어서 구간 음악이 그대로 이어짐).
     *
     * 곡 이름 (docs/media-request.md 3절): lobby, climb1~climb4(등반 구간), chase(인형 추격·연타)
     */
    public void music(Sfx synthFallback, String... names) {
        List<String> list = List.of(names);
        String request = String.join(",", list) + "|" + synthFallback;
        run(() -> {
            if (request.equals(musicRequest)) return;
            musicRequest = request;
            Sound s = pickMusic(list, synthFallback);
            if (s == musicSound && (musicClip != null || muted)) return; // 같은 곡이 이미 울리는 중
            fadeOutAndClose(musicClip, MUSIC_FADE_MS / 2); // 곡이 바뀔 때 앞 곡은 서서히
            musicClip = null;
            musicSound = s;
            if (s != null) musicClip = startSound(s, true, "음악");
        });
    }

    /** 배경음악 멈춤 */
    public void stopMusic() {
        run(() -> {
            musicRequest = null;
            musicSound = null;
            fadeOutAndClose(musicClip, MUSIC_FADE_MS); // 컷신 시작 때 뚝 끊기지 않게 서서히 (12주차 후반)
            musicClip = null;
        });
    }

    /** 배경음악을 끌 때·바꿀 때 서서히 줄이는 시간 (ms) */
    static final int MUSIC_FADE_MS = 900;

    /** 곡을 ms 동안 서서히 줄인 뒤 닫는다 (따로 도는 데몬 스레드, 소리 스레드를 막지 않음) */
    private static void fadeOutAndClose(Clip clip, int ms) {
        if (clip == null) return;
        if (!clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            clip.stop();
            clip.close();
            return;
        }
        Thread t = new Thread(() -> {
            try {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                float from = gain.getValue(), to = Math.max(gain.getMinimum(), -50f);
                int steps = 30;
                for (int i = 1; i <= steps; i++) {
                    gain.setValue(from + (to - from) * i / steps);
                    Thread.sleep(Math.max(1, ms / steps));
                }
            } catch (Exception e) {
                // 줄이다 실패해도 그냥 닫는다
            } finally {
                clip.stop();
                clip.close();
            }
        }, "music-fade");
        t.setDaemon(true);
        t.start();
    }

    /** 반복 재생 시작 (이미 돌고 있으면 그대로) */
    public void loop(Sfx sfx) {
        run(() -> {
            wantedLoops.add(sfx);
            if (!muted && !loops.containsKey(sfx)) {
                Clip c = startClip(sfx, true);
                if (c != null) loops.put(sfx, c);
            }
        });
    }

    /** 반복 재생 멈춤 */
    public void stop(Sfx sfx) {
        run(() -> {
            wantedLoops.remove(sfx);
            close(loops.remove(sfx));
        });
    }

    /** 반복 소리 모두 멈춤 */
    public void stopAllLoops() {
        run(() -> {
            wantedLoops.clear();
            for (Clip c : loops.values()) close(c);
            loops.clear();
            musicRequest = null;
            musicSound = null;
            close(musicClip);
            musicClip = null;
        });
    }

    /** 음소거 켜기/끄기. 바뀐 뒤 상태(true = 음소거)를 돌려준다 */
    public boolean toggleMute() {
        muted = !muted;
        boolean nowMuted = muted;
        run(() -> {
            if (nowMuted) {
                for (Clip c : loops.values()) close(c);
                loops.clear();
                close(musicClip);
                musicClip = null;
            } else {
                for (Sfx s : wantedLoops) {
                    if (!loops.containsKey(s)) {
                        Clip c = startClip(s, true);
                        if (c != null) loops.put(s, c);
                    }
                }
                if (musicSound != null && musicClip == null) musicClip = startSound(musicSound, true, "음악");
            }
        });
        return nowMuted;
    }

    public boolean isMuted() {
        return muted;
    }

    // ------------------------------------------------------------------

    private void run(Runnable job) {
        if (!enabled || broken) return;
        try {
            worker.execute(job);
        } catch (Exception e) {
            // 종료 중 등: 무시
        }
    }

    /** sound 스레드에서: Clip 을 열고 재생. 실패하면 null */
    private Clip startClip(Sfx sfx, boolean loop) {
        if (muted || broken) return null;
        Sound s;
        try {
            s = load(sfx);
        } catch (Exception e) {
            System.err.println("[UI] 소리 파일 읽기 실패 (" + sfx + "): " + e.getMessage());
            return null;
        }
        return startSound(s, loop, sfx.name());
    }

    /** sound 스레드에서: 소리 데이터로 Clip 을 열고 재생. 실패하면 null */
    private Clip startSound(Sound s, boolean loop, String label) {
        if (muted || broken) return null;
        try {
            Clip clip = AudioSystem.getClip();
            clip.open(s.format(), s.data(), 0, s.data().length);
            if (loop) {
                clip.loop(Clip.LOOP_CONTINUOUSLY);
            } else {
                clip.addLineListener(e -> {
                    if (e.getType() == LineEvent.Type.STOP) run(() -> close(clip));
                });
                clip.start();
            }
            return clip;
        } catch (IllegalArgumentException | SecurityException | LinkageError e) {
            // 이 형식을 재생할 장치가 아예 없음 → 이후로는 시도하지 않는다
            broken = true;
            System.err.println("[UI] 소리를 낼 수 없어 소리 없이 진행합니다: " + e);
            return null;
        } catch (Exception e) {
            // 장치가 잠깐 바쁨 등 → 이번 소리만 건너뜀
            System.err.println("[UI] 소리 재생 실패 (" + label + "): " + e.getMessage());
            return null;
        }
    }

    /** sound 스레드에서: 조작 소리 하나 재생 */
    private void startGameClip(String name, double strength, double volume, double pan) {
        if (muted || broken || activeGameClips >= MAX_GAME_CLIPS) return;
        try {
            List<Sound> variants = loadGame(name);
            Sound s = variants.get(random.nextInt(variants.size()));
            Clip clip = AudioSystem.getClip();
            clip.open(s.format(), s.data(), 0, s.data().length);
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                // 세기 0 → 약 -12 dB, 세기 1 → 0 dB (거리 크기 volume 을 곱한다)
                float db = (float) (20 * Math.log10((0.25 + 0.75 * strength) * volume));
                gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
            }
            if (pan != 0) {
                FloatControl.Type side = clip.isControlSupported(FloatControl.Type.PAN) ? FloatControl.Type.PAN
                        : clip.isControlSupported(FloatControl.Type.BALANCE) ? FloatControl.Type.BALANCE : null;
                if (side != null) ((FloatControl) clip.getControl(side)).setValue((float) pan);
            }
            activeGameClips++;
            clip.addLineListener(e -> {
                if (e.getType() == LineEvent.Type.STOP) run(() -> {
                    close(clip);
                    activeGameClips--;
                });
            });
            clip.start();
        } catch (IllegalArgumentException | SecurityException | LinkageError e) {
            broken = true;
            System.err.println("[UI] 소리를 낼 수 없어 소리 없이 진행합니다: " + e);
        } catch (Exception e) {
            System.err.println("[UI] 조작 소리 재생 실패 (" + name + "): " + e.getMessage());
        }
    }

    /** 리소스에 sound/<이름>.wav 또는 <이름>1.wav 가 있는지 */
    public static boolean hasSound(String name) {
        return SoundManager.class.getResource("sound/" + name + ".wav") != null
                || SoundManager.class.getResource("sound/" + name + "1.wav") != null;
    }

    /** 조작 소리 데이터: <이름>1~9.wav → <이름>.wav → 합성 4가지. 한 번 만들면 저장해 둔다 */
    private List<Sound> loadGame(String name) throws Exception {
        List<Sound> list = gameCache.get(name);
        if (list != null) return list;
        list = new ArrayList<>();
        for (int k = 1; k <= MAX_VARIANTS; k++) {
            Sound s = loadWav("sound/" + name + k + ".wav");
            if (s != null) list.add(s);
        }
        if (list.isEmpty()) {
            Sound s = loadWav("sound/" + name + ".wav");
            if (s != null) list.add(s);
        }
        int us = name.indexOf('_');
        if (list.isEmpty() && us > 0 && !name.startsWith("hit_") && !name.startsWith("step_") && !name.startsWith("land_")) {
            // (3D 탈출 발소리·착지음은 망치 소리로 대신하지 않고 합성 발소리로 — SoundSynth)
            // 재질 소리(hardhit_metal, impact_wood …)가 따로 없으면 같은 재질의 hit_재질 소리로
            String hit = "hit" + name.substring(us);
            for (int k = 1; k <= 4; k++) {
                Sound s = loadWav("sound/" + hit + k + ".wav");
                if (s != null) list.add(s);
            }
        }
        if (list.isEmpty()) {
            for (int v = 0; v < 4; v++) list.add(new Sound(SoundSynth.FORMAT, SoundSynth.game(name, v)));
        }
        gameCache.put(name, list);
        return list;
    }

    /** sound 스레드에서: 배경음악 고르기 (names 중 처음 있는 wav → synthFallback → null) */
    private Sound pickMusic(List<String> names, Sfx synthFallback) {
        for (String name : names) {
            Sound s = musicCache.computeIfAbsent(name, n -> {
                try {
                    Sound w = loadWav("sound/" + n + ".wav");
                    return w != null ? w : NO_FILE;
                } catch (Exception e) {
                    System.err.println("[UI] 음악 파일 읽기 실패 (" + n + ".wav): " + e.getMessage());
                    return NO_FILE;
                }
            });
            if (s != NO_FILE) return s;
        }
        if (synthFallback == null) return null;
        try {
            return load(synthFallback);
        } catch (Exception e) {
            System.err.println("[UI] 소리 파일 읽기 실패 (" + synthFallback + "): " + e.getMessage());
            return null;
        }
    }

    /** 리소스 wav 를 읽는다. 없으면 null */
    private static Sound loadWav(String path) throws Exception {
        URL url = SoundManager.class.getResource(path);
        if (url == null) return null;
        try (InputStream in = new BufferedInputStream(url.openStream());
             AudioInputStream ais = AudioSystem.getAudioInputStream(in)) {
            return new Sound(ais.getFormat(), ais.readAllBytes());
        }
    }

    /** 소리 데이터: wav 리소스가 있으면 그것, 없으면 합성. 한 번 만들면 저장해 둔다 */
    private Sound load(Sfx sfx) throws Exception {
        Sound s = cache.get(sfx);
        if (s != null) return s;
        URL url = SoundManager.class.getResource("sound/" + sfx.fileName + ".wav");
        if (url != null) {
            try (InputStream in = new BufferedInputStream(url.openStream());
                 AudioInputStream ais = AudioSystem.getAudioInputStream(in)) {
                s = new Sound(ais.getFormat(), ais.readAllBytes());
            }
        } else {
            s = new Sound(SoundSynth.FORMAT, SoundSynth.make(sfx));
        }
        cache.put(sfx, s);
        return s;
    }

    private static void close(Clip c) {
        if (c == null) return;
        try {
            c.stop();
            c.close();
        } catch (Exception e) {
            // 무시
        }
    }
}
