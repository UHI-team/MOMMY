package mommy.client.api;

import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 항아리 등반 게임 본체 (구현: 게임플레이팀, mommy.client.game.PotClimbGame).
 *
 * - 60Hz 게임 루프(자기 스레드)에서 "내 캐릭터만" 움직임을 계산한다.
 *   조작·중력은 griffpatch 의 Scratch "Getting Over It v1.4" 블록을 옮긴 것이고(초당 30번, 사이는 보간),
 *   지형 충돌 검사에 dyn4j 를 쓴다(docs/gameplay.md).
 *   상대 캐릭터는 계산하지 않는다(받은 STATE 로 그리기만, 서로 부딪히지 않음).
 * - 마우스 위치(화면 가운데 기준)로 망치를 움직여 지형을 짚고 몸을 끌어올린다.
 * - 그리기는 연출·UI팀의 GamePanel 이 ClimbView 의 값을 읽어서 한다.
 *
 * 호출 순서: setup(role) → resume() → (컷신이면 pause() → resume()) → ... → shutdown()
 *
 * 담당: 팀장(인터페이스) / 게임플레이팀(구현)
 */
public interface ClimbGame extends ClimbView {

    /** 맵·물리 월드·캐릭터를 만들고 역할별 시작 위치에 둔다. 루프는 멈춘 상태. 다시 부르면 처음부터. */
    void setup(Role myRole);

    /** 60Hz 루프 시작 또는 재개 */
    void resume();

    /** 루프 일시 정지 (상태 유지). 컷신 동안 */
    void pause();

    /** 루프 스레드 종료. 게임이 끝났거나 상대가 나갔을 때. 다음 판에 setup() 을 다시 부를 수 있어야 한다. 여러 번 불러도 안전해야 한다 */
    void shutdown();

    void setListener(ClimbListener listener);

    /** 매 틱이 끝날 때 부를 콜백 (UI 가 repaint 를 건다). 게임 루프 스레드에서 불림 */
    void setRepaintHook(Runnable hook);

    /** 게임 화면(GamePanel) 크기. 마우스 좌표 → 월드 좌표 변환에 필요 */
    void setViewportSize(int width, int height);

    /** GamePanel 안에서의 마우스 위치 (px). mouseMoved/mouseDragged 때마다 UI 가 넘겨준다 */
    void setMouseScreenPosition(double screenX, double screenY);

    /** UI 가 쓰지 않는 키 입력을 넘겨준다 (KeyEvent.VK_*). 디버그 키 등 */
    void keyPressed(int keyCode);

    /** 순간이동 (속도 0). 디버그 키·되돌리기용. 아무 스레드에서 불러도 됨 */
    void teleport(double x, double y);

    /**
     * 조작 소리 신호를 받을 곳 (망치가 닿음, 착지, 긁힘, 떨어짐 …). 게임 루프 스레드에서 불린다.
     * 첫 값은 소리 이름(hit, hardhit, clunk, scrape, impact, whoosh, jump, fall, splash), 둘째는 세기(0~1).
     * 원본 Scratch 프로젝트가 소리를 내던 순간과 같다(docs/gameplay.md 소리 사건 표).
     */
    default void setSoundHook(java.util.function.BiConsumer<String, Double> hook) {
    }

    /**
     * 협동 장치 상태 (서버의 DEVICE 메시지). 아무 스레드에서 불러도 된다.
     * 다음 틱부터 그 장치의 충돌 모양(MapData.Device 의 offShape/onShape)을 바꿔 쓴다 (12주차).
     */
    default void setDeviceState(String deviceId, boolean on) {
    }

    /**
     * 세이브 포인트로 되돌리기 (서버의 RESPAWN). 체크포인트 checkpointIndex 위(0 = 맨 처음 시작 위치)에
     * 세우고 속도 0, 도착 기록도 그 번호로 맞춘다(그보다 높은 체크포인트는 다시 도착하면 다시 알린다).
     * 정상 도착 표시도 지운다. 아무 스레드에서 불러도 된다 (12주차).
     */
    default void respawnAt(int checkpointIndex) {
    }

