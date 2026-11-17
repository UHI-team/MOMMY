package mommy.client.ui;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JPanel;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;

/**
 * 대기실 화면 (화면초안 ①의 아래쪽).
 *  - [엄마] [아빠] 역할 버튼: 상대가 고른 역할은 비활성화, 내가 고른 역할은 강조
 *  - 플레이어 목록: 번호·닉네임·역할·준비 여부
 *  - [준비] 토글 (역할을 골라야 누를 수 있음), [나가기]
 * ROOM_STATE 가 올 때마다 update() 로 전체를 다시 채운다.
 *
 * 담당: 연출·UI팀
 */
public class RoomPanel extends JPanel {

    private final UserActions actions;
    private final JLabel roomTitle = UiStyle.title(" ", 28);
    private final DarkButton momButton = new DarkButton("엄마", 24);
    private final DarkButton dadButton = new DarkButton("아빠", 24);
    private final JPanel playerList = new JPanel();
    private final DarkButton readyButton = new DarkButton("준비", 20);
    private final DarkButton leaveButton = new DarkButton("나가기", 15);
    private final JLabel hint = UiStyle.hint(" ");
    private boolean myReady;

    public RoomPanel(UserActions actions) {
        super(new BorderLayout(0, 18));
        this.actions = actions;
        setBackground(UiStyle.BG);
        setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        // 위: 제목
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        top.setOpaque(false);
        top.add(UiStyle.title("대기실", 30));
        top.add(Box.createHorizontalStrut(18));
        roomTitle.setForeground(UiStyle.TEXT_DIM);
        roomTitle.setFont(UiFonts.plain(20));
        top.add(roomTitle);
        add(top, BorderLayout.NORTH);

        // 가운데: 역할 선택 + 플레이어 목록
        JPanel center = new JPanel();
        center.setOpaque(false);
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        JLabel roleTitle = UiStyle.title("역할 선택", 18);
        roleTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        center.add(roleTitle);
        center.add(Box.createVerticalStrut(10));
        JPanel roles = new JPanel(new GridLayout(1, 2, 18, 0));
        roles.setOpaque(false);
        momButton.setIcon(new RoleIcon(Role.MOM));
        dadButton.setIcon(new RoleIcon(Role.DAD));
        momButton.setAccent(UiStyle.MOM);
        dadButton.setAccent(UiStyle.DAD);
        roles.add(momButton);
        roles.add(dadButton);
        roles.setPreferredSize(new Dimension(560, 120));
        roles.setMaximumSize(new Dimension(640, 120));
        roles.setAlignmentX(Component.LEFT_ALIGNMENT);
        center.add(roles);
        center.add(Box.createVerticalStrut(24));
        JLabel listTitle = UiStyle.title("플레이어", 18);
        listTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        center.add(listTitle);
        center.add(Box.createVerticalStrut(8));
        playerList.setOpaque(false);
        playerList.setLayout(new BoxLayout(playerList, BoxLayout.Y_AXIS));
        playerList.setAlignmentX(Component.LEFT_ALIGNMENT);
        center.add(playerList);
        center.add(Box.createVerticalGlue());
        add(center, BorderLayout.CENTER);
        add(howToPlay(), BorderLayout.EAST);

        // 아래: 나가기 / 안내 / 준비
        JPanel bottom = new JPanel(new BorderLayout(16, 0));
        bottom.setOpaque(false);
        bottom.add(leaveButton, BorderLayout.WEST);
        hint.setHorizontalAlignment(JLabel.CENTER);
        bottom.add(hint, BorderLayout.CENTER);
        readyButton.setPreferredSize(new Dimension(180, 56));
        readyButton.setAccent(UiStyle.OK);
        bottom.add(readyButton, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        momButton.addActionListener(e -> actions.selectRole(Role.MOM));
        dadButton.addActionListener(e -> actions.selectRole(Role.DAD));
        readyButton.addActionListener(e -> actions.setReady(!myReady));
        leaveButton.addActionListener(e -> actions.leaveRoom());
    }

    /** ROOM_STATE 로 화면 전체 갱신 */
    public void update(RoomState room, int myId) {
        roomTitle.setText("#" + room.roomId() + "  " + room.name() + "   (" + room.players().size() + "/" + GameConfig.MAX_PLAYERS + ")");
        RoomState.Player me = room.find(myId);
        Role myRole = me != null ? me.role() : null;
        myReady = me != null && me.ready();

        updateRoleButton(momButton, Role.MOM, room, myId, myRole);
        updateRoleButton(dadButton, Role.DAD, room, myId, myRole);

        readyButton.setEnabled(myRole != null);
        readyButton.setHighlighted(myReady);
        readyButton.setText(myReady ? "준비 취소" : "준비");

        if (myRole == null) hint.setText("먼저 역할을 고르세요.");
        else if (room.players().size() < GameConfig.MAX_PLAYERS) hint.setText("함께할 사람을 기다리는 중…");
        else if (!myReady) hint.setText("준비를 누르세요. 두 사람 모두 준비하면 시작합니다.");
        else hint.setText("상대가 준비하기를 기다리는 중…");

        playerList.removeAll();
        for (RoomState.Player p : room.players()) playerList.add(playerRow(p, p.playerId() == myId));
        if (room.players().size() < GameConfig.MAX_PLAYERS) playerList.add(emptyRow());
        playerList.revalidate();
        playerList.repaint();
    }

    private void updateRoleButton(DarkButton b, Role role, RoomState room, int myId, Role myRole) {
        boolean mine = myRole == role;
        boolean taken = room.isRoleTakenByOther(role, myId);
        b.setHighlighted(mine);
        b.setEnabled(!taken);
        if (mine) {
            b.setSubText("(나)");
        } else if (taken) {
            RoomState.Player other = room.opponentOf(myId);
            b.setSubText("(" + (other != null ? other.nickname() : "상대") + ")");
        } else {
            b.setSubText("비어 있음");
        }
    }

    /** 플레이어 한 줄: 번호, 닉네임(나), 역할, 준비 */
    private JPanel playerRow(RoomState.Player p, boolean me) {
        JPanel row = new RowPanel();
        row.add(cell("#" + p.playerId(), 50, UiStyle.TEXT_DIM, false));
        row.add(cell(p.nickname() + (me ? "  (나)" : ""), 220, UiStyle.TEXT, true));
        row.add(cell(p.role() != null ? p.role().label() : "역할 없음", 110, UiStyle.roleColor(p.role()), true));
        row.add(cell(p.ready() ? "준비 완료" : "대기 중", 110, p.ready() ? UiStyle.OK : UiStyle.TEXT_DIM, p.ready()));
        return row;
    }

    private JPanel emptyRow() {
        JPanel row = new RowPanel();
        row.add(cell("", 50, UiStyle.TEXT_DIM, false));
        row.add(cell("상대를 기다리는 중…", 300, UiStyle.TEXT_DIM, false));
        return row;
    }

    /** 오른쪽 "이렇게 해요" 안내 상자 */
    private static JPanel howToPlay() {
        JPanel box = new JPanel() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                UiStyle.smooth(g);
                g.setColor(UiStyle.PANEL);
                g.fill(new RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, 16, 16));
                g.setColor(UiStyle.BORDER);
                g.draw(new RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, 16, 16));
                g.dispose();
            }
        };
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        box.setPreferredSize(new Dimension(330, 360));
        box.add(UiStyle.title("이렇게 해요", 17));
        box.add(Box.createVerticalStrut(12));
        String[][] lines = {
                {"마우스", "망치를 움직여 바위를 짚고"},
                {"", "항아리째 몸을 끌어올린다"},
                {"등불", "어둠 속 길잡이, 체크포인트"},
                {"[E]", "위에 있을 때 손 내밀기"},
                {"[F]", "내민 손 잡기 → 끌어올려짐"},
                {"[1] [2]", "\"여기!\"  \"기다려!\""},
                {"[Enter]", "채팅"},
                {"[M]", "소리 끄기/켜기"}};
        for (String[] l : lines) {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 3));
            row.setOpaque(false);
            JLabel k = UiStyle.label(l[0], 14);
            k.setFont(UiFonts.bold(14));
            k.setForeground(UiStyle.GOLD);
            k.setPreferredSize(new Dimension(70, 22));
            row.add(k);
            row.add(UiStyle.label(l[1], 14));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            box.add(row);
        }
        box.add(Box.createVerticalStrut(14));
        JLabel warn = UiStyle.label("너무 오래 머뭇거리면… 인형이 찾아온다.", 14);
        warn.setForeground(UiStyle.ACCENT_LIGHT);
        warn.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(warn);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(box, BorderLayout.NORTH);
        return wrap;
    }

    private static JLabel cell(String text, int width, Color color, boolean bold) {
        JLabel l = new JLabel(text);
        l.setFont(bold ? UiFonts.bold(16) : UiFonts.plain(16));
        l.setForeground(color);
        l.setPreferredSize(new Dimension(width, 26));
        return l;
    }

    /** 둥근 어두운 줄 */
    private static class RowPanel extends JPanel {
        RowPanel() {
            super(new FlowLayout(FlowLayout.LEFT, 12, 8));
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(640, 46));
            setPreferredSize(new Dimension(640, 46));
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            UiStyle.smooth(g);
            g.setColor(UiStyle.PANEL_LIGHT);
            g.fill(new RoundRectangle2D.Double(0, 2, getWidth() - 1, getHeight() - 5, 12, 12));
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
