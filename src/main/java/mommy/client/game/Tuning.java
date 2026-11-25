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
 * 손맛(조작감) 튜닝 값. 게임을 켠 채로 슬라이더 창(TuningWindow, F8)에서 바꿀 수 있다.
 *
 *   슬라이더(EDT) ──set()──▶ Tuning ◀──get()── 게임 루프(ClimbWorld.step, 초당 60번)
 *
 * - 값 읽기·쓰기는 synchronized 라서 두 스레드가 동시에 써도 안전하다.
 * - 값이 바뀔 때마다 version 이 1 올라간다. ClimbWorld 는 version 이 바뀐 걸 보고
 *   무게·마찰·중력처럼 물리 몸체에 직접 넣어야 하는 값만 다시 넣는다.
 * - 각 PC 는 자기 캐릭터만 물리 계산하므로 이 값은 그 PC 의 캐릭터에만 영향을 준다.
 *   (상대 화면에는 어차피 STATE 로 받은 위치가 그려진다. 두 사람이 다른 값을 써도 동기화는 깨지지 않는다)
 * - [저장]하면 실행한 폴더의 tuning.properties 에 쓰고, 다음에 켤 때 그 파일이 있으면 불러온다.
 *
 * 기본값은 ClimbWorld 맨 위 상수들이다(docs/gameplay.md 7장 표).
 *
 * 담당: 게임플레이팀
 */
public final class Tuning {

    /** 저장 파일 이름 (실행한 폴더 기준) */
    public static final String FILE_NAME = "tuning.properties";

    /** 망치 머리(원) 넓이 (m²). 무게(kg) ↔ 밀도 변환용 */
    static final double HEAD_AREA = Math.PI * GameConfig.HAMMER_HEAD_RADIUS * GameConfig.HAMMER_HEAD_RADIUS;

    /** 슬라이더 하나 = 값 하나 */
    public enum Param {
        // ---- 망치 ----
        HEAD_MASS("망치", "망치 무게", "kg", 0.5, 8, 0.1, ClimbWorld.HEAD_DENSITY * HEAD_AREA,
                "무거우면 묵직하고 휘두를 때 몸이 더 흔들린다"),
        FEED_FORWARD("망치", "마우스 직결", "", 0, 1, 0.05, ClimbWorld.FEED_FORWARD,
                "1 이면 마우스를 움직인 만큼 망치(막히면 몸)가 그대로 움직인다(항아리 게임 느낌). 0 이면 느리게 쫓아감"),
        AIM_GAIN("망치", "망치 따라오는 빠르기", "/s", 2, 80, 1, ClimbWorld.AIM_GAIN,
                "남은 거리를 메우는 빠르기. 크면 망치가 마우스 점에 딱 붙는다(직결과 함께 쓰면 단단한 막대 느낌)"),
        MAX_HAMMER_SPEED("망치", "망치 최고 속도", "m/s", 2, 30, 0.5, ClimbWorld.MAX_HAMMER_SPEED,
                "휘둘러 튕겨 오르는 세기의 상한"),
        MAX_HAMMER_FORCE("망치", "팔 힘", "N", 200, 5000, 50, ClimbWorld.MAX_HAMMER_FORCE,
                "몸 전체 무게(약 270N)보다 커야 짚고 몸을 들어 올릴 수 있다"),
        HEAD_FRICTION("망치", "망치 마찰", "", 0, 3, 0.05, ClimbWorld.HEAD_FRICTION,
                "망치가 바위에 걸리는 정도"),
        GRIP_STRENGTH("망치", "붙잡기 세기", "", 0, 1, 0.05, ClimbWorld.GRIP_STRENGTH,
                "망치가 바위 윗면에 얹혔을 때 미끄러짐을 되돌리는 정도. 0 이면 마찰만"),
        GRIP_MAX_FORCE("망치", "붙잡기 최대 힘", "N", 0, 5000, 50, ClimbWorld.GRIP_MAX_FORCE,
                "이보다 세게 끌면 결국 미끄러진다. 팔 힘보다 크면 거의 안 미끄러짐"),
        // ---- 몸통 ----
        POT_MASS("몸통", "몸통 무게", "kg", 8, 60, 0.5, defaultPotMass(),
                "무거우면 잘 안 밀리고 묵직하게 떨어진다"),
        POT_FRICTION("몸통", "몸통 마찰", "", 0, 3, 0.05, ClimbWorld.POT_FRICTION,
                "비탈에서 몸통이 미끄러지는 정도"),
        UPRIGHT("몸통", "바로 서는 힘", "배", 0, 3, 0.05, 1.0,
                "오뚝이처럼 바로 서려는 힘의 배율. 0 이면 밀 때 데굴데굴 구른다"),
        // ---- 세계 ----
        GRAVITY("세계", "중력", "m/s²", 2, 20, 0.1, ClimbWorld.GRAVITY,
                "크면 무겁고 빨리 떨어진다"),
        TERRAIN_FRICTION("세계", "바위 마찰", "", 0, 3, 0.05, ClimbWorld.TERRAIN_FRICTION,
                "바위 전체의 미끄러운 정도 (망치·몸통 마찰과 곱해서 쓰인다)");

