package mommy.server;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import mommy.common.GameConfig;
import mommy.common.RoomSummary;

/**
 * 서버 로그 창 (수업 예제 서버의 JTextArea 로그 창과 같은 모양).
 *   - 가운데: 로그
 *   - 오른쪽: 접속자 수, 방 목록 (1초마다 서버에 물어서 갱신)
 *
 * 로그는 여러 스레드에서 오므로 appendLog 는 SwingUtilities.invokeLater 로 EDT 에 넘겨서 붙인다
 * (Swing 컴포넌트는 EDT 에서만 건드려야 한다).
 *
 * 담당: 서버팀
 */
public class ServerWindow extends JFrame {

    /** 로그가 이보다 길어지면 앞부분을 지운다 (오래 켜 둬도 메모리가 늘지 않게) */
    private static final int MAX_LOG_CHARS = 200_000;

    private final GameServer server;
    private final JTextArea logArea = new JTextArea();
    private final JLabel countLabel = new JLabel();
    private final DefaultListModel<String> roomModel = new DefaultListModel<>();

    public ServerWindow(GameServer server) {
        super("MOMMY 서버");
        this.server = server;

        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("로그"));

        JList<String> roomList = new JList<>(roomModel);
        JScrollPane roomScroll = new JScrollPane(roomList);
        roomScroll.setBorder(BorderFactory.createTitledBorder("방 목록"));

        JPanel side = new JPanel(new BorderLayout(0, 8));
        side.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        side.setPreferredSize(new Dimension(260, 0));
        side.add(countLabel, BorderLayout.NORTH);
        side.add(roomScroll, BorderLayout.CENTER);

        add(logScroll, BorderLayout.CENTER);
        add(side, BorderLayout.EAST);

        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE); // 창을 닫으면 서버도 끝
        setSize(960, 560);
        setLocationRelativeTo(null);

        refresh();
        new Timer(1000, e -> refresh()).start(); // Swing Timer: EDT 에서 1초마다
    }

    /** 로그 한 줄 추가 (아무 스레드에서나 불러도 됨) */
    public void appendLog(String line) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(line + "\n");
            int extra = logArea.getDocument().getLength() - MAX_LOG_CHARS;
            if (extra > 0) {
                logArea.replaceRange("", 0, extra);
            }
            logArea.setCaretPosition(logArea.getDocument().getLength()); // 맨 아래로 스크롤
        });
    }

    /** 접속자 수와 방 목록을 다시 그린다 (EDT) */
    private void refresh() {
        setTitle("MOMMY 서버 (포트 " + server.getPort() + ")");
        countLabel.setText("<html>접속 " + server.getConnectionCount() + "명<br>"
                + "로그인 " + server.getPlayerCount() + "명</html>");
        List<RoomSummary> rooms = server.getRoomSummaries();
        roomModel.clear();
        for (RoomSummary r : rooms) {
            roomModel.addElement(r.roomId() + ". " + r.name()
                    + " (" + r.playerCount() + "/" + GameConfig.MAX_PLAYERS + ")"
                    + (r.playing() ? " 게임 중" : " 대기"));
        }
        if (rooms.isEmpty()) {
            roomModel.addElement("(방 없음)");
        }
    }
}
