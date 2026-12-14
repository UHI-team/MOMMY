package mommy.common;

/**
 * 로비의 방 목록 한 줄 (ROOM_LIST 메시지).
 *
 * @param roomId      방 번호 (서버가 1부터 붙임)
 * @param name        방 이름
 * @param playerCount 들어와 있는 인원
 * @param playing     게임 진행 중이면 true (스토리 방은 들어갈 수 없음. 경쟁 방은 하는 중에도 들어간다)
 * @param locked      비밀번호가 걸린 방이면 true (들어갈 때 비밀번호가 맞아야 함)
 * @param race        경쟁 모드 방이면 true (스토리 2인 방이면 false)
 * @param raceMinutes 경쟁 방 제한 시간 (분, 스토리 방은 0)
 * @param maxPlayers  최대 인원 (스토리 2, 경쟁 2~8)
 *
 * 담당: 팀장(공통 코드)
 */
public record RoomSummary(int roomId, String name, int playerCount, boolean playing, boolean locked,
                          boolean race, int raceMinutes, int maxPlayers) {

    public RoomSummary {
        if (maxPlayers <= 0) maxPlayers = GameConfig.MAX_PLAYERS;
    }

    /** 스토리 방 */
    public RoomSummary(int roomId, String name, int playerCount, boolean playing, boolean locked) {
        this(roomId, name, playerCount, playing, locked, false, 0, GameConfig.MAX_PLAYERS);
    }

    /** 비밀번호 없는 스토리 방 */
    public RoomSummary(int roomId, String name, int playerCount, boolean playing) {
        this(roomId, name, playerCount, playing, false);
    }

    /** 들어갈 수 있는 방인지 (경쟁 방은 게임 중이어도 자리만 있으면 된다) */
    public boolean joinable() {
        if (race) return playerCount < maxPlayers;
        return !playing && playerCount < maxPlayers;
    }
}
