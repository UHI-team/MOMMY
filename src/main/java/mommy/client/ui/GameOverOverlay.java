package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Random;

import mommy.common.GameConfig;

/**
 * 떨어져서 게임오버 화면과 세이브 포인트 리스폰 안내 (12주차). GamePanel 이 맨 위에 덮어 그린다. EDT 에서만 쓴다.
 *
 * showGameOver(이름, cp) : 0.5초 동안 화면이 검붉게 어두워지고, 위로 스쳐 가는 낙하 줄무늬 속에
 *                          "게임오버" + "OO이(가) 어둠 속으로 떨어졌다" + "세이브 포인트 cp 에서 다시"(0 이면 "처음부터 다시")
 *                          + 3초(GAMEOVER_SCREEN_MS) 막대. 곧 서버가 RESPAWN 을 보낸다.
 * showRespawn(cp)        : 게임오버 화면을 걷고, 검은 화면에서 밝아지며(0.6초) 가운데 위에 짧은 띠
 *                          "세이브 포인트 cp 에서 다시 시작" / "맨 처음부터 다시 시작" (2.6초).
 *                          등반 화면이 안 보일 때(PUSHED 컷신 중) 오면 다음 등반 시작 때 보여 준다.
 *
 * 담당: 연출·UI팀(그래픽)
 */
final class GameOverOverlay {

    static final int FADE_IN_MS = 500;
    static final int RESPAWN_MS = 2600;
    static final int RESPAWN_FADE_MS = 600;

    private long overAt = -1;
    private String fallen = "";
    private int checkpoint;

    private long respawnAt = -1;
    private int respawnCp;
    private boolean respawnPending;

    void showGameOver(String fallenNickname, int respawnCheckpoint, long now) {
        overAt = now;
        fallen = fallenNickname != null ? fallenNickname : "";
        checkpoint = Math.max(0, respawnCheckpoint);
        respawnAt = -1;
        respawnPending = false;
    }

    /**
     * @param active 등반 화면이 지금 보이는지. 아니면 다음 activated() 때 시작한다
     */
    void showRespawn(int checkpointIndex, boolean active, long now) {
        overAt = -1;
        respawnCp = Math.max(0, checkpointIndex);
        if (active) {
            respawnAt = now;
            respawnPending = false;
        } else {
            respawnAt = -1;
            respawnPending = true;
        }
    }

    /** 등반 화면이 (다시) 보이기 시작함. 새 등반이 시작됐으니 게임오버 화면은 걷는다 */
    void activated(long now) {
        overAt = -1;
        if (respawnPending) {
            respawnPending = false;
            respawnAt = now;
        }
    }

    void clear() {
        overAt = -1;
        respawnAt = -1;
        respawnPending = false;
    }

    /** 게임오버 화면이 떠 있는지 (리스폰이 올 때까지 계속) */
    boolean isGameOver() {
        return overAt >= 0;
    }

    boolean isRespawnShowing(long now) {
        return respawnAt >= 0 && now - respawnAt < RESPAWN_MS;
    }

    /** 체크포인트 번호 → "세이브 포인트 2에서" / "처음부터" */
    static String placeText(int cp) {
        return cp <= 0 ? "처음부터" : "세이브 포인트 " + cp + "에서";
    }

    void paint(Graphics2D g0, int w, int h, long now) {
        if (overAt >= 0) paintGameOver(g0, w, h, now);
        else if (isRespawnShowing(now)) paintRespawn(g0, w, h, now);
    }

