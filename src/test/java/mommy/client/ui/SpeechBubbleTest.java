package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import mommy.client.ui.preview.PreviewClimbGame;
import mommy.client.ui.preview.PreviewData;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 게임 속 말풍선 (12주차): 채팅을 치면 그 캐릭터 머리 위에 말풍선이 뜬다.
 * 결과 그림: build/ui-preview/game_bubbles.png
 *
 * 담당: 팀장
 */
class SpeechBubbleTest {

    static final int W = 1280, H = 720;

    @BeforeAll
    static void setup() {
        UiStyle.installDefaults();
    }

    @Test
    void longTextWrapsToThreeLinesWithEllipsis() {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setFont(UiFonts.bold(15));
        FontMetrics fm = g.getFontMetrics();
        List<String> lines = GamePanel.wrapBubble("기다려! 거의 다 왔어 조금만 더 올라가면 체크포인트야 거기서 같이 쉬자 그리고 인형 조심해 뒤에서 뭔가 기어 올라오는 소리가 들려 빨리 와", fm, 230, 3);
        g.dispose();
        assertEquals(3, lines.size());
        assertTrue(lines.get(2).endsWith("…"), lines.toString());
        for (String l : lines) assertTrue(fm.stringWidth(l) <= 230 + 1, l + " " + fm.stringWidth(l));
    }

    @Test
    void bubblesAppearOverBothCharacters() {
        UiTestSupport.onEdt(() -> {
            AtomicLong now = new AtomicLong(1_000_000L);
            PreviewClimbGame game = new PreviewClimbGame();
            game.setup(Role.MOM);
            game.setState(new PlayerState(16.7, 3.0 + 0.95, 0, 0.55, 1.9, 0, 0));
            PlayerState opp = new PlayerState(12.4, 3.0 + 0.95, 0, 2.4, 1.6, 0, 0);
            GamePanel panel = new GamePanel(new UiTestSupport.RecordingActions(), SoundManager.silent());
            panel.setClock(now::get);
            panel.setSize(W, H);
            panel.start(game, PreviewData.opponent("이성수", Role.DAD, () -> opp), "허윤", Role.MOM);
            BufferedImage before = draw(panel, now.get());
            panel.addChat("허윤", "여기!");
            panel.addChat("이성수", "기다려! 거의 다 왔어");
            now.addAndGet(800);
            BufferedImage after = draw(panel, now.get());
            UiTestSupport.save(after, "game_bubbles");
            // 말풍선 자리(캐릭터 머리 위)가 밝은 종이색으로 바뀌었는지
            assertTrue(countDiff(before, after) > 400, "말풍선이 그려져야 한다");
            now.addAndGet(GamePanel.BUBBLE_MS + 100);
            BufferedImage gone = draw(panel, now.get());
            assertTrue(countDiff(before, gone) < countDiff(before, after) / 4, "시간이 지나면 말풍선이 사라져야 한다");
        });
    }

    private static BufferedImage draw(GamePanel p, long t) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        p.render(g, W, H, t);
        g.dispose();
        return img;
    }

    private static int countDiff(BufferedImage a, BufferedImage b) {
        int n = 0;
        for (int y = 60; y < H - 60; y += 2) {
            for (int x = 0; x < W; x += 2) {
                int p = a.getRGB(x, y), q = b.getRGB(x, y);
                int lum = ((q >> 16) & 255) + ((q >> 8) & 255) + (q & 255);
                if (p != q && lum > 600) n++;
            }
        }
        return n;
    }
}
