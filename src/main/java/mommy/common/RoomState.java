package mommy.common;

import java.util.List;

/**
 * 대기실(방) 상태 (ROOM_STATE 메시지). 방 안 플레이어의 역할·준비 여부를 담는다.
 *
 * @param roomId  방 번호
 * @param name    방 이름
 * @param players 방 안의 플레이어 (0~2명, 들어온 순서)
 *
 * 담당: 팀장(공통 코드)
 */
public record RoomState(int roomId, String name, List<Player> players) {

    /**
     * 방 안의 플레이어 한 명.
     *
     * @param playerId 서버가 LOGIN_OK 때 준 번호
     * @param nickname 닉네임
     * @param role     고른 역할 (안 골랐으면 null)
     * @param ready    준비 완료 여부
     */
    public record Player(int playerId, String nickname, Role role, boolean ready) {
    }

    public RoomState {
        players = List.copyOf(players);
    }

    /** playerId 로 찾기. 없으면 null. */
    public Player find(int playerId) {
        for (Player p : players) {
            if (p.playerId() == playerId) return p;
        }
        return null;
    }

    /** 나(myId)가 아닌 다른 플레이어. 없으면 null. */
    public Player opponentOf(int myId) {
        for (Player p : players) {
            if (p.playerId() != myId) return p;
        }
        return null;
    }

    /** exceptId 가 아닌 사람이 이미 role 을 골랐는지 */
    public boolean isRoleTakenByOther(Role role, int exceptId) {
        for (Player p : players) {
            if (p.playerId() != exceptId && p.role() == role) return true;
        }
        return false;
    }

    /** 방이 꽉 찼는지 */
    public boolean isFull() {
        return players.size() >= GameConfig.MAX_PLAYERS;
    }
}
