package mommy.client.ui;

import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 캐릭터 뼈대: 관절 자리(치수)와, 한 순간의 관절 위치(Pose)를 계산하는 곳.
 *
 * 몸 좌표 = PlayerState 의 (x, y) 를 원점으로 한 좌표 (m, y 위쪽 +, bodyAngle 만큼 회전).
 * 원점은 몸 충돌 상자(GameConfig.BODY_*)의 위쪽, 사람 가슴쯤이다. 아래로 항아리가 이어진다.
 *
 * <pre>
 *            ( 머리 )        HEAD_Y = 0.19   머리 기울기는 목(NECK_Y)을 축으로
 *              │ 목          NECK_Y = 0.03
 *   어깨 ●─────┼─────● 어깨   SHOULDER_Y = -0.03, x = ±0.16
 *        ╲   몸통   ╱  ← 팔: 어깨 ─(위팔 0.29)─ 팔꿈치 ─(아래팔 0.31)─ 손 (두 마디 IK)
 *      ══╧═════════╧══      항아리 입구 POT_MOUTH_Y = -0.28  (몸통 기울기의 축)
 *     (               )
 *    (     항아리      )     배 POT_BELLY_Y = -0.62, 반지름 GameConfig.POT_RADIUS
 *     (               )
 *       ╲___________╱       바닥 = GameConfig.BODY_BOTTOM (-0.93)
 * </pre>
 *
 * 망치: 기준점에서 hammerAngle 방향으로 뻗은 직선 위에 있다. 머리 = PlayerState.hammerHeadX/Y.
 *   손잡이는 머리에서 뒤로 HANDLE_LEN 만큼(짧을 때·길 때는 가슴 뒤로 0.25~1.1 m 만 나오게 줄임).
 *   두 손은 그 직선 위 "앞 손잡이·뒤 손잡이" 자리를 쥔다 → 망치가 손 안에서 미끄러지는 느낌.
 *
 * 팔 IK(두 원의 교점으로 팔꿈치 구하기)는 griffpatch 의 Scratch "Getting Over It v1.4"
 * (https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0) Hammer 스프라이트의
 * "intersect x1 y1 r1, x2 y2 r2, left?" 블록 계산식을 옮겼다(변수 a, c, r1r2 그대로).
 * 팔꿈치가 굽는 쪽은 원본처럼 고정하지 않고 "바깥·아래쪽" 을 고르고 부드럽게 넘어가게 바꿨다.
 * 그림은 원본 것을 쓰지 않고 CharacterPainter 가 Java2D 로 직접 그린다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class CharacterRig {

    // ---------------- 항아리 (몸 좌표, m) ----------------
    /** 항아리 가운데 x: 몸 충돌 상자의 가운데 (상자가 왼쪽으로 조금 치우쳐 있다) */
    static final double POT_CX = (GameConfig.BODY_LEFT + GameConfig.BODY_RIGHT) / 2;
    static final double POT_BOTTOM = GameConfig.BODY_BOTTOM;
    static final double POT_BELLY_HALF = GameConfig.POT_RADIUS;
    static final double POT_BELLY_Y = -0.62;
    static final double POT_FOOT_HALF = 0.15;
    static final double POT_MOUTH_Y = -0.28;
    static final double POT_MOUTH_HALF = 0.165;
    /** 입구 타원의 반높이 (살짝 위에서 내려다본 모양) */
    static final double POT_MOUTH_RY = 0.04;

    // ---------------- 사람 ----------------
    static final double SHOULDER_X = 0.16;
    static final double SHOULDER_Y = -0.03;
    static final double NECK_Y = 0.03;
    static final double HEAD_Y = 0.19;
    static final double HEAD_RX = 0.13;
    static final double HEAD_RY = 0.145;
    static final double UPPER_ARM = 0.29;
    static final double FOREARM = 0.31;

    // ---------------- 망치 ----------------
    /** 손잡이 길이 (머리 가운데 ~ 손잡이 끝) */
    static final double HANDLE_LEN = 2.1;
    /** 앞 손이 쥐는 자리: 기준점에서 망치 쪽으로 이만큼 (위로 들수록 더 멀리) */
    static final double GRIP_FRONT = 0.42;
    /** 두 손 사이 간격 */
    static final double GRIP_GAP = 0.2;

    private CharacterRig() {
    }

    /**
     * 한 순간의 관절 위치 (월드 좌표). CharacterAnimator 가 매 프레임 채우고 CharacterPainter 가 읽는다.
     * body/upper/head 는 "그 부위의 몸 좌표 → 월드" 변환이다.
     */
    static final class Pose {
        /** 항아리·몸 전체 (기준점 이동 + bodyAngle + 찌그러짐·늘어남) */
        final AffineTransform body = new AffineTransform();
        /** 몸통 (body + 입구를 축으로 한 몸 기울기) */
        final AffineTransform upper = new AffineTransform();
        /** 머리 (upper + 목을 축으로 한 머리 기울기) */
        final AffineTransform head = new AffineTransform();

        double shoulderLX, shoulderLY, shoulderRX, shoulderRY;
        double elbowLX, elbowLY, elbowRX, elbowRY;
        double handLX, handLY, handRX, handRY;

        /** 망치 방향 단위 벡터 (월드) */
        double dirX, dirY;
        /** 망치 머리 가운데, 손잡이 끝 (월드) */
        double hammerX, hammerY, buttX, buttY;
        /** 기준점에서 각 손이 쥔 자리까지 거리 (망치 방향) */
        double gripL, gripR;
        /** 매달려 있어 자기 망치를 숨기고 두 손이 상대 망치 머리를 잡고 있는지 (12주차 후반) */
        boolean hanging;

        /** 몸 좌표 한 점을 변환 t 로 월드 좌표로 */
        static Point2D.Double at(AffineTransform t, double x, double y) {
            Point2D.Double p = new Point2D.Double(x, y);
            t.transform(p, p);
            return p;
        }
    }

    /**
     * 관절 위치 계산.
     *
     * @param s    캐릭터 상태
     * @param a    애니메이션 값 (기울기·찌그러짐·손 배치·팔꿈치 방향). 팔꿈치 방향은 여기서 부드럽게 갱신한다
     * @param dt   지난 프레임부터 흐른 시간 (s). 0 이면 팔꿈치 방향을 바로 맞춘다
     * @param out  결과
     */
    static void layout(PlayerState s, CharacterAnimator a, double dt, Pose out) {
        // ---- 변환: 기준점 → bodyAngle → 찌그러짐 ----
        AffineTransform body = out.body;
        body.setToTranslation(s.x(), s.y());
        body.rotate(s.bodyAngle());
        body.concatenate(a.squashTransform());

        AffineTransform upper = out.upper;
        upper.setTransform(body);
        upper.rotate(a.lean(), 0, POT_MOUTH_Y);
        upper.translate(0, a.breath());

        AffineTransform head = out.head;
        head.setTransform(upper);
        head.rotate(a.tilt(), 0, NECK_Y);

        // ---- 어깨 ----
        Point2D.Double sl = Pose.at(upper, -SHOULDER_X, SHOULDER_Y);
        Point2D.Double sr = Pose.at(upper, SHOULDER_X, SHOULDER_Y);
        out.shoulderLX = sl.x;
        out.shoulderLY = sl.y;
        out.shoulderRX = sr.x;
        out.shoulderRY = sr.y;

        // ---- 망치 ----
        double dx = Math.cos(s.hammerAngle()), dy = Math.sin(s.hammerAngle());
        double len = s.hammerLen();
        out.dirX = dx;
        out.dirY = dy;
        out.hammerX = s.hammerHeadX();
        out.hammerY = s.hammerHeadY();
        double back = clamp(HANDLE_LEN - len, 0.25, 1.1);
        out.buttX = s.x() - dx * back;
        out.buttY = s.y() - dy * back;

        // 손 자리: 앞 손은 GRIP_FRONT(위로 들면 머리 위로 비키게 더 멀리), 뒤 손은 GRIP_GAP 만큼 뒤.
        // 망치 머리에 너무 붙지 않게, 손잡이 끝을 벗어나지 않게 자른다.
        double up = Math.max(0, dy);
        double front = clamp(GRIP_FRONT + 0.12 * up, -back + 0.08 + GRIP_GAP, len - 0.2);
        double rear = front - GRIP_GAP;
        // side: -1 이면 왼손이 앞, +1 이면 오른손이 앞 (망치가 오른쪽이면 오른손이 앞)
        double t = (a.side() + 1) / 2;
        out.gripR = rear + (front - rear) * t;
        out.gripL = front - (front - rear) * t;
        out.handLX = s.x() + dx * out.gripL;
        out.handLY = s.y() + dy * out.gripL;
        out.handRX = s.x() + dx * out.gripR;
        out.handRY = s.y() + dy * out.gripR;

        // ---- 매달림 (12주차 후반): 두 손이 상대 망치 머리를 나란히 꽉 쥔다, 자기 망치는 숨김 ----
        Point2D.Double hold = a.grip();
        out.hanging = hold != null;
        if (hold != null) {
            double fist = 0.055; // 두 주먹 사이 반 간격 (m)
            out.handLX = hold.x - fist;
            out.handLY = hold.y - 0.02;
            out.handRX = hold.x + fist;
            out.handRY = hold.y - 0.02;
        }

        // ---- 팔꿈치 (두 마디 IK) ----
        double[] e = new double[2];
        // 바깥쪽 방향: 왼팔은 몸의 왼쪽, 오른팔은 오른쪽 (몸 좌표 x 축을 월드로)
        double ox = Math.cos(s.bodyAngle() + a.lean());
        double oy = Math.sin(s.bodyAngle() + a.lean());
        a.setBendL(chooseBend(out.shoulderLX, out.shoulderLY, out.handLX, out.handLY, -ox, -oy, a.bendL(), dt));
        elbow(out.shoulderLX, out.shoulderLY, UPPER_ARM, out.handLX, out.handLY, FOREARM, a.bendL(), e);
        out.elbowLX = e[0];
        out.elbowLY = e[1];
        a.setBendR(chooseBend(out.shoulderRX, out.shoulderRY, out.handRX, out.handRY, ox, oy, a.bendR(), dt));
        elbow(out.shoulderRX, out.shoulderRY, UPPER_ARM, out.handRX, out.handRY, FOREARM, a.bendR(), e);
        out.elbowRX = e[0];
        out.elbowRY = e[1];
    }

    /**
     * 두 원의 교점 = 팔꿈치. 어깨(x1, y1)에서 위팔 길이 r1, 손(x2, y2)에서 아래팔 길이 r2 인 두 원.
     *
     * 계산식 출처: griffpatch, Scratch "Getting Over It v1.4" Hammer 스프라이트의 intersect 블록
     * (https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0). 원본 변수 이름을 그대로 두었다.
     *   r2 = 두 점 거리²,  r1r2 = r1² - r2²,  a = r1r2 / (2·거리²),
     *   c = √( 2(r1² + r2²)/거리² - r1r2²/거리⁴ - 1 )
     *   중점 + a·(손 - 어깨) ± (c/2)·(수직 벡터)
     * 원본은 닿지 않으면 그 프레임을 건너뛰었는데, 여기서는 팔을 쭉 편 모양으로 둔다.
     *
     * @param bend  -1 ~ 1. 부호가 굽는 쪽(+ 이면 어깨→손 방향의 왼쪽), 크기는 굽는 정도(0 이면 일직선)
     * @param out   팔꿈치 x, y
     */
    static void elbow(double x1, double y1, double r1, double x2, double y2, double r2, double bend, double[] out) {
        double cx = x1 - x2, cy = y1 - y2;
        double dist2 = cx * cx + cy * cy;
        double dist = Math.sqrt(dist2);
        if (dist < 1e-9) {
            out[0] = x1;
            out[1] = y1 - r1;
            return;
        }
        double c;
        double a;
        if (r1 + r2 <= dist) {
            // 닿지 않음: 팔을 쭉 편다 (위팔:아래팔 비율로 나눈 점)
            a = r1 / (r1 + r2) - 0.5;
            c = 0;
        } else if (Math.abs(r1 - r2) >= dist) {
            // 손이 어깨에 너무 가까움: 최대로 접는다
            a = 0;
            c = Math.sqrt(Math.max(0, (r1 + r2) * (r1 + r2) / dist2 - 1));
        } else {
            double r4 = dist2 * dist2;
            double r1r2 = r1 * r1 - r2 * r2;
            a = r1r2 / (2 * dist2);
            c = Math.sqrt(Math.max(0, 2 * (r1 * r1 + r2 * r2) / dist2 - r1r2 * r1r2 / r4 - 1));
        }
        double mx = (x1 + x2) / 2 + a * (x2 - x1);
        double my = (y1 + y2) / 2 + a * (y2 - y1);
        // (x2-x1, y2-y1) 를 반시계로 90° 돌린 벡터 = 어깨→손 방향의 왼쪽
        double px = -(y2 - y1), py = x2 - x1;
        out[0] = mx + px * c / 2 * bend;
        out[1] = my + py * c / 2 * bend;
    }

    /**
     * 팔꿈치가 굽을 쪽 고르기: 두 후보 중 "아래쪽 + 몸 바깥쪽(outX, outY)" 으로 더 나간 쪽.
     * 두 후보가 비슷하면 지금 쪽을 유지하고(떨림 방지), 바뀔 때는 dt 동안 조금씩 넘어간다.
     */
    private static double chooseBend(double sx, double sy, double hx, double hy, double outX, double outY,
                                     double current, double dt) {
        // 어깨→손 방향의 왼쪽 수직 벡터
        double px = -(hy - sy), py = hx - sx;
        double score = (px * outX + py * outY) * 0.5 - py; // 아래쪽(-y)을 더 좋아하고, 그다음 바깥쪽
        double target;
        double norm = Math.hypot(px, py);
        if (norm < 1e-9) {
            target = current >= 0 ? 1 : -1;
        } else {
            double s = score / norm;
            if (Math.abs(s) < 0.12) target = current >= 0 ? 1 : -1; // 비슷하면 유지
            else target = s > 0 ? 1 : -1;
        }
        if (dt <= 0) return target;
        double step = 7.0 * dt;
        if (current < target) return Math.min(target, current + step);
        return Math.max(target, current - step);
    }

    static double clamp(double v, double lo, double hi) {
        if (hi < lo) return (lo + hi) / 2;
        return v < lo ? lo : v > hi ? hi : v;
    }
}
