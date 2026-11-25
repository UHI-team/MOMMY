package mommy.client.game;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Properties;

import mommy.common.GameConfig;

/**
 * 손맛(조작감) 조정 값. 게임을 켠 채로 슬라이더 창(TuningWindow, F8)에서 바꿀 수 있다.
 * 기본값은 원본 griffpatch "Getting Over It v1.4"
 * (https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0) 블록에 적힌 숫자 그대로다.
 * 단 하나, 망치 최대 길이(MAX_LEN)만 12주차에 "망치가 너무 길다"는 의견으로 원본 102 px 를
 * 77 px(GameConfig.HAMMER_MAX_LEN = 1.93 m)로 줄인 값이 기본값이다(원본 값은 originalValue 에 남겨 둠).
 *
 *   슬라이더(EDT) ──set()──▶ Tuning ◀──get()── 게임 루프(ScratchClimber.frame, 초당 30번)
 *
 * - 값 읽기·쓰기는 synchronized 라서 두 스레드가 동시에 써도 안전하다.
 *   ScratchClimber 는 원본 프레임을 시작할 때 값을 한꺼번에 읽어 그 프레임 동안 같은 값을 쓴다.
 * - 각 PC 는 자기 캐릭터만 계산하므로 이 값은 그 PC 의 캐릭터에만 영향을 준다
 *   (상대 화면에는 STATE 로 받은 위치가 그려지므로 두 사람이 다른 값을 써도 동기화는 깨지지 않는다).
 * - [저장]하면 실행한 폴더의 tuning.properties 에 쓰고, 다음에 켤 때 그 파일이 있으면 불러온다.
 *
 * 단위: px = 원본 화면 1 픽셀(= 1/40 m), 프레임 = 원본 1 프레임(1/30 초).
 *
 * 담당: 게임플레이팀(조작)
 */
public final class Tuning {

    /** 저장 파일 이름 (실행한 폴더 기준) */
    public static final String FILE_NAME = "tuning.properties";

    /** 슬라이더 하나 = 값 하나. 괄호 안은 그 숫자가 있는 원본 블록 */
    public enum Param {
        // ---- 망치 ----
        FOLLOW("망치", "망치 따라가기 (tick)", "", 0.05, 1, 0.01, 0.4,
                "매 프레임 망치가 마우스 목표까지 남은 거리의 몇 %를 가는지. 크면 망치가 마우스에 딱 붙는다"),
        MAX_CHANGE("망치", "휘두름 변화량 제한 (tick)", "px", 5, 100, 1, 40,
                "한 프레임에 망치 움직임이 바뀔 수 있는 최대량. 크면 홱 휘두르기가 더 세진다"),
        MAX_SPEED("망치", "망치 속도 제한 (tick)", "px/프레임", 5, 120, 1, 50,
                "망치가 한 프레임에 갈 수 있는 최대 거리"),
        MAX_LEN("망치", "망치 최대 길이 (Extent)", "px", 40, 110, 1,
                Math.round(GameConfig.HAMMER_MAX_LEN * GameConfig.SCRATCH_PX_PER_M), 102,
                "몸 기준점에서 망치 머리까지 최대 거리. 원본 102 px(2.55 m)를 12주차에 77 px(1.93 m)로 줄였다"),
        PUSH_BACK("망치", "몸 밀어내기 배율 (move hammer)", "배", 0.1, 1.5, 0.05, 0.5,
                "망치가 박혀 있을 때 마우스를 움직이면 몸이 반대로 이 배율만큼 움직인다"),
        // ---- 몸 튕기기 ----
        MOMENTUM("몸 튕기기", "밀어낸 속도 남기기 (move player next)", "배", 0, 1.2, 0.01, 0.55,
                "망치로 밀어 움직인 거리의 몇 배를 다음 프레임 속도로 남기는지. 크면 더 멀리 튕겨 나간다"),
        MOMENTUM_BLEND("몸 튕기기", "속도 섞기 (momentum)", "", 0, 1, 0.01, 0.77,
                "새 속도를 얼마나 받아들일지 (나머지는 원래 속도 유지)"),
        MOMENTUM_BLEND_DOWN("몸 튕기기", "망치가 아래일 때 섞기 (momentum)", "", 0, 1, 0.01, 1.0,
                "망치가 몸 바로 아래에 있을 때(장대 짚기) 새 속도를 받아들이는 비율"),
        IMPACT("몸 튕기기", "모서리 튕김 (Hammer Impact)", "", 0, 1, 0.01, 0.3,
                "빨리 떨어지다 망치가 모서리에 걸렸을 때 옆으로 튕기는 세기"),
        // ---- 중력·미끄럼 ----
        GRAVITY("중력·미끄럼", "중력 (Gravity)", "px/프레임²", 0.2, 4, 0.05, 1.3,
                "매 프레임 아래로 빨라지는 양. 크면 무겁고 빨리 떨어진다"),
        MAX_FALL("중력·미끄럼", "최대 낙하 속도 (tick)", "px/프레임", 10, 120, 1, 64,
                "떨어지는 속도의 한계"),
        SLIDE("중력·미끄럼", "비탈 미끄럼 (hammer tick)", "px/프레임", 0, 2, 0.05, 0.7,
                "비탈에서 1 px 옆으로 비켜 빠져나갈 때 옆으로 붙는 속도. 0 이면 비탈에서 덜 미끄러진다");

