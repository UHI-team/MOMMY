package mommy.client.game;

import java.awt.Shape;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.dyn4j.collision.CategoryFilter;
import org.dyn4j.dynamics.Body;
import org.dyn4j.dynamics.BodyFixture;
import org.dyn4j.dynamics.contact.ContactConstraint;
import org.dyn4j.dynamics.joint.DistanceJoint;
import org.dyn4j.geometry.Geometry;
import org.dyn4j.geometry.MassType;
import org.dyn4j.geometry.Vector2;
import org.dyn4j.world.World;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * dyn4j 물리 세계 하나: 움직이지 않는 지형 + 내 항아리 몸통 + 망치 머리.
 * 상대 캐릭터는 여기 없다(각자 자기 캐릭터만 계산한다).
 * 게임 루프 스레드만 이 객체를 만진다(스레드 안전하지 않음).
 *
 * ── 망치 조작 원리 ─────────────────────────────────────────────
 *
 *          마우스(월드 좌표)
 *              ●            목표 T = C + (마우스 - C) 를 길이 0.6~2.4 m 로 자른 것
 *             /
 *        T ◎ /              망치 머리 H 는 T 로 가려고 한다.
 *          ↑ F (머리에)       F = μ · (v* - v) / dt     (크기는 F_MAX 까지)
 *          H ●                  v* = K · (T - H)       원하는 상대 속도 (V_MAX 까지)
 *           \                   v  = 머리 속도 - 몸통 속도
 *            \  망치             μ  = 두 물체의 환산 질량 (m·M / (m + M))
 *             \
 *          ( C )  ← 몸통에는 -F (작용·반작용)
 *          ======
 *
 *  - 망치가 허공에 있으면 가벼운 머리만 휙 움직이고 무거운 몸통은 거의 그대로다.
 *  - 망치 머리가 바위에 막히면 머리는 못 움직이고, 반대 방향 힘 -F 가 몸통을 민다.
 *      · 땅을 짚고 마우스를 아래로  → 머리가 땅을 누름 → 몸통이 위로 밀려 올라감
 *      · 턱 위에 걸고 마우스를 몸 쪽으로 → 마찰로 머리가 버팀 → 몸통이 턱 쪽으로 끌려옴
 *      · 마우스를 빠르게 휘두르면 큰 힘이 짧게 걸려 몸통이 튕겨 나감
 *  - 힘은 몸통의 무게 중심에 주므로 망치 때문에 몸통이 빙글빙글 돌지는 않는다.
 *  - 망치 길이는 거리 관절(DistanceJoint)로 0.6~2.4 m 를 넘지 못하게 묶는다.
 * ─────────────────────────────────────────────────────────────
 *
 * 담당: 게임플레이팀
 */
final class ClimbWorld {

    // ================= 튜닝 기본값 (docs/gameplay.md 표와 같이 고친다) =================
    // 실행 중에는 Tuning(슬라이더 창, F8)의 값을 쓴다. 아래는 그 기본값이다.
    /** 중력 가속도 (m/s²) */
    static final double GRAVITY = 9.8;
    /** 물리 한 스텝 시간 (s). 게임 루프 한 틱 = 물리 한 스텝 */
    static final double DT = 1.0 / GameConfig.GAME_HZ;

    /** 항아리 몸통(원) 밀도 (kg/m²). 반지름 0.5 m 원이면 약 19 kg */
    static final double POT_DENSITY = 24;
    /** 항아리 바닥판 밀도 (약 7 kg → 몸통 합계 약 26 kg). 무겁게 해서 무게 중심을 낮춘다(오뚝이처럼 바로 섬) */
    static final double POT_BASE_DENSITY = 60;
    /** 몸통 마찰. 0.8 → 1.0 (11주차 직접 해 보니 비탈에서 잘 미끄러짐) */
    static final double POT_FRICTION = 1.0;
    /** 몸통이 굴러가며 도는 것을 줄이는 회전 감쇠 */
    static final double POT_ANGULAR_DAMPING = 1.0;
    /**
     * 바로 서려는 회전력(안에 탄 사람이 균형을 잡는 셈): τ = -K·기운각 - C·회전속도, 크기는 MAX 까지.
     * MAX 가 있어서 세게 밀리면 넘어가기도 한다.
     */
    static final double UPRIGHT_STIFFNESS = 130, UPRIGHT_DAMPING = 40, UPRIGHT_MAX_TORQUE = 160;

