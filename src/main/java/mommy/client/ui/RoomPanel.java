package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JPanel;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;

/**
 * 대기실 화면 (Grok 초안 room_mock_2 배치).
 * 배경: 찢어진 커튼 무대와 가운데 인형(bg/room.jpg). 좌우 스포트라이트 자리에 엄마·아빠 역할 카드.
 *  - 역할 카드 = 역할 버튼: 누르면 그 역할을 고른다. 상대가 고른 역할은 못 누르고 상대 이름·준비 상태가 보인다.
 *    카드에는 등반 화면과 같은 캐릭터 얼굴, 역할 띠, 닉네임, 준비 상태(준비 완료/대기 중/비어 있음)
 *  - 왼쪽 위 방 이름 판, 오른쪽 위 조작 안내
 *  - 아래: [준비] 토글 (역할을 골라야 누를 수 있음), 안내 줄, [나가기]
 * ROOM_STATE 가 올 때마다 update() 로 전체를 다시 채운다.
 *
 * 담당: 연출·UI팀
 */
public class RoomPanel extends JPanel {

    private static final String[][] GUIDE = {
            {"마우스", "망치로 짚고 몸 끌어올리기"}, {"[1] [2]", "\"여기!\"  \"기다려!\""},
            {"[E]", "위에 있을 때 손 내밀기"}, {"[Enter]", "채팅"},
            {"[F]", "내민 손 잡기"}, {"[M]", "소리 끄기/켜기"},
            {"등불", "길잡이·체크포인트"}, {"", ""}};

    private final UserActions actions;
    private final RoleCard momButton = new RoleCard(Role.MOM);
    private final RoleCard dadButton = new RoleCard(Role.DAD);
    private final DarkButton readyButton = new DarkButton("준비", 22);
    private final DarkButton leaveButton = new DarkButton("나가기", 20);
    private final ScreenArt.Cover background = new ScreenArt.Cover("room", 0.5, 0.40f);
    private String roomTitle = " ";
    private String roomSub = " ";
    private String hint = " ";
    private boolean myReady;

    /** doLayout 이 정한 자리 */
    private int plaqueW, plaqueH, guideX, guideW, guideH, hintX, hintY, hintW, hintH;

    public RoomPanel(UserActions actions) {
        super(null);
        this.actions = actions;
        setOpaque(true);
        setBackground(UiStyle.BG);

        readyButton.setBaseFill(new Color(0xc9b48c));
        readyButton.setForeground(new Color(0x2a1f18));
        readyButton.setAccent(UiStyle.OK);
        readyButton.setIcon(ScreenArt.icon(ScreenArt.Glyph.CHECK, 24, new Color(0x2a1f18)));
        leaveButton.setBaseFill(new Color(0x6e1f25));
        leaveButton.setForeground(ScreenArt.BONE);
        leaveButton.setIcon(ScreenArt.icon(ScreenArt.Glyph.DOOR, 24, ScreenArt.BONE));

        add(momButton);
        add(dadButton);
        add(readyButton);
        add(leaveButton);

        momButton.addActionListener(e -> actions.selectRole(Role.MOM));
        dadButton.addActionListener(e -> actions.selectRole(Role.DAD));
        readyButton.addActionListener(e -> actions.setReady(!myReady));
        leaveButton.addActionListener(e -> actions.leaveRoom());
    }

    /** ROOM_STATE 로 화면 전체 갱신 */
    public void update(RoomState room, int myId) {
        roomTitle = "대기실 : " + room.name();
        roomSub = "방 #" + room.roomId() + "  ·  " + room.players().size() + "/" + GameConfig.MAX_PLAYERS + " 명";
        RoomState.Player me = room.find(myId);
        Role myRole = me != null ? me.role() : null;
        myReady = me != null && me.ready();

        momButton.update(room, myId, myRole);
        dadButton.update(room, myId, myRole);

        readyButton.setEnabled(myRole != null);
        readyButton.setHighlighted(myReady);
        readyButton.setText(myReady ? "준비 취소" : "준비");

        if (myRole == null) hint = "먼저 카드를 눌러 역할을 고르세요.";
        else if (room.players().size() < GameConfig.MAX_PLAYERS) hint = "함께할 사람을 기다리는 중…";
        else if (!myReady) hint = "준비를 누르세요. 두 사람 모두 준비하면 시작합니다.";
        else hint = "상대가 준비하기를 기다리는 중…";
        repaint();
    }

