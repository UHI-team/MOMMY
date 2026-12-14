package mommy.client.game;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 항아리 캐릭터의 조작·중력·충돌 계산 (원본 블록 코드를 그대로 옮긴 것).
 *
 * 출처: griffpatch, Scratch "Getting Over It v1.4" (https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *       Player 스프라이트의 블록(tick, move hammer, hammer tick, move player next, momentum, Extent, Gravity,
 *       Hammer Impact, hammer wall?, last contact, fix player, fix hammer, Get Scroll, Tick Player, centre,
 *       Fix Collisions)을 같은 순서·같은 숫자로 Java 로 옮겼다. 그림·맵·소리·네트워크는 우리가 직접 만든 것이다.
 *
 * ── 한 프레임(원본 1/30 초) 처리 순서 = 원본 "All Broadcast Ticks" ──────────────
 *
 *   frame(mouseX, mouseY)
 *    ├ centre()            레벨을 플레이어 기준으로 옮기기 (우리는 월드 좌표로 검사하니 할 일 없음)
 *    ├ fixCollisions()     지형에 끼었으면 fix 표 순서대로 1~2 px 씩 밀어 빼내기 (몸 → 망치)
 *    └ tickPlayer()
 *        ├ tick()          ① 중력  ② 마우스 → 망치 목표(40%)  ③ 변화량 40 / 속도 50 / 길이 26~77 제한(원본 102)
 *        │   └ moveHammer()   ④ 1 px 안팎의 하위 스텝으로 나눠 움직이기
 *        │       ├ 망치가 지형에 박혀 있으면 → movePlayerNext()  몸이 반대로 움직임 + momentum
 *        │       └ 아니면                 → moveHammerFirst() → hammerTick() × 스텝 수
 *        │                                  (망치 먼저, 그다음 몸. 막히면 ±1 px 비켜 보기, 착지, 튕김)
 *        └ 카메라 Get Scroll
 *
 * 단위는 원본 그대로: 위치 px(= 1/40 m), 속도 px/프레임, 1 프레임 = 1/30 초. y 는 위가 + (Scratch 와 같음).
 * 월드 m 로 바꾸는 일은 snapshot().toPlayerState() 가 한다.
 *
 * 원본과 다르게 한 점 (docs/gameplay.md 6장)
 *   - touching (Level) 은 그림 픽셀 대신 TerrainCollider(dyn4j 볼록 분해 + SAT)로 검사한다.
 *     원본처럼 반올림한 위치에서 검사한다(원본은 반올림 위치가 같으면 결과를 재사용: sensePX/sameHX).
 *   - 우주·행성 중력(PLAYER Y > 11990), 소리 재생, 나레이터, 타이머, 클라우드, 개발자 전용 키는 뺐다.
 *     소리가 나던 자리는 ClimbSounds 이름의 사건으로 남겼다(drainEvents).
 *   - PLAYER X 를 -1000~5480 대신 우리 맵 너비(0 ~ 너비) 안으로 자른다.
 *   - 그림에만 쓰이고 아무도 읽지 않는 변수(touch x/y, last mouse x/y, DEBUG)는 뺐다.
 *   - (12주차) 망치 최대 길이 MAX LEN 을 102 → 77 px 로 줄였다("망치가 너무 길다"는 의견). 손맛 창에서 40~110 조절.
 *   - (12주차) 협동 장치(문·승강판·다리)가 켜지고 꺼지며 지형이 바뀐 순간 끼면 빼내는 unstick() 을 더했다(원본엔 장치 없음).
 *
 * 게임 루프 스레드에서만 쓴다(스레드 안전하지 않음).
 *
 * 담당: 게임플레이팀(조작)
 */
final class ScratchClimber {

    // ======================= 원본 숫자 (손맛과 상관없는 고정값) =======================
    /** 원본 프레임 수: 초당 30 */
    static final int FRAME_HZ = 30;
    /** 원본 1 px = 1/40 m */
    static final double PX_PER_M = GameConfig.SCRATCH_PX_PER_M;
    /** 망치 쥔 점(어깨) = 기준점 + (cox, coy). 원본 Game Loop: cox = 0, coy = 20 */
    static final double COX = 0, COY = 20;
    /** 망치 최소 길이 (기준점 ~ 망치 머리, px). 원본 Game Loop: MIN LEN = 26 */
    static final double MIN_LEN = 26;
    /**
     * 망치 최대 길이 기본값 (px) = GameConfig.HAMMER_MAX_LEN × 40 = 77.
     * 원본 Game Loop 은 MAX LEN = 102 (ORIGINAL_MAX_LEN). 12주차에 "망치가 너무 길다"는 의견으로 약 75% 로 줄였다.
     * 실제로 쓰는 값은 손맛 창의 Tuning.Param.MAX_LEN (기본 77, 40~110) 이다.
     */
    static final double MAX_LEN = Math.round(GameConfig.HAMMER_MAX_LEN * PX_PER_M);
    /** 원본 Game Loop 의 MAX LEN (비교·문서용) */
    static final double ORIGINAL_MAX_LEN = 102;
    /** 원본 마우스 범위 = 무대 480 x 360 의 반 */
    static final double STAGE_HALF_W = 240, STAGE_HALF_H = 180;
    /** last contact: 마지막으로 닿은 곳보다 이만큼(px) 아래에서 닿으면 "Fall" */
    static final double FALL_DROP = 650;
    /** move hammer: 몸 기준점이 이 높이(px) 아래로 처음 내려가면 첨벙 소리 */
    static final double SPLASH_Y = -43;
    /** 끼었을 때 빼내는 순서 (원본 리스트 fix). (x, y) 쌍 9개 */
    static final double[] FIX = {0, 1, -1, -1, 2, 0, 0, 1, -2, 0, 1, -2, -1, 0, 2, 0, -1, 2};

    // ======================= 원본 변수 (Stage / Player 스프라이트) =======================
    /** PLAYER X, PLAYER Y: 몸 기준점 (px) */
    private double playerX, playerY;
    /** PLAYER SX, PLAYER SY: 몸 속도 (px/프레임) */
    private double playerSX, playerSY;
    /** HAMMER X, HAMMER Y: 망치 머리 가운데 (px) */
    private double hammerX, hammerY;
    /** HAMMER AIR: 망치가 허공에서 움직인 프레임 수 (박히면 0) */
    private int hammerAir;
    /** FRAME: 프레임 번호, last touch: 망치 소리 간격 제한용 */
    private int frameNo, lastTouch;
    /** last tx, last ty: 지난 프레임의 망치 움직임 (변화량 제한용) */
    private double lastTx, lastTy;
    /** last h dist: 지난 프레임에 망치가 실제로 움직인 거리 */
    private double lastHDist;
    /** effort: 이번 프레임에 마우스로 휘두른 세기, lastEffort: 휘두름 소리 중복 방지 */
    private double effort, lastEffort;
    /** Contact Y: 마지막으로 지형에 닿았을 때의 높이 (떨어짐 판정) */
    private double contactY;

    // 원본에서 여러 블록이 같이 쓰는 전역 임시 변수 (값이 블록 사이에서 이어지므로 원본처럼 필드로 둔다)
    private double distance, dx, dy, tx, ty, ox, oy, ax, hvy;
    private int touch;

    // ======================= 우리 쪽 =======================
    private final TerrainCollider collider;
    private final Tuning tuning;
    private final CameraFollower camera = new CameraFollower();
    /** PLAYER X 를 자르는 범위 (원본 -1000 ~ 5480 대신 맵 가로 범위, px) */
    private final double minX, maxX;

    // 이번 프레임에 쓰는 손맛 값 (frame() 처음에 Tuning 에서 한 번 읽음)
    private double follow, maxChange, maxSpeed, maxLen, pushBack, momentumKeep, blend, blendDown, impact, gravity,
            maxFall, slide;

    /** 이번 프레임에 생긴 소리 사건 (이름 → 가장 센 값) */
    private final Map<String, Double> events = new LinkedHashMap<>();
    /** 지금까지 "Fall" 이 난 횟수 (테스트·통계용) */
    private int fallCount;

    /**
     * @param collider 지형 검사기
     * @param tuning   손맛 값
     * @param startX   시작 기준점 x (px)
     * @param startY   시작 기준점 y (px)
     * @param mapWidthPx 맵 너비 (px). PLAYER X 를 0 ~ 이 값으로 자른다
     */
    ScratchClimber(TerrainCollider collider, Tuning tuning, double startX, double startY, double mapWidthPx) {
        this.collider = collider;
        this.tuning = tuning;
        this.minX = 0;
        this.maxX = mapWidthPx;
        readTuning();
        newGame(startX, startY);
    }

    /** 원본 "Game Loop" 맨 앞의 초기화 부분 */
    private void newGame(double x, double y) {
        frameNo = 0;
        playerX = x;
        playerY = y;
        contactY = playerY;
        hammerX = playerX;   // 원본: 망치를 몸 기준점에 두고 시작 → 첫 프레임에 Extent 가 밖으로 밀어낸다
        hammerY = playerY;
        playerSX = 0;
        playerSY = 0;
        camera.snapTo(playerX, playerY);
        hammerAir = 100;
        lastTouch = 0;
        lastTx = lastTy = 0;
        lastHDist = 0;
        effort = lastEffort = 0;
    }

    // ==================================================================
    // 한 프레임 = 원본 "All Broadcast Ticks"
    // ==================================================================

    /**
     * 원본 한 프레임(1/30 초). mouseX, mouseY 는 원본 무대 좌표(가운데 0, 오른쪽·위 +, ±240 x ±180)이며
     * "망치 쥔 점에서 망치 머리까지 가고 싶은 방향·거리"를 뜻한다.
     * 원본 Game Loop: FRAME += 1 → All Broadcast Ticks (centre → Fix Collisions → Swing Hammer(받는 곳 없음)
     * → Tick Player → Position Level·Limbs(그림)).
     */
    void frame(double mouseX, double mouseY) {
        readTuning();
        events.clear();
        frameNo += 1;
        double mx = Math.max(-STAGE_HALF_W, Math.min(STAGE_HALF_W, mouseX));
        double my = Math.max(-STAGE_HALF_H, Math.min(STAGE_HALF_H, mouseY));
        if (heavy) my -= HEAVY_SAG; // 사람이 매달린 무게로 망치가 아래로 처진다
        centre();
        fixCollisions();
        tickPlayer(mx, my);
    }

    private void readTuning() {
        double[] v = tuning.snapshot();
        follow = v[Tuning.Param.FOLLOW.ordinal()] * (heavy ? HEAVY_FOLLOW : 1); // 누가 매달려 있으면 망치가 무겁게
        maxChange = v[Tuning.Param.MAX_CHANGE.ordinal()];
        maxSpeed = v[Tuning.Param.MAX_SPEED.ordinal()] * (heavy ? HEAVY_MAX_SPEED : 1);
        maxLen = v[Tuning.Param.MAX_LEN.ordinal()] * reachScale; // 망치 내밀기 중이면 길게 (12주차 후반)
        pushBack = v[Tuning.Param.PUSH_BACK.ordinal()];
        momentumKeep = v[Tuning.Param.MOMENTUM.ordinal()];
        blend = v[Tuning.Param.MOMENTUM_BLEND.ordinal()];
        blendDown = v[Tuning.Param.MOMENTUM_BLEND_DOWN.ordinal()];
        impact = v[Tuning.Param.IMPACT.ordinal()];
        gravity = v[Tuning.Param.GRAVITY.ordinal()];
        maxFall = v[Tuning.Param.MAX_FALL.ordinal()];
        slide = v[Tuning.Param.SLIDE.ordinal()];
    }

    /**
     * 원본: when I receive centre — CAMERA X = round(PLAYER X), CAMERA Y = round(PLAYER Y).
     * Scratch 는 무대 안의 그림끼리만 겹침을 볼 수 있어서 충돌 검사 전에 레벨을 플레이어 근처로 옮겨 둔다.
     * 우리는 월드 좌표로 바로 검사하므로 할 일이 없다(순서를 보여 주려고 남겨 둔 자리).
     */
    private void centre() {
        // 할 일 없음
    }

    /** 원본: when I receive Fix Collisions — fix player, fix hammer */
    private void fixCollisions() {
        fixPlayer();
        fixHammer();
    }

    /** 원본: when I receive Tick Player — tick, 그리고 카메라 Get Scroll (개발자 전용 W 키 비행은 뺐다) */
    private void tickPlayer(double mouseX, double mouseY) {
        tick(mouseX, mouseY);
        camera.follow(playerX + COX, playerY + COY);
        // 원본: CAMERA X = round(_camera x), CAMERA Y = round(_camera y), CAMERA Y 는 0 이상
        //       → 우리는 부드럽게 그리려고 반올림하지 않고, 경계 자르기는 CameraFollower.view() 가 한다
    }

    // ==================================================================
    // tick
    // ==================================================================

    /** 원본: define tick */
    private void tick(double mouseX, double mouseY) {
        double lastHx = hammerX;
        double lastHy = hammerY;
        gravity();
        if (playerX < minX) playerX = minX;   // 원본: -1000
        if (playerX > maxX) playerX = maxX;   // 원본: 5480
        if (playerSY < -maxFall) playerSY = -maxFall;   // 원본: -64
        // 망치 목표: 마우스 = "망치 쥔 점에서 본 망치 위치". 남은 거리의 40% 만큼 간다
        tx = follow * (mouseX - (hammerX - (playerX + COX)));
        ty = follow * (mouseY - (hammerY - (playerY + COY)));
        // 지난 프레임보다 움직임이 40 넘게 바뀌지 않게 (홱 휘두르기 제한)
        distance = dist(tx - lastTx, ty - lastTy);
        if (distance > maxChange) {
            tx = ((tx - lastTx) / (distance / maxChange)) + lastTx;
            ty = ((ty - lastTy) / (distance / maxChange)) + lastTy;
        }
        effort = distance;
        lastTx = tx;
        lastTy = ty;
        // 한 프레임 망치 이동은 50 까지
        distance = dist(tx, ty);
        if (distance > maxSpeed) {
            tx = tx / (distance / maxSpeed);
            ty = ty / (distance / maxSpeed);
        }
        // 망치 길이 26 ~ 77 (원본 102, 12주차에 줄임)
        extent(((hammerX + tx) - playerX), ((hammerY + ty) - playerY));
        // 하위 스텝 수 = 망치 이동과 (몸 속도 + 망치 이동) 중 긴 쪽을 1 px 단위로
        distance = dist(tx, ty);
        double t = distance;
        distance = dist(playerSX + tx, playerSY + ty);
        if (t > distance) distance = t;
        if (distance < 1) {
            distance = 1;
        } else {
            distance = Math.ceil(distance);
        }
        dx = playerSX / distance;
        dy = playerSY / distance;
        hvy = playerSY + ty;
        moveHammer(tx / distance, ty / distance, distance);
        lastHDist = dist(hammerX - lastHx, hammerY - lastHy);
    }

    /**
     * 원본: define Extent (dx, dy) — 망치 머리가 기준점에서 MIN LEN ~ MAX LEN 안에 있게 tx, ty 를 고친다.
     * MAX LEN 은 원본 102 대신 손맛 값 maxLen (기본 77, 12주차에 줄임). 계산은 원본 그대로.
     */
    private void extent(double edx, double edy) {
        distance = dist(edx, edy);
        if (distance > maxLen) {
            tx += (div(edx, distance) * maxLen) - edx;
            ty += (div(edy, distance) * maxLen) - edy;
        }
        if (distance < MIN_LEN) {
            tx += (div(edx, distance) * MIN_LEN) - edx;
            ty += (div(edy, distance) * MIN_LEN) - edy;
        }
    }

    /** 원본: define Gravity — 일반 구역만 (우주 PLAYER Y > 16000, 행성 PLAYER Y ≥ 11990 구역은 우리 맵에 없음) */
    private void gravity() {
        playerSY += -gravity;   // 원본: PLAYER SY += -1.3
    }

    // ==================================================================
    // move hammer
    // ==================================================================

    /**
     * 원본: define move hammer (dx, dy, distance).
     * 지난 프레임에 망치가 거의 안 움직였으면(3 px 미만) 이번 방향으로 1 px 밀어 보고(hammer wall?),
     * 지형에 박혀 있으면 망치 대신 몸을 반대로 움직인다(move player next). 아니면 망치 먼저(move hammer first).
     */
    private void moveHammer(double mdx, double mdy, double mdist) {
        ox = playerX;
        oy = playerY;
        if (lastHDist < 3) {
            tx = hammerX;
            ty = hammerY;
            hammerWall(mdx + (playerSX / mdist), mdy + (playerSY / mdist));
            hammerX = tx;
            hammerY = ty;
        } else {
            touch = 0;
        }
        if (touch > 0) {
            movePlayerNext(-pushBack * mdx, -pushBack * mdy);   // 원본: -0.5
        } else {
            moveHammerFirst(mdx, mdy, playerSX, playerSY);
        }
        if (playerY < SPLASH_Y && !(oy < SPLASH_Y)) {
            sound(ClimbSounds.SPLASH, 1);
        }
    }

    /** 원본: define hammer wall? (dx, dy) — 움직일 방향으로 망치를 1 px 밀어 보고 지형에 닿는지 */
    private void hammerWall(double wdx, double wdy) {
        double t = dist(wdx, wdy);
        if (Math.abs(div(wdx, t)) > 0.2) hammerX += div(wdx, Math.abs(wdx));
        if (Math.abs(div(wdy, t)) > 0.2) hammerY += div(wdy, Math.abs(wdy));
        touch = touchingHammer() ? 1 : 0;
        if (touch > 0) {
            if (effort > 17 && lastEffort < 18) {
                if (Math.abs(hammerX - playerX) > 40) {
                    sound(ClimbSounds.WHOOSH, effort / 40);   // 원본: whu
                } else {
                    sound(ClimbSounds.JUMP, effort / 40);     // 원본: jump
                }
                lastEffort = effort;
            }
        } else if (effort < 5) {
            lastEffort = 0;
        }
    }

    /**
     * 원본: define move player next (dx, dy) — 망치가 박혀 있을 때. 몸을 (dx + 몸 속도) 씩 스텝 수만큼 움직이고
     * x, y 따로 지형에 막히면 그 방향 속도를 0 으로. 끝나면 실제로 움직인 거리로 momentum.
     */
    private void movePlayerNext(double pdx, double pdy) {
        if (hammerAir > 0) {
            hammerAir = 0;   // (원본은 여기서 그림용 touch x/y 도 정한다 — 아무도 안 읽어서 뺐다)
        }
        long n = Math.round(distance);   // Scratch repeat 는 횟수를 반올림한다
        for (long i = 0; i < n; i++) {
            tx = playerX;
            ty = playerY;
            playerX += pdx;
            playerX += dx;
            if (touchingPlayer()) {
                playerX = tx;
                playerSX = 0;
                dx = 0;
            }
            playerY += pdy;
            playerY += dy;
            if (touchingPlayer()) {
                playerY = ty;
                playerSY = 0;
                dy = 0;
            }
        }
        momentum(momentumKeep * (playerX - ox), (momentumKeep * (playerY - oy)) + 0);   // 원본: 0.55
    }

    /**
     * 원본: define momentum (dx, dy) — 몸 속도를 (dx, dy) 쪽으로 섞는다.
     * 망치가 몸 바로 아래(방향 y < -0.75)면 1.0(그대로 받아들임), 아니면 0.77.
     */
    private void momentum(double mx, double my) {
        distance = dist(hammerX - playerX, hammerY - playerY);
        double t = div(hammerY - playerY, distance);
        if (t < -0.75) {
            playerSX += blendDown * (mx - playerSX);   // 원본: 1
            playerSY += blendDown * (my - playerSY);
        } else {
            playerSX += blend * (mx - playerSX);       // 원본: 0.77
            playerSY += blend * (my - playerSY);
        }
    }

    /** 원본: define move hammer first (dx, dy, lpsx, lpsy) — 남은 스텝 수(distance)가 1 미만이 될 때까지 hammer tick */
    private void moveHammerFirst(double hdx, double hdy, double lpsx, double lpsy) {
        int guard = 0;
        while (!(distance < 1) && guard++ < 10_000) {
            hammerTick(hdx, hdy, hammerX, hammerY, lpsx, lpsy);
            distance += -1;
        }
        hammerAir += 1;
    }

    /**
     * 원본: define hammer tick (dx, dy, hx, hy, lpsx, lpsy) — 하위 스텝 하나.
     * lpsx, lpsy = 이번 프레임 시작 때의 몸 속도. (hx, hy 는 원본에서도 쓰지 않는 인자)
     *
     *  [망치] 한 스텝 움직임 → 지형에 닿으면 x-1, x+1 로 비켜 보기
     *         · 비켜서 빠지면: 빨리 떨어지는 중(hvy < -5)이면 몸을 그쪽으로 살짝 밀기
     *         · 다 막히면: 망치는 제자리, 세게 떨어지던 중이면 Hammer Impact
     *  [몸]   한 스텝 움직임 → 지형에 닿으면 x-1, x+1 로 비켜 보기(비탈 미끄럼)
     *         · 다 막히면: y 를 되돌리고 착지(clunk, 살짝 튕김) 또는 옆으로 미끄러지기
     */
    @SuppressWarnings("unused")
    private void hammerTick(double hdx, double hdy, double hx, double hy, double lpsx, double lpsy) {
        tx = hammerX;
        ty = hammerY;
        hammerX += hdx;
        hammerY += hdy;
        hammerX += dx;
        hammerY += dy;
        ax = 0;
        if (touchingHammer()) {
            hammerX += -1;
            if (touchingHammer()) {
                hammerX += 2;
                if (touchingHammer()) {
                    lastContact();
                    if (effort > 10) {
                        if (frameNo > lastTouch) {
                            sound(ClimbSounds.HARDHIT, effort / 40);   // 원본: hardhit_fabricb
                            lastTouch = frameNo + 5;
                        }
                    } else if (effort > 2) {
                        if (frameNo > lastTouch) {
                            sound(ClimbSounds.HIT, effort / 20);       // 원본: hit_fabricb
                            lastTouch = frameNo + 5;
                        }
                    }
                    if (playerSY < -16 && hvy < -0.5) {
                        hammerImpact();
                    }
                    hammerX = tx;
                    hammerY = ty;
                } else {
                    if (hvy < -5) {
                        ax = 1;
                        playerSX += div(0.5, distance);
                        distance += -1;
                    }
                }
            } else {
                if (hvy < -5) {
                    ax = -1;
                    playerSX += div(-0.5, distance);
                    distance += -1;
                }
            }
        }
        // ---- 몸 ----
        tx = playerX;
        ty = playerY;
        playerX += dx + ax;
        playerY += dy;
        if (!touchingPlayer()) return;
        playerX += -1;
        if (!touchingPlayer()) {   // 왼쪽으로 1 px 비키면 빠진다 → 왼쪽으로 미끄러짐
            playerSY += -slide * sign(playerSY);
            if (Math.abs(playerSY) > (0 - playerSX)) playerSX += -slide;
            distance += -1;
            return;
        }
        playerX += 2;
        if (!touchingPlayer()) {   // 오른쪽으로 1 px 비키면 빠진다 → 오른쪽으로 미끄러짐
            playerSY += -slide * sign(playerSY);
            if (Math.abs(playerSY) > playerSX) playerSX += slide;
            distance += -1;
            return;
        }
        playerX += -1;
        playerY = round(ty);
        double d2 = dist(lpsx, lpsy);
        if (div(lpsy, d2) < -0.7 && lpsy < -4) {
            // 거의 수직으로 빠르게 떨어져 착지: 쿵, 살짝 튀어 오름
            sound(ClimbSounds.CLUNK, -lpsy / 30);   // 원본: newclunk
            playerSX = playerSX * 0.7;
            playerSY = Math.abs(lpsy * 0.2);
            distance = -1;
            return;
        } else if (dist(lpsx, lpsy) > 6) {
            sound(ClimbSounds.SCRAPE, d2 / 30);     // 원본: newscrape
        }
        touch = touchingPlayer() ? 2 : 0;
        d2 = dist(lpsx, lpsy);
        if (touch > 0) {
            lastContact();
            playerX = tx;
            playerSX = 0;
            playerSY = 0;
            distance = -1;
            return;
        }
        distance += -0.7;
        if (d2 < 1) {
            playerSX = playerSX * 0.5;
            playerSY = playerSY * 0.5;
            lastContact();
        } else {
            double t = Math.abs(playerSX) / d2;
            playerSX = playerSX * (0.3 + (t * 0.7));
            if ((lpsx / d2) < -0.7 && lpsy < -4) {   // (원본 그대로 lpsx 를 본다)
                playerSY = Math.abs(playerSY * 0.2);
                playerSX = playerSX * 0.5;
                distance = 1;
            } else {
                playerSY = playerSY * 0.5;
                lastContact();
            }
        }
    }

    /**
     * 원본: define Hammer Impact — 빨리 떨어지다(SY < -16) 망치가 지형 모서리에 걸렸을 때.
     * 망치를 오른쪽(+3)·왼쪽(-3)으로 옮겨 빠지는 쪽이 있으면 몸을 반대쪽으로 튕기고 이번 프레임 이동을 끝낸다.
     */
    private void hammerImpact() {
        hammerX += 2;
        if (playerSX > -2) {
            if (!touchingHammer()) {
                if (hvy < -8) {
                    playerSX += -8 * -impact;   // 원본: -0.3
                } else {
                    playerSX += hvy * -impact;
                }
                playerSY = 0.3 * sign(playerSY);
                distance = -1;
                if (frameNo > lastTouch) {
                    sound(ClimbSounds.IMPACT, Math.min(8, -hvy) / 8);   // 원본: scrape_plastic
                    lastTouch = frameNo + 5;
                }
                return;
            }
        }
        hammerX += -6;
        if (playerSX < 2) {
            if (!touchingHammer()) {
                if (hvy < -8) {
                    playerSX += -8 * impact;    // 원본: 0.3
                } else {
                    playerSX += hvy * impact;
                }
                playerSY = 0.3 * sign(playerSY);
                distance = -1;
                if (frameNo > lastTouch) {
                    sound(ClimbSounds.IMPACT, Math.min(8, -hvy) / 8);
                    lastTouch = frameNo + 5;
                }
            }
        }
    }

    /** 원본: define last contact — 지형에 닿은 높이를 기억. 650 px 넘게 아래에서 닿았으면 "Fall" */
    private void lastContact() {
        if (playerY < (contactY - FALL_DROP)) {
            onFall(contactY - playerY);
        }
        contactY = playerY;
    }

    /** 떨어짐 사건 훅 (원본: broadcast Fall → 나레이터가 위로하는 말을 함). 지금은 소리 사건 "fall" 로 알린다 */
    private void onFall(double dropPx) {
        fallCount++;
        sound(ClimbSounds.FALL, dropPx / (2 * FALL_DROP));
    }

    // ==================================================================
    // Fix Collisions
    // ==================================================================

    /** 원본: define fix player — 몸이 지형에 끼어 있으면 fix 표 순서대로 1 px, 그다음 2 px 씩 옮겨 본다 */
    private void fixPlayer() {
        if (!touchingPlayer()) return;
        int t = 0;
        for (int i = 0; i < 8; i++) {
            playerX += FIX[t++];
            playerY += FIX[t++];
            if (!touchingPlayer()) return;
        }
        playerX += FIX[t++];
        playerY += FIX[t];
        t = 0;
        for (int i = 0; i < 8; i++) {
            playerX += FIX[t++] * 2;
            playerY += FIX[t++] * 2;
            if (!touchingPlayer()) return;
        }
        playerX += FIX[t++] * 2;
        playerY += (FIX[t] * 2) - 1;
        // 그래도 못 빠지면 결과적으로 위로 2 px 올라간 자리에서 다음 프레임에 다시 해 본다
    }

    /** 원본: define fix hammer — 망치 머리가 지형에 끼어 있으면 같은 방법으로 빼낸다 */
    private void fixHammer() {
        if (!touchingHammer()) return;
        int t = 0;
        for (int i = 0; i < 8; i++) {
            hammerX += FIX[t++];
            hammerY += FIX[t++];
            if (!touchingHammer()) return;
        }
        hammerX += FIX[t++];
        hammerY += FIX[t] - 1;
        t = 0;
        for (int i = 0; i < 8; i++) {
            hammerX += FIX[t++] * 2;
            hammerY += FIX[t++] * 2;
            if (!touchingHammer()) return;
        }
        hammerX += FIX[t++] * 2;
        hammerY += (FIX[t] * 2) - 1;
    }

    // ==================================================================
    // touching (Level)
    // ==================================================================

    /** 원본: touch = touching (false, not false) — 망치 머리가 지형에 닿았나 (반올림한 위치에서) */
    private boolean touchingHammer() {
        return collider.hammerTouches(round(hammerX), round(hammerY));
    }

    /** 원본: touch = touching (not false, false) — 몸이 지형에 닿았나 (반올림한 위치에서) */
    private boolean touchingPlayer() {
        return collider.bodyTouches(round(playerX), round(playerY));
    }

    // ==================================================================
    // Scratch 계산 흉내
    // ==================================================================

    /** 원본: define distance (dx, dy) */
    private static double dist(double a, double b) {
        return Math.sqrt((a * a) + (b * b));
    }

    /** Scratch 나눗셈: 0/0 처럼 NaN 이 나오면 다음 계산에서 0 으로 취급된다 */
    private static double div(double a, double b) {
        double r = a / b;
        return Double.isNaN(r) ? 0 : r;
    }

    /** 원본의 (v / abs(v)). v = 0 이면 Scratch 에서는 0 이 된다 */
    private static double sign(double v) {
        return div(v, Math.abs(v));
    }

    /** Scratch round = JavaScript Math.round (0.5 는 위로) */
    private static double round(double v) {
        return Math.floor(v + 0.5);
    }

    /** 소리 사건 기록. 같은 프레임에 같은 이름은 한 번만 (가장 센 값) */
    private void sound(String name, double strength) {
        double s = Math.max(0, Math.min(1, strength));
        events.merge(name, s, Math::max);
    }

    // ==================================================================
    // 바깥(PotClimbGame, 테스트)에서 쓰는 것
    // ==================================================================

    /** 이번 프레임에 생긴 소리 사건을 넘겨주고 비운다 */
    void drainEvents(BiConsumer<String, Double> out) {
        for (Map.Entry<String, Double> e : events.entrySet()) out.accept(e.getKey(), e.getValue());
        events.clear();
    }

    /**
     * 순간이동 (원본에는 없음: 끌어올려주기·디버그 키용). 속도 0, 망치는 지금 모양 그대로 옮기되
     * 그 자리가 지형이면 몸 기준점에 둔다(첫 프레임에 Extent 가 밖으로 민다). 떨어짐 기록도 새로 시작.
     */
    /**
     * 경쟁 모드: 남의 망치에 맞아 밀림. 몸 속도(px/프레임)에 더한다. 다음 프레임 move 가 원본처럼 충돌을 보며 옮긴다.
     */
    void push(double sx, double sy) {
        playerSX += sx;
        playerSY += sy;
    }

    void teleport(double x, double y) {
        double offX = hammerX - playerX, offY = hammerY - playerY;
        playerX = x;
        playerY = y;
        playerSX = 0;
        playerSY = 0;
        hammerX = x + offX;
        hammerY = y + offY;
        if (touchingHammer()) {
            hammerX = x;
            hammerY = y;
        }
        lastTx = lastTy = 0;
        lastHDist = 99;   // 망치가 박혀 있다고 착각하지 않게
        hammerAir = 1;
        contactY = playerY;
    }

    /**
     * x 에서 y 근처에 설 수 있는 높이 (정상 도착용, px). 끼어 있으면 1 px 씩 위로(최대 maxUp),
     * 그다음 바닥에 닿기 직전까지 1 px 씩 아래로(최대 maxDown). 못 찾으면 NaN.
     */
    double findStandY(double x, double y, int maxUp, int maxDown) {
        double yy = y;
        for (int up = 0; bodyBlockedAt(x, yy); up++) {
            if (up >= maxUp) return Double.NaN;
            yy += 1;
        }
        for (int i = 0; i < maxDown; i++) {
            if (bodyBlockedAt(x, yy - 1)) return yy;
            yy -= 1;
        }
        return Double.NaN; // 아래에 바닥이 없음
    }

    /** (x, y) 에 멈춰 세운다 (정상 도착용). 속도 0, 망치는 몸 앞 아래쪽(지형이면 몸 기준점) */
    void standAt(double x, double y) {
        teleport(x, y);
        hammerX = playerX + 30;
        hammerY = playerY - 20;
        if (touchingHammer()) {
            hammerX = playerX;
            hammerY = playerY;
        }
    }

    /** 몸 상자를 (x, y) px 에 두면 지형과 겹치는가 (반올림해서 검사) */
    boolean bodyBlockedAt(double x, double y) {
        return collider.bodyTouches(round(x), round(y));
    }

    // ==================================================================
    // 12주차 후반: 망치 내밀어 끌어올리기 (원본에 없음 — 우리가 더한 것)
    // ==================================================================

    /** 망치 최대 길이 배율 (내밀기 중 GameConfig.HELP_REACH_SCALE, 평소 1) */
    private double reachScale = 1;
    /** 누가 내 망치에 매달려 있는가 (망치가 마우스를 느리게 따라옴) */
    private boolean heavy;
    /** 매달려 있을 때 망치가 마우스를 따라오는 빠르기 배율 (사람 하나 무게: 아주 느리게) */
    static final double HEAVY_FOLLOW = 0.3;
    /** 매달려 있을 때 망치 한 프레임 최대 이동 배율 */
    static final double HEAVY_MAX_SPEED = 0.45;
    /** 매달려 있을 때 무게로 망치 목표가 처지는 양 (무대 px). 들어 올리려면 마우스를 이만큼 더 올려야 한다 */
    static final double HEAVY_SAG = 34;
    /** 매달려 끌려갈 때 한 프레임에 몸이 가는 최대 거리 (px). 30fps 에서 초당 약 10 m */
    static final double HANG_MAX_STEP = 14;
    /** 매달려 끌려갈 때 남은 거리 중 한 프레임에 가는 비율 (부드럽게 따라붙기) */
    static final double HANG_FOLLOW = 0.45;

    void setReach(double scale, boolean heavy) {
        this.reachScale = scale > 0 ? scale : 1;
        this.heavy = heavy;
    }

    /**
     * 매달리기 한 프레임 (원본 frame 대신): 몸 기준점이 (tx, ty) px 쪽으로 따라간다.
     * 남은 거리의 HANG_FOLLOW 만큼, 최대 HANG_MAX_STEP px. 그 자리가 지형이면 x 만 / y 만 움직여 보고 안 되면 멈춘다(벽은 못 뚫음).
     * 속도는 움직인 만큼의 절반을 남긴다(놓으면 그 기세로 조금 날아감). 망치는 몸 아래로 늘어뜨린다.
     */
    void hang(double tx, double ty) {
        readTuning();
        events.clear();
        frameNo += 1;
        double dx = tx - playerX, dy = ty - playerY;
        double d = dist(dx, dy);
        double ox = playerX, oy = playerY;
        if (d > 1e-6) {
            double step = Math.min(HANG_MAX_STEP, d * HANG_FOLLOW);
            double nx = playerX + dx / d * step, ny = playerY + dy / d * step;
            if (!bodyBlockedAt(nx, ny)) {
                playerX = nx;
                playerY = ny;
            } else if (!bodyBlockedAt(nx, playerY)) {
                playerX = nx;
            } else if (!bodyBlockedAt(playerX, ny)) {
                playerY = ny;
            }
        }
        playerSX = (playerX - ox) * 0.5;
        playerSY = (playerY - oy) * 0.5;
        hammerX = playerX + 8;
        hammerY = playerY - 34;
        if (touchingHammer()) {
            hammerX = playerX;
            hammerY = playerY;
        }
        lastTx = lastTy = 0;
        lastHDist = 99;
        hammerAir = 1;
        contactY = playerY; // 매달린 채로는 "떨어짐" 높이를 새로 잰다
        camera.follow(playerX + COX, playerY + COY);
    }

    /** 카메라를 지금 몸 기준점으로 바로 옮긴다 (원본 Game Loop 처음과 같음. 세이브 포인트로 되돌릴 때) */
    void snapCamera() {
        camera.snapTo(playerX, playerY);
    }

    // ==================================================================
    // 12주차: 땅 디딤 판정, 장치 모양이 바뀔 때 빼내기 (원본에 없음 — 우리가 더한 것)
    // ==================================================================

    /** 몸 아래 이만큼(px) 안에 땅이 있으면 "땅을 디디고 있다"로 본다 */
    static final double GROUND_PROBE = 2;
    /** 장치 때문에 낀 몸을 빼낼 때 찾아보는 가장 먼 거리 (px, 1.6 m) */
    static final int UNSTICK_BODY_RANGE = 64;
    /** 장치 때문에 낀 망치를 빼낼 때 찾아보는 가장 먼 거리 (px, 1 m) */
    static final int UNSTICK_HAMMER_RANGE = 40;

    /**
     * 몸이 땅(지형·장치)을 디디고 있는가: 몸 상자를 2 px 아래로 내려 보면 닿는가.
     * 서 있거나 비탈을 미끄러지는 중이면 true, 허공·망치로만 매달려 있으면 false (떨어져서 게임오버 판정용).
     * 원본 last contact 는 망치가 박힌 때도 높이를 기억하지만, 이 판정은 몸이 디딘 곳만 본다
     * (매달린 채 떨어지다 망치가 벽을 긁어도 "디딘 곳"이 바뀌지 않게).
     */
    boolean bodyOnGround() {
        return collider.bodyTouches(round(playerX), round(playerY) - GROUND_PROBE);
    }

    /**
     * 협동 장치(문·승강판·다리) 모양이 바뀐 직후에 부른다. 몸·망치가 새 모양과 겹쳐 있으면 빼낸다.
     * ① 먼저 원본 fix player / fix hammer 를 한 번 한다(얕게 낀 것은 이걸로 빠진다 — 원본이 다음 프레임 처음에 하는 일과 같다).
     * ② 그래도 끼어 있으면(닫힌 문 한가운데처럼 깊이 낀 것) fix 로는 프레임마다 위로 2 px 씩밖에 못 나와서
     *    문 위로 들려 넘어가 버리므로, 원래 자리에서 가장 가까운 빈자리(같은 거리면 위 → 옆 → 아래)로 옮긴다.
     * 속도는 그대로 둔다(원본 fix 와 같음). 원본에는 장치가 없어서 ②는 우리가 더한 것이다.
     *
     * @return 몸이나 망치를 옮겼으면 true
     */
    boolean unstick() {
        boolean moved = false;
        if (touchingPlayer()) {
            double x0 = playerX, y0 = playerY;
            fixPlayer();
            if (touchingPlayer()) {
                playerX = x0;
                playerY = y0;
                int[] d = nearestFree(UNSTICK_BODY_RANGE, true);
                if (d != null) {
                    playerX = round(x0) + d[0];
                    playerY = round(y0) + d[1];
                }
                // 못 찾으면 원래 자리에 두고 다음 프레임부터 원본 fix player 에 맡긴다
            }
            moved = playerX != x0 || playerY != y0;
        }
        if (touchingHammer()) {
            double x0 = hammerX, y0 = hammerY;
            fixHammer();
            if (touchingHammer()) {
                hammerX = x0;
                hammerY = y0;
                int[] d = nearestFree(UNSTICK_HAMMER_RANGE, false);
                if (d != null) {
                    hammerX = round(x0) + d[0];
                    hammerY = round(y0) + d[1];
                } else {
                    hammerX = playerX;   // 순간이동 때처럼 몸 기준점에 두면 다음 프레임 Extent 가 밖으로 민다
                    hammerY = playerY;
                }
            }
            lastHDist = 99;   // 옮긴 망치를 "박혀 있다"고 착각하지 않게
            moved = true;
        }
        return moved;
    }

    /** 반지름 range 안의 정수 칸(dx, dy)을 가까운 순(같은 거리면 위 → 옆 → 아래)으로 늘어놓은 것. range 별로 한 번만 만든다 */
    private static final Map<Integer, int[][]> RINGS = new java.util.concurrent.ConcurrentHashMap<>();

    private static int[][] offsets(int range) {
        return RINGS.computeIfAbsent(range, r -> {
            java.util.List<int[]> list = new java.util.ArrayList<>();
            for (int dy = -r; dy <= r; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    if ((dx != 0 || dy != 0) && dx * dx + dy * dy <= r * r) list.add(new int[] {dx, dy});
                }
            }
            list.sort((a, b) -> {
                int c = Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]);
                if (c != 0) return c;
                c = Integer.compare(Integer.signum(b[1]), Integer.signum(a[1]));   // 위(+) 먼저, 아래(-) 나중
                return c != 0 ? c : Integer.compare(Math.abs(a[0]), Math.abs(b[0]));
            });
            return list.toArray(new int[0][]);
        });
    }

    /** 반올림한 지금 자리에서 가장 가까운 빈 칸 (body = 몸 상자, 아니면 망치 머리). 없으면 null */
    private int[] nearestFree(int range, boolean body) {
        double bx = round(body ? playerX : hammerX), by = round(body ? playerY : hammerY);
        for (int[] d : offsets(range)) {
            boolean hit = body ? collider.bodyTouches(bx + d[0], by + d[1]) : collider.hammerTouches(bx + d[0], by + d[1]);
            if (!hit) return d;
        }
        return null;
    }

    /** 지금 상태 (px). 화면 보간·네트워크 전송용 */
    Snapshot snapshot() {
        return new Snapshot(playerX, playerY, hammerX, hammerY, playerSX, playerSY, camera.x(), camera.y());
    }

    // ---- 테스트·디버그용 ----

    double playerX() {
        return playerX;
    }

    double playerY() {
        return playerY;
    }

    double hammerX() {
        return hammerX;
    }

    double hammerY() {
        return hammerY;
    }

    double speedX() {
        return playerSX;
    }

    double speedY() {
        return playerSY;
    }

    int hammerAir() {
        return hammerAir;
    }

    int fallCount() {
        return fallCount;
    }

    int frameNo() {
        return frameNo;
    }

    /** 테스트용: 망치 머리를 (x, y) px 에 바로 놓는다 (지난 움직임은 0) */
    void placeHammer(double x, double y) {
        hammerX = x;
        hammerY = y;
        lastTx = lastTy = 0;
        lastHDist = 0;
    }

    /** 테스트용: 몸 속도를 바로 정한다 (px/프레임) */
    void setSpeed(double sx, double sy) {
        playerSX = sx;
        playerSY = sy;
    }

    /** 테스트용: 몸 기준점을 바로 옮긴다 (속도·망치는 그대로) */
    void placePlayer(double x, double y) {
        playerX = x;
        playerY = y;
    }

    TerrainCollider collider() {
        return collider;
    }

    /**
     * 한 순간의 상태 (원본 px 단위, 불변). 두 프레임 사이를 보간해 60 Hz 로 그릴 때 쓴다.
     *
     * @param px 몸 기준점 x, @param py 몸 기준점 y, @param hx 망치 머리 x, @param hy 망치 머리 y,
     * @param sx 몸 속도 x (px/프레임), @param sy 몸 속도 y, @param camX 카메라 x, @param camY 카메라 y
     */
    record Snapshot(double px, double py, double hx, double hy, double sx, double sy, double camX, double camY) {

        /** a → b 를 t(0~1) 만큼. 망치는 직선으로 보간한다(각도 보간보다 원본 움직임에 가깝다) */
        static Snapshot lerp(Snapshot a, Snapshot b, double t) {
            if (t <= 0) return a;
            if (t >= 1) return b;
            return new Snapshot(
                    a.px + (b.px - a.px) * t, a.py + (b.py - a.py) * t,
                    a.hx + (b.hx - a.hx) * t, a.hy + (b.hy - a.hy) * t,
                    a.sx + (b.sx - a.sx) * t, a.sy + (b.sy - a.sy) * t,
                    a.camX + (b.camX - a.camX) * t, a.camY + (b.camY - a.camY) * t);
        }

        /**
         * 월드 m 단위 PlayerState 로. x, y = PLAYER X, Y ÷ 40. 몸은 회전하지 않으므로 bodyAngle = 0.
         * hammerAngle·hammerLen = 기준점에서 본 망치 머리 방향·거리. vx, vy = px/프레임 × 30 ÷ 40 (m/s).
         */
        PlayerState toPlayerState() {
            double ddx = hx - px, ddy = hy - py;
            double len = Math.sqrt(ddx * ddx + ddy * ddy);
            double angle = len > 1e-9 ? Math.atan2(ddy, ddx) : -Math.PI / 2;
            return new PlayerState(px / PX_PER_M, py / PX_PER_M, 0, angle, len / PX_PER_M,
                    sx * FRAME_HZ / PX_PER_M, sy * FRAME_HZ / PX_PER_M);
        }
    }
}