    /**
     * 망치 머리 밀도. 반지름 0.18 m 원 넓이(0.102 m²) × 24.6 → 약 2.5 kg.
     * 처음 15(1.5 kg)는 직접 해 보니 "가볍고 휙휙" 움직여서 30(3 kg)으로 올렸다가,
     * 마우스 직결을 넣으면서 2.5 kg 으로 맞췄다(직결이 무게감·반응을 대신 맡음).
     */
    static final double HEAD_DENSITY = 24.6;
    /** 망치 머리 마찰. 크게 해야 턱에 걸었을 때 미끄러지지 않는다 */
    static final double HEAD_FRICTION = 1.2;

    static final double TERRAIN_FRICTION = 0.9;

    /**
     * 위치 오차 1 m 당 원하는 망치 상대 속도 (1/s). 마우스 직결이 움직임을 맡으므로 이건 "남은 오차 메우기"만 한다.
     * 20 으로 올리면 더 단단하지만 봇 굴뚝 오르기가 깨져서(48개 중 32개 성공) 10 으로 둔다.
     */
    static final double AIM_GAIN = 10;
    /** 망치 머리가 몸통에 대해 낼 수 있는 최고 속도 (m/s). 튕겨 오르는 세기의 상한. 8.5 → 7 → 10 (직결과 함께) */
    static final double MAX_HAMMER_SPEED = 10.0;

    /*
     * 망치 붙잡기(grip): 마찰만으로는 망치를 턱 위에 "살짝 얹고" 당길 때 누르는 힘(수직항력)이 작아서
     * 망치가 면을 따라 쭉 미끄러졌다. 그래서 망치 머리가 바위 윗면·비탈에 닿아 있으면
     * 면을 따라 미끄러지는 속도를 되돌리는 힘을 더 건다(면에서 떼는 방향은 건드리지 않아 들어 올리기는 자유).
     * 벽·천장(법선이 옆·아래)은 원래 마찰만 쓴다.
     */
    /** 미끄러지는 속도를 한 틱에 얼마나 되돌릴지 (0~1) */
    static final double GRIP_STRENGTH = 0.6;
    /** 붙잡는 힘의 상한 (N). 팔 힘(MAX_HAMMER_FORCE)과 같아서 웬만큼 끌어서는 안 미끄러진다 */
    static final double GRIP_MAX_FORCE = 350;
    /** 면의 법선이 이만큼 위를 향해야(윗면·비탈) 붙잡는다. 0.4 ≈ 66° 보다 완만한 면 */
    static final double GRIP_MIN_NORMAL_Y = 0.4;

    /*
     * 마우스 직결(앞먹임, feed-forward): 마우스를 움직이는 "속도" 그대로 망치를 움직인다.
     * 원하는 상대 속도 v* = (화면에서 마우스가 움직이는 속도, m/s) × FEED_FORWARD + K·(목표 - 머리)
     * 마우스 속도는 PotClimbGame 이 화면 좌표 변화로 구해서 넘긴다(몸·카메라가 움직여도 마우스를 안 움직이면 0).
     * 1 이면 마우스를 1 m 움직일 때 망치(막혀 있으면 몸)가 1 m 움직인다 → 항아리 게임처럼 "손에 쥔 막대" 느낌.
     * 0 이면 예전처럼 "목표까지 남은 거리"만 보고 따라간다(느리게 쫓아가는 스프링 느낌).
     */
    static final double FEED_FORWARD = 1.0;
    /** 팔 힘의 상한 (N). 전체 무게(약 28.5 kg × 9.8 ≈ 280 N)보다 훨씬 커야 짚고 몸을 들고, 마우스 직결로 빠르게 움직일 수 있다. 560 → 1500 */
    static final double MAX_HAMMER_FORCE = 1500;
    // ==========================================================================

