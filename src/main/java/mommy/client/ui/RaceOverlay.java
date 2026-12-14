package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import mommy.client.api.CameraView;
import mommy.client.api.RaceView;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Role;

/**
 * 경쟁 모드(RACE) 등반 화면에서만 그리는 것들. GamePanel 이 race 가 있을 때 부른다 (모두 EDT).
 *   - 세상: 다른 사람들 캐릭터 (사람마다 애니메이터), 각자 등불 빛
 *   - HUD: 이름표, 위쪽 띠(내 시간·높이·인원), 오른쪽 진행 막대 점, [Tab] 순위표, 정상 도착 알림판, 아래 조작 안내
 *
 * 다른 사람 캐릭터는 자리마다 엄마·아빠 모습을 번갈아 쓰고, 이름표 색으로 사람을 가른다(PALETTE).
 *
 * 담당: 연출·UI팀(경쟁 모드)
 */
final class RaceOverlay {

    /** 이름표 색 (playerId 로 고름). 엄마·아빠 색과 겹치지 않게 */
    static final Color[] PALETTE = {
            new Color(0x7fd3c4), new Color(0xf2a65a), new Color(0xb69cf2), new Color(0x9fd36b),
            new Color(0xf28fb5), new Color(0x6fb6f2), new Color(0xe8d36a), new Color(0xd98b6f)};

    private final Map<Integer, CharacterAnimator> anims = new HashMap<>();
    /** 사람마다 말풍선 (닉네임 → 글, 시각) */
    private final Map<String, String[]> bubbles = new HashMap<>();
    private final Map<String, Long> bubbleAt = new HashMap<>();

    static Color colorOf(int playerId) {
        return PALETTE[Math.floorMod(playerId, PALETTE.length)];
    }

    void reset() {
        anims.clear();
        bubbles.clear();
        bubbleAt.clear();
    }

    /** 다른 사람 말풍선 */
    void bubble(String nickname, String text, long now) {
        bubbles.put(nickname, new String[] {text});
        bubbleAt.put(nickname, now);
    }

    // ==================================================================
    // 세상 (월드 좌표 변환이 걸린 상태에서)
    // ==================================================================

    /** 다른 사람 캐릭터 (내 캐릭터보다 먼저, 조금 흐리게) */
    void paintOthers(Graphics2D g, List<RaceView.Racer> others, double dt) {
        anims.keySet().retainAll(others.stream().map(RaceView.Racer::playerId).toList());
        for (RaceView.Racer r : others) {
            if (r.state() == null) continue;
            CharacterAnimator a = anims.computeIfAbsent(r.playerId(), id -> new CharacterAnimator(id * 7919L));
            a.update(r.state(), r.look(), dt);
            CharacterPainter.paint(g, a, 0.9f);
        }
    }

    /** 다른 사람 등불 빛 (어둠에 구멍) */
    void addLights(List<DarknessPainter.Light> lights, List<RaceView.Racer> others, CameraView cam, int w, int h) {
        double ppm = cam.pixelsPerMeter();
        for (RaceView.Racer r : others) {
            PlayerState s = r.state();
            if (s == null) continue;
            Point2D.Double p = cam.toScreen(s.x(), s.y() + 0.1, w, h);
            if (p.x < -200 || p.x > w + 200 || p.y < -200 || p.y > h + 200) continue;
            lights.add(DarknessPainter.Light.meters(p.x, p.y, 1.8, ppm, 0.6f));
        }
    }

    // ==================================================================
    // HUD (화면 좌표)
    // ==================================================================

    /** 이름표·말풍선 (화면 안에 있는 사람만) */
    void paintNameTags(Graphics2D g, List<RaceView.Racer> others, CameraView cam, int w, int h, long now) {
        if (cam == null) return;
        for (RaceView.Racer r : others) {
            PlayerState s = r.state();
            if (s == null) continue;
            Point2D.Double p = cam.toScreen(s.x(), s.y(), w, h);
            if (p.x < -40 || p.x > w + 40 || p.y < HudPainter.TOP_BAR_H - 40 || p.y > h + 40) continue;
            CharacterPainter.paintNameTag(g, cam, w, h, s, r.nickname(), colorOf(r.playerId()), 0.95f);
            Long at = bubbleAt.get(r.nickname());
            if (at != null && now - at < 4500) {
                paintBubble(g, cam, w, h, s, bubbles.get(r.nickname())[0], colorOf(r.playerId()), now - at);
            }
        }
    }

