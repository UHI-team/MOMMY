package mommy.client.api;

import mommy.common.GameConfig;
import mommy.common.PlayerState;

/**
 * 정상 단계 화면 상태 (대개편: 정상의 큰 망치로 자기 항아리 깨기).
 *
 * 컨트롤러가 서버 메시지(SUMMIT_START · HAMMER_STATE · POT_STATE)로 바꾸고, GamePanel 이 매 프레임 읽어
 * 바닥에 놓인 망치·누가 든 큰 망치·금 간 항아리·깨진 모습·안내 글을 그린다. 테스트 모드도 같은 클래스를 쓴다.
 * F 키를 눌렀을 때 무엇을 할지(keyAction)와 내려놓을 자리(dropPoint)도 여기서 정해서, 컨트롤러와 테스트 모드가 똑같이 판단한다.
 *
 * 스레드: 쓰는 쪽은 EDT, 읽는 쪽은 EDT(그리기)지만 다른 스레드가 읽어도 되게 메서드를 synchronized 로 했다.
 * 시각(now)은 System.currentTimeMillis 기준 (그림의 흔들림·조각 흩어짐용).
 *
 * 담당: 클라이언트팀(허윤) — 대개편 흐름 팀
 */
public final class SummitState {

    /** 큰 망치가 어디 있는지 */
    public enum Holder { GROUND, ME, OPPONENT }

    /** F 를 눌렀을 때 할 일 */
    public enum KeyAction {
        /** 바닥의 망치가 가까움 → HAMMER_PICK */
        PICK,
        /** 내가 들고 있음 → HAMMER_DROP */
        DROP,
        /** 상대가 들고 있음 → "상대가 망치를 쓰는 중" */
        BUSY,
        /** 망치가 멂 → "망치 가까이 가서 [F]" */
        FAR,
        /** 내 항아리는 이미 깸 → 줍지 않음 */
        BROKEN,
        /** 정상 단계가 아님 */
        NONE
    }

    private final int myId;
    private boolean active;
    private int holderId;
    private double hammerX = GameConfig.SUMMIT_HAMMER_X, hammerY = GameConfig.SUMMIT_HAMMER_Y;
    private int myHits, oppHits;
    private boolean myBroken, oppBroken;
    private long myHitAt = -1, oppHitAt = -1, myBrokenAt = -1, oppBrokenAt = -1, holderChangedAt = -1, startedAt = -1;

    /** @param myId 내 playerId (테스트 모드는 아무 양수) */
    public SummitState(int myId) {
        this.myId = myId;
    }

    // ==================================================================
    // 서버 메시지 반영 (EDT)
    // ==================================================================

    /** SUMMIT_START|망치x|망치y: 처음 상태로 */
    public synchronized void start(double x, double y, long now) {
        active = true;
        holderId = 0;
        hammerX = x;
        hammerY = y;
        myHits = oppHits = 0;
        myBroken = oppBroken = false;
        myHitAt = oppHitAt = myBrokenAt = oppBrokenAt = holderChangedAt = -1;
        startedAt = now;
    }

    /**
     * HAMMER_STATE|들고있는playerId|x|y
     * @return 바뀌기 전에 들고 있던 사람 (0 = 바닥). 소리를 고를 때 쓴다
     */
    public synchronized int hammer(int holder, double x, double y, long now) {
        int before = holderId;
        holderId = holder;
        if (Double.isFinite(x) && Double.isFinite(y)) {
            hammerX = x;
            hammerY = y;
        }
        if (before != holder) holderChangedAt = now;
        return before;
    }

    /** POT_STATE|playerId|맞은횟수|깨짐 */
    public synchronized void pot(int playerId, int hits, boolean broken, long now) {
        if (playerId == myId) {
            myHits = hits;
            myHitAt = now;
            if (broken && !myBroken) myBrokenAt = now;
            myBroken = broken;
        } else {
            oppHits = hits;
            oppHitAt = now;
            if (broken && !oppBroken) oppBrokenAt = now;
            oppBroken = broken;
        }
    }

    /** 정상 단계 끝 (DOOR 컷신, 대기실, 나감) */
    public synchronized void end() {
        active = false;
    }

    // ==================================================================
    // 읽기
    // ==================================================================