    // 충돌 그룹: 지형은 몸통·머리와 부딪히고, 몸통과 머리는 서로 부딪히지 않는다
    private static final long CAT_TERRAIN = 1, CAT_POT = 2, CAT_HEAD = 4;

    /** 바닥판(사다리꼴) 넓이 (m²): 아래 폭 0.56, 위 폭 0.76, 높이 0.5 - 0.32 = 0.18 */
    static final double BASE_AREA = (0.56 + 0.76) / 2 * (GameConfig.POT_RADIUS - 0.32);

    private final World<Body> world = new World<>();
    private final Body terrain = new Body();
    private final Body pot = new Body();
    private final Body head = new Body();
    /** 손맛 값 (슬라이더 창이 실행 중에 바꿀 수 있음). 위 상수들은 이 값들의 기본값이다 */
    private final Tuning tuning;
    /** 마지막으로 물리 몸체에 넣은 tuning 버전. 다르면 무게·마찰·중력을 다시 넣는다 */
    private int appliedVersion = -1;
    private final List<BodyFixture> terrainFixtures = new ArrayList<>();
    private BodyFixture potRound, potBase, headFixture;
    private double reducedMass;

    /** 기본 손맛 값으로 만든다 (테스트용: 다른 테스트·슬라이더의 영향을 받지 않음) */
    ClimbWorld(List<Shape> terrainShapes, double startX, double startY) {
        this(terrainShapes, startX, startY, new Tuning());
    }

    ClimbWorld(List<Shape> terrainShapes, double startX, double startY, Tuning tuning) {
        this.tuning = tuning;
        world.setGravity(0, -GRAVITY);
        world.getSettings().setStepFrequency(DT);
        world.getSettings().setAtRestDetectionEnabled(false); // 몸이 2개뿐이라 잠재우기 불필요
        world.getSettings().setVelocityConstraintSolverIterations(10);
        world.getSettings().setPositionConstraintSolverIterations(4);

        // ---- 지형: 볼록 다각형 조각들을 정적(질량 무한) 몸체 하나에 붙인다 ----
        for (Shape s : terrainShapes) {
            BodyFixture f = terrain.addFixture(Geometry.createPolygon(toCcwVertices(s)), 1.0, TERRAIN_FRICTION, 0);
            f.setFilter(new CategoryFilter(CAT_TERRAIN, CAT_POT | CAT_HEAD));
            terrainFixtures.add(f);
        }
        terrain.setMass(MassType.INFINITE);
        world.addBody(terrain);

        // ---- 항아리 몸통: 원 + 납작한 바닥판 ----
        double r = GameConfig.POT_RADIUS;
        BodyFixture round = pot.addFixture(Geometry.createCircle(r), POT_DENSITY, POT_FRICTION, 0);
        BodyFixture base = pot.addFixture(Geometry.createPolygon(
                new Vector2(-0.28, -r), new Vector2(0.28, -r),
                new Vector2(0.38, -0.32), new Vector2(-0.38, -0.32)), POT_BASE_DENSITY, POT_FRICTION, 0);
        round.setFilter(new CategoryFilter(CAT_POT, CAT_TERRAIN));
        base.setFilter(new CategoryFilter(CAT_POT, CAT_TERRAIN));
        potRound = round;
        potBase = base;
        pot.setMass(MassType.NORMAL);
        pot.setAngularDamping(POT_ANGULAR_DAMPING);
        pot.translate(startX, startY);
        world.addBody(pot);

        // ---- 망치 머리: 작은 원. 회전은 막는다(굴러가면 턱에 걸리지 않음) ----
        BodyFixture hf = head.addFixture(Geometry.createCircle(GameConfig.HAMMER_HEAD_RADIUS),
                HEAD_DENSITY, HEAD_FRICTION, 0);
        hf.setFilter(new CategoryFilter(CAT_HEAD, CAT_TERRAIN));
        headFixture = hf;
        head.setMass(MassType.FIXED_ANGULAR_VELOCITY);
        head.setBullet(true);
        head.translate(startX + 0.9, startY - 0.1);
        world.addBody(head);

        applyTuning(); // 무게·마찰·중력을 손맛 값으로 맞추고 환산 질량 계산

        // ---- 망치 길이 한계: 몸통 중심 ~ 머리 중심 거리를 최소·최대 사이로 ----
        DistanceJoint<Body> reach = new DistanceJoint<>(pot, head,
                new Vector2(startX, startY), head.getWorldCenter());
        reach.setSpringEnabled(false);
        reach.setLimitsEnabled(GameConfig.HAMMER_MIN_LEN - 0.05, GameConfig.HAMMER_MAX_LEN + 0.05);
        reach.setCollisionAllowed(false);
        world.addJoint(reach);
    }