        public final String group;
        public final String label;
        public final String unit;
        /** defaultValue = 우리 게임 기본값, originalValue = 원본 블록의 숫자 (MAX_LEN 만 서로 다름) */
        public final double min, max, step, defaultValue, originalValue;
        public final String help;

        /** 기본값 = 원본 숫자인 값 */
        Param(String group, String label, String unit, double min, double max, double step,
              double defaultValue, String help) {
            this(group, label, unit, min, max, step, defaultValue, defaultValue, help);
        }

        /** 기본값을 원본과 다르게 정한 값 (망치 최대 길이) */
        Param(String group, String label, String unit, double min, double max, double step,
              double defaultValue, double originalValue, String help) {
            this.group = group;
            this.label = label;
            this.unit = unit;
            this.min = min;
            this.max = max;
            this.step = step;
            this.defaultValue = defaultValue;
            this.originalValue = originalValue;
            this.help = help;
        }

        /** 기본값이 원본 숫자와 다른가 */
        public boolean changedFromOriginal() {
            return defaultValue != originalValue;
        }

        /** 화면·저장 파일에 붙이는 설명: "(원본 0.40)" 또는 "(기본 77 px, 원본 102 px)" */
        public String defaultNote() {
            return changedFromOriginal()
                    ? "(기본 " + format(defaultValue) + ", 원본 " + format(originalValue) + ")"
                    : "(원본 " + format(defaultValue) + ")";
        }

        /** 범위 안으로 자르고 step 단위로 맞춘다 */
        public double clamp(double v) {
            double c = Math.max(min, Math.min(max, v));
            double snapped = Math.round((c - min) / step) * step + min;
            return Math.round(snapped * 1e6) / 1e6; // 0.1 + 0.2 같은 부동소수 찌꺼기 없애기
        }

        /** 화면 표시용 "1.30 px/프레임²" */
        public String format(double v) {
            String num = step >= 1 ? String.format(Locale.ROOT, "%.0f", v)
                    : step >= 0.1 ? String.format(Locale.ROOT, "%.1f", v)
                    : String.format(Locale.ROOT, "%.2f", v);
            return unit.isEmpty() ? num : num + " " + unit;
        }
    }

    private static Tuning shared;

    private final double[] values = new double[Param.values().length];
    private volatile int version;

    /** 기본값(원본 숫자)으로 만든다 (테스트는 이걸 써서 서로 영향을 주지 않게) */
    public Tuning() {
        resetToDefaults();
    }

