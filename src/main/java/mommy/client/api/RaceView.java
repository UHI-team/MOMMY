package mommy.client.api;

import java.util.List;

import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Protocol.RacePhase;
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
    record Racer(int playerId, String nickname, Role look, PlayerState state, int total, List<Integer> stages) {
    }

    /**
     * 점수판 한 줄. current = 이번 스테이지에서 지금 높이 점수(진행 중일 때만, 아니면 0),
     * total = 끝난 스테이지 점수 합, stages = 스테이지별 점수(-1 = 없었음)
     */
    record Standing(int playerId, String nickname, Role look, boolean me, int current, int total,
                    List<Integer> stages) {
        /** 순위에 쓰는 점수 = 총점 + 지금 높이 점수 */
        public int live() {
            return total + current;
        }
    }

    /** 나를 뺀 방 안 사람들 */
    List<Racer> others();

    int myId();

    String roomName();

    /** 제한 시간 (분) */
    int minutes();

    int maxPlayers();

    /** 방 안 인원 (나 포함) */
    int playerCount();

    RacePhase phase();

    /** 지금(또는 방금 끝난) 스테이지 번호 (0부터) */
    int stage();

    int stageCount();

    /** 지금 스테이지 맵 */
    RaceMap map();

    /** 쉬는 시간이면 다음 스테이지 맵, 아니면 null */
    RaceMap nextMap();

    /** 지금 단계가 끝날 때까지 남은 시간 (ms). 대기 중이면 0 */
    long remainingMs();

    /** 지금 단계에 들어온 뒤 지난 시간 (ms, 내 쪽 시계) */
    long phaseAgeMs();

    /** 내가 방장인지 ([G] 로 시작) */
    boolean amOwner();

    /** 방장 닉네임 */
    String ownerName();

    /** 점수판 (높은 순). me = 내 지금 모습 (높이 점수용, null 이면 0) */
    List<Standing> standings(PlayerState me);

    /** 그 제한 시간 역대 최고 총점 (높은 순) */
    List<Protocol.RaceRecord> records();
}