    /** 초안 비율대로 자리 잡기: 카드는 무대 바닥의 두 스포트라이트 위 */
    @Override
    public void doLayout() {
        int w = getWidth(), h = getHeight();
        int m = (int) Math.max(12, w * 0.014);
        plaqueW = (int) Math.max(330, w * 0.31);
        plaqueH = 78;
        guideW = Math.min(440, Math.max(390, (int) (w * 0.36)));
        guideX = w - m - guideW;
        guideH = 112;

        int bottomH = 62;
        int bottomY = h - m - bottomH;
        int top = Math.max((int) (h * 0.19), m + Math.max(plaqueH, guideH) + 14);
        int cardH = Math.min((int) (h * 0.62), bottomY - 18 - top);
        int cardW = Math.min((int) (w * 0.245), (int) (cardH * 0.74));
        int cx1 = (int) (w * 0.278), cx2 = (int) (w * 0.732);
        momButton.setBounds(cx1 - cardW / 2, top, cardW, cardH);
        dadButton.setBounds(cx2 - cardW / 2, top, cardW, cardH);

        int sideW = (int) Math.max(170, w * 0.18);
        readyButton.setBounds(m + 6, bottomY, sideW, bottomH);
        leaveButton.setBounds(w - m - 6 - sideW, bottomY, sideW, bottomH);
        hintX = m + 6 + sideW + 20;
        hintW = w - 2 * hintX;
        hintY = bottomY + 4;
        hintH = bottomH - 8;
    }

    /** 배경 + 방 이름 판 + 조작 안내 + 아래 안내 줄 (카드·버튼은 그 위에 그려진다) */
    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        background.paint(g, w, h);
        int m = (int) Math.max(12, w * 0.014);

        // 왼쪽 위: 방 이름 판
        ScreenArt.panel(g, m, m, plaqueW, plaqueH, 10);
        Font tf = UiFonts.bold(22);
        g.setFont(tf);
        String title = ScreenArt.ellipsize(roomTitle, g.getFontMetrics(), plaqueW - 40);
        ScreenArt.text(g, title, m + 20, m + 36, tf, ScreenArt.BONE);
        ScreenArt.text(g, roomSub, m + 22, m + 62, UiFonts.plain(14), ScreenArt.BONE_DIM);

        // 오른쪽 위: 조작 안내 (두 줄씩)
        ScreenArt.panel(g, guideX, m, guideW, guideH, 10, new Color(16, 12, 10, 190));
        Font kf = UiFonts.bold(13), vf = UiFonts.plain(13);
        int colW = (guideW - 28) / 2;
        for (int i = 0; i < GUIDE.length; i++) {
            if (GUIDE[i][0].isEmpty()) continue;
            int x = guideX + 14 + (i % 2) * colW, y = m + 24 + (i / 2) * 19;
            ScreenArt.text(g, GUIDE[i][0], x, y, kf, UiStyle.GOLD);
            g.setFont(vf);
            ScreenArt.text(g, ScreenArt.ellipsize(GUIDE[i][1], g.getFontMetrics(), colW - 58), x + 52, y, vf, ScreenArt.BONE);
        }
        Font wf = UiFonts.plain(12);
        g.setFont(wf);
        ScreenArt.text(g, ScreenArt.ellipsize("너무 오래 머뭇거리면… 인형이 찾아온다.", g.getFontMetrics(), colW - 4),
                guideX + 14 + colW, m + 24 + 3 * 19, wf, new Color(0xd0606a));

