package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import mommy.client.api.CameraView;
import mommy.client.api.RaceView;
import mommy.client.game.RaceHazards;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Protocol.RacePhase;
import mommy.common.Role;

/**
 * 경쟁 모드(RACE) 등반 화면에서만 그리는 것들. GamePanel 이 race 가 있을 때 부른다 (모두 EDT).
 *   - 세상: 다른 사람들 캐릭터 (사람마다 애니메이터), 각자 등불 빛
 *   - 세상 위: 스테이지 장애물 (벽돌 경고·나무통·쇠공 진자)
 *   - HUD: 이름표, 위쪽 띠(스테이지·남은 시간·높이·점수), 오른쪽 점수판, 진행 막대 점, 3·2·1, 마지막 10초,
 *          쉬는 시간 결과판, 우승 화면(시상대·왕관·꽃가루), [Tab] 점수표, 아래 조작 안내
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

    // ---------------- 장애물 (화면 좌표) ----------------

    /** 스테이지 장애물: 벽돌(떨어질 자리 경고), 나무통, 쇠공 진자 */
    static void paintHazards(Graphics2D g0, List<RaceHazards.Hazard> list, CameraView cam, int w, int h, long now) {
        if (cam == null || list.isEmpty()) return;
        Graphics2D g = (Graphics2D) g0.create();
        double ppm = cam.pixelsPerMeter();
        for (RaceHazards.Hazard z : list) {
            Point2D.Double p = cam.toScreen(z.x(), z.y(), w, h);
            if (p.x < -300 || p.x > w + 300 || p.y < -300 || p.y > h + 300) continue;
            double r = z.r() * ppm;
            switch (z.kind()) {
                case BRICK -> {
                    if (z.warning()) {
                        float blink = (now / 140) % 2 == 0 ? 1f : 0.55f;
                        g.setColor(new Color(230, 60, 50, (int) (150 * blink)));
                        g.fill(new Ellipse2D.Double(p.x - r * 2.2, p.y - r * 0.5, r * 4.4, r));
                        g.setFont(UiFonts.bold((int) Math.max(14, r * 2.2)));
                        g.setColor(new Color(255, 90, 70, (int) (255 * blink)));
                        String s = "!";
                        g.drawString(s, (int) (p.x - g.getFontMetrics().stringWidth(s) / 2.0), (int) (p.y - r * 0.8));
                    } else {
                        Graphics2D b = (Graphics2D) g.create();
                        b.translate(p.x, p.y);
                        b.rotate(z.angle());
                        b.setColor(new Color(0x9a4a35));
                        b.fill(new RoundRectangle2D.Double(-r * 1.4, -r * 0.8, r * 2.8, r * 1.6, r * 0.3, r * 0.3));
                        b.setColor(new Color(0x5a2a1f));
                        b.setStroke(new BasicStroke((float) Math.max(1, r * 0.12)));
                        b.draw(new RoundRectangle2D.Double(-r * 1.4, -r * 0.8, r * 2.8, r * 1.6, r * 0.3, r * 0.3));
                        b.drawLine(0, (int) (-r * 0.8), 0, (int) (r * 0.8));
                        b.dispose();
                    }
                }
                case BARREL -> {
                    Graphics2D b = (Graphics2D) g.create();
                    b.translate(p.x, p.y);
                    b.rotate(-z.angle());
                    b.setColor(new Color(0x8a5a2b));
                    b.fill(new Ellipse2D.Double(-r, -r, r * 2, r * 2));
                    b.setColor(new Color(0x4a3020));
                    b.setStroke(new BasicStroke((float) Math.max(1.5, r * 0.14)));
                    b.draw(new Ellipse2D.Double(-r, -r, r * 2, r * 2));
                    b.draw(new Ellipse2D.Double(-r * 0.55, -r * 0.55, r * 1.1, r * 1.1));
                    b.drawLine((int) -r, 0, (int) r, 0);
                    b.drawLine(0, (int) -r, 0, (int) r);
                    b.dispose();
                }
                case BALL -> {
                    Point2D.Double a = cam.toScreen(z.ax(), z.ay(), w, h);
                    g.setColor(new Color(150, 150, 160, 220));
                    g.setStroke(new BasicStroke((float) Math.max(2, ppm * 0.06)));
                    g.drawLine((int) a.x, (int) a.y, (int) p.x, (int) p.y);
                    g.setColor(new Color(0x2c2c33));
                    g.fill(new Ellipse2D.Double(a.x - 5, a.y - 5, 10, 10));
                    g.setPaint(new java.awt.RadialGradientPaint(new Point2D.Double(p.x - r * 0.35, p.y - r * 0.35),
                            (float) r * 1.3f, new float[] {0f, 1f},
                            new Color[] {new Color(0xb8b8c4), new Color(0x2a2a31)}));
                    g.fill(new Ellipse2D.Double(p.x - r, p.y - r, r * 2, r * 2));
                    g.setColor(new Color(0x15151a));
                    g.setStroke(new BasicStroke(2f));
                    g.draw(new Ellipse2D.Double(p.x - r, p.y - r, r * 2, r * 2));
                }
            }
        }
        g.dispose();
    }

    // ---------------- 위쪽 띠·조작 안내 ----------------

    /** 위쪽 띠: 스테이지 · 맵 | 남은 시간 | 내 높이·점수 | 인원 (대기 중이면 방장·[G]) */
    static void paintTopBar(Graphics2D g, int w, RaceView race, double myHeight, int myPoints, boolean muted) {
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRect(0, 0, w, HudPainter.TOP_BAR_H);
        g.setColor(new Color(255, 255, 255, 25));
        g.drawLine(0, HudPainter.TOP_BAR_H, w, HudPainter.TOP_BAR_H);
        g.setFont(UiFonts.bold(16));
        FontMetrics fm = g.getFontMetrics();
        int y = (HudPainter.TOP_BAR_H - fm.getHeight()) / 2 + fm.getAscent();
        int x = 16;
        String sep = "   |   ";
        RacePhase ph = race.phase();
        if (ph == RacePhase.WAIT) {
            x = draw(g, "대기실 · " + race.map().label() + " (연습)", x, y, UiStyle.GOLD);
            x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
            x = draw(g, race.amOwner() ? "[G] 판 시작 (" + race.minutes() + "분)" : "방장 " + race.ownerName() + " 기다리는 중",
                    x, y, race.amOwner() ? UiStyle.GOLD : UiStyle.TEXT);
        } else {
            x = draw(g, "스테이지 " + (race.stage() + 1) + "/" + race.stageCount() + " · " + race.map().label(), x, y,
                    UiStyle.GOLD);
            x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
            long rem = race.remainingMs();
            String label = switch (ph) {
                case COUNTDOWN -> "곧 시작";
                case BREAK -> "다음 스테이지 " + Protocol.formatClock(rem);
                case RESULT -> "결과 발표";
                default -> "남은 시간 " + Protocol.formatClock(rem);
            };
            boolean hurry = ph == RacePhase.PLAY && rem <= 30_000;
            x = draw(g, label, x, y, hurry ? new Color(0xff6a5a) : UiStyle.TEXT);
        }
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        x = draw(g, "높이 " + HudPainter.meters(myHeight), x, y, UiStyle.TEXT);
        if (ph == RacePhase.PLAY) x = draw(g, " · " + myPoints + "점", x, y, UiStyle.GOLD);
        x = draw(g, sep, x, y, UiStyle.TEXT_DIM);
        draw(g, race.playerCount() + "/" + race.maxPlayers() + "명", x, y, UiStyle.TEXT);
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
    static void paintKeyGuide(Graphics2D g, int w, int h, RaceView race, boolean muted) {
        int y0 = h - HudPainter.BOTTOM_BAR_H;
        g.setColor(new Color(10, 8, 14, 215));
        g.fillRect(0, y0, w, HudPainter.BOTTOM_BAR_H);
        g.setColor(new Color(255, 255, 255, 25));
        g.drawLine(0, y0, w, y0);
        List<String[]> keys = new ArrayList<>();
        keys.add(new String[] {"마우스", "망치 (남의 항아리를 밀 수 있다)"});
        if (race.phase() == RacePhase.WAIT && race.amOwner()) keys.add(new String[] {"[G]", "판 시작"});
        keys.add(new String[] {"[R]", "맨 아래로"});
        keys.add(new String[] {"[Tab]", "점수표"});
        keys.add(new String[] {"[Enter]", "채팅"});
        keys.add(new String[] {"[M]", muted ? "소리 켜기" : "소리 끄기"});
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

    // ---------------- 오른쪽 점수판 (늘) ----------------

    static final int BOARD_W = 236;

    /** 오른쪽 점수판: 순위 · 이름 · 지금(이번 스테이지 높이 점수) · 총점. 대기 중이면 지금 높이만 */
    static void paintLiveBoard(Graphics2D g0, int w, int h, RaceView race, PlayerState me) {
        if (race.phase() == RacePhase.RESULT) return;
        List<RaceView.Standing> rows = race.standings(me);
        Graphics2D g = (Graphics2D) g0.create();
        int rowH = 24;
        int shown = Math.min(rows.size(), 8);
        int bw = BOARD_W, bh = 58 + shown * rowH + 8;
        int bx = w - 44 - bw, by = HudPainter.TOP_BAR_H + 14;
        g.setColor(new Color(12, 9, 16, 190));
        g.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 14, 14));
        g.setColor(new Color(255, 255, 255, 30));
        g.draw(new RoundRectangle2D.Double(bx, by, bw, bh, 14, 14));
        boolean play = race.phase() == RacePhase.PLAY;
        g.setFont(UiFonts.bold(15));
        g.setColor(UiStyle.GOLD);
        String title = race.phase() == RacePhase.WAIT ? "대기 중 (" + rows.size() + "명)"
                : "점수 · 스테이지 " + (race.stage() + 1) + "/" + race.stageCount();
        g.drawString(title, bx + 12, by + 24);
        g.setFont(UiFonts.plain(12));
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString("이름", bx + 34, by + 46);
        if (race.phase() != RacePhase.WAIT) {
            g.drawString(play ? "지금" : "", bx + bw - 102, by + 46);
            g.drawString("총점", bx + bw - 48, by + 46);
        }
        int y = by + 46 + rowH;
        for (int i = 0; i < shown; i++) {
            RaceView.Standing s = rows.get(i);
            if (s.me()) {
                g.setColor(UiStyle.alpha(UiStyle.GOLD, 0.16));
                g.fillRoundRect(bx + 6, y - 17, bw - 12, rowH - 2, 8, 8);
            }
            g.setFont(UiFonts.bold(14));
            g.setColor(i == 0 && race.phase() != RacePhase.WAIT ? UiStyle.GOLD : UiStyle.TEXT_DIM);
            g.drawString(String.valueOf(i + 1), bx + 12, y);
            g.setColor(s.me() ? UiStyle.GOLD : colorOf(s.playerId()));
            g.fill(new Ellipse2D.Double(bx + 26, y - 9, 7, 7));
            g.setFont(s.me() ? UiFonts.bold(14) : UiFonts.plain(14));
            g.setColor(s.me() ? UiStyle.GOLD : UiStyle.TEXT);
            g.drawString(clip(g, s.nickname() + (s.me() ? " (나)" : ""), race.phase() == RacePhase.WAIT ? 180 : 100),
                    bx + 38, y);
            if (race.phase() != RacePhase.WAIT) {
                g.setFont(UiFonts.plain(14));
                g.setColor(UiStyle.TEXT_DIM);
                if (play) rightText(g, "+" + s.current(), bx + bw - 62, y);
                g.setFont(UiFonts.bold(14));
                g.setColor(UiStyle.TEXT);
                rightText(g, String.valueOf(s.live()), bx + bw - 12, y);
            }
            y += rowH;
        }
        g.dispose();
    }

    // ---------------- 단계 안내 (가운데) ----------------

    /** 3·2·1, 스테이지 시작 알림, 마지막 10초, 쉬는 시간 결과판, 우승 화면 */
    static void paintPhase(Graphics2D g0, int w, int h, RaceView race, PlayerState me, Role myLook, long now) {
        Graphics2D g = (Graphics2D) g0.create();
        long age = race.phaseAgeMs(), rem = race.remainingMs();
        switch (race.phase()) {
            case WAIT -> {
                String s = race.amOwner() ? "모두 모이면 [G] 를 눌러 시작하세요" : "방장(" + race.ownerName() + ")이 시작하면 맨 아래에서 출발해요";
                pill(g, w, HudPainter.TOP_BAR_H + 16, s, UiStyle.TEXT, 15);
            }
            case COUNTDOWN -> {
                g.setColor(new Color(0, 0, 0, 90));
                g.fillRect(0, 0, w, h);
                long sec = (rem + 999) / 1000;
                String big = sec > 3 ? "준비" : String.valueOf(Math.max(1, sec));
                float pulse = 1f + 0.25f * (float) Math.max(0, 1 - (rem % 1000) / 1000.0 - 0.6);
                center(g, big, UiFonts.bold((int) (110 * pulse)), sec <= 1 ? new Color(0xff6a5a) : UiStyle.GOLD, w, h / 2);
                center(g, "스테이지 " + (race.stage() + 1) + " · " + race.map().label(), UiFonts.bold(26), UiStyle.TEXT, w,
                        h / 2 + 60);
                center(g, RaceHazards.describe(race.map()), UiFonts.plain(18), UiStyle.TEXT_DIM, w, h / 2 + 94);
            }
            case PLAY -> {
                if (age < 2600) {
                    float a = age > 2000 ? Math.max(0f, 1 - (age - 2000) / 600f) : 1f;
                    g.setComposite(AlphaComposite.SrcOver.derive(a));
                    center(g, "시작!", UiFonts.bold(72), UiStyle.GOLD, w, h / 2 - 40);
                    center(g, "스테이지 " + (race.stage() + 1) + " · " + race.map().label(), UiFonts.bold(24), UiStyle.TEXT, w,
                            h / 2 + 4);
                    g.setComposite(AlphaComposite.SrcOver);
                }
                if (rem <= 10_000 && rem > 0) {
                    long sec = (rem + 999) / 1000;
                    float k = (rem % 1000) / 1000f;
                    g.setComposite(AlphaComposite.SrcOver.derive(0.45f + 0.55f * k));
                    center(g, String.valueOf(sec), UiFonts.bold((int) (64 + 30 * k)), new Color(0xff5040), w,
                            HudPainter.TOP_BAR_H + 96);
                    g.setComposite(AlphaComposite.SrcOver);
                    pill(g, w, HudPainter.TOP_BAR_H + 112, "끝날 때 높이가 점수! 버텨요!", new Color(0xffb0a0), 15);
                }
            }
            case BREAK -> paintBreak(g, w, h, race, me);
            case RESULT -> paintVictory(g, w, h, race, me, now);
        }
        g.dispose();
    }

    /** 쉬는 시간: 방금 끝난 스테이지 점수 순위 + 다음 맵 */
    private static void paintBreak(Graphics2D g, int w, int h, RaceView race, PlayerState me) {
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRect(0, 0, w, h);
        int st = race.stage();
        List<RaceView.Standing> rows = new ArrayList<>(race.standings(me));
        rows.sort(Comparator.comparingInt((RaceView.Standing s) -> stageOf(s, st)).reversed());
        int pw = Math.min(520, w - 80), rowH = 30;
        int ph = 150 + Math.min(8, rows.size()) * rowH + 60;
        int px = (w - pw) / 2, py = Math.max(HudPainter.TOP_BAR_H + 20, (h - ph) / 2);
        panel(g, px, py, pw, ph);
        center(g, "스테이지 " + (st + 1) + " 끝!", UiFonts.bold(32), UiStyle.GOLD, w, py + 50);
        center(g, race.map().label() + " · 끝날 때 높이 점수", UiFonts.plain(16), UiStyle.TEXT_DIM, w, py + 80);
        int y = py + 124;
        for (int i = 0; i < Math.min(8, rows.size()); i++) {
            RaceView.Standing s = rows.get(i);
            int v = stageOf(s, st);
            g.setFont(s.me() ? UiFonts.bold(18) : UiFonts.plain(18));
            g.setColor(i == 0 ? UiStyle.GOLD : UiStyle.TEXT_DIM);
            g.drawString((i + 1) + "", px + 40, y);
            g.setColor(s.me() ? UiStyle.GOLD : colorOf(s.playerId()));
            g.drawString(clip(g, s.nickname() + (s.me() ? " (나)" : ""), 210), px + 76, y);
            g.setColor(UiStyle.TEXT);
            rightText(g, v < 0 ? "-" : "+" + v, px + pw - 150, y);
            g.setColor(UiStyle.TEXT_DIM);
            rightText(g, "총 " + s.total(), px + pw - 40, y);
            y += rowH;
        }
        String next = race.nextMap() != null ? "다음 맵: " + race.nextMap().label() + " · " : "";
        center(g, next + Protocol.formatClock(race.remainingMs()) + " 뒤 맨 아래에서 시작", UiFonts.bold(17), UiStyle.TEXT, w,
                py + ph - 28);
    }

    private static int stageOf(RaceView.Standing s, int stage) {
        return stage < s.stages().size() ? s.stages().get(stage) : -1;
    }

    /** 우승 화면: 시상대(2·1·3등 캐릭터), 왕관, 꽃가루, 스테이지별 점수표 */
    static void paintVictory(Graphics2D g, int w, int h, RaceView race, PlayerState me, long now) {
        long age = race.phaseAgeMs();
        float in = (float) Math.min(1, age / 600.0);
        g.setColor(new Color(8, 6, 12, (int) (235 * in)));
        g.fillRect(0, 0, w, h);
        // 뒤에서 퍼지는 빛
        double cx = w / 2.0, cy = h * 0.36;
        Graphics2D rays = (Graphics2D) g.create();
        rays.translate(cx, cy);
        rays.rotate(age / 4000.0);
        for (int i = 0; i < 12; i++) {
            rays.rotate(Math.PI / 6);
            rays.setColor(new Color(232, 193, 112, (int) (26 * in)));
            Path2D.Double ray = new Path2D.Double();
            ray.moveTo(0, 0);
            ray.lineTo(Math.max(w, h), -60);
            ray.lineTo(Math.max(w, h), 60);
            ray.closePath();
            rays.fill(ray);
        }
        rays.dispose();

        List<RaceView.Standing> rows = race.standings(me);
        RaceView.Standing win = rows.isEmpty() ? null : rows.get(0);
        center(g, "최종 결과", UiFonts.bold(22), UiStyle.TEXT_DIM, w, (int) (h * 0.08) + 10);
        if (win != null) {
            float pop = (float) Math.min(1, age / 450.0);
            float scale = 0.6f + 0.4f * pop + (float) (0.03 * Math.sin(age / 180.0));
            String title = (win.me() ? "내가" : win.nickname() + " 님") + " 1등! 우승!";
            center(g, title, UiFonts.bold((int) (54 * scale)), UiStyle.GOLD, w, (int) (h * 0.08) + 66);
            center(g, "총점 " + win.total() + "점", UiFonts.bold(22), UiStyle.TEXT, w, (int) (h * 0.08) + 100);
        }

        // 시상대: 가운데 1등, 왼쪽 2등, 오른쪽 3등
        int podW = Math.min(150, w / 7), baseY = (int) (h * 0.68);
        int[] order = {1, 0, 2};
        int[] heights = {100, 140, 75};
        Color[] medal = {new Color(0xc9ccd6), UiStyle.GOLD, new Color(0xc98a52)};
        for (int k = 0; k < 3; k++) {
            int rank = order[k];
            if (rank >= rows.size()) continue;
            RaceView.Standing s = rows.get(rank);
            int ph = heights[k];
            int x = (int) (cx + (k - 1) * (podW + 14) - podW / 2.0);
            float rise = (float) Math.min(1, Math.max(0, (age - 250 - (2 - rank) * 220) / 500.0));
            int top = baseY - (int) (ph * rise);
            g.setColor(new Color(40, 32, 44));
            g.fillRect(x, top, podW, baseY - top);
            g.setColor(medal[k]);
            g.fillRect(x, top, podW, 8);
            g.setFont(UiFonts.bold(34));
            String num = String.valueOf(rank + 1);
            g.drawString(num, x + (podW - g.getFontMetrics().stringWidth(num)) / 2, top + 50);
            if (rise < 1) continue;
            // 캐릭터 (망치를 번쩍)
            double ppm = Math.min(Math.min(80, podW * 0.55), h * 0.088); // 창이 낮으면 줄여 왕관이 제목에 안 닿게
            Graphics2D c = (Graphics2D) g.create();
            double bob = rank == 0 ? Math.abs(Math.sin(age / 220.0)) * 10 : 0;
            c.translate(x + podW / 2.0, top - bob);
            c.scale(ppm, -ppm);
            double ham = rank == 0 ? Math.PI / 2 + Math.sin(age / 160.0) * 0.5 : Math.PI / 2 + 0.6;
            CharacterPainter.paint(c, new PlayerState(0, -mommy.common.GameConfig.BODY_BOTTOM, 0, ham, 1.3, 0, 0),
                    s.look() != null ? s.look() : Role.MOM, 1f);
            c.dispose();
            if (rank == 0) paintCrown(g, x + podW / 2.0, top - bob - ppm * 1.8, ppm * 0.5, age);
            g.setFont(s.me() ? UiFonts.bold(17) : UiFonts.plain(17));
            g.setColor(s.me() ? UiStyle.GOLD : UiStyle.TEXT);
            String nm = clip(g, s.nickname(), podW + 20);
            g.drawString(nm, x + (podW - g.getFontMetrics().stringWidth(nm)) / 2, baseY + 24);
            g.setFont(UiFonts.bold(15));
            g.setColor(medal[k]);
            String pts = s.total() + "점";
            g.drawString(pts, x + (podW - g.getFontMetrics().stringWidth(pts)) / 2, baseY + 44);
        }

        // 꽃가루
        paintConfetti(g, w, h, age);

        // 표: 순위 · 이름 · 스테이지별 · 총점
        int n = race.stageCount();
        int tw = Math.min(640, w - 60), rowH = 24;
        int tx = (w - tw) / 2, ty = baseY + 70;
        int maxRows = Math.max(0, (h - 30 - ty) / rowH - 1);
        g.setFont(UiFonts.plain(13));
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString("순위", tx, ty);
        g.drawString("이름", tx + 50, ty);
        int colW = 70, col0 = tx + tw - 80 - n * colW;
        for (int i = 0; i < n; i++) rightText(g, "스테이지" + (i + 1), col0 + (i + 1) * colW, ty);
        rightText(g, "총점", tx + tw, ty);
        int y = ty + rowH;
        for (int i = 0; i < Math.min(rows.size(), maxRows); i++) {
            RaceView.Standing s = rows.get(i);
            if (s.me()) {
                g.setColor(UiStyle.alpha(UiStyle.GOLD, 0.15));
                g.fillRoundRect(tx - 8, y - 17, tw + 16, rowH - 2, 8, 8);
            }
            g.setFont(s.me() ? UiFonts.bold(15) : UiFonts.plain(15));
            g.setColor(i == 0 ? UiStyle.GOLD : UiStyle.TEXT_DIM);
            g.drawString(String.valueOf(i + 1), tx + 6, y);
            g.setColor(s.me() ? UiStyle.GOLD : colorOf(s.playerId()));
            g.drawString(clip(g, s.nickname() + (s.me() ? " (나)" : ""), col0 - tx - 70), tx + 50, y);
            g.setColor(UiStyle.TEXT);
            for (int k = 0; k < n; k++) {
                int v = stageOf(s, k);
                rightText(g, v < 0 ? "-" : String.valueOf(v), col0 + (k + 1) * colW, y);
            }
            g.setFont(UiFonts.bold(15));
            g.setColor(i == 0 ? UiStyle.GOLD : UiStyle.TEXT);
            rightText(g, String.valueOf(s.total()), tx + tw, y);
            y += rowH;
        }
        g.setFont(UiFonts.plain(14));
        g.setColor(UiStyle.TEXT_DIM);
        String back = Protocol.formatClock(race.remainingMs()) + " 뒤 대기실로 · [Tab] 역대 기록";
        g.drawString(back, w - g.getFontMetrics().stringWidth(back) - 20, h - 16);
    }

    private static void paintCrown(Graphics2D g0, double x, double y, double s, long age) {
        Graphics2D g = (Graphics2D) g0.create();
        g.translate(x, y);
        g.rotate(Math.sin(age / 300.0) * 0.08);
        Path2D.Double c = new Path2D.Double();
        c.moveTo(-s, s * 0.5);
        c.lineTo(-s, -s * 0.3);
        c.lineTo(-s * 0.5, s * 0.1);
        c.lineTo(0, -s * 0.6);
        c.lineTo(s * 0.5, s * 0.1);
        c.lineTo(s, -s * 0.3);
        c.lineTo(s, s * 0.5);
        c.closePath();
        g.setColor(UiStyle.GOLD);
        g.fill(c);
        g.setColor(new Color(0x8a6a2a));
        g.setStroke(new BasicStroke(2f));
        g.draw(c);
        g.setColor(new Color(0xd04050));
        g.fill(new Ellipse2D.Double(-s * 0.15, s * 0.05, s * 0.3, s * 0.3));
        g.dispose();
    }

    /** 꽃가루: 시간만으로 정해지는 조각들이 위에서 흔들리며 떨어진다 */
    private static void paintConfetti(Graphics2D g, int w, int h, long age) {
        Color[] cs = {UiStyle.GOLD, new Color(0xf28fb5), new Color(0x7fd3c4), new Color(0xb69cf2), new Color(0xf2a65a),
                new Color(0x9fd36b)};
        java.util.Random rnd = new java.util.Random(7);
        for (int i = 0; i < 90; i++) {
            double sx = rnd.nextDouble() * w, speed = 70 + rnd.nextDouble() * 120, delay = rnd.nextDouble() * 4000;
            double sway = 20 + rnd.nextDouble() * 40, size = 5 + rnd.nextDouble() * 6, spin = rnd.nextDouble() * 6;
            Color col = cs[i % cs.length];
            double t = (age - delay) / 1000.0;
            if (t < 0) continue;
            double y = -20 + (t * speed) % (h + 40);
            double x = sx + Math.sin(t * 2 + i) * sway;
            Graphics2D p = (Graphics2D) g.create();
            p.translate(x, y);
            p.rotate(t * spin);
            p.setColor(col);
            p.fill(new java.awt.geom.Rectangle2D.Double(-size / 2, -size / 4, size, size / 2 * Math.abs(Math.cos(t * 3 + i)) + 1));
            p.dispose();
        }
    }

    // ---------------- [Tab] 점수표 ----------------

    /**
     * [Tab] 점수표: 왼쪽은 방 안 사람(총점, 스테이지별), 오른쪽은 이 제한 시간의 역대 최고 총점.
     * @param shown 0 ~ 1 (나오는 정도)
     */
    static void paintScoreboard(Graphics2D g0, int w, int h, RaceView race, String myNickname, PlayerState me,
                                double shown) {
        if (shown <= 0) return;
        Graphics2D g = (Graphics2D) g0.create();
        g.setComposite(AlphaComposite.SrcOver.derive((float) Math.min(1, shown)));
        int pw = Math.min(820, w - 80), ph = Math.min(460, h - HudPainter.TOP_BAR_H - HudPainter.BOTTOM_BAR_H - 40);
        int px = (w - pw) / 2, py = HudPainter.TOP_BAR_H + 20 + (int) ((1 - shown) * 20);
        panel(g, px, py, pw, ph);
        g.setFont(UiFonts.bold(18));
        g.setColor(UiStyle.GOLD);
        g.drawString(race.roomName() + " · " + race.minutes() + "분 · " + race.stageCount() + "스테이지", px + 20, py + 32);
        g.setFont(UiFonts.plain(13));
        g.setColor(UiStyle.TEXT_DIM);
        String hint = "[Tab] 떼면 닫힘";
        g.drawString(hint, px + pw - 20 - g.getFontMetrics().stringWidth(hint), py + 30);

        // 왼쪽: 방 안 사람 (총점 순)
        List<RaceView.Standing> rows = race.standings(me);
        int n = race.stageCount();
        int col = px + 20, y = py + 66;
        int leftW = pw * 3 / 5 - 30;
        g.setFont(UiFonts.bold(13));
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString("이름 (" + race.playerCount() + "/" + race.maxPlayers() + ")", col + 24, y);
        int colW = 44, c0 = col + leftW - 56 - n * colW;
        for (int i = 0; i < n; i++) rightText(g, "S" + (i + 1), c0 + (i + 1) * colW, y);
        rightText(g, "총점", col + leftW, y);
        y += 26;
        int i = 1;
        for (RaceView.Standing r : rows) {
            if (y > py + ph - 14) break;
            g.setFont(r.me() ? UiFonts.bold(15) : UiFonts.plain(15));
            g.setColor(UiStyle.TEXT_DIM);
            g.drawString(i + ".", col, y);
            g.setColor(r.me() ? UiStyle.GOLD : colorOf(r.playerId()));
            g.drawString(clip(g, r.nickname(), c0 - col - 40), col + 24, y);
            g.setColor(UiStyle.TEXT);
            for (int k = 0; k < n; k++) {
                int v = stageOf(r, k);
                boolean live = race.phase() == RacePhase.PLAY && k == race.stage();
                rightText(g, live ? "+" + r.current() : v < 0 ? "-" : String.valueOf(v), c0 + (k + 1) * colW, y);
            }
            rightText(g, String.valueOf(r.live()), col + leftW, y);
            y += 24;
            i++;
        }

        // 오른쪽: 역대 최고 총점
        int col2 = px + pw * 3 / 5 + 10;
        y = py + 66;
        g.setFont(UiFonts.bold(13));
        g.setColor(UiStyle.TEXT_DIM);
        g.drawString("역대 최고 총점 (" + race.minutes() + "분)", col2, y);
        y += 26;
        List<Protocol.RaceRecord> recs = race.records();
        if (recs.isEmpty()) {
            g.setFont(UiFonts.plain(15));
            g.drawString("아직 기록이 없어요", col2, y);
        }
        int k = 1;
        for (Protocol.RaceRecord r : recs) {
            if (y > py + ph - 14) break;
            boolean mine = r.nickname().equals(myNickname);
            g.setFont(mine ? UiFonts.bold(15) : UiFonts.plain(15));
            g.setColor(k == 1 ? UiStyle.GOLD : UiStyle.TEXT_DIM);
            g.drawString(k + ".", col2, y);
            g.setColor(mine ? UiStyle.GOLD : UiStyle.TEXT);
            g.drawString(clip(g, r.nickname(), 130), col2 + 28, y);
            rightText(g, Protocol.formatPoints(r.points()), px + pw - 20, y);
            y += 24;
            k++;
        }
        g.dispose();
    }

    // ---------------- 도구 ----------------

    private static void panel(Graphics2D g, int x, int y, int w, int h) {
        g.setColor(new Color(12, 9, 16, 236));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 16, 16));
        g.setColor(UiStyle.alpha(UiStyle.GOLD, 0.45));
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new RoundRectangle2D.Double(x, y, w, h, 16, 16));
    }

    private static void pill(Graphics2D g, int w, int y, String s, Color c, int size) {
        g.setFont(UiFonts.bold(size));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(s);
        int bx = (w - tw) / 2 - 14;
        g.setColor(new Color(16, 12, 20, 200));
        g.fill(new RoundRectangle2D.Double(bx, y, tw + 28, fm.getHeight() + 10, 12, 12));
        g.setColor(c);
        g.drawString(s, bx + 14, y + 5 + fm.getAscent());
    }

    private static void rightText(Graphics2D g, String s, int right, int y) {
        g.drawString(s, right - g.getFontMetrics().stringWidth(s), y);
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
