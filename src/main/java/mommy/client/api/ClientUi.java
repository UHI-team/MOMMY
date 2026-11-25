package mommy.client.api;

import java.awt.Window;
import java.util.List;

import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 클라이언트 화면 전체 (구현: 연출·UI팀, mommy.client.ui.SwingClientUi).
 * 컨트롤러가 모든 메서드를 Swing EDT 에서 부른다.
 * 사용자 행동은 init 때 받은 UserActions 로 컨트롤러에 알린다.
 *
 * 화면 전환: 접속 → 로비(방 목록) → 대기실(역할·준비) → 컷신 ⇄ 등반 → ... → 대기실
 *
 * 담당: 팀장(인터페이스) / 연출·UI팀(구현)
 */
public interface ClientUi {

    /** 창을 만들어 띄우고 접속 화면을 보여 준다. 입력칸 기본값을 함께 받는다 */
    void init(UserActions actions, String defaultHost, int defaultPort, String defaultNickname);

    /** 메인 창 (컨트롤러가 위치 조정·스크린샷에 씀) */
    Window getWindow();

    /** 접속 화면. message 가 있으면 함께 보여 준다(접속 실패, 끊김 이유 등). null 가능 */
    void showConnectScreen(String message);

    /** 로비(방 목록) 화면 */
    void showLobby(int myPlayerId, String myNickname);

    /** 로비의 방 목록 갱신 */
    void updateRoomList(List<RoomSummary> rooms);

    /** 대기실 화면(처음 들어갈 때와 ROOM_STATE 가 올 때마다). 상대가 고른 역할 버튼은 비활성화 */
    void showRoom(RoomState room, int myPlayerId);

    /**
     * 컷신 재생. 끝까지 봤거나 건너뛰면 UserActions.cutsceneFinished(scene) 를 정확히 한 번 부른다.
     * 그 뒤 상대를 기다리는 동안 "상대가 아직 보는 중 (1/2)" 을 띄우고 마지막 장면을 유지한다.
     */
    void playCutscene(SceneId scene, Role myRole);

    /** SCENE_PROGRESS 표시 갱신 */
    void updateSceneProgress(SceneId scene, int done, int total);

    /**
     * 등반 화면으로 전환. GamePanel 은
     *  - 매 프레임 game(ClimbView)과 opponent.sample() 로 지형·두 캐릭터·체크포인트·HUD 를 그리고
     *  - 마우스 이동을 game.setMouseScreenPosition 으로, 패널 크기를 game.setViewportSize 로,
     *    UI 가 쓰지 않는 키를 game.keyPressed 로 넘기며
     *  - game.setRepaintHook 에 repaint 를 건다.
     */
    void showClimb(ClimbGame game, OpponentView opponent, String myNickname, Role myRole);

    /** 알림 한 줄 (예: "아빠가 체크포인트 2 도착", "CLEAR!") */
    void showNotice(String text);

    /** 일반 오류 메시지 (ERROR 등) */
    void showError(String message);

    /** 상대가 손을 내밂 → [수락] 버튼(또는 키) → UserActions.acceptHelp() (P2) */
    void showHelpRequest(String fromNickname);

    /** 인형 등장 연출 (월드 좌표 x, y 근처, durationMs 동안) (P2) */
    void showThreat(String kind, double x, double y, int durationMs);

    /** 채팅 한 줄 (P2) */
    void showChat(String nickname, String text);

    /** 둘 다 정상 도착 */
    void showClear(long elapsedMs);

    /** 상대가 나감 */
    void showPlayerLeft(String nickname);

    /**
     * 조작 소리 재생 (망치가 닿음, 착지 등). 예외적으로 게임 루프 스레드에서 바로 불린다
     * (초당 수십 번 올 수 있어서 EDT 를 거치지 않는다). 구현은 오래 막히면 안 된다.
     */
    default void playGameSound(String name, double strength) {
    }
}
