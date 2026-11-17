package mommy.server;

import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;

/**
 * 방 안에 있는 플레이어 한 명의 정보(역할, 준비, 게임 진행 기록).
 *
 * 접속 정보(소켓, 닉네임, 번호)는 UserService 에 있고, 이 클래스는 "이 방 안에서의 상태"만 가진다.
 * 필드는 모두 Room 의 락 안에서만 읽고 쓴다. 그래서 따로 synchronized 를 붙이지 않았다.
 *
 * 담당: 서버팀
 */
class RoomPlayer {

    final UserService user;

    // ---- 대기실 ----
    /** 고른 역할 (안 골랐으면 null) */
    Role role;
    /** 준비 완료 */
    boolean ready;

    // ---- 게임 진행 (게임을 시작할 때마다 resetForGame 으로 초기화) ----
    /** 지금 재생 중인 컷신을 다 봤는지 */
    boolean sceneDone;
    /** 도착한 체크포인트 중 가장 높은 번호 (0 = 아직 없음, SUMMIT_INDEX = 정상) */
    int checkpoint;
    /** 마지막으로 받은 STATE (아직 없으면 null) */
    PlayerState lastState;
    /** 이번 게임에서 올라간 최고 높이 y (아직 없으면 NaN) */
    double bestY = Double.NaN;
    /** 인형 위협 기준 높이: 정체 시간을 다시 잴 때의 bestY (아직 없으면 NaN) */
    double threatBaseY = Double.NaN;

    RoomPlayer(UserService user) {
        this.user = user;
    }

    int id() {
        return user.playerId();
    }

    String nickname() {
        return user.nickname();
    }

    /** 정상에 도착했는지 */
    boolean reachedSummit() {
        return checkpoint >= GameConfig.SUMMIT_INDEX;
    }

    /** STATE 를 기록하고 최고 높이를 갱신한다 */
    void recordState(PlayerState s) {
        lastState = s;
        if (Double.isNaN(bestY) || s.y() > bestY) {
            bestY = s.y();
        }
    }

    /** 새 게임을 시작할 때 진행 기록을 지운다 (역할은 유지) */
    void resetForGame() {
        sceneDone = false;
        checkpoint = 0;
        lastState = null;
        bestY = Double.NaN;
        threatBaseY = Double.NaN;
    }

    /** ROOM_STATE 메시지에 들어갈 한 줄 */
    RoomState.Player toWire() {
        return new RoomState.Player(id(), nickname(), role, ready);
    }
}
