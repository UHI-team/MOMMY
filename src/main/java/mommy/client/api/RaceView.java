package mommy.client.api;

import java.util.List;

import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.RaceMap;
import mommy.common.Role;

/**
 * 경쟁 모드(RACE) 화면이 매 프레임 읽는 값. 컨트롤러가 만들고 등반 화면(GamePanel)이 읽기만 한다.
 * 아무 스레드에서 불러도 된다 (값은 불변 목록·volatile).
 *
 * 담당: 팀장(경쟁 모드)
 */
public interface RaceView {

    /** 방 안 다른 사람 한 명 (state 는 지금 보간한 모습, 아직 STATE 를 못 받았으면 null) */
    record Racer(int playerId, String nickname, Role look, PlayerState state, long bestMs, int finishes) {
    }

    /** 나를 뺀 방 안 사람들 */
    List<Racer> others();

    /** 내 번호 */
    int myId();

    String roomName();

    RaceMap map();

    int maxPlayers();

    /** 방 안 인원 (나 포함) */
    int playerCount();

    /** 이번 도전에서 지난 시간 (ms). 정상에 닿았으면 그때 시간에서 멈춤 */
    long myElapsedMs();

    /** 이번 도전에서 정상에 닿았는지 */
    boolean myFinished();

    /** 서버가 확인한 이번 기록 (ms, 아직 없으면 -1) */
    long myFinishMs();

    /** 이번 기록의 순위 (1~10, 0 = 순위 밖, -1 = 아직) */
    int myFinishRank();

    /** 서버가 이번 정상 도착을 인정하지 않았는지 */
    default boolean myFinishRejected() {
        return false;
    }

    /** 이번 기록이 개인 최고인지 */
    boolean myFinishPersonalBest();

    /** 정상에 닿은 시각 (화면 시계, ms). 아직이면 -1 */
    long myFinishedAt();

    /** 이 방에서 낸 내 최고 기록 (ms, 없으면 -1) */
    long myBestMs();

    /** 그 맵 최고 기록 (빠른 순) */
    List<Protocol.RaceRecord> records();
}