    private void paintGameOver(Graphics2D g0, int w, int h, long now) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            long age = Math.max(0, now - overAt);
            float k = (float) Math.min(1, age / (double) FADE_IN_MS);
            // 1) 검붉게 어두워짐
            g.setColor(new Color(6, 2, 4, (int) (225 * k)));
            g.fillRect(0, 0, w, h);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h * 0.45), (float) (Math.max(w, h) * 0.75),
                    new float[]{0f, 1f}, new Color[]{new Color(80, 0, 10, (int) (60 * k)), new Color(0, 0, 0, (int) (200 * k))}));
            g.fill(new Rectangle2D.Double(0, 0, w, h));
            // 2) 위로 스쳐 가는 줄무늬 (아래로 떨어지는 느낌, 점점 느려짐)
            Random rnd = new Random(7);
            double fall = Math.min(1, age / 2200.0);
            double speed = 1.6 * (1 - fall * 0.85);
            g.setStroke(new BasicStroke(1.3f));
            for (int i = 0; i < 46; i++) {
                double x = rnd.nextDouble() * w;
                double len = 40 + rnd.nextDouble() * 120;
                double y = h - ((rnd.nextDouble() * (h + len) + age * speed * (0.6 + rnd.nextDouble())) % (h + len));
                g.setColor(new Color(255, 255, 255, (int) ((12 + rnd.nextInt(26)) * k * (1 - fall * 0.7))));
                g.draw(new Line2D.Double(x, y, x, y + len));
            }
            // 3) 글
            float t = (float) Math.max(0, Math.min(1, (age - 200) / 400.0));
            g.setComposite(AlphaComposite.SrcOver.derive(t));
            String title = "게임오버";
            g.setFont(UiFonts.bold(Math.max(44, Math.min(72, w / 14f))));
            FontMetrics fm = g.getFontMetrics();
            int ty = (int) (h * 0.42);
            int tx = (w - fm.stringWidth(title)) / 2;
            g.setColor(new Color(0, 0, 0, 220));
            g.drawString(title, tx + 4, ty + 4);
            g.setPaint(new GradientPaint(0, ty - fm.getAscent(), new Color(0xff8a8a), 0, ty, new Color(0xb3343f)));
            g.drawString(title, tx, ty);

            g.setFont(UiFonts.plain(18));
            fm = g.getFontMetrics();
            String who = (fallen.isBlank() ? "누군가" : fallen) + "이(가) 어둠 속으로 떨어졌다";
            g.setColor(UiStyle.TEXT_DIM);
            g.drawString(who, (w - fm.stringWidth(who)) / 2, ty + 42);

            g.setFont(UiFonts.bold(24));
            fm = g.getFontMetrics();
            String where = placeText(checkpoint) + " 다시";
            g.setColor(UiStyle.GOLD);
            g.drawString(where, (w - fm.stringWidth(where)) / 2, ty + 84);

            // 4) 3초 막대 (서버가 RESPAWN 을 보낼 때까지)
            double left = Math.max(0, 1 - age / (double) GameConfig.GAMEOVER_SCREEN_MS);
            int bw = Math.min(360, w - 120), bx = (w - bw) / 2, by = ty + 108;
            g.setColor(new Color(255, 255, 255, 30));
            g.fill(new RoundRectangle2D.Double(bx, by, bw, 6, 6, 6));
            g.setColor(new Color(0xb3343f));
            g.fill(new RoundRectangle2D.Double(bx, by, bw * left, 6, 6, 6));
        } finally {
            g.dispose();
        }
    }

    private void paintRespawn(Graphics2D g0, int w, int h, long now) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            UiStyle.smooth(g);
            long age = now - respawnAt;
            // 1) 검은 화면에서 밝아짐
            if (age < RESPAWN_FADE_MS) {
                g.setColor(new Color(0, 0, 0, (int) (235 * (1 - age / (double) RESPAWN_FADE_MS))));
                g.fillRect(0, 0, w, h);
            }
            // 2) 가운데 위 띠
            float a = (float) Math.min(1, Math.min(age / 250.0, (RESPAWN_MS - age) / 500.0));
            if (a <= 0) return;
            g.setComposite(AlphaComposite.SrcOver.derive(a));
            String title = (respawnCp <= 0 ? "맨 처음부터" : "세이브 포인트 " + respawnCp + "에서") + " 다시 시작";
            String sub = respawnCp <= 0 ? "낭떠러지 맨 아래. 다시 올라가자" : "둘 다 여기서부터 다시 올라간다";
            g.setFont(UiFonts.bold(24));
            FontMetrics fm = g.getFontMetrics();
            g.setFont(UiFonts.plain(15));
            FontMetrics fm2 = g.getFontMetrics();
            int bw = Math.max(fm.stringWidth(title), fm2.stringWidth(sub)) + 64, bh = 84;
            int bx = (w - bw) / 2, by = (int) (h * 0.24);
            g.setColor(new Color(12, 10, 16, 220));
            g.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 16, 16));
            g.setStroke(new BasicStroke(1.8f));
            g.setColor(UiStyle.mix(UiStyle.BORDER, UiStyle.GOLD, 0.6));
            g.draw(new RoundRectangle2D.Double(bx, by, bw, bh, 16, 16));
            g.setFont(UiFonts.bold(24));
            g.setColor(UiStyle.GOLD);
            g.drawString(title, (w - fm.stringWidth(title)) / 2, by + 16 + fm.getAscent());
            g.setFont(UiFonts.plain(15));
            g.setColor(UiStyle.TEXT);
            g.drawString(sub, (w - fm2.stringWidth(sub)) / 2, by + bh - 16);
        } finally {
            g.dispose();
        }
    }
}
