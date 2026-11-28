package mommy.client.ui;

import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.util.Random;

import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 캐릭터 한 명의 절차적 애니메이션 상태. 나와 상대가 각자 하나씩 가진다(같은 코드).
 * 상대는 보간된 PlayerState(OpponentView.sample) 를 그대로 넣으면 된다.
 *
 * 매 프레임 update(상태, 역할, dt) → pose() 에 관절 위치가 채워지고, CharacterPainter 가 그린다.
 *
 * 움직임 (모두 dt 를 1/120 초 조각으로 나눠 계산 → 프레임 빠르기와 상관없이 같은 모양)
 *   - 머리: 망치 머리 쪽으로 얼굴을 돌리고(facing -1 왼쪽 ~ +1 오른쪽), 위아래 각도의 절반만큼 기울인다
 *   - 눈 깜빡임: 0.8~7초마다 무작위로 0.12초 감는다
 *   - 몸통: 망치 쪽으로 살짝, 가로 속도 반대쪽으로 살짝 기운다. 숨쉬기로 어깨가 아주 조금 오르내린다
 *   - 팔: CharacterRig 의 두 마디 IK. 앞 손/뒤 손 배치(side)와 팔꿈치 방향이 부드럽게 바뀐다
 *   - 착지: 아래로 빠르게 가다가(vy 가 -2.2 m/s 아래) 갑자기 멈추면 항아리가 찌그러졌다가 스프링처럼 펴진다
 *   - 빨리 날 때: 속도 방향으로 항아리·몸이 조금 늘어난다 (최대 13%)
 *   - 머리카락·스카프·금줄 끝: SpringChain (관성으로 늦게 따라옴)
 *   - 표정: 빨리 날거나 떨어지면 입이 벌어지고, 착지 순간 눈을 질끈 감는다
 *
 * 눈 깜빡임 간격(0.8~7초 무작위)은 griffpatch 의 Scratch "Getting Over It v1.4"
 * (https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0) Head 스프라이트의 "Set Blink" 블록
 * (blink time = timer + random(0.8, 7)) 과, 머리 기울기를 위아래 각도의 절반으로 하는 계산
 * (direction = (|direction| - 90) · 0.5 + 90) 을 옮겼다.
 *
 * EDT 에서만 쓴다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class CharacterAnimator {

    private static final double STEP = 1 / 120.0;

    private final Random rnd;
    private final CharacterRig.Pose pose = new CharacterRig.Pose();

    private Role role;
    private double time;

    // 머리·몸통
    private double facing;
    private double tilt;
    private double tiltVel;
    private double lean;
    private double leanVel;
    // 팔
    private double side;
    private double bendL = -1;
    private double bendR = 1;
    // 찌그러짐 (착지) : 음수 = 눌림. 스프링
    private double squash;
    private double squashVel;
    // 늘어남 (빨리 날 때)
    private double stretch;
    private double stretchAngle = Math.PI / 2;
    // 표정
    private double fear;
    private double wince;
    private double nextBlink;
    private double blinkUntil = -1;
    // 속도 (상태의 vx, vy. 0 이면 위치 변화로 짐작)
    private double vx;
    private double vy;
    private double lastX = Double.NaN;
    private double lastY;
    private double minVy;
    private double minVyAge;
    private int landings;

    // 2차 움직임 사슬
    private SpringChain hair;
    private SpringChain scarf;
    private SpringChain rope;
    private final double[] hairRoot = new double[2];
    private final double[] scarfRoot = new double[2];
    private final double[] ropeRoot = new double[2];

    private PlayerState state;

    CharacterAnimator() {
        this(7);
    }

    /** seed: 눈 깜빡임 무작위 씨앗 (테스트에서 같은 그림이 나오게) */
    CharacterAnimator(long seed) {
        rnd = new Random(seed);
        nextBlink = 0.8 + rnd.nextDouble() * 6.2;
    }

    /** 멈춰 있는 한 장면용: 상태를 넣고 머리카락 등이 자리 잡을 때까지 미리 돌려 둔다 */
    static CharacterAnimator settled(PlayerState s, Role role) {
        CharacterAnimator a = new CharacterAnimator();
        a.update(s, role, 0);
        for (int i = 0; i < 30; i++) a.update(s, role, 0.05);
        a.blinkUntil = -1; // 미리 돌리는 동안 깜빡인 것은 치우기
        a.nextBlink = a.time + 2;
        return a;
    }

    /** 처음부터 다시 (새 판, 순간이동) */
    void reset() {
        lastX = Double.NaN;
        state = null;
        squash = squashVel = stretch = 0;
        tiltVel = leanVel = 0;
        fear = wince = 0;
        hair = scarf = rope = null;
    }

    /**
     * 한 프레임 진행.
     *
     * @param s    이번 프레임 상태 (null 이면 아무것도 안 함)
     * @param r    역할 (머리 모양·사슬 종류)
     * @param dt   지난 프레임부터 흐른 시간 (s). 0 이면 바로 목표 자세로
     */
    void update(PlayerState s, Role r, double dt) {
        if (s == null) return;
        Role role = r != null ? r : Role.MOM;
        if (role != this.role || hair == null) buildChains(role);
        dt = Math.max(0, Math.min(0.1, dt));
        boolean jumped = !Double.isNaN(lastX) && Math.hypot(s.x() - lastX, s.y() - lastY) > 2.0;
        if (jumped) {
            // 순간이동(체크포인트 이동, 끌어올리기): 사슬·찌그러짐을 새로 시작
            squash = squashVel = stretch = 0;
            lastX = Double.NaN;
        }
        estimateVelocity(s, dt);
        detectLanding(dt);
        state = s;

        // ---- 목표값 ----
        double headWX = s.x(), headWY = s.y() + CharacterRig.HEAD_Y;
        double hx = s.hammerHeadX() - headWX, hy = s.hammerHeadY() - headWY;
        double facingTarget = clamp(hx / 0.35, -1, 1);
        double elevation = Math.atan2(hy, Math.max(0.05, Math.abs(hx)));
        double speed = Math.hypot(vx, vy);
        double stretchTarget = clamp((speed - 2.5) * 0.018, 0, 0.13);
        double fearTarget = clamp(Math.max((speed - 4.5) / 4, (-vy - 4) / 4), 0, 1);
        double leanTarget = 0.07 * facingTarget + clamp(-vx * 0.012, -0.07, 0.07);
        double sideTarget = clamp(Math.cos(s.hammerAngle() - s.bodyAngle()) * 4, -1, 1);

        if (dt <= 0) {
            // 바로 맞추기
            facing = facingTarget;
            tilt = clamp(facing * 0.5 * elevation, -0.38, 0.38);
            lean = leanTarget;
            side = sideTarget;
            stretch = stretchTarget;
            if (speed > 1) stretchAngle = Math.atan2(vy, vx);
            fear = fearTarget;
        } else {
            int n = (int) Math.ceil(dt / STEP);
            double h = dt / n;
            for (int i = 0; i < n; i++) {
                time += h;
                facing = approach(facing, facingTarget, 9, h);
                double tiltTarget = clamp(facing * 0.5 * elevation, -0.38, 0.38);
                // 머리 기울기·몸 기울기는 살짝 출렁이는 스프링
                tiltVel += ((tiltTarget - tilt) * 140 - tiltVel * 16) * h;
                tilt += tiltVel * h;
                leanVel += ((leanTarget - lean) * 90 - leanVel * 12) * h;
                lean += leanVel * h;
                side = approach(side, sideTarget, 8, h);
                // 착지 찌그러짐: 덜 감쇠된 스프링 (출렁 → 멈춤)
                squashVel += (-squash * 260 - squashVel * 15) * h;
                squash += squashVel * h;
                stretch = approach(stretch, stretchTarget, 10, h);
                if (speed > 1) stretchAngle = PlayerState.lerpAngle(stretchAngle, Math.atan2(vy, vx), 1 - Math.exp(-12 * h));
                fear = approach(fear, fearTarget, 6, h);
                wince = Math.max(0, wince - h);
            }
            if (time > nextBlink) {
                blinkUntil = time + 0.12;
                nextBlink = time + 0.8 + rnd.nextDouble() * 6.2; // 원본: random(0.8, 7)
            }
        }
        squash = clamp(squash, -0.2, 0.2);

        // ---- 관절 ----
        CharacterRig.layout(s, this, dt, pose);

        // ---- 사슬 ----
        double[] oldHair = {hairRoot[0], hairRoot[1]};
        double[] oldScarf = {scarfRoot[0], scarfRoot[1]};
        double[] oldRope = {ropeRoot[0], ropeRoot[1]};
        chainRoots();
        configureChains();
        if (dt <= 0 || !hair.isReady() || jumped) {
            hair.reset(hairRoot[0], hairRoot[1]);
            scarf.reset(scarfRoot[0], scarfRoot[1]);
            rope.reset(ropeRoot[0], ropeRoot[1]);
        } else {
            int n = (int) Math.ceil(dt / STEP);
            double h = dt / n;
            for (int i = 1; i <= n; i++) {
                double t = i / (double) n;
                hair.step(lerp(oldHair[0], hairRoot[0], t), lerp(oldHair[1], hairRoot[1], t), h);
                scarf.step(lerp(oldScarf[0], scarfRoot[0], t), lerp(oldScarf[1], scarfRoot[1], t), h);
                rope.step(lerp(oldRope[0], ropeRoot[0], t), lerp(oldRope[1], ropeRoot[1], t), h);
            }
        }
    }

    // ------------------------------------------------------------------

    private void buildChains(Role r) {
        role = r;
        if (r == Role.DAD) {
            hair = new SpringChain(3, 0.035);  // 정수리에 뻗친 머리 한 가닥 (뻣뻣)
            hair.stiffness = 0.22;
            hair.damping = 6;
            hair.gravity = 3;
            scarf = new SpringChain(7, 0.085); // 긴 목도리
            scarf.stiffness = 0.004;
            scarf.damping = 2.2;
        } else {
            hair = new SpringChain(6, 0.075);  // 길게 묶은 머리
            hair.stiffness = 0.018;
            hair.damping = 3.0;
            scarf = new SpringChain(4, 0.07);  // 짧은 스카프 끝
            scarf.stiffness = 0.01;
            scarf.damping = 3.0;
            scarf.gravity = 7;
        }
        rope = new SpringChain(5, 0.06);       // 항아리 금줄 끝
        rope.stiffness = 0.0;
        rope.damping = 3.5;
    }

    /** 사슬 쉬는 방향: 머리카락·스카프는 얼굴 반대쪽(뒤)으로 */
    private void configureChains() {
        double back = facing >= 0 ? -1 : 1;
        double f = Math.abs(facing);
        if (role == Role.DAD) {
            setRest(hair, back * 1.2, 1);
            setRest(scarf, back * (0.15 + 0.25 * f), -1);
        } else {
            setRest(hair, back * (0.25 + 0.35 * f), -1);
            setRest(scarf, back * 0.3, -1);
        }
        setRest(rope, 0, -1);
    }

    private static void setRest(SpringChain c, double x, double y) {
        double l = Math.hypot(x, y);
        c.restX = x / l;
        c.restY = y / l;
    }

    /** 사슬 뿌리 자리 (월드). 얼굴 반대쪽에 붙는다 */
    private void chainRoots() {
        double back = facing >= 0 ? -1 : 1;
        double f = Math.abs(facing);
        Point2D.Double p;
        if (role == Role.DAD) {
            p = CharacterRig.Pose.at(pose.head, back * 0.03, CharacterRig.HEAD_Y + CharacterRig.HEAD_RY + 0.005);
            hairRoot[0] = p.x;
            hairRoot[1] = p.y;
            p = CharacterRig.Pose.at(pose.upper, back * (0.03 + 0.06 * f), CharacterRig.NECK_Y - 0.03);
        } else {
            p = CharacterRig.Pose.at(pose.head, back * (0.02 + 0.08 * f), CharacterRig.HEAD_Y + 0.06);
            hairRoot[0] = p.x;
            hairRoot[1] = p.y;
            p = CharacterRig.Pose.at(pose.upper, back * (0.04 + 0.05 * f), CharacterRig.NECK_Y - 0.02);
        }
        scarfRoot[0] = p.x;
        scarfRoot[1] = p.y;
        p = CharacterRig.Pose.at(pose.body, CharacterRig.POT_CX + 0.12, CharacterRig.POT_MOUTH_Y - 0.1);
        ropeRoot[0] = p.x;
        ropeRoot[1] = p.y;
    }

    private void estimateVelocity(PlayerState s, double dt) {
        double ex = 0, ey = 0;
        if (!Double.isNaN(lastX) && dt > 1e-4) {
            ex = (s.x() - lastX) / dt;
            ey = (s.y() - lastY) / dt;
        }
        lastX = s.x();
        lastY = s.y();
        boolean given = s.vx() != 0 || s.vy() != 0;
        if (given) {
            vx = s.vx();
            vy = s.vy();
        } else if (dt > 0 && Math.hypot(ex, ey) > 0.3) {
            // 상태에 속도가 없으면(예전 코드·미리보기) 위치 변화로 짐작한 값을 조금 부드럽게
            double k = 1 - Math.exp(-30 * dt);
            vx += (ex - vx) * k;
            vy += (ey - vy) * k;
        } else {
            // 속도 0 이고 위치도 그대로면 멈춘 것
            vx = vy = 0;
        }
    }

    /**
     * 착지 감지: 최근 0.15초 안에 아래로 빨랐는데(-2.2 m/s 아래) 지금 거의 멈췄으면 착지.
     * 상대 캐릭터는 보간 때문에 속도가 2~3 프레임에 걸쳐 바뀌므로 "최근 최솟값" 으로 본다.
     */
    private void detectLanding(double dt) {
        if (vy < minVy) {
            minVy = vy;
            minVyAge = 0;
        } else {
            minVyAge += dt;
            if (minVyAge > 0.15) {
                minVy = vy;
                minVyAge = 0;
            }
        }
        if (minVy < -2.2 && vy > minVy + 2.0 && vy > -1.0) {
            double impact = Math.min(11, -minVy);
            squashVel -= impact * 0.3;
            wince = 0.22;
            landings++;
            minVy = vy;
            minVyAge = 0;
        }
    }

    // ------------------------------------------------------------------
    // CharacterRig·CharacterPainter 가 읽는 값
    // ------------------------------------------------------------------

    /** 매달려 두 손이 잡은 곳 (월드 m, 상대 망치 머리). null 이면 평소처럼 자기 망치를 쥔다 (12주차 후반) */
    private Point2D.Double grip;

    void setGrip(double x, double y) {
        if (grip == null) grip = new Point2D.Double();
        grip.setLocation(x, y);
    }

    void clearGrip() {
        grip = null;
    }

    Point2D.Double grip() {
        return grip;
    }

    // ---- 대개편: 정상의 큰 망치 (큰 망치를 들었는지, 항아리 금·깨짐) ----
    private SummitArt.Look summitLook = SummitArt.Look.NONE;

    /** 정상 단계 모습 (EDT 에서 그리기 직전에 GamePanel 이 넣는다). null 이면 평소 모습 */
    void setSummitLook(SummitArt.Look look) {
        summitLook = look != null ? look : SummitArt.Look.NONE;
    }

    SummitArt.Look summitLook() {
        return summitLook;
    }

    CharacterRig.Pose pose() {
        return pose;
    }

    PlayerState state() {
        return state;
    }

    Role role() {
        return role;
    }

    /**
     * 항아리·몸에 걸 찌그러짐 변환 (몸 좌표 → 몸 좌표).
     * 착지: 항아리 바닥을 축으로 위아래로 눌림(옆으로는 퍼짐).
     * 날기: 몸 가운데를 축으로 속도 방향으로 늘어남(옆으로는 홀쭉).
     */
    AffineTransform squashTransform() {
        AffineTransform t = new AffineTransform();
        if (stretch > 1e-4 && state != null) {
            double ang = stretchAngle - state.bodyAngle();
            double cy = (CharacterRig.POT_BOTTOM + CharacterRig.HEAD_Y) / 2;
            t.translate(CharacterRig.POT_CX, cy);
            t.rotate(ang);
            t.scale(1 + stretch, 1 / (1 + stretch));
            t.rotate(-ang);
            t.translate(-CharacterRig.POT_CX, -cy);
        }
        if (Math.abs(squash) > 1e-4) {
            t.translate(CharacterRig.POT_CX, CharacterRig.POT_BOTTOM);
            t.scale(1 - squash * 0.7, 1 + squash);
            t.translate(-CharacterRig.POT_CX, -CharacterRig.POT_BOTTOM);
        }
        return t;
    }

    double facing() {
        return facing;
    }

    double tilt() {
        return tilt;
    }

    double lean() {
        return lean;
    }

    /** 숨쉬기: 몸통이 오르내리는 양 (m) */
    double breath() {
        return 0.006 * Math.sin(time * 2.2);
    }

    double side() {
        return side;
    }

    double bendL() {
        return bendL;
    }

    double bendR() {
        return bendR;
    }

    void setBendL(double v) {
        bendL = v;
    }

    void setBendR(double v) {
        bendR = v;
    }

    double squash() {
        return squash;
    }

    double stretch() {
        return stretch;
    }

    /** 눈을 감았나 (깜빡임 또는 착지 순간 질끈) */
    boolean eyesClosed() {
        return time < blinkUntil || wince > 0.05;
    }

    /** 착지 순간 질끈 감은 눈인가 (모양이 다름) */
    boolean wincing() {
        return wince > 0.05;
    }

    /** 무서움 0~1 (입 벌림, 눈썹) */
    double fear() {
        return fear;
    }

    double time() {
        return time;
    }

    int landings() {
        return landings;
    }

    SpringChain hair() {
        return hair;
    }

    SpringChain scarf() {
        return scarf;
    }

    SpringChain rope() {
        return rope;
    }

    // ------------------------------------------------------------------

    private static double approach(double cur, double target, double rate, double h) {
        return cur + (target - cur) * (1 - Math.exp(-rate * h));
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
