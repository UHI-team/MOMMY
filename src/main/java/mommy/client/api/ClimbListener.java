package mommy.client.api;

/**
 * 게임플레이 쪽에서 생긴 일을 알리는 콜백 (구현: 팀장의 ClientController).
 * 게임 루프 스레드에서 불린다(EDT 아님).
 *
 * 담당: 팀장
 */
public interface ClimbListener {

    /**
     * 체크포인트에 처음 도착했을 때 한 번 부른다. 번호는 항상 올라가는 순서로 하나씩
     * (끌어올려주기로 여러 개를 건너뛰었으면 건너뛴 번호마다 차례로) 부른다.
     * index == GameConfig.SUMMIT_INDEX 이면 정상 도착.
     */
    void onCheckpointReached(int index);

    /**
     * 내 망치 머리(BUTTON)나 몸(PLATE)이 장치의 버튼·발판을 누르기 시작(pressed=true)하거나 뗐을 때(false).
     * 같은 장치에 버튼이 여러 개면 "하나라도 누르고 있는지"로 한 번씩만 알린다 (12주차).
     */
    default void onSwitchChanged(String deviceId, boolean pressed) {
    }

    /**
     * 어려운 구간(MapData.HardZone)에서 떨어져 그 세이브 포인트 y - FALL_OUT_MARGIN_M 보다 아래로 내려갔을 때 한 번.
     * savePoint = 그 구간의 세이브 포인트 번호 (12주차). 서버가 게임오버를 정한다.
     */
    default void onFellOut(int savePoint) {
    }

    /**
     * 대개편: 큰 쇠망치를 든 채 망치 머리를 내 항아리 쪽으로 세게 내려쳤을 때 한 번 (strength 0~1, 클수록 셈).
     * 게임 루프 스레드에서 불린다. 컨트롤러가 POT_HIT 를 보내고, 맞았는지는 서버가 정한다(POT_STATE).
     */
    default void onPotSmash(double strength) {
    }
}
