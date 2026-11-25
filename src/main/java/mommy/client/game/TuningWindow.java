package mommy.client.game;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;

import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.WindowConstants;

/**
 * 손맛 조정 창. 게임 화면에서 F8 을 누르면 열린다(샌드박스는 켤 때 같이 열림).
 * 게임 창 위에 항상 떠 있어서(always on top) 슬라이더를 움직이면서 바로 조작해 볼 수 있다.
 * 창을 닫아도 게임은 꺼지지 않는다. 한 프로그램에 창은 하나만 연다.
 * (조정하는 값들의 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0)
 *
 * 담당: 게임플레이팀(조작)
 */
public final class TuningWindow {

    private static JFrame frame;

    private TuningWindow() {
    }

    /** 창을 연다 (이미 열려 있으면 앞으로). EDT 에서 부른다 */
    public static void open(Tuning tuning) {
        open(tuning, null);
    }

    /** near 창 오른쪽에 붙여서 연다 (null 이면 화면 오른쪽 끝) */
    public static void open(Tuning tuning, Window near) {
        if (GraphicsEnvironment.isHeadless()) return;
        if (frame != null && frame.isDisplayable()) {
            frame.toFront();
            return;
        }
        frame = new JFrame("MOMMY - 손맛 조정 (F8)");
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.setContentPane(new JScrollPane(new TuningPanel(tuning)));
        frame.pack();
        frame.setAlwaysOnTop(true);

        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int h = Math.min(frame.getHeight(), screen.height);
        frame.setSize(frame.getWidth() + 20, h);
        int x = screen.x + screen.width - frame.getWidth();
        if (near != null && near.getX() + near.getWidth() + frame.getWidth() <= screen.x + screen.width) {
            x = near.getX() + near.getWidth();
        }
        frame.setLocation(x, screen.y);
        frame.setVisible(true);
    }
}