    /**
     * 물리 한 스텝. aimX, aimY 는 마우스가 가리키는 월드 좌표.
     * 위 그림의 망치 힘을 계산해 두 몸에 걸고 dyn4j 를 1/60 초 진행한다.
     */
    void step(double aimX, double aimY) {
        step(aimX, aimY, 0, 0);
    }

    /**
     * 물리 한 스텝 (마우스 직결 포함).
     * mouseVx, mouseVy: 화면에서 마우스가 움직이는 속도를 월드 단위(m/s, y 위쪽 +)로 바꾼 값.
     */
    void step(double aimX, double aimY, double mouseVx, double mouseVy) {
        if (tuning.version() != appliedVersion) applyTuning(); // 슬라이더로 값이 바뀌었으면 반영

        double gain = tuning.get(Tuning.Param.AIM_GAIN);
        double maxSpeed = tuning.get(Tuning.Param.MAX_HAMMER_SPEED);
        double maxForce = tuning.get(Tuning.Param.MAX_HAMMER_FORCE);
        double upright = tuning.get(Tuning.Param.UPRIGHT);

        Vector2 c = potCenter();
        Vector2 target = hammerTarget(c.x, c.y, aimX, aimY);
        Vector2 h = head.getWorldCenter();

        // 원하는 상대 속도 v* = K·(T - H), 크기는 V_MAX 까지
        // 원하는 상대 속도 v* = 직결 × 마우스 속도 + K·(T - H), 크기는 V_MAX 까지
        double ff = tuning.get(Tuning.Param.FEED_FORWARD);
        Vector2 want = new Vector2(target.x - h.x, target.y - h.y).multiply(gain)
                .add(mouseVx * ff, mouseVy * ff);
        if (want.getMagnitude() > maxSpeed) want.setMagnitude(maxSpeed);

        // 지금 상대 속도 v = 머리 속도 - 몸통 속도
        Vector2 rel = head.getLinearVelocity().difference(pot.getLinearVelocity());

        // F = μ·(v* - v)/dt, 크기는 F_MAX 까지
        Vector2 force = want.subtract(rel).multiply(reducedMass / DT);
        if (force.getMagnitude() > maxForce) force.setMagnitude(maxForce);

        head.applyForce(force);              // 머리에 +F
        pot.applyForce(force.getNegative()); // 몸통에 -F (무게 중심에 걸어서 회전은 안 생김)
        applyGrip();                         // 망치가 윗면에 얹혀 있으면 미끄러지지 않게 붙잡기

        // 몸통을 바로 세우려는 회전력 (오뚝이). "바로 서는 힘" 배율을 세 값에 함께 곱한다
        double tilt = Math.IEEEremainder(pot.getTransform().getRotationAngle(), 2 * Math.PI);
        double torque = upright * (-UPRIGHT_STIFFNESS * tilt - UPRIGHT_DAMPING * pot.getAngularVelocity());
        double maxTorque = upright * UPRIGHT_MAX_TORQUE;
        pot.applyTorque(Math.max(-maxTorque, Math.min(maxTorque, torque)));

        world.step(1);
    }