    /**
     * 망치 내밀기 (12주차 후반, HELP_STATE). reachScale 배만큼 망치가 길게 닿고(1 이면 평소),
     * heavy 면 누가 매달려 있어 망치가 무겁게(느리게) 따라온다. 아무 스레드에서 불러도 된다.
     */
    default void setHelpReach(double reachScale, boolean heavy) {
    }

    /**
     * 매달리기 (12주차 후반, HELP_STATE HOLD 의 도움받는 사람). anchor 가 주는 월드 좌표(m, 몸 기준점이 가야 할 곳)로
     * 몸이 프레임마다 따라간다(지형은 못 뚫음). 내 마우스로는 망치를 못 움직이고 망치는 아래로 늘어진다.
     * anchor 가 null 이거나 null 을 돌려주면 평소 조작으로 돌아간다(놓으면 그 기세로 떨어진다). 게임 루프 스레드에서 anchor 를 부른다.
     */
    default void setHangAnchor(java.util.function.Supplier<double[]> anchor) {
    }

    // ---------------- 대개편: 정상의 큰 망치 (흐름 팀) ----------------

    /**
     * 정상 단계 (서버 SUMMIT_START). on 이면 큰 망치를 주울 수 있다 (정상 평지 위 움직임은 정상에 닿은 때부터 계속 된다)
     * (평지 아래로 떨어지면 정상 자리로 되돌림). off 면 정상에 도착한 사람은 다시 고정. 아무 스레드에서 불러도 된다.
     */
    default void setSummitPlay(boolean on) {
    }

    /**
     * 큰 쇠망치를 들었는지 (서버 HAMMER_STATE). 들면 망치가 무겁게(마우스를 늦게 따라오고 조금 처짐) 움직이고,
     * 망치로 내 항아리를 세게 내려칠 때마다 ClimbListener.onPotSmash 를 부른다. 아무 스레드에서 불러도 된다.
     */
    default void setBigHammer(boolean holding) {
    }

    /** 내 항아리가 깨졌는지 (서버 POT_STATE). 깨지면 그 자리에 서서 더는 움직이지 않는다. 아무 스레드에서 불러도 된다 */
    default void setPotBroken(boolean broken) {
    }

    // ---------------- 경쟁 모드 (RACE) ----------------
    /**
     * 경쟁 모드로 쓸지. map 이 null 이 아니면 다음 setup() 부터 그 맵에서, 자리 번호(slot)만큼 옆으로 비켜 출발하고,
     * 떨어져도 게임오버가 없고(어려운 구간 무시), 정상에 닿아도 정상 고정·되돌리기를 하지 않으며, F9·F10 순간이동을 막는다.
     * null 이면 스토리 모드 (GameMaps.current).
     */
    default void setRace(MapData map, int slot) {
    }

    /** 경쟁 모드: 다른 사람들 모습 (playerId → 상태). 그 망치 머리가 내 항아리에 닿으면 밀린다. null 이면 안 밀림 */
    default void setPushSource(java.util.function.Supplier<java.util.Map<Integer, PlayerState>> source) {
    }

    /** 경쟁 모드: 스테이지 장애물 (그 맵 종류, 모두가 같은 스테이지 시계 ms). map 이 null 이면 없음 */
    default void setHazards(mommy.common.RaceMap map, java.util.function.LongSupplier clock) {
    }

    /** 경쟁 모드: 지금 장애물들 (화면이 그린다). 아무 스레드에서 불러도 된다 */
    default java.util.List<mommy.client.game.RaceHazards.Hazard> hazards() {
        return java.util.List.of();
    }

    /** 경쟁 모드: 맨 아래 출발 자리에서 다시 (R) */
    default void restartRace() {
        respawnAt(0);
    }
}