    private static void paintBubble(Graphics2D g0, CameraView cam, int w, int h, PlayerState s, String text,
                                    Color color, long age) {
        Graphics2D g = (Graphics2D) g0.create();
        float a = age > 3800 ? Math.max(0f, 1f - (age - 3800) / 700f) : 1f;
        g.setComposite(AlphaComposite.SrcOver.derive(a));
        g.setFont(UiFonts.plain(14));
        FontMetrics fm = g.getFontMetrics();
        Point2D.Double p = cam.toScreen(s.x(), s.y() + CharacterRig.HEAD_Y + CharacterRig.HEAD_RY + 0.32, w, h);
        int tw = Math.min(260, fm.stringWidth(text));
        int bx = (int) (p.x - tw / 2.0 - 8), by = (int) (p.y - 30 - fm.getHeight());
        g.setColor(new Color(20, 16, 24, 220));
        g.fill(new RoundRectangle2D.Double(bx, by, tw + 16, fm.getHeight() + 6, 10, 10));
        g.setColor(UiStyle.alpha(color, 0.8));
        g.draw(new RoundRectangle2D.Double(bx, by, tw + 16, fm.getHeight() + 6, 10, 10));
        g.setColor(UiStyle.TEXT);
        g.drawString(text, bx + 8, by + 3 + fm.getAscent());
        g.dispose();
    }

    /** 위쪽 띠: 경쟁 · 맵 | 내 시간 | 높이 | 인원 */
    static void paintTopBar(Graphics2D g, int w, RaceView race, double myHeight, boolean muted) {
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRect(0, 0, w, HudPainter.TOP_BAR_H);
        g.setColor(new Color(255, 255, 255, 25));
        g.drawLine(0, HudPainter.TOP_BAR_H, w, HudPainter.TOP_BAR_H);
        g.setFont(UiFonts.bold(16));
        FontMetrics fm = g.getFontMetrics();
        int y = (HudPainter.TOP_BAR_H - fm.getHeight()) / 2 + fm.getAscent();
        int x = 16;
        String sep = "   |   ";
        x = draw(g, "경쟁 · " + race.map().label(), x, y, UiStyle.GOLD);
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        long t = race.myElapsedMs();
        x = draw(g, "시간 " + Protocol.formatRaceTime(t), x, y, race.myFinished() ? UiStyle.GOLD : UiStyle.TEXT);
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        x = draw(g, "높이 " + HudPainter.meters(myHeight), x, y, UiStyle.TEXT);
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        x = draw(g, race.playerCount() + "/" + race.maxPlayers() + "명", x, y, UiStyle.TEXT);
        if (race.myBestMs() >= 0) {
            x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
            draw(g, "내 최고 " + Protocol.formatRaceTime(race.myBestMs()), x, y, UiStyle.TEXT_DIM);
        }
        if (muted) {
            String m = "소리 꺼짐";
            g.setFont(UiFonts.plain(14));
            g.setColor(UiStyle.TEXT_DIM);
            g.drawString(m, w - g.getFontMetrics().stringWidth(m) - 50, y);
        }
    }