    /**
     * 이 프로그램(PC)에서 함께 쓰는 값. 처음 부를 때 tuning.properties 가 있으면 불러온다.
     * PotClimbGame 과 슬라이더 창이 이것을 같이 본다.
     */
    public static synchronized Tuning shared() {
        if (shared == null) {
            shared = new Tuning();
            Path file = defaultFile();
            // 화면 없이 도는 테스트(headless)는 저장 파일을 읽지 않고 기본값으로 돈다 (결과가 파일에 따라 바뀌지 않게)
            if (!GraphicsEnvironment.isHeadless() && Files.isRegularFile(file)) {
                try {
                    shared.load(file);
                    System.out.println("[game] 손맛 값 불러옴: " + file);
                } catch (IOException e) {
                    System.err.println("[game] 손맛 값 불러오기 실패, 기본값 사용: " + e.getMessage());
                }
            }
        }
        return shared;
    }

    /** 실행한 폴더의 tuning.properties */
    public static Path defaultFile() {
        return Paths.get(FILE_NAME).toAbsolutePath();
    }

    public synchronized double get(Param p) {
        return values[p.ordinal()];
    }

    /** 모든 값을 한 번에 (Param 순서). 게임 루프가 프레임마다 한 번 읽는다 */
    public synchronized double[] snapshot() {
        return values.clone();
    }

    /** 값 바꾸기 (슬라이더용: 범위·간격에 맞춰 자름). 실제로 바뀌었으면 version 증가 */
    public synchronized void set(Param p, double v) {
        put(p, p.clamp(v));
    }

    /** 파일에서 읽은 값: 범위만 자르고 간격에는 맞추지 않는다 (저장한 숫자 그대로 돌아오게) */
    private synchronized void setExact(Param p, double v) {
        put(p, Math.max(p.min, Math.min(p.max, v)));
    }

    private void put(Param p, double c) {
        if (values[p.ordinal()] != c) {
            values[p.ordinal()] = c;
            version++;
        }
    }

    /** 바뀔 때마다 1씩 오르는 번호 */
    public int version() {
        return version;
    }

    /** 기본값으로 (원본 숫자 그대로, 망치 최대 길이만 77 px) */
    public synchronized void resetToDefaults() {
        for (Param p : Param.values()) values[p.ordinal()] = p.defaultValue;
        version++;
    }

    /**
     * 빠른 설정 (값을 이것저것 바꿔 보다가 돌아오기, 원작과 손맛 비교하기).
     * DEFAULT = 우리 기본값(망치 77 px), ORIGINAL = 원본 숫자 전부(망치 102 px 까지)
     */
    public enum Preset {
        DEFAULT("기본값 (망치 77 px)"),
        ORIGINAL("원본 그대로 (망치 102 px)");

        public final String label;

        Preset(String label) {
            this.label = label;
        }
    }

    public synchronized void applyPreset(Preset preset) {
        switch (preset) {
            case DEFAULT -> resetToDefaults();
            case ORIGINAL -> {
                for (Param p : Param.values()) values[p.ordinal()] = p.originalValue;
                version++;
            }
        }
    }

    /** "키=값" 줄들 (저장 파일 내용, [값 복사] 내용) */
    public synchronized String toText() {
        StringBuilder sb = new StringBuilder();
        for (Param p : Param.values()) {
            sb.append(p.name()).append('=').append(String.format(Locale.ROOT, "%.3f", values[p.ordinal()]))
              .append("   # ").append(p.label).append(" ").append(p.defaultNote()).append("\n");
        }
        return sb.toString();
    }

    public void save(Path file) throws IOException {
        String text = "# MOMMY 손맛 조정 값 (슬라이더 창에서 저장). 지우면 기본값으로 돌아간다\n" + toText();
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(text);
        }
    }

    /** 파일에서 읽기. 모르는 키(예전 버전 값)는 건너뛴다 */
    public void load(Path file) throws IOException {
        Properties props = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(r);
        }
        for (Param p : Param.values()) {
            String s = props.getProperty(p.name());
            if (s == null) continue;
            try {
                // "1.300   # 설명" 처럼 뒤에 붙은 설명은 떼고 읽는다
                setExact(p, Double.parseDouble(s.split("#")[0].trim()));
            } catch (NumberFormatException e) {
                System.err.println("[game] " + p.name() + " 값을 못 읽어서 건너뜀: " + s);
            }
        }
    }
}
