package mommy.client.ui;

import java.awt.Window;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingConstants;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbGame;
import mommy.client.api.OpponentView;
import mommy.client.api.UserActions;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 클라이언트 화면 전체 (ClientUi 구현).
 * [임시 뼈대] 연출·UI팀이 이 파일을 실제 구현으로 바꾼다.
 *
 * 담당: 연출·UI팀
 */
public class SwingClientUi implements ClientUi {

    private JFrame frame;

    @Override
    public void init(UserActions actions, String defaultHost, int defaultPort, String defaultNickname) {
        frame = new JFrame("MOMMY");
        frame.add(new JLabel("UI 아직 구현 전 (연출·UI팀 작업 중)", SwingConstants.CENTER));
        frame.setSize(480, 200);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
    }

    @Override
    public Window getWindow() {
        return frame;
    }

    @Override
    public void showConnectScreen(String message) {
    }

    @Override
    public void showLobby(int myPlayerId, String myNickname) {
    }

    @Override
    public void updateRoomList(List<RoomSummary> rooms) {
    }

    @Override
    public void showRoom(RoomState room, int myPlayerId) {
    }

    @Override
    public void playCutscene(SceneId scene, Role myRole) {
    }

    @Override
    public void updateSceneProgress(SceneId scene, int done, int total) {
    }

    @Override
    public void showClimb(ClimbGame game, OpponentView opponent, String myNickname, Role myRole) {
    }

    @Override
    public void showNotice(String text) {
    }

    @Override
    public void showError(String message) {
    }

    @Override
    public void showHelpRequest(String fromNickname) {
    }

    @Override
    public void showThreat(String kind, double x, double y, int durationMs) {
    }

    @Override
    public void showChat(String nickname, String text) {
    }

    @Override
    public void showClear(long elapsedMs) {
    }

    @Override
    public void showPlayerLeft(String nickname) {
    }
}
