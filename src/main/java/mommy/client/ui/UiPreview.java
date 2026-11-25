package mommy.client.ui;

import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Point;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import mommy.client.ui.preview.PreviewActions;
import mommy.client.ui.preview.PreviewData;
import mommy.common.GameConfig;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * 사람이 직접 보는 화면 미리보기 (서버·게임플레이 코드 없이).
 *   - 큰 창: 진짜 SwingClientUi. 가짜 컨트롤러(PreviewActions)가 서버 응답을 흉내 내서
 *     접속 → 로비 → 방 → 준비 → 컷신 → 등반 → 엔딩까지 직접 눌러 볼 수 있다.
 *   - 작은 창(미리보기 조종판): 원하는 화면·연출로 바로 건너뛰는 버튼들
 *     (장면 고르기, 등반 화면, 인형 위협, 손 내밀기 받기, 채팅 받기, 알림/오류, CLEAR, 상대 나감,
 *      12주차: 박사의 인형 추격(나/상대), 따돌림, 연타 바로 시작, 떨어져서 게임오버, 협동 장치 켜기/끄기)
 * 연타 화면에서는 Space 를 눌렀다 뗄 때마다 한 번씩 센다(가짜 상대도 같이 누름). 실패하면 PUSHED 컷신 → 맨 처음.
 * 협동 장치는 망치 머리를 버튼에, 몸을 발판에 대면 켜진다(연습 맵: 시작 자리 왼쪽 바닥 버튼 → 오른쪽 문).
 * 등반 화면 조작(가짜 게임): 마우스 = 망치 목표(화면 가운데 기준, 링 커서), 방향키 = 1 m 이동,
 * Space = 포물선 점프(착지 찌그러짐·머리카락 휘날림 확인), F9 = 다음 체크포인트로 순간이동.
 * 연습 맵은 진짜 맵 형식(오목한 다각형 + 재질 + 장식)이라 지하 → 창고 → 환풍구 → 새벽 하늘 배경을 다 볼 수 있다.
 *
 * 실행: 메인 클래스 mommy.client.ui.UiPreview (./gradlew runUiPreview)
 *
 * 담당: 연출·UI팀(그래픽)
 */
public class UiPreview {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(UiPreview::open);
    }

    private static void open() {
        PreviewActions actions = new PreviewActions();
        SwingClientUi ui = new SwingClientUi();
        actions.attach(ui);
        ui.init(actions, GameConfig.DEFAULT_HOST, GameConfig.DEFAULT_PORT, "허윤");

        JFrame panel = new JFrame("미리보기 조종판");
        JPanel grid = new JPanel(new GridLayout(0, 1, 6, 6));
        grid.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        grid.setBackground(UiStyle.BG);

        grid.add(button("접속 화면", () -> ui.showConnectScreen("미리보기: 접속 실패 메시지 예시")));
        grid.add(button("로비", () -> {
            ui.showLobby(1, "허윤");
            ui.updateRoomList(PreviewData.rooms());
        }));
        grid.add(button("대기실", () -> ui.showRoom(PreviewData.room(), 1)));

        JComboBox<SceneId> scenes = new JComboBox<>(SceneId.values());
        grid.add(scenes);
        grid.add(button("▶ 이 컷신 재생", () -> ui.playCutscene((SceneId) scenes.getSelectedItem(), Role.MOM)));
        grid.add(button("상대 진행 1/2", () -> ui.updateSceneProgress((SceneId) scenes.getSelectedItem(), 1, 2)));

        grid.add(button("등반 화면", () -> ensureClimb(ui, actions)));
        grid.add(button("인형 위협", () -> {
            var s = actions.game().getLocalState();
            if (s != null) ui.showThreat("DOLL", s.x() - 2.5, s.y() + 0.5, GameConfig.THREAT_DURATION_MS);
        }));
        grid.add(button("손 내밀기 받기", () -> ui.showHelpRequest("이성수")));
        grid.add(button("채팅 받기", () -> ui.showChat("이성수", "기다려! 거의 다 왔어")));
        grid.add(button("알림 / 오류", () -> {
            ui.showNotice("이성수(아빠)이(가) 깨진 무대에 도착했다");
            ui.showError("끌어올리기 실패: 너무 멀어요 (HELP_INVALID)");
        }));
        grid.add(button("CLEAR", () -> ui.showClear(312_000)));
        grid.add(button("인형 추격 (나)", () -> {
            ensureClimb(ui, actions);
            actions.startDollChase(true);
        }));
        grid.add(button("인형 추격 (상대)", () -> {
            ensureClimb(ui, actions);
            actions.startDollChase(false);
        }));
        grid.add(button("인형 따돌림", () -> actions.stopDoll("ESCAPED")));
        grid.add(button("연타 바로 시작", () -> {
            ensureClimb(ui, actions);
            actions.startMash();
        }));
        grid.add(button("떨어져서 게임오버", () -> {
            ensureClimb(ui, actions);
            actions.fallGameOver();
        }));
        grid.add(button("장치 켜기/끄기", () -> actions.game().toggleAllDevices()));
        grid.add(button("상대 나감", () -> {
            ui.showPlayerLeft("이성수");
            ui.showRoom(PreviewData.room(), 1);
        }));

        panel.setContentPane(grid);
        panel.setSize(new Dimension(220, 900));
        panel.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        Point p = ui.getWindow().getLocation();
        panel.setLocation(Math.max(0, p.x - 230), p.y);
        panel.setVisible(true);
    }

    /** 등반 화면이 아니면 띄운다 */
    private static void ensureClimb(SwingClientUi ui, PreviewActions actions) {
        if (SwingClientUi.CLIMB.equals(ui.currentCard())) return;
        if (actions.game().getMap() == null) actions.game().setup(Role.MOM);
        ui.showClimb(actions.game(), actions.opponent(), "허윤", Role.MOM);
        actions.game().resume();
    }

    private static DarkButton button(String text, Runnable action) {
        DarkButton b = new DarkButton(text, 14);
        b.addActionListener(e -> action.run());
        return b;
    }
}