        public final String group;
        public final String label;
        public final String unit;
        public final double min, max, step, defaultValue;
        public final String help;

        Param(String group, String label, String unit, double min, double max, double step,
              double defaultValue, String help) {
            this.group = group;
            this.label = label;
            this.unit = unit;
            this.min = min;
            this.max = max;
            this.step = step;
            this.defaultValue = defaultValue;
            this.help = help;
        }

        /** 범위 안으로 자르고 step 단위로 맞춘다 */
        public double clamp(double v) {
            double c = Math.max(min, Math.min(max, v));
            return Math.round((c - min) / step) * step + min;
        }

        /** 화면 표시용 "3.0 kg" */
        public String format(double v) {
            String num = step >= 1 ? String.format(Locale.ROOT, "%.0f", v)
                    : step >= 0.1 ? String.format(Locale.ROOT, "%.1f", v)
                    : String.format(Locale.ROOT, "%.2f", v);
            return unit.isEmpty() ? num : num + " " + unit;
        }
    }

    /** 몸통 기본 무게 = 원(반지름 0.5) × 밀도 + 바닥판(사다리꼴) × 밀도 ≈ 26 kg */
    static double defaultPotMass() {
        double r = GameConfig.POT_RADIUS;
        double round = Math.PI * r * r * ClimbWorld.POT_DENSITY;
        double base = ClimbWorld.BASE_AREA * ClimbWorld.POT_BASE_DENSITY;
        return round + base;
    }

    private static Tuning shared;

    private final double[] values = new double[Param.values().length];
    private volatile int version;

    /** 기본값으로 만든다 (테스트는 이걸 써서 서로 영향을 주지 않게) */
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

    /** 기본값으로 (슬라이더 칸에 맞춰 반올림하지 않은 원래 상수 그대로 → 슬라이더를 안 만지면 예전과 똑같이 움직인다) */
    public synchronized void resetToDefaults() {
        for (Param p : Param.values()) values[p.ordinal()] = p.defaultValue;
        version++;
    }

    /**
     * 빠른 설정. 손맛을 바로 비교해 볼 수 있게 묶어 둔 값들 (나머지는 기본값).
     *
     *   예전 느낌 : 11주차 처음 버전. 망치가 마우스를 천천히 쫓아가는 물렁한 스프링 (직결 끔)
     *   기본      : 마우스 직결 + 남은 오차는 부드럽게. 봇이 맵 전체를 오를 수 있는 값
     *   단단하게  : 마우스 직결 + 강하게 붙는 망치. 항아리 게임처럼 손에 쥔 막대 느낌, 대신 세게 휘두르면 크게 튕김
     */
    public enum Preset {
        OLD("예전 느낌"),
        DEFAULT("기본"),
        STIFF("단단하게 (항아리 게임)");

        public final String label;

        Preset(String label) {
            this.label = label;
        }
    }

    public synchronized void applyPreset(Preset preset) {
        resetToDefaults();
        switch (preset) {
            case OLD -> {
                put(Param.FEED_FORWARD, 0);
                put(Param.HEAD_MASS, 15 * HEAD_AREA);
                put(Param.AIM_GAIN, 14);
                put(Param.MAX_HAMMER_SPEED, 8.5);
                put(Param.MAX_HAMMER_FORCE, 560);
                put(Param.GRIP_STRENGTH, 0);
                put(Param.GRIP_MAX_FORCE, 0);
                put(Param.POT_FRICTION, 0.8);
            }
            case STIFF -> {
                put(Param.FEED_FORWARD, 1);
                put(Param.AIM_GAIN, 20);
                put(Param.MAX_HAMMER_SPEED, 15);
                put(Param.MAX_HAMMER_FORCE, 2500);
                put(Param.GRIP_STRENGTH, 1);
                put(Param.GRIP_MAX_FORCE, 2500);
            }
            case DEFAULT -> {
                // resetToDefaults() 로 끝
            }
        }
    }

    /** "키=값" 줄들 (저장 파일 내용, [값 복사] 내용) */
    public synchronized String toText() {
        StringBuilder sb = new StringBuilder();
        for (Param p : Param.values()) {
            sb.append(p.name()).append('=').append(String.format(Locale.ROOT, "%.3f", values[p.ordinal()]))
              .append("   # ").append(p.label).append(" (기본 ").append(p.format(p.defaultValue)).append(")\n");
        }
        return sb.toString();
    }

    public void save(Path file) throws IOException {
        String text = "# MOMMY 손맛 조정 값 (슬라이더 창에서 저장). 지우면 기본값으로 돌아간다\n" + toText();
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(text);
        }
    }

    public void load(Path file) throws IOException {
        Properties props = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(r);
        }
        for (Param p : Param.values()) {
            String s = props.getProperty(p.name());
            if (s == null) continue;
            try {
                // "3.000   # 설명" 처럼 뒤에 붙은 설명은 떼고 읽는다
                setExact(p, Double.parseDouble(s.split("#")[0].trim()));
            } catch (NumberFormatException e) {
                System.err.println("[game] " + p.name() + " 값을 못 읽어서 건너뜀: " + s);
            }
        }
    }
}