    /**
     * 손맛 값 중 물리 몸체에 직접 넣어야 하는 것(무게, 마찰, 중력)을 넣는다.
     * 게임 루프 스레드에서만 부른다(dyn4j 는 스레드 안전하지 않으므로 슬라이더가 직접 만지지 않는다).
     */
    private void applyTuning() {
        appliedVersion = tuning.version();

        world.setGravity(0, -tuning.get(Tuning.Param.GRAVITY));

        // 마찰: dyn4j 는 두 물체 마찰을 √(a·b) 로 섞는다
        for (BodyFixture f : terrainFixtures) f.setFriction(tuning.get(Tuning.Param.TERRAIN_FRICTION));
        potRound.setFriction(tuning.get(Tuning.Param.POT_FRICTION));
        potBase.setFriction(tuning.get(Tuning.Param.POT_FRICTION));
        headFixture.setFriction(tuning.get(Tuning.Param.HEAD_FRICTION));

        // 무게: 슬라이더는 kg 이고 dyn4j 는 밀도를 받으므로 넓이로 나눈다.
        // 몸통은 원·바닥판 밀도를 같은 비율로 키워서 무게 중심(오뚝이 성질)은 그대로 둔다.
        double potScale = tuning.get(Tuning.Param.POT_MASS) / Tuning.defaultPotMass();
        potRound.setDensity(POT_DENSITY * potScale);
        potBase.setDensity(POT_BASE_DENSITY * potScale);
        pot.setMass(MassType.NORMAL);
        headFixture.setDensity(tuning.get(Tuning.Param.HEAD_MASS) / Tuning.HEAD_AREA);
        head.setMass(MassType.FIXED_ANGULAR_VELOCITY);

        double m = head.getMass().getMass();
        double bigM = pot.getMass().getMass();
        reducedMass = m * bigM / (m + bigM);
    }

    /** 테스트용: 지금 망치 머리·몸통 질량 (kg) */
    double headMass() {
        return head.getMass().getMass();
    }

    double potMass() {
        return pot.getMass().getMass();
    }

    /**
     * 망치 붙잡기. 지난 스텝의 접촉 중 "지형이 머리를 아래에서 받치는" 것(법선이 위쪽)을 찾아,
     * 머리 속도에서 면을 따라가는 성분 v_t 만 골라 F = -m·v_t/dt·GRIP_STRENGTH 를 건다(크기는 GRIP_MAX_FORCE 까지).
     *
     *        ↑ n (법선, 지형 → 머리)
     *   ←F   ●→ v_t        면을 따라 미끄러지려는 속도를 되돌림
     *   ▔▔▔▔▔▔▔▔▔ 바위 윗면  (n 방향으로 떼는 건 막지 않음)
     */
    private void applyGrip() {
        double strength = tuning.get(Tuning.Param.GRIP_STRENGTH);
        double maxGrip = tuning.get(Tuning.Param.GRIP_MAX_FORCE);
        if (strength <= 0 || maxGrip <= 0) return; // 붙잡기 끔 → 마찰만
        Vector2 v = head.getLinearVelocity();
        for (ContactConstraint<Body> cc : world.getContacts(head)) {
            if (!cc.isEnabled() || cc.isSensor()) continue;
            Vector2 n = cc.getNormal().copy();      // dyn4j 법선은 body1 → body2 방향
            if (cc.getBody1() == head) n.negate();  // 항상 "지형 → 머리" 방향으로 맞춘다
            if (n.y < GRIP_MIN_NORMAL_Y) continue;  // 벽·천장은 원래 마찰만
            Vector2 slide = v.difference(n.product(v.dot(n)));
            Vector2 grip = slide.multiply(-head.getMass().getMass() / DT * strength);
            if (grip.getMagnitude() > maxGrip) grip.setMagnitude(maxGrip);
            head.applyForce(grip);
            return; // 접촉이 여러 개여도 한 번만
        }
    }

    /** 망치 머리가 지금 지형에 닿아 있는지 (UI·테스트용) */
    boolean isHammerTouching() {
        return world.isInContact(head, terrain);
    }

