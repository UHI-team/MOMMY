package mommy.client.api;

import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 사용자가 화면에서 한 행동 (UI → 컨트롤러). 구현: 팀장의 ClientController.
 * UI 는 버튼·키 이벤트(EDT)에서 이 메서드를 부르기만 하고, 네트워크를 직접 만지지 않는다.
 *
 * 담당: 팀장
 */
public interface UserActions {

    /** 접속 화면의 [접속] 버튼 */
    void connect(String host, int port, String nickname);

    /** 로비의 [새로고침] */
    void refreshRooms();

    /** 로비의 [방 만들기] */
    void createRoom(String roomName);

    /** 로비의 [방 만들기] (비밀번호 칸을 채웠을 때. 비면 누구나 들어올 수 있는 방) */
    default void createRoom(String roomName, String password) {
        createRoom(roomName);
    }

    /** 로비에서 방 선택 후 [입장] */
    void joinRoom(int roomId);

    /** 비밀번호가 걸린 방에 [입장] */
    default void joinRoom(int roomId, String password) {
        joinRoom(roomId);
    }

    /** 대기실에서 방장이 [걸기]·[바꾸기] (비밀번호) 또는 [풀기] (빈 값) */
    default void setRoomPassword(String password) {
    }

    /** 대기실에서 방장이 시작 지점 버튼 (처음부터 / 마지막 등반 / 3D 탈출) */
    default void setStartPoint(mommy.common.StartPoint startPoint) {
    }

    /** 대기실의 [나가기] */
    void leaveRoom();

    /** 대기실의 [엄마] / [아빠] 버튼 */
    void selectRole(Role role);

    /** 대기실의 [준비] 토글 */
    void setReady(boolean ready);

    /** 컷신을 끝까지 봤거나 [건너뛰기]를 눌렀을 때. 장면마다 한 번 */
    void cutsceneFinished(SceneId scene);

    /** 등반 중 [E] 손 내밀기 (P2) */
    void requestHelp();

    /** 상대가 내민 손 [수락] (P2) */
    void acceptHelp();

    /** 채팅 보내기·빠른 신호("여기!", "기다려!") (P2) */
    void sendChat(String text);

    /** 창 닫기 */
    void quit();

    /** 인형 연타 중 스페이스 한 번 (12주차) */
    default void mash() {
    }

    /** 대개편: 정상 단계에서 [F] (큰 망치 줍기 / 내려놓기. 무엇을 할지는 컨트롤러가 SummitState 로 정한다) */
    default void summitKey() {
    }

    // ===== 경쟁 모드 (RACE) =====
    /** 경쟁 방 만들기 (제한 시간 5·10·15분, 최대 인원 2~8) */
    default void createRaceRoom(String roomName, String password, int minutes, int maxPlayers) {
    }

    /** 경쟁: 맨 아래에서 다시 (R, 내 쪽에서만) */
    default void restartRace() {
    }

    /** 경쟁: 방장이 판 시작 (G) */
    default void startRaceMatch() {
    }
}