    /** 오른쪽 진행 막대에 다른 사람 점 (HudPainter.paintProgressBar 를 그린 뒤 위에) */
    static void paintProgressDots(Graphics2D g, int w, int h, List<RaceView.Racer> others, double base, double range) {
        int x = w - 26, top = HudPainter.TOP_BAR_H + 28, bottom = h - HudPainter.BOTTOM_BAR_H - 28;
        if (bottom - top < 60) return;
        for (RaceView.Racer r : others) {
            if (r.state() == null) continue;
            double f = Math.max(0, Math.min(1, (r.state().y() - base) / range));
            double y = bottom - (bottom - top) * f;
            g.setColor(colorOf(r.playerId()));
            g.fill(new Ellipse2D.Double(x - 4.5, y - 4.5, 9, 9));
            g.setColor(new Color(0, 0, 0, 160));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new Ellipse2D.Double(x - 4.5, y - 4.5, 9, 9));
        }
    }

    /** 아래 조작 안내 */
    static void paintKeyGuide(Graphics2D g, int w, int h, boolean muted) {
        int y0 = h - HudPainter.BOTTOM_BAR_H;
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRect(0, y0, w, HudPainter.BOTTOM_BAR_H);
        g.setColor(new Color(255, 255, 255, 25));
        g.drawLine(0, y0, w, y0);
        String[][] keys = {{"마우스", "망치 (남의 항아리를 밀 수 있다)"}, {"[R]", "처음부터"}, {"[Tab]", "순위"},
                {"[Enter]", "채팅"}, {"[M]", muted ? "소리 켜기" : "소리 끄기"}};
        g.setFont(UiFonts.plain(14));
        FontMetrics fm = g.getFontMetrics();
        int y = y0 + (HudPainter.BOTTOM_BAR_H - fm.getHeight()) / 2 + fm.getAscent();
        int x = 16;
        for (String[] k : keys) {
            g.setFont(UiFonts.bold(14));
            g.setColor(UiStyle.GOLD);
            g.drawString(k[0], x, y);
            x += g.getFontMetrics().stringWidth(k[0]) + 5;
            g.setFont(UiFonts.plain(14));
            g.setColor(UiStyle.TEXT);
            g.drawString(k[1], x, y);
            x += g.getFontMetrics().stringWidth(k[1]) + 22;
        }
    }

    /**
     * [Tab] 순위표: 왼쪽은 지금 방 안 사람(높이 순), 오른쪽은 이 맵 최고 기록 10.
     * @param shown 0 ~ 1 (나오는 정도)
     */
    static void paintScoreboard(Graphics2D g0, int w, int h, RaceView race, String myNickname, PlayerState me,
                                double base, double shown) {
        if (shown <= 0) return;
        Graphics2D g = (Graphics2D) g0.create();
        g.setComposite(AlphaComposite.SrcOver.derive((float) Math.min(1, shown)));
        int pw = Math.min(760, w - 80), ph = Math.min(440, h - HudPainter.TOP_BAR_H - HudPainter.BOTTOM_BAR_H - 40);
        int px = (w - pw) / 2, py = HudPainter.TOP_BAR_H + 20 + (int) ((1 - shown) * 20);
        g.setColor(new Color(12, 9, 16, 232));
        g.fill(new RoundRectangle2D.Double(px, py, pw, ph, 16, 16));
        g.setColor(new Color(255, 255, 255, 40));
        g.draw(new RoundRectangle2D.Double(px, py, pw, ph, 16, 16));

        g.setFont(UiFonts.bold(18));
        g.setColor(UiStyle.GOLD);
        g.drawString(race.roomName() + " · " + race.map().label(), px + 20, py + 32);
        g.setFont(UiFonts.plain(13));
        g.setColor(UiStyle.TEXT_DIM);
        String hint = "[Tab] 떼면 닫힘";
        g.drawString(hint, px + pw - 20 - g.getFontMetrics().stringWidth(hint), py + 30);

        // 왼쪽: 지금 사람들 (높이 순)
        record Row(String name, Color color, double height, long best, boolean me) {
        }
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(myNickname + " (나)", UiStyle.TEXT, me != null ? me.y() - base : Double.NaN, race.myBestMs(), true));
        for (RaceView.Racer r : race.others()) {
            rows.add(new Row(r.nickname(), colorOf(r.playerId()), r.state() != null ? r.state().y() - base : Double.NaN,
                    r.bestMs(), false));
        }
        rows.sort(Comparator.comparingDouble((Row r) -> Double.isNaN(r.height()) ? -1 : r.height()).reversed());
        int col = px + 20, y = py + 66;
        g.setFont(UiFonts.bold(14));
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString("지금 오르는 사람 (" + race.playerCount() + "/" + race.maxPlayers() + ")", col, y);
        g.drawString("높이", col + 190, y);
        g.drawString("최고 기록", col + 250, y);
        y += 26;
        int i = 1;
        for (Row r : rows) {
            if (y > py + ph - 14) break;
            g.setFont(r.me() ? UiFonts.bold(15) : UiFonts.plain(15));
            g.setColor(UiStyle.TEXT_DIM);
            g.drawString(i + ".", col, y);
            g.setColor(r.color());
            g.drawString(clip(g, r.name(), 150), col + 24, y);
            g.setColor(UiStyle.TEXT);
            g.drawString(HudPainter.meters(r.height()), col + 190, y);
            g.drawString(Protocol.formatRaceTime(r.best()), col + 250, y);
            y += 24;
            i++;
        }

        // 오른쪽: 이 맵 최고 기록
        int col2 = px + pw / 2 + 30;
        y = py + 66;
        g.setFont(UiFonts.bold(14));
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString("최고 기록 TOP 10", col2, y);
        y += 26;
        List<Protocol.RaceRecord> recs = race.records();
        if (recs.isEmpty()) {
            g.setFont(UiFonts.plain(15));
            g.setColor(UiStyle.TEXT_DIM);
            g.drawString("아직 아무도 정상에 못 갔어요", col2, y);
        }
        int k = 1;
        for (Protocol.RaceRecord r : recs) {
            boolean mine = r.nickname().equals(myNickname);
            g.setFont(mine ? UiFonts.bold(15) : UiFonts.plain(15));
            g.setColor(k == 1 ? UiStyle.GOLD : UiStyle.TEXT_DIM);
            g.drawString(k + ".", col2, y);
            g.setColor(mine ? UiStyle.GOLD : UiStyle.TEXT);
            g.drawString(clip(g, r.nickname(), 150), col2 + 28, y);
            g.drawString(Protocol.formatRaceTime(r.ms()), col2 + 200, y);
            y += 24;
            k++;
        }
        g.dispose();
    }

    /** 정상 도착 알림판 (도착하고 6초 동안 크게, 그 뒤로는 작게 "[R] 다시 도전") */
    static void paintFinish(Graphics2D g0, int w, int h, RaceView race, long now) {
        if (!race.myFinished()) return;
        long age = race.myFinishedAt() < 0 ? 99_999 : Math.max(0, now - race.myFinishedAt());
        Graphics2D g = (Graphics2D) g0.create();
        if (age < 6000) {
            float a = age < 250 ? age / 250f : age > 5300 ? Math.max(0, 1 - (age - 5300) / 700f) : 1f;
            a = Math.max(0f, Math.min(1f, a));
            g.setComposite(AlphaComposite.SrcOver.derive(a));
            int bw = Math.min(560, w - 60), bh = 150, bx = (w - bw) / 2, by = h / 2 - bh - 40;
            g.setColor(new Color(16, 12, 20, 225));
            g.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 18, 18));
            g.setColor(UiStyle.alpha(UiStyle.GOLD, 0.8));
            g.setStroke(new BasicStroke(2f));
            g.draw(new RoundRectangle2D.Double(bx, by, bw, bh, 18, 18));
            center(g, "정상 도착!", UiFonts.bold(30), UiStyle.GOLD, w, by + 48);
            long ms = race.myFinishMs() >= 0 ? race.myFinishMs() : race.myElapsedMs();
            center(g, Protocol.formatRaceTime(ms), UiFonts.bold(26), UiStyle.TEXT, w, by + 88);
            String sub;
            if (race.myFinishRejected()) sub = "기록이 인정되지 않았어요";
            else if (race.myFinishMs() < 0) sub = "기록 확인 중…";
            else if (race.myFinishRank() > 0) sub = "최고 기록 " + race.myFinishRank() + "위" + (race.myFinishPersonalBest() ? " · 개인 최고!" : "");
            else sub = race.myFinishPersonalBest() ? "개인 최고!" : "다음엔 더 빨리!";
            center(g, sub + "   [R] 다시 도전", UiFonts.plain(16), UiStyle.TEXT_DIM, w, by + 124);
        } else {
            g.setFont(UiFonts.bold(15));
            String s = "정상 도착 " + Protocol.formatRaceTime(race.myFinishMs() >= 0 ? race.myFinishMs() : race.myElapsedMs())
                    + "  ·  [R] 다시 도전";
            FontMetrics fm = g.getFontMetrics();
            int tw = fm.stringWidth(s);
            int bx = (w - tw) / 2 - 14, by = HudPainter.TOP_BAR_H + 12;
            g.setColor(new Color(16, 12, 20, 200));
            g.fill(new RoundRectangle2D.Double(bx, by, tw + 28, fm.getHeight() + 10, 12, 12));
            g.setColor(UiStyle.GOLD);
            g.drawString(s, bx + 14, by + 5 + fm.getAscent());
        }
        g.dispose();
    }

    private static void center(Graphics2D g, String s, java.awt.Font f, Color c, int w, int y) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, y);
    }

    private static String clip(Graphics2D g, String s, int maxW) {
        if (g.getFontMetrics().stringWidth(s) <= maxW) return s;
        String t = s;
        while (t.length() > 1 && g.getFontMetrics().stringWidth(t + "…") > maxW) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    private static int draw(Graphics2D g, String s, int x, int y, Color c) {
        g.setColor(c);
        g.drawString(s, x, y);
        return x + g.getFontMetrics().stringWidth(s);
    }

    /** 내 모습 색 (경쟁 모드에서 내 이름표 "나") */
    static Color myColor(Role look) {
        return UiStyle.roleColor(look);
    }
}