    public synchronized boolean active() {
        return active;
    }

    public synchronized Holder holder() {
        if (holderId == 0) return Holder.GROUND;
        return holderId == myId ? Holder.ME : Holder.OPPONENT;
    }

    public synchronized double hammerX() {
        return hammerX;
    }

    public synchronized double hammerY() {
        return hammerY;
    }

    public synchronized int myHits() {
        return myHits;
    }

    public synchronized int oppHits() {
        return oppHits;
    }

    public synchronized boolean myBroken() {
        return myBroken;
    }

    public synchronized boolean oppBroken() {
        return oppBroken;
    }

    /** 내 항아리를 마지막으로 친 시각 (없으면 -1) */
    public synchronized long myHitAt() {
        return myHitAt;
    }

    public synchronized long oppHitAt() {
        return oppHitAt;
    }

    /** 내 항아리가 깨진 시각 (없으면 -1) */
    public synchronized long myBrokenAt() {
        return myBrokenAt;
    }

    public synchronized long oppBrokenAt() {
        return oppBrokenAt;
    }

    /** 망치를 줍거나 내려놓은 시각 (없으면 -1) */
    public synchronized long holderChangedAt() {
        return holderChangedAt;
    }

    public synchronized long startedAt() {
        return startedAt;
    }

    // ==================================================================
    // F 키 판단·안내 글
    // ==================================================================

    /** 항아리 바닥 가운데(몸 기준점 + BODY_BOTTOM)에서 바닥에 놓인 망치까지 (m). 내 위치를 모르면 무한대 */
    public synchronized double distanceToHammer(PlayerState me) {
        if (me == null) return Double.POSITIVE_INFINITY;
        return Math.hypot(me.x() - hammerX, me.y() + GameConfig.BODY_BOTTOM - hammerY);
    }

    /** 내가 주울 수 있을 만큼 가까운지 (화면 안내 기준, 서버는 여유를 조금 더 준다) */
    public synchronized boolean nearHammer(PlayerState me) {
        return distanceToHammer(me) <= GameConfig.SUMMIT_PICK_RADIUS;
    }

    /** F 를 눌렀을 때 할 일 */
    public synchronized KeyAction keyAction(PlayerState me) {
        if (!active) return KeyAction.NONE;
        Holder h = holder();
        if (h == Holder.ME) return KeyAction.DROP;
        if (h == Holder.OPPONENT) return KeyAction.BUSY;
        if (myBroken) return KeyAction.BROKEN;
        return nearHammer(me) ? KeyAction.PICK : KeyAction.FAR;
    }

    /**
     * 큰 망치를 내려놓을 자리 (m): 내 항아리 바닥에서 망치 머리 쪽으로 0.5 m, 정상 평지 x 범위 안.
     * 내 위치를 모르면 지금 기억하는 망치 자리.
     */
    public synchronized double[] dropPoint(PlayerState me) {
        if (me == null) return new double[]{hammerX, hammerY};
        double side = Math.cos(me.hammerAngle()) >= 0 ? 1 : -1;
        double x = Math.max(GameConfig.SUMMIT_FLOOR_X0, Math.min(GameConfig.SUMMIT_FLOOR_X1, me.x() + side * 0.5));
        return new double[]{x, me.y() + GameConfig.BODY_BOTTOM};
    }

    /** 화면 아래 가운데에 띄울 안내 한 줄 (없으면 null) */
    public synchronized String prompt(PlayerState me) {
        if (!active) return null;
        int n = GameConfig.POT_HITS_TO_BREAK;
        return switch (holder()) {
            case ME -> myBroken ? "[F] 내려놓기 (상대도 써야 해요)"
                    : "망치로 항아리를 세게 내려쳐!  " + myHits + " / " + n;
            case OPPONENT -> "상대가 망치를 쓰는 중" + (oppBroken ? " — 내려놓으면 [F]로 주워" : "  (" + oppHits + " / " + n + ")");
            case GROUND -> {
                if (myBroken && oppBroken) yield "문이 열린다…";
                if (myBroken) yield "상대가 망치를 주워 항아리를 깰 차례";
                yield nearHammer(me) ? "[F] 큰 망치 줍기" : "정상에 놓인 큰 쇠망치로 가서 [F]";
            }
        };
    }
}
