package mommy.client.game;

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import mommy.common.Role;

/**
 * 서버·UI 없이 항아리 조작만 해 보는 단독 실행 창 (개발·튜닝용).
 *
 *   실행: mommy.client.game.GameSandbox  (인자로 DAD 를 주면 아빠 자리에서 시작)
 *   조작: 마우스로 망치 · F8 손맛 조정 창 · F9 다음 체크포인트로 · F10 시작 위치로 · R 처음부터 · Esc 끝내기
 *   켜면 손맛 조정 슬라이더 창(TuningWindow)이 옆에 같이 뜬다.
 *
 * 담당: 게임플레이팀
 */
public class GameSandbox {

    public static void main(String[] args) {
        Role role = (args.length > 0 && Role.parse(args[0]) != null) ? Role.parse(args[0]) : Role.MOM;
        SwingUtilities.invokeLater(() -> open(role));
    }

    private static void open(Role role) {
        PotClimbGame game = new PotClimbGame();
        long[] startMs = {System.currentTimeMillis()}; // R 로 다시 시작하면 바꾼다

        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0;
                DebugRenderer.drawScene(g, game.getMap(), game.getLocalState(), game.getCamera(), getWidth(), getHeight());
                DebugRenderer.drawHud(g, game, (System.currentTimeMillis() - startMs[0]) / 1000);
            }
        };
        panel.setPreferredSize(new Dimension(1100, 760));
        panel.setFocusable(true);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                game.setMouseScreenPosition(e.getX(), e.getY());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                game.setMouseScreenPosition(e.getX(), e.getY());
            }
        };
        panel.addMouseListener(mouse);
        panel.addMouseMotionListener(mouse);
        panel.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_ESCAPE -> System.exit(0);
                    case KeyEvent.VK_R -> {
                        game.setup(role);
                        game.resume();
                        startMs[0] = System.currentTimeMillis();
                    }
                    default -> game.keyPressed(e.getKeyCode());
                }
            }
        });
        panel.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                game.setViewportSize(panel.getWidth(), panel.getHeight());
            }
        });

        game.setListener(index -> System.out.println("체크포인트 도착: " + index));
        game.setRepaintHook(panel::repaint);

        JFrame frame = new JFrame("MOMMY - 항아리 조작 연습 (" + role.label() + ")");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.add(panel);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                game.shutdown();
            }
        });
        frame.setVisible(true);

        game.setViewportSize(panel.getWidth(), panel.getHeight());
        game.setup(role);
        game.resume();
        // 손맛 조정 슬라이더 창을 옆에 같이 띄운다 (닫았으면 F8 로 다시)
        TuningWindow.open(game.tuning(), frame);
        frame.toFront();
        panel.requestFocusInWindow();
    }
}