    /**
     * 망치 머리 목표: 몸통 중심에서 마우스 쪽으로, 길이를 HAMMER_MIN_LEN ~ HAMMER_MAX_LEN 로 자른다.
     * 마우스가 몸통 중심과 거의 겹치면 오른쪽을 목표로 한다.
     */
    static Vector2 hammerTarget(double cx, double cy, double aimX, double aimY) {
        double dx = aimX - cx, dy = aimY - cy;
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return new Vector2(cx + GameConfig.HAMMER_MIN_LEN, cy);
        }
        double clamped = Math.max(GameConfig.HAMMER_MIN_LEN, Math.min(GameConfig.HAMMER_MAX_LEN, len));
        return new Vector2(cx + dx / len * clamped, cy + dy / len * clamped);
    }

    /** 테스트용: 망치 머리를 (x, y) 에 바로 놓고 멈춘다 (예: 턱 위에 걸어 둔 채 매달린 상태 만들기) */
    void placeHammer(double x, double y) {
        head.getTransform().setTranslation(x, y);
        head.setLinearVelocity(0, 0);
        head.clearAccumulatedForce();
        head.getPreviousTransform().set(head.getTransform());
    }

    /** 순간이동: 몸통을 (x, y) 에 똑바로 세우고 멈춘다. 망치는 머리 위로 들어 둔다 */
    void teleport(double x, double y) {
        pot.getTransform().setRotation(0);
        pot.getTransform().setTranslation(x, y);
        pot.setLinearVelocity(0, 0);
        pot.setAngularVelocity(0);
        head.getTransform().setTranslation(x, y + GameConfig.HAMMER_MIN_LEN + 0.1);
        head.setLinearVelocity(0, 0);
        pot.clearAccumulatedForce();
        head.clearAccumulatedForce();
        // 연속 충돌 검사(CCD)가 옛 위치 → 새 위치를 "움직인 길"로 착각하지 않게 이전 위치도 맞춘다
        pot.getPreviousTransform().set(pot.getTransform());
        head.getPreviousTransform().set(head.getTransform());
    }

    /** 몸통 중심 (= 원의 중심, PlayerState 의 x, y) */
    Vector2 potCenter() {
        return pot.getTransform().getTranslation();
    }

    /** 지금 상태를 불변 PlayerState 로 */
    PlayerState snapshot() {
        Vector2 c = potCenter();
        Vector2 h = head.getWorldCenter();
        Vector2 v = pot.getLinearVelocity();
        return new PlayerState(c.x, c.y, pot.getTransform().getRotationAngle(),
                Math.atan2(h.y - c.y, h.x - c.x), c.distance(h), v.x, v.y);
    }

    // ------------------------------------------------------------------

    /** java.awt.Shape(닫힌 볼록 다각형) → 반시계 방향 꼭짓점 배열 (dyn4j 는 반시계만 받는다) */
    static Vector2[] toCcwVertices(Shape s) {
        List<Vector2> pts = new ArrayList<>();
        double[] c = new double[6];
        for (PathIterator it = s.getPathIterator(null); !it.isDone(); it.next()) {
            int type = it.currentSegment(c);
            if (type == PathIterator.SEG_MOVETO || type == PathIterator.SEG_LINETO) {
                Vector2 p = new Vector2(c[0], c[1]);
                if (pts.isEmpty() || !pts.get(pts.size() - 1).equals(p, 1e-9)) pts.add(p);
            } else if (type != PathIterator.SEG_CLOSE) {
                throw new IllegalArgumentException("지형은 직선 다각형만 쓸 수 있다");
            }
        }
        if (pts.size() > 1 && pts.get(0).equals(pts.get(pts.size() - 1), 1e-9)) pts.remove(pts.size() - 1);
        double area2 = 0;
        for (int i = 0; i < pts.size(); i++) {
            Vector2 a = pts.get(i), b = pts.get((i + 1) % pts.size());
            area2 += a.x * b.y - b.x * a.y;
        }
        if (area2 < 0) Collections.reverse(pts);
        return pts.toArray(new Vector2[0]);
    }
}
