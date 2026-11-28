package mommy.common;

/**
 * 로비의 방 목록 한 줄 (ROOM_LIST 메시지).
 *
 * @param roomId      방 번호 (서버가 1부터 붙임)
 * @param name        방 이름
 * @param playerCount 들어와 있는 인원 (0~2)
 * @param playing     게임 진행 중이면 true (들어갈 수 없음)
 * @param locked      비밀번호가 걸린 방이면 true (들어갈 때 비밀번호가 맞아야 함)
 *
 * 담당: 팀장(공통 코드)
 */
public record RoomSummary(int roomId, String name, int playerCount, boolean playing, boolean locked) {

    /** 비밀번호 없는 방 */
    public RoomSummary(int roomId, String name, int playerCount, boolean playing) {
        this(roomId, name, playerCount, playing, false);
    }


    /** 들어갈 수 있는 방인지 */
    public boolean joinable() {
        return !playing && playerCount < GameConfig.MAX_PLAYERS;
    }
}
