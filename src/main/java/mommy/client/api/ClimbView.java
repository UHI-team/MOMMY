package mommy.client.api;

import mommy.common.PlayerState;

/**
 * 등반 화면을 그리는 데 필요한 읽기 전용 정보.
 * 게임 루프 스레드가 값을 바꾸고, Swing EDT(paintComponent)가 읽으므로
 * 모든 메서드는 아무 스레드에서 불러도 안전해야 한다(불변 스냅샷을 volatile 로 내놓기).
 *
 * 담당: 팀장(인터페이스) / 게임플레이팀(구현)
 */
public interface ClimbView {

    /** 맵 (setup 이후 바뀌지 않음). setup 전이면 null */
    MapData getMap();

    /** 내 캐릭터의 최신 상태. setup 전이면 null */
    PlayerState getLocalState();

    /** 최신 카메라. setup 전이면 null */
    CameraView getCamera();

    /** 지금까지 도착한 가장 높은 체크포인트 번호 (0 = 아직 없음, SUMMIT_INDEX = 정상) */
    int getReachedCheckpoint();

    /** 정상에 도착해서 멈춰 있는지 */
    boolean isAtSummit();

    /** 협동 장치가 지금 켜져 있는지 (서버가 보낸 DEVICE 상태). 모르는 id 면 false (12주차) */
    default boolean isDeviceOn(String deviceId) {
        return false;
    }

    /** 내 망치·몸이 지금 누르고 있는 장치 id 목록 (버튼·발판 그림용, 12주차) */
    default java.util.Set<String> pressedDevices() {
        return java.util.Set.of();
    }
}