        // 아래 가운데: 안내 줄 (초안의 채팅 입력 자리)
        RoundRectangle2D bar = new RoundRectangle2D.Double(hintX, hintY, hintW, hintH, 12, 12);
        g.setColor(new Color(10, 8, 7, 215));
        g.fill(bar);
        g.setColor(ScreenArt.FRAME);
        g.setStroke(new BasicStroke(1.4f));
        g.draw(bar);
        g.translate(hintX + 18, hintY + (hintH - 26) / 2.0);
        ScreenArt.drawGlyph(g, ScreenArt.Glyph.CHAT, 26, ScreenArt.BONE_DIM);
        g.translate(-(hintX + 18), -(hintY + (hintH - 26) / 2.0));
        Font hf = UiFonts.plain(16);
        g.setFont(hf);
        FontMetrics fm = g.getFontMetrics();
        ScreenArt.text(g, ScreenArt.ellipsize(hint, fm, hintW - 80), hintX + 58, hintY + (hintH - fm.getHeight()) / 2.0 + fm.getAscent(),
                hf, ScreenArt.BONE);
        g.dispose();
    }

    /**
     * 역할 카드 (= 역할 버튼). 스포트라이트 위에 서 있는 어두운 액자:
     * 둥근 초상(캐릭터) → 역할 띠(하트/렌치) → 닉네임 → 준비 상태 알약.
     */
    static class RoleCard extends JButton {
        private final Role role;
        private String player;   // 이 역할을 고른 사람 (없으면 null)
        private boolean ready;
        private boolean mine;
        private boolean taken;    // 상대가 골라서 못 누름

        RoleCard(Role role) {
            super(role.label());
            this.role = role;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        }

        void update(RoomState room, int myId, Role myRole) {
            RoomState.Player owner = null;
            for (RoomState.Player p : room.players()) if (p.role() == role) owner = p;
            player = owner != null ? owner.nickname() : null;
            ready = owner != null && owner.ready();
            mine = myRole == role;
            taken = room.isRoleTakenByOther(role, myId);
            setEnabled(!taken);
            setCursor(java.awt.Cursor.getPredefinedCursor(taken || mine ? java.awt.Cursor.DEFAULT_CURSOR : java.awt.Cursor.HAND_CURSOR));
            repaint();
        }

        boolean isMine() {
            return mine;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            UiStyle.smooth(g);
            int w = getWidth(), h = getHeight();
            Color rc = UiStyle.roleColor(role);
            boolean hover = getModel().isRollover() && isEnabled() && !mine;

            // 내 카드: 역할 색 빛 번짐
            if (mine || hover) {
                for (int i = 4; i >= 1; i--) {
                    g.setColor(UiStyle.alpha(rc, mine ? 0.10 : 0.06));
                    g.setStroke(new BasicStroke(i * 5f));
                    g.draw(new RoundRectangle2D.Double(4, 4, w - 8, h - 8, 14, 14));
                }
            }
            Color frame = mine ? UiStyle.mix(rc, Color.WHITE, 0.15) : hover ? UiStyle.mix(ScreenArt.FRAME, rc, 0.5) : ScreenArt.FRAME;
            ScreenArt.panel(g, 4, 4, w - 8, h - 8, 12, new Color(18, 13, 11, 228));
            g.setColor(frame);
            g.setStroke(new BasicStroke(mine ? 2.6f : 2f));
            g.draw(new RoundRectangle2D.Double(4, 4, w - 8, h - 8, 12, 12));
            // 모서리 장식
            g.setStroke(new BasicStroke(1.4f));
            g.setColor(UiStyle.alpha(frame, 0.8));
            int k = 16;
            int[][] corners = {{12, 12, 1, 1}, {w - 12, 12, -1, 1}, {12, h - 12, 1, -1}, {w - 12, h - 12, -1, -1}};
            for (int[] c : corners) {
                Path2D p = new Path2D.Double();
                p.moveTo(c[0], c[1] + c[3] * k);
                p.quadTo(c[0], c[1], c[0] + c[2] * k, c[1]);
                g.draw(p);
            }

            // 초상: 역할 색 원 + 캐릭터
            double d = Math.min(w - 56, h * 0.47);
            double cx = w / 2.0, cy = 22 + d / 2;
            Ellipse2D circle = new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy - d * 0.12), (float) (d * 0.62),
                    new float[]{0f, 0.7f, 1f},
                    new Color[]{UiStyle.mix(rc, new Color(0xe6d3b0), 0.35), UiStyle.mix(rc, new Color(0x1a1210), 0.55), new Color(0x120d0b)}));
            g.fill(circle);
            Shape oldClip = g.getClip();
            g.clip(circle);
            Graphics2D gc = (Graphics2D) g.create();
            if (player == null && !mine) gc.setComposite(AlphaComposite.SrcOver.derive(0.45f));
            AffineTransform t = new AffineTransform();
            double sc = d * 0.78; // 머리·어깨가 원 가운데 오도록 크게
            t.translate(cx - sc * 0.03, cy - d * 0.10 + sc * 0.81);
            t.scale(sc, -sc);
            gc.transform(t);
            CharacterPainter.paint(gc, new PlayerState(0, 0.5, 0, 0.75, 1.05, 0, 0), role, 1f); // 역할 버튼 아이콘과 같은 자세
            gc.dispose();
            // 아래쪽 그늘
            g.setPaint(new GradientPaint(0, (float) (cy + d * 0.1), new Color(0, 0, 0, 0), 0, (float) (cy + d / 2), new Color(0, 0, 0, 170)));
            g.fill(circle);
            g.setClip(oldClip);
            g.setStroke(new BasicStroke(2.4f));
            g.setColor(UiStyle.mix(frame, new Color(0x2a1e18), 0.3));
            g.draw(circle);

            // 역할 띠 (리본)
            double ry = cy + d / 2 + 12, rh = 38, rw = Math.min(w - 40, 190);
            double rx = cx - rw / 2;
            Path2D ribbon = new Path2D.Double();
            ribbon.moveTo(rx - 12, ry);
            ribbon.lineTo(rx + rw + 12, ry);
            ribbon.lineTo(rx + rw, ry + rh / 2);
            ribbon.lineTo(rx + rw + 12, ry + rh);
            ribbon.lineTo(rx - 12, ry + rh);
            ribbon.lineTo(rx, ry + rh / 2);
            ribbon.closePath();
            g.setColor(UiStyle.mix(rc, new Color(0x2a1a16), role == Role.MOM ? 0.42 : 0.55));
            g.fill(ribbon);
            g.setColor(UiStyle.mix(rc, ScreenArt.BONE, 0.35));
            g.setStroke(new BasicStroke(1.3f));
            g.draw(ribbon);
            Font lf = UiFonts.bold(21);
            g.setFont(lf);
            FontMetrics fm = g.getFontMetrics();
            String label = role.label();
            int lw = fm.stringWidth(label);
            double gx = cx - (lw + 28) / 2.0;
            g.translate(gx, ry + (rh - 20) / 2);
            ScreenArt.drawGlyph(g, role == Role.MOM ? ScreenArt.Glyph.HEART : ScreenArt.Glyph.WRENCH, 20, ScreenArt.BONE);
            g.translate(-gx, -(ry + (rh - 20) / 2));
            ScreenArt.text(g, label, gx + 28, ry + (rh - fm.getHeight()) / 2 + fm.getAscent(), lf, ScreenArt.BONE);

            // 닉네임
            double ny = ry + rh + 14;
            Font nf = UiFonts.bold(21);
            g.setFont(nf);
            fm = g.getFontMetrics();
            String name = player != null ? player + (mine ? " (나)" : "") : "비어 있음";
            name = ScreenArt.ellipsize(name, fm, w - 30);
            ScreenArt.text(g, name, cx - fm.stringWidth(name) / 2.0, ny + fm.getAscent(), nf,
                    player != null ? ScreenArt.BONE : new Color(0x857a6a));

            // 준비 상태 알약
            double py = ny + fm.getHeight() + 10, ph = 34, pw = Math.min(w - 50, 170);
            if (py + ph > h - 14) py = h - 14 - ph;
            String state;
            Color base;
            ScreenArt.Glyph glyph;
            if (player == null) {
                state = isEnabled() ? "눌러서 고르기" : "비어 있음";
                base = new Color(0x5a4c3e);
                glyph = ScreenArt.Glyph.PLUS;
            } else if (ready) {
                state = "준비 완료";
                base = ScreenArt.READY_GREEN;
                glyph = ScreenArt.Glyph.CHECK;
            } else {
                state = "대기 중";
                base = new Color(0x5d5852);
                glyph = ScreenArt.Glyph.CLOCK;
            }
            double px = cx - pw / 2;
            RoundRectangle2D pill = new RoundRectangle2D.Double(px, py, pw, ph, 8, 8);
            g.setColor(UiStyle.mix(new Color(0x14100e), base, ready ? 0.75 : 0.55));
            g.fill(pill);
            g.setColor(UiStyle.mix(base, ScreenArt.BONE, 0.35));
            g.draw(pill);
            Font sf = UiFonts.bold(16);
            g.setFont(sf);
            fm = g.getFontMetrics();
            int sw = fm.stringWidth(state);
            double sx = cx - (sw + 24) / 2.0;
            g.translate(sx, py + (ph - 16) / 2);
            ScreenArt.drawGlyph(g, glyph, 16, ScreenArt.BONE);
            g.translate(-sx, -(py + (ph - 16) / 2));
            g.setColor(ScreenArt.BONE);
            g.drawString(state, (float) (sx + 24), (float) (py + (ph - fm.getHeight()) / 2 + fm.getAscent()));
            g.dispose();
        }
    }

    /** 역할 버튼의 그림: 등반 화면과 같은 캐릭터를 작게 그린다 */
    static class RoleIcon implements Icon {
        private final Role role;

        RoleIcon(Role role) {
            this.role = role;
        }

        @Override
        public void paintIcon(Component c, Graphics g0, int x, int y) {
            Graphics2D g = (Graphics2D) g0.create();
            UiStyle.smooth(g);
            if (!c.isEnabled()) g.setComposite(AlphaComposite.SrcOver.derive(0.35f));
            AffineTransform t = new AffineTransform();
            t.translate(x + 26, y + 74);
            t.scale(34, -34);
            g.transform(t);
            CharacterPainter.paint(g, new PlayerState(0, 0.5, 0, 0.75, 1.05, 0, 0), role, 1f);
            g.dispose();
        }

        @Override
        public int getIconWidth() {
            return 70;
        }

        @Override
        public int getIconHeight() {
            return 84;
        }
    }
}
