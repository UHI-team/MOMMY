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
import java.awt.event.ActionEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.InputMethodListener;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.text.AttributedCharacterIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.PlayerState;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.StartPoint;

/**
 * 대기실 화면 (Grok 초안 room_mock_2 배치).
 * 배경: 찢어진 커튼 무대와 가운데 인형(bg/room.jpg). 좌우 스포트라이트 자리에 엄마·아빠 역할 카드.
 *  - 역할 카드 = 역할 버튼: 누르면 그 역할을 고른다. 상대가 고른 역할은 못 누르고 상대 이름·준비 상태가 보인다.
 *    카드 초상은 카드 전용으로 새로 그린 상반신 흉상(Bust). 빈 자리는 점선 테두리 + 어두운 실루엣 + 물음표.
 *    준비하면 초상 위에 초록 "준비 완료" 도장이 찍힌다.
 *  - 왼쪽 위 방 이름 판(방 번호·인원·비밀번호 상태), 오른쪽 위 조작 안내
 *  - 방 이름 판 아래: 방장(먼저 들어와 있는 사람)에게만 비밀번호 칸 + [걸기]/[바꾸기] + [풀기].
 *    비밀번호는 방 안 두 사람 모두 판에서 볼 수 있다(친구에게 알려 줄 수 있게).
 *  - 채팅 기록 바로 위: 시작 지점 줄. 방장은 [처음부터] [마지막 등반] [3D 탈출] 중 하나를 누르고,
 *    상대에게는 방장이 고른 값이 글자로 보인다.
 *  - 아래: [준비] 토글 (역할을 골라야 누를 수 있음), 가운데 채팅(위: 상태 안내 + 최근 대화, 아래: 입력칸), [나가기]
 * ROOM_STATE 가 올 때마다 update() 로 전체를 다시 채운다. 채팅은 addChat() 으로 한 줄씩 쌓인다.
 *
 * 담당: 연출·UI팀
 */
public class RoomPanel extends JPanel {

    private static final String[][] GUIDE = {
            {"마우스", "망치로 짚고 몸 끌어올리기"}, {"[1] [2]", "\"여기!\"  \"기다려!\""},
            {"[E]", "망치 길게 내밀기·거두기"}, {"[Enter]", "채팅"},
            {"[F]", "내민 망치 잡기·놓기"}, {"[M]", "소리 끄기/켜기"},
            {"등불", "길잡이·체크포인트"}, {"", ""}};

    /** 채팅 기록은 이만큼만 남긴다 (화면에는 들어가는 만큼만) */
    private static final int CHAT_KEEP = 40;

    private final UserActions actions;
    private final RoleCard momButton = new RoleCard(Role.MOM);
    private final RoleCard dadButton = new RoleCard(Role.DAD);
    private final DarkButton readyButton = new DarkButton("준비", 22);
    private final DarkButton leaveButton = new DarkButton("나가기", 20);
    private final ChatField chatField = new ChatField();
    private final JTextField pwField = new ScreenArt.LabeledField("", ScreenArt.Glyph.LOCK, "새 비밀번호", 0, true);
    private final DarkButton pwSetButton = new DarkButton("걸기", 16);
    private final DarkButton pwClearButton = new DarkButton("풀기", 16);
    /** 시작 지점 버튼 (StartPoint 순서). 방장에게만 보인다 */
    private final DarkButton[] startButtons = new DarkButton[StartPoint.values().length];
    private StartPoint startPoint = StartPoint.BEGIN;
    /** 지금 방 비밀번호 ("" = 없음)와 내가 방장인지 */
    private String password = "";
    private boolean iAmOwner;
    private final ScreenArt.Cover background = new ScreenArt.Cover("room", 0.5, 0.40f);
    private String roomTitle = " ";
    private String roomSub = " ";
    private String hint = " ";
    private boolean myReady;

    /** 채팅: 받은 줄, 닉네임 → 역할(색 구분용), 지금 방 번호(바뀌면 기록을 비움) */
    private final List<ChatLine> chat = new ArrayList<>();
    private final Map<String, Role> roleByNick = new HashMap<>();
    private int chatRoomId = -1;
    /** 한글 조합 중인지 (조합 중 Enter 는 글자 확정일 뿐 전송이 아니다) */
    private boolean composing;
    private String lastSent;
    private long lastSentAt;
    /** 오래된 줄이 흐려지도록 가끔 다시 그린다 */
    private final Timer fadeTimer = new Timer(2000, e -> {
        if (!chat.isEmpty()) repaint();
    });

    /** doLayout 이 정한 자리 */
    private int plaqueW, plaqueH, guideX, guideW, guideH, barX, barY, barW, barH, logY, logH;
    /** 시작 지점 줄 자리와 그 안의 "시작 지점" 글자 칸 너비 */
    private int startY, startH, startLabelW;

    record ChatLine(String nickname, String text, long at) {
    }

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
        add(chatField);
        pwSetButton.setBaseFill(new Color(0x3a2a24));
        pwSetButton.setForeground(ScreenArt.BONE);
        pwClearButton.setBaseFill(new Color(0x3a2a24));
        pwClearButton.setForeground(ScreenArt.BONE);
        pwField.setVisible(false);
        pwSetButton.setVisible(false);
        pwClearButton.setVisible(false);
        add(pwField);
        add(pwSetButton);
        add(pwClearButton);
        pwField.addActionListener(e -> submitPassword());
        pwSetButton.addActionListener(e -> submitPassword());
        pwClearButton.addActionListener(e -> actions.setRoomPassword(""));
        for (StartPoint sp : StartPoint.values()) {
            DarkButton b = new DarkButton(sp.label(), 15);
            b.setBaseFill(new Color(0x3a2a24));
            b.setForeground(ScreenArt.BONE);
            b.setAccent(UiStyle.GOLD);
            b.setVisible(false);
            b.addActionListener(e -> actions.setStartPoint(sp));
            startButtons[sp.ordinal()] = b;
            add(b);
        }

        momButton.addActionListener(e -> actions.selectRole(Role.MOM));
        dadButton.addActionListener(e -> actions.selectRole(Role.DAD));
        readyButton.addActionListener(e -> actions.setReady(!myReady));
        leaveButton.addActionListener(e -> actions.leaveRoom());

        // 채팅 입력: 조합이 끝난 뒤의 Enter 만 보낸다
        chatField.addInputMethodListener(new InputMethodListener() {
            @Override
            public void inputMethodTextChanged(InputMethodEvent e) {
                composing = composedLength(e) > e.getCommittedCharacterCount();
            }

            @Override
            public void caretPositionChanged(InputMethodEvent e) {
            }
        });
        chatField.addActionListener(e -> {
            if (composing) return;                       // 조합 중 Enter: 글자만 확정
            SwingUtilities.invokeLater(this::sendChatNow); // 남은 IME 확정 이벤트가 먼저 들어간 뒤 보낸다
        });
        chatField.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "leaveChat");
        chatField.getActionMap().put("leaveChat", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                RoomPanel.this.requestFocusInWindow();
            }
        });
        // 다른 곳에 포커스가 있을 때 Enter 를 누르면 채팅칸으로
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "focusChat");
        getActionMap().put("focusChat", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isShowing()) chatField.requestFocusInWindow();
            }
        });
        setFocusable(true);
    }

    private static int composedLength(InputMethodEvent e) {
        AttributedCharacterIterator it = e.getText();
        if (it == null) return 0;
        return it.getEndIndex() - it.getBeginIndex();
    }

    /** 입력칸 글자를 보낸다 (CHAT_MAX 까지 자름, 같은 Enter 가 두 번 들어오면 한 번만) */
    private void sendChatNow() {
        if (composing) return;
        String t = chatField.getText().strip();
        if (t.isEmpty()) return;
        if (t.length() > GameConfig.CHAT_MAX) t = t.substring(0, GameConfig.CHAT_MAX);
        long now = System.currentTimeMillis();
        chatField.setText("");
        if (t.equals(lastSent) && now - lastSentAt < 250) return;
        lastSent = t;
        lastSentAt = now;
        actions.sendChat(t);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        fadeTimer.start();
    }

    @Override
    public void removeNotify() {
        fadeTimer.stop();
        super.removeNotify();
    }

    /** ROOM_STATE 로 화면 전체 갱신 */
    public void update(RoomState room, int myId) {
        if (room.roomId() != chatRoomId) {           // 새 방: 채팅 기록 비움
            clearChat();
            chatRoomId = room.roomId();
        }
        roomTitle = "대기실 : " + room.name();
        roomSub = "방 #" + room.roomId() + "  ·  " + room.players().size() + "/" + GameConfig.MAX_PLAYERS + " 명";
        RoomState.Player me = room.find(myId);
        Role myRole = me != null ? me.role() : null;
        myReady = me != null && me.ready();
        for (RoomState.Player p : room.players()) {
            if (p.role() != null) roleByNick.put(p.nickname(), p.role());
            else roleByNick.remove(p.nickname());
        }

        momButton.update(room, myId, myRole);
        dadButton.update(room, myId, myRole);

        // 비밀번호: 방장만 걸고 바꾸고 풀 수 있다
        password = room.password();
        iAmOwner = room.isOwner(myId);
        boolean showClear = iAmOwner && room.locked();
        pwSetButton.setText(room.locked() ? "바꾸기" : "걸기");
        if (pwField.isVisible() != iAmOwner || pwClearButton.isVisible() != showClear) {
            pwField.setVisible(iAmOwner);
            pwSetButton.setVisible(iAmOwner);
            pwClearButton.setVisible(showClear);
            doLayout();
        }

        // 시작 지점: 방장은 버튼으로 고르고, 상대는 줄에 적힌 글자로 본다
        startPoint = room.startPoint();
        boolean relayout = false;
        for (StartPoint sp : StartPoint.values()) {
            DarkButton b = startButtons[sp.ordinal()];
            b.setHighlighted(sp == startPoint);
            if (b.isVisible() != iAmOwner) {
                b.setVisible(iAmOwner);
                relayout = true;
            }
        }
        if (relayout) doLayout();

        readyButton.setEnabled(myRole != null);
        readyButton.setHighlighted(myReady);
        readyButton.setText(myReady ? "준비 취소" : "준비");

        if (myRole == null) hint = "먼저 카드를 눌러 역할을 고르세요.";
        else if (room.players().size() < GameConfig.MAX_PLAYERS) hint = "함께할 사람을 기다리는 중…";
        else if (!myReady) hint = startPoint == StartPoint.BEGIN ? "준비를 누르세요. 두 사람 모두 준비하면 시작합니다."
                : "준비를 누르세요. 두 사람 모두 준비하면 [" + startPoint.label() + "]부터 시작합니다.";
        else hint = "상대가 준비하기를 기다리는 중…";
        repaint();
    }

    /** 방을 나갔을 때: 채팅 기록과 입력칸을 비운다 (다시 들어오면 새로 시작) */
    public void leftRoom() {
        clearChat();
        chatRoomId = -1;
        chatField.setText("");
        pwField.setText("");
    }

    /** [걸기]/[바꾸기] 또는 비밀번호 칸에서 Enter */
    private void submitPassword() {
        String pw = pwField.getText().trim();
        if (pw.isEmpty()) {
            pwField.requestFocusInWindow();
            return;
        }
        if (pw.length() > GameConfig.ROOM_PASSWORD_MAX) pw = pw.substring(0, GameConfig.ROOM_PASSWORD_MAX);
        actions.setRoomPassword(pw);
        pwField.setText("");
    }

    /** 테스트용 */
    JTextField passwordField() {
        return pwField;
    }

    /** 테스트용 */
    DarkButton passwordSetButton() {
        return pwSetButton;
    }

    /** 테스트용 */
    DarkButton passwordClearButton() {
        return pwClearButton;
    }

    /** 테스트용 */
    DarkButton startButton(StartPoint sp) {
        return startButtons[sp.ordinal()];
    }

    /** 채팅 한 줄 추가 (서버가 돌려준 것: 내가 보낸 것도 여기로 온다) */
    public void addChat(String nickname, String text) {
        addChat(nickname, text, System.currentTimeMillis());
    }

    void addChat(String nickname, String text, long at) {
        if (text == null || text.isBlank()) return;
        chat.add(new ChatLine(nickname == null ? "?" : nickname, text.strip(), at));
        while (chat.size() > CHAT_KEEP) chat.remove(0);
        repaint();
    }

    public void clearChat() {
        chat.clear();
        repaint();
    }

    /** 테스트용: 쌓인 채팅 "닉네임: 내용" */
    List<String> chatLines() {
        List<String> out = new ArrayList<>();
        for (ChatLine c : chat) out.add(c.nickname() + ": " + c.text());
        return out;
    }

    /** 테스트용 */
    JTextField chatField() {
        return chatField;
    }

    /** 초안 비율대로 자리 잡기: 카드는 무대 바닥의 두 스포트라이트 위, 그 아래 채팅 */
    @Override
    public void doLayout() {
        int w = getWidth(), h = getHeight();
        int m = (int) Math.max(12, w * 0.014);
        plaqueW = (int) Math.max(330, w * 0.31);
        plaqueH = 78;
        guideW = Math.min(440, Math.max(390, (int) (w * 0.36)));
        guideX = w - m - guideW;
        guideH = 112;

        int bottomH = h >= 700 ? 62 : 54;
        int bottomY = h - m - bottomH;
        int sideW = (int) Math.max(170, w * 0.18);
        readyButton.setBounds(m + 6, bottomY, sideW, bottomH);
        leaveButton.setBounds(w - m - 6 - sideW, bottomY, sideW, bottomH);
        barX = m + 6 + sideW + 20;
        barW = w - 2 * barX;
        barY = bottomY + 4;
        barH = bottomH - 8;
        chatField.setBounds(barX, barY, barW, barH);

        // 방 이름 판 바로 아래: 방장용 비밀번호 칸과 버튼
        int pwY = m + plaqueH + 8, pwH = 36, btnW = 76, gap = 8;
        int fieldW = plaqueW - (btnW + gap) * (pwClearButton.isVisible() ? 2 : 1);
        pwField.setBounds(m, pwY, fieldW, pwH);
        pwSetButton.setBounds(m + fieldW + gap, pwY, btnW, pwH);
        pwClearButton.setBounds(m + fieldW + gap + btnW + gap, pwY, btnW, pwH);

        int rows = h >= 700 ? 4 : 3;
        logH = 34 + rows * 20 + 8;
        logY = bottomY - 6 - logH;

        // 채팅 기록 바로 위: 시작 지점 줄 (글자 칸 + 버튼 셋)
        startH = 38;
        startY = logY - 6 - startH;
        startLabelW = 104;
        int sbGap = 8;
        int sbW = Math.min(150, (barW - startLabelW - sbGap * 3) / 3);
        int sbX = barX + startLabelW;
        for (DarkButton b : startButtons) {
            b.setBounds(sbX, startY + 3, sbW, startH - 6);
            sbX += sbW + sbGap;
        }

        int top = Math.max((int) (h * 0.19), m + Math.max(plaqueH, guideH) + 14);
        int cardH = Math.min((int) (h * 0.62), startY - 12 - top);
        int cardW = Math.min((int) (w * 0.245), (int) (cardH * 0.74));
        int cx1 = (int) (w * 0.278), cx2 = (int) (w * 0.732);
        momButton.setBounds(cx1 - cardW / 2, top, cardW, cardH);
        dadButton.setBounds(cx2 - cardW / 2, top, cardW, cardH);
    }

    /** 배경 + 방 이름 판 + 조작 안내 + 채팅 기록 (카드·버튼·입력칸은 그 위에 그려진다) */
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
        Font sf = UiFonts.plain(14);
        ScreenArt.text(g, roomSub, m + 22, m + 62, sf, ScreenArt.BONE_DIM);
        // 같은 줄 오른쪽: 비밀번호 상태 (방 안 사람에게만 보이는 화면이라 비밀번호를 그대로 보여 준다)
        g.setFont(sf);
        FontMetrics sfm = g.getFontMetrics();
        int lx = m + 22 + sfm.stringWidth(roomSub) + 16;
        boolean locked = !password.isEmpty();
        g.translate(lx, m + 49);
        ScreenArt.drawGlyph(g, locked ? ScreenArt.Glyph.LOCK : ScreenArt.Glyph.UNLOCK, 15, locked ? UiStyle.GOLD : ScreenArt.BONE_DIM);
        g.translate(-lx, -(m + 49));
        String lockText = locked ? "비밀번호 " + password : "비밀번호 없음";
        Font lf = locked ? UiFonts.bold(14) : sf;
        g.setFont(lf);
        lockText = ScreenArt.ellipsize(lockText, g.getFontMetrics(), m + plaqueW - 14 - (lx + 20));
        ScreenArt.text(g, lockText, lx + 20, m + 62, lf, locked ? UiStyle.GOLD : ScreenArt.BONE_DIM);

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

        paintStartRow(g);
        paintChatLog(g);
        g.dispose();
    }

    /** 시작 지점 줄: 왼쪽에 "시작 지점", 방장이 아니면 그 옆에 방장이 고른 값 (방장은 버튼이 그 위에 그려짐) */
    private void paintStartRow(Graphics2D g) {
        boolean owner = startButtons[0].isVisible();
        int w = owner ? startButtons[startButtons.length - 1].getX() + startButtons[0].getWidth() + 8 - barX : barW;
        RoundRectangle2D box = new RoundRectangle2D.Double(barX, startY, w, startH, 12, 12);
        g.setColor(new Color(10, 8, 7, 170));
        g.fill(box);
        g.setColor(UiStyle.alpha(ScreenArt.FRAME, 0.55));
        g.setStroke(new BasicStroke(1f));
        g.draw(box);
        Font lf = UiFonts.bold(15);
        g.setFont(lf);
        FontMetrics fm = g.getFontMetrics();
        double base = startY + (startH - fm.getHeight()) / 2.0 + fm.getAscent();
        ScreenArt.text(g, "시작 지점", barX + 16, base, lf, UiStyle.GOLD);
        if (!owner) {
            String v = startPoint.label() + (startPoint == StartPoint.BEGIN ? "" : "부터") + "  ·  방장이 고릅니다";
            Font vf = UiFonts.plain(15);
            g.setFont(vf);
            v = ScreenArt.ellipsize(v, g.getFontMetrics(), barW - startLabelW - 16);
            ScreenArt.text(g, v, barX + startLabelW, base, vf, ScreenArt.BONE);
        }
    }

    /** 입력칸 위: 상태 안내 한 줄 + 최근 대화 (아래가 최신, 오래되거나 위로 올라갈수록 흐려짐) */
    private void paintChatLog(Graphics2D g) {
        RoundRectangle2D box = new RoundRectangle2D.Double(barX, logY, barW, logH, 12, 12);
        g.setPaint(new GradientPaint(0, logY, new Color(10, 8, 7, 120), 0, logY + logH, new Color(10, 8, 7, 200)));
        g.fill(box);
        g.setColor(UiStyle.alpha(ScreenArt.FRAME, 0.55));
        g.setStroke(new BasicStroke(1f));
        g.draw(box);

        // 상태 안내 (예전 아래 줄 문구)
        Font hf = UiFonts.bold(14);
        g.setFont(hf);
        FontMetrics hm = g.getFontMetrics();
        double dotX = barX + 18, midY = logY + 15;
        g.setColor(UiStyle.GOLD);
        g.fill(new Ellipse2D.Double(dotX - 3.5, midY - 3.5, 7, 7));
        g.setColor(UiStyle.alpha(UiStyle.GOLD, 0.3));
        g.fill(new Ellipse2D.Double(dotX - 7, midY - 7, 14, 14));
        ScreenArt.text(g, ScreenArt.ellipsize(hint, hm, barW - 50), dotX + 14, midY - hm.getHeight() / 2.0 + hm.getAscent(),
                hf, UiStyle.mix(UiStyle.GOLD, ScreenArt.BONE, 0.35));
        g.setColor(UiStyle.alpha(ScreenArt.FRAME, 0.45));
        g.draw(new Line2D.Double(barX + 12, logY + 30, barX + barW - 12, logY + 30));

        double top = logY + 34, bottom = logY + logH - 6;
        Font nf = UiFonts.bold(15), cf = UiFonts.plain(15);
        g.setFont(cf);
        FontMetrics cm = g.getFontMetrics();
        int rowH = 20;
        int maxRows = (int) ((bottom - top) / rowH);
        if (chat.isEmpty()) {
            String s = "아직 대화가 없습니다. 아래 칸에 인사를 남겨 보세요.";
            ScreenArt.text(g, s, barX + (barW - cm.stringWidth(s)) / 2.0, top + (bottom - top) / 2 - cm.getHeight() / 2.0 + cm.getAscent(),
                    cf, UiStyle.alpha(ScreenArt.BONE_DIM, 0.7));
            return;
        }
        long now = System.currentTimeMillis();
        int left = barX + 18, right = barX + barW - 16;
        int row = maxRows; // 아래에서부터 채운다
        for (int i = chat.size() - 1, k = 0; i >= 0 && row > 0; i--, k++) {
            ChatLine c = chat.get(i);
            Role r = roleByNick.get(c.nickname());
            Color nc = r != null ? UiStyle.mix(UiStyle.roleColor(r), Color.WHITE, 0.15) : UiStyle.GOLD;
            g.setFont(nf);
            String nick = ScreenArt.ellipsize(c.nickname(), g.getFontMetrics(), 140);
            int nickW = g.getFontMetrics().stringWidth(nick + " ");
            g.setFont(cf);
            List<String> parts = wrap(c.text(), cm, right - left - nickW, 2);
            if (parts.size() > row) parts = parts.subList(0, row);
            row -= parts.size();
            float a = (float) (ageFade(now - c.at()) * Math.max(0.35, 1 - 0.17 * k));
            Graphics2D gl = (Graphics2D) g.create();
            gl.setComposite(AlphaComposite.SrcOver.derive(a));
            double y = top + row * rowH;
            double base = y + (rowH - cm.getHeight()) / 2.0 + cm.getAscent();
            ScreenArt.text(gl, nick, left, base, nf, nc);
            for (int j = 0; j < parts.size(); j++) {
                ScreenArt.text(gl, parts.get(j), left + nickW, base + j * rowH, cf, ScreenArt.BONE);
            }
            gl.dispose();
        }
    }

    /** 처음 40초는 또렷, 그 뒤 2분까지 서서히 흐려진다 */
    private static double ageFade(long ageMs) {
        double s = ageMs / 1000.0;
        if (s <= 40) return 1;
        return Math.max(0.4, 1 - (s - 40) / 80 * 0.6);
    }

    /** 글자 단위 줄바꿈 (최대 maxLines 줄, 넘치면 마지막 줄 끝을 … 로) */
    private static List<String> wrap(String s, FontMetrics fm, int width, int maxLines) {
        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < s.length() && out.size() < maxLines) {
            int end = start + 1;
            while (end <= s.length() && fm.stringWidth(s.substring(start, end)) <= width) end++;
            end = Math.max(start + 1, end - 1);
            if (out.size() == maxLines - 1 && end < s.length()) {
                out.add(ScreenArt.ellipsize(s.substring(start), fm, width));
                return out;
            }
            out.add(s.substring(start, end));
            start = end;
        }
        return out;
    }

    /** 채팅 입력칸: 어두운 둥근 칸 + 말풍선 아이콘 + 플레이스홀더 + 글자 수 */
    static class ChatField extends JTextField {
        ChatField() {
            setOpaque(false);
            setBorder(new EmptyBorder(0, 56, 0, 76));
            setFont(UiFonts.plain(16));
            setForeground(ScreenArt.BONE);
            setCaretColor(ScreenArt.BONE);
            setSelectionColor(UiStyle.alpha(UiStyle.GOLD, 0.4));
            setSelectedTextColor(Color.WHITE);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            UiStyle.smooth(g);
            int w = getWidth(), h = getHeight();
            RoundRectangle2D bar = new RoundRectangle2D.Double(0.7, 0.7, w - 1.4, h - 1.4, 12, 12);
            g.setColor(new Color(10, 8, 7, 228));
            g.fill(bar);
            boolean focus = isFocusOwner();
            g.setColor(focus ? UiStyle.mix(ScreenArt.FRAME, UiStyle.GOLD, 0.55) : ScreenArt.FRAME);
            g.setStroke(new BasicStroke(focus ? 1.8f : 1.4f));
            g.draw(bar);
            g.translate(18, (h - 26) / 2.0);
            ScreenArt.drawGlyph(g, ScreenArt.Glyph.CHAT, 26, focus ? ScreenArt.BONE : ScreenArt.BONE_DIM);
            g.translate(-18, -(h - 26) / 2.0);
            String t = getText();
            Font sf = UiFonts.plain(13);
            g.setFont(sf);
            FontMetrics sm = g.getFontMetrics();
            if (t.isEmpty()) {
                Font pf = UiFonts.plain(16);
                g.setFont(pf);
                FontMetrics fm = g.getFontMetrics();
                g.setColor(UiStyle.alpha(ScreenArt.BONE_DIM, focus ? 0.6 : 0.85));
                g.drawString("메시지를 입력하고 Enter", 56, (float) ((h - fm.getHeight()) / 2.0 + fm.getAscent()));
            } else {
                String n = t.length() + "/" + GameConfig.CHAT_MAX;
                g.setColor(t.length() > GameConfig.CHAT_MAX ? UiStyle.ACCENT_LIGHT : UiStyle.alpha(ScreenArt.BONE_DIM, 0.8));
                g.drawString(n, w - 16 - sm.stringWidth(n), (float) ((h - sm.getHeight()) / 2.0 + sm.getAscent()));
            }
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /**
     * 역할 카드 (= 역할 버튼). 스포트라이트 위에 서 있는 어두운 액자:
     * 타원 초상(카드 전용 흉상) → 역할 띠(하트/렌치) → 닉네임 → 준비 상태 알약.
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
            Color green = new Color(0x7fcf7a);
            boolean empty = player == null;
            boolean hover = getModel().isRollover() && isEnabled() && !mine;

            // 빛 번짐: 준비 완료는 초록, 내 카드는 역할 색, 빈 자리에 마우스를 올리면 옅은 역할 색
            if (mine || ready || hover) {
                Color glow = ready ? green : rc;
                for (int i = 4; i >= 1; i--) {
                    g.setColor(UiStyle.alpha(glow, hover && !mine && !ready ? 0.06 : 0.11));
                    g.setStroke(new BasicStroke(i * 5f));
                    g.draw(new RoundRectangle2D.Double(4, 4, w - 8, h - 8, 14, 14));
                }
            }
            Color frame = ready ? UiStyle.mix(green, ScreenArt.FRAME, 0.25)
                    : mine ? UiStyle.mix(rc, Color.WHITE, 0.15)
                    : hover ? UiStyle.mix(ScreenArt.FRAME, rc, 0.6) : ScreenArt.FRAME;
            ScreenArt.panel(g, 4, 4, w - 8, h - 8, 12, new Color(18, 13, 11, empty ? 200 : 232));
            RoundRectangle2D edge = new RoundRectangle2D.Double(4, 4, w - 8, h - 8, 12, 12);
            if (empty) {
                g.setColor(hover ? UiStyle.mix(rc, ScreenArt.BONE, 0.3) : UiStyle.alpha(ScreenArt.BONE_DIM, 0.75));
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{9f, 7f}, 0f));
            } else {
                g.setColor(frame);
                g.setStroke(new BasicStroke(mine || ready ? 2.6f : 2f));
            }
            g.draw(edge);
            // 모서리 장식
            g.setStroke(new BasicStroke(1.4f));
            g.setColor(UiStyle.alpha(frame, empty ? 0.5 : 0.8));
            int k = 16;
            int[][] corners = {{12, 12, 1, 1}, {w - 12, 12, -1, 1}, {12, h - 12, 1, -1}, {w - 12, h - 12, -1, -1}};
            for (int[] c : corners) {
                Path2D p = new Path2D.Double();
                p.moveTo(c[0], c[1] + c[3] * k);
                p.quadTo(c[0], c[1], c[0] + c[2] * k, c[1]);
                g.draw(p);
            }

            // 세로 배치: 초상 / 띠 / 이름 / 알약 (남는 높이는 초상에)
            double fixed = 10 + 34 + 10 + 28 + 8 + 32;
            double ph = Math.max(90, Math.min(h - 34 - fixed, (w - 36) * 1.2));
            double pw = Math.min(w - 36, ph * 0.9);
            double content = ph + fixed;
            double py = Math.max(16, (h - content) / 2.0 - 2);
            double cx = w / 2.0, px = cx - pw / 2;

            Bust.paint(g, role, px, py, pw, ph, empty, hover);
            if (ready) readyStamp(g, px + pw * 0.80, py + ph * 0.86, green);

            // 역할 띠 (리본)
            double ry = py + ph + 10, rh = 34, rw = Math.min(w - 44, 180);
            double rx = cx - rw / 2;
            Path2D ribbon = new Path2D.Double();
            ribbon.moveTo(rx - 12, ry);
            ribbon.lineTo(rx + rw + 12, ry);
            ribbon.lineTo(rx + rw, ry + rh / 2);
            ribbon.lineTo(rx + rw + 12, ry + rh);
            ribbon.lineTo(rx - 12, ry + rh);
            ribbon.lineTo(rx, ry + rh / 2);
            ribbon.closePath();
            g.setColor(UiStyle.mix(rc, new Color(0x2a1a16), empty ? 0.7 : role == Role.MOM ? 0.42 : 0.55));
            g.fill(ribbon);
            g.setColor(UiStyle.mix(rc, ScreenArt.BONE, 0.35));
            g.setStroke(new BasicStroke(1.3f));
            g.draw(ribbon);
            Font lf = UiFonts.bold(20);
            g.setFont(lf);
            FontMetrics fm = g.getFontMetrics();
            String label = role.label();
            int lw = fm.stringWidth(label);
            double gx = cx - (lw + 28) / 2.0;
            g.translate(gx, ry + (rh - 19) / 2);
            ScreenArt.drawGlyph(g, role == Role.MOM ? ScreenArt.Glyph.HEART : ScreenArt.Glyph.WRENCH, 19, ScreenArt.BONE);
            g.translate(-gx, -(ry + (rh - 19) / 2));
            ScreenArt.text(g, label, gx + 28, ry + (rh - fm.getHeight()) / 2 + fm.getAscent(), lf, ScreenArt.BONE);

            // 닉네임
            double ny = ry + rh + 10;
            Font nf = UiFonts.bold(20);
            g.setFont(nf);
            fm = g.getFontMetrics();
            String name = !empty ? player + (mine ? " (나)" : "") : "빈 자리";
            name = ScreenArt.ellipsize(name, fm, w - 30);
            ScreenArt.text(g, name, cx - fm.stringWidth(name) / 2.0, ny + (28 - fm.getHeight()) / 2.0 + fm.getAscent(), nf,
                    !empty ? ScreenArt.BONE : new Color(0x9a8e7c));

            // 준비 상태 알약
            double sy = ny + 28 + 8, sh = 32, sw0 = Math.min(w - 50, 170);
            String state;
            Color base;
            ScreenArt.Glyph glyph;
            if (empty) {
                state = isEnabled() ? "눌러서 고르기" : "비어 있음";
                base = hover ? rc : new Color(0x6a5a48);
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
            double sx0 = cx - sw0 / 2;
            RoundRectangle2D pill = new RoundRectangle2D.Double(sx0, sy, sw0, sh, 8, 8);
            g.setColor(UiStyle.mix(new Color(0x14100e), base, ready ? 0.75 : 0.55));
            g.fill(pill);
            g.setColor(UiStyle.mix(base, ScreenArt.BONE, 0.35));
            g.setStroke(new BasicStroke(1.2f));
            g.draw(pill);
            Font sf = UiFonts.bold(15);
            g.setFont(sf);
            fm = g.getFontMetrics();
            int sw = fm.stringWidth(state);
            double sx = cx - (sw + 24) / 2.0;
            g.translate(sx, sy + (sh - 16) / 2);
            ScreenArt.drawGlyph(g, glyph, 16, ScreenArt.BONE);
            g.translate(-sx, -(sy + (sh - 16) / 2));
            g.setColor(ScreenArt.BONE);
            g.drawString(state, (float) (sx + 24), (float) (sy + (sh - fm.getHeight()) / 2 + fm.getAscent()));
            g.dispose();
        }

        /** 초상 오른쪽 아래에 비스듬히 찍힌 초록 "준비 완료" 도장 */
        private static void readyStamp(Graphics2D g0, double cx, double cy, Color green) {
            Graphics2D g = (Graphics2D) g0.create();
            g.translate(cx, cy);
            g.rotate(-0.2);
            Font f = UiFonts.bold(15);
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics();
            String s = "준비 완료";
            double w = fm.stringWidth(s) + 26, h = 32;
            RoundRectangle2D out = new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, 8, 8);
            g.setColor(new Color(12, 34, 14, 200));
            g.fill(out);
            g.setColor(green);
            g.setStroke(new BasicStroke(2.4f));
            g.draw(out);
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Double(-w / 2 + 4, -h / 2 + 4, w - 8, h - 8, 5, 5));
            g.drawString(s, (float) (-fm.stringWidth(s) / 2.0), (float) (-fm.getHeight() / 2.0 + fm.getAscent()));
            g.dispose();
        }
    }

    /**
     * 카드 전용 초상: 스포트라이트 아래 어깨 위 흉상 (엄마·아빠는 캐릭터 시트 기준).
     * 엄마: 장밋빛 카디건·낮게 묶은 머리·크림 스카프 / 아빠: 남색 작업 점퍼·둥근 안경·겨자색 긴 목도리.
     * 세로 120 단위 좌표로 그린 뒤 실제 크기로 맞춰 벡터 그대로 그리므로 레티나에서도 뭉개지지 않는다.
     */
    static final class Bust {
        private static final Color LINE = new Color(0x1d1412);
        private static final Color SKIN = new Color(0xf7d6ba);
        private static final Color SKIN_SHADE = new Color(0xe2ad8a);

        private Bust() {
        }

        /** (x, y, w, h) 타원 안에 초상 하나. empty 면 실루엣 + 물음표 */
        static void paint(Graphics2D g0, Role role, double x, double y, double w, double h, boolean empty, boolean hover) {
            Graphics2D g = (Graphics2D) g0.create();
            Color rc = UiStyle.roleColor(role);
            Ellipse2D oval = new Ellipse2D.Double(x, y, w, h);
            // 바깥 테 그림자
            g.setColor(new Color(0, 0, 0, 120));
            g.fill(new Ellipse2D.Double(x - 3, y + 1, w + 6, h + 6));
            Shape oldClip = g.getClip();
            g.clip(oval);

            double s = h / 120.0, bw = w / s, c = bw / 2;
            AffineTransform keep = g.getTransform();
            g.translate(x, y);
            g.scale(s, s);
            g.setStroke(new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            // 배경: 위에서 내려오는 스포트라이트
            Color inner = empty ? new Color(0x3a312a) : UiStyle.mix(rc, new Color(0x2a1d1a), role == Role.MOM ? 0.45 : 0.5);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(c, 26), (float) (bw * 0.95),
                    new float[]{0f, 0.55f, 1f}, new Color[]{inner, UiStyle.mix(inner, new Color(0x0c0908), 0.7), new Color(0x080605)}));
            g.fill(new java.awt.geom.Rectangle2D.Double(-2, -2, bw + 4, 124));
            Path2D beam = new Path2D.Double();
            beam.moveTo(c - 12, -2);
            beam.lineTo(c + 12, -2);
            beam.lineTo(c + 46, 122);
            beam.lineTo(c - 46, 122);
            beam.closePath();
            g.setPaint(new GradientPaint((float) c, 0, new Color(255, 240, 220, empty ? 26 : 40), (float) c, 120, new Color(255, 240, 220, 0)));
            g.fill(beam);

            if (empty) silhouette(g, c, rc, hover);
            else if (role == Role.MOM) mom(g, c);
            else dad(g, c);

            if (!empty) {
                // 몸 아래쪽은 어둠 속으로, 오른쪽은 살짝 그늘
                g.setPaint(new GradientPaint(0, 88, new Color(0, 0, 0, 0), 0, 121, new Color(0, 0, 0, 175)));
                g.fill(new java.awt.geom.Rectangle2D.Double(-2, 80, bw + 4, 44));
                g.setPaint(new GradientPaint((float) (c + 6), 0, new Color(0, 0, 0, 0), (float) (bw + 2), 0, new Color(0, 0, 0, 85)));
                g.fill(new java.awt.geom.Rectangle2D.Double(c, -2, c + 4, 124));
            }
            g.setTransform(keep);
            g.setClip(oldClip);

            // 테두리: 굵은 액자 테 + 안쪽 가는 금빛 선 (빈 자리는 점선)
            if (empty) {
                g.setColor(hover ? UiStyle.mix(rc, ScreenArt.BONE, 0.3) : UiStyle.alpha(ScreenArt.BONE_DIM, 0.8));
                g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{7f, 6f}, 0f));
                g.draw(oval);
            } else {
                g.setColor(new Color(0x2a1e18));
                g.setStroke(new BasicStroke(4.2f));
                g.draw(oval);
                g.setColor(UiStyle.mix(rc, new Color(0xc9a46a), 0.55));
                g.setStroke(new BasicStroke(1.6f));
                g.draw(oval);
                g.setColor(UiStyle.alpha(new Color(0xe8c170), 0.35));
                g.setStroke(new BasicStroke(1f));
                g.draw(new Ellipse2D.Double(x + 4, y + 4, w - 8, h - 8));
            }
            g.dispose();
        }

        private static void fill(Graphics2D g, Shape sh, java.awt.Paint p) {
            g.setPaint(p);
            g.fill(sh);
            g.setColor(LINE);
            g.draw(sh);
        }

        private static GradientPaint vgrad(double y0, Color a, double y1, Color b) {
            return new GradientPaint(0, (float) y0, a, 0, (float) y1, b);
        }

        private static GradientPaint hgrad(double x0, Color a, double x1, Color b) {
            return new GradientPaint((float) x0, 0, a, (float) x1, 0, b);
        }

        private static void stroke(Graphics2D g, Shape sh, Color col, float wdt) {
            g.setColor(col);
            java.awt.Stroke st = g.getStroke();
            g.setStroke(new BasicStroke(wdt, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(sh);
            g.setStroke(st);
        }

        private static Path2D shoulders(double c, double half, double neckY) {
            Path2D body = new Path2D.Double();
            body.moveTo(c - half, 124);
            body.curveTo(c - half + 2, 100, c - half + 10, 88, c - 27, neckY + 5);
            body.lineTo(c - 9, neckY);
            body.lineTo(c + 9, neckY);
            body.lineTo(c + 27, neckY + 5);
            body.curveTo(c + half - 10, 88, c + half - 2, 100, c + half, 124);
            body.closePath();
            return body;
        }

        private static void neck(Graphics2D g, double c) {
            RoundRectangle2D neck = new RoundRectangle2D.Double(c - 7, 60, 14, 26, 6, 6);
            fill(g, neck, hgrad(c - 7, SKIN, c + 7, SKIN_SHADE));
            g.setColor(new Color(0xc98f6e));
            g.fill(new Ellipse2D.Double(c - 7, 64, 14, 6));
        }

        private static void eye(Graphics2D g, double ex, double ey, double ew, double eh, Color iris) {
            g.setColor(iris);
            g.fill(new Ellipse2D.Double(ex - ew / 2, ey - eh / 2, ew, eh));
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(ex - ew * 0.05, ey - eh * 0.36, ew * 0.38, ew * 0.38));
            Path2D lash = new Path2D.Double();
            lash.moveTo(ex - ew * 0.8, ey - eh * 0.12);
            lash.quadTo(ex, ey - eh * 0.85, ex + ew * 0.8, ey - eh * 0.12);
            stroke(g, lash, LINE, 1.3f);
        }

        /** 엄마: 낮게 묶어 어깨로 늘어진 머리, 장밋빛 카디건, 크림 스카프 */
        private static void mom(Graphics2D g, double c) {
            Color hair = new Color(0x3d2822), hairHi = new Color(0x6a4636);
            // 뒷머리
            Path2D back = new Path2D.Double();
            back.moveTo(c - 22, 64);
            back.curveTo(c - 28, 40, c - 18, 20, c, 20);
            back.curveTo(c + 18, 20, c + 28, 40, c + 22, 64);
            back.closePath();
            fill(g, back, hair);
            neck(g, c);
            // 카디건
            Path2D body = shoulders(c, 54, 79);
            fill(g, body, new GradientPaint((float) (c - 30), 84, new Color(0xe48593), (float) (c + 48), 122, new Color(0xa94c5b)));
            Color crease = new Color(0x9a4252);
            Path2D armL = new Path2D.Double();
            armL.moveTo(c - 37, 93);
            armL.quadTo(c - 42, 108, c - 40, 124);
            stroke(g, armL, crease, 1f);
            Path2D armR = new Path2D.Double();
            armR.moveTo(c + 37, 93);
            armR.quadTo(c + 42, 108, c + 40, 124);
            stroke(g, armR, crease, 1f);
            // 안에 받쳐 입은 크림색 티 + 카디건 앞섶
            Path2D inner = new Path2D.Double();
            inner.moveTo(c - 10, 80);
            inner.lineTo(c + 10, 80);
            inner.lineTo(c + 7, 124);
            inner.lineTo(c - 7, 124);
            inner.closePath();
            fill(g, inner, vgrad(80, new Color(0xf6efe3), 124, new Color(0xd9cdbb)));
            stroke(g, new Line2D.Double(c - 10, 82, c - 7.5, 124), new Color(0xbf5a6a), 2.4f);
            stroke(g, new Line2D.Double(c + 10, 82, c + 7.5, 124), new Color(0xbf5a6a), 2.4f);
            for (int i = 0; i < 2; i++) {
                Ellipse2D btn = new Ellipse2D.Double(c - 11.5 + i * 0.4, 100 + i * 11, 3.4, 3.4);
                fill(g, btn, new Color(0xf1e0c2));
            }
            // 낮게 묶은 꽁지머리 (왼쪽 어깨 = 화면 오른쪽 앞으로)
            Path2D tail = new Path2D.Double();
            tail.moveTo(c + 13, 62);
            tail.curveTo(c + 25, 68, c + 30, 86, c + 25, 106);
            tail.curveTo(c + 24, 110, c + 21, 111, c + 20, 106);
            tail.curveTo(c + 21, 92, c + 17, 80, c + 9, 72);
            tail.closePath();
            fill(g, tail, hgrad(c + 10, hairHi, c + 28, hair));
            Path2D tie = new Path2D.Double();
            tie.moveTo(c + 13, 71);
            tie.quadTo(c + 18, 69, c + 22, 72);
            stroke(g, tie, new Color(0xc9606e), 2.2f);
            Path2D strand = new Path2D.Double();
            strand.moveTo(c + 18, 76);
            strand.curveTo(c + 24, 86, c + 25, 96, c + 23, 104);
            stroke(g, strand, UiStyle.alpha(hairHi, 0.9), 0.8f);
            // 크림 스카프: 목을 감싼 둘레 + 늘어진 두 자락
            Color cream = new Color(0xf4ead4), creamShade = new Color(0xd4c3a0);
            Path2D tail2 = new Path2D.Double();
            tail2.moveTo(c + 1, 87);
            tail2.curveTo(c + 3, 97, c + 6, 105, c + 9, 113);
            tail2.lineTo(c + 17, 110);
            tail2.curveTo(c + 13, 101, c + 11, 93, c + 10, 86);
            tail2.closePath();
            fill(g, tail2, hgrad(c, creamShade, c + 16, cream));
            Path2D tail1 = new Path2D.Double();
            tail1.moveTo(c - 10, 86);
            tail1.curveTo(c - 13, 98, c - 14, 109, c - 12, 121);
            tail1.lineTo(c - 1, 122);
            tail1.curveTo(c - 2, 108, c, 97, c + 3, 87);
            tail1.closePath();
            fill(g, tail1, hgrad(c - 13, cream, c + 2, creamShade));
            stroke(g, new Line2D.Double(c - 6, 92, c - 7, 118), UiStyle.alpha(creamShade, 0.9), 0.9f);
            for (int i = 0; i < 4; i++) {
                stroke(g, new Line2D.Double(c - 11 + i * 2.8, 121.5, c - 11.3 + i * 2.8, 124), LINE, 0.8f);
            }
            Path2D wrap = new Path2D.Double();
            wrap.moveTo(c - 18, 73);
            wrap.curveTo(c - 10, 78, c + 10, 78, c + 18, 73);
            wrap.curveTo(c + 22, 80, c + 20, 87, c + 14, 90);
            wrap.curveTo(c + 5, 93, c - 5, 93, c - 14, 90);
            wrap.curveTo(c - 20, 87, c - 22, 80, c - 18, 73);
            wrap.closePath();
            fill(g, wrap, vgrad(73, cream, 92, creamShade));
            Path2D fold = new Path2D.Double();
            fold.moveTo(c - 15, 82);
            fold.quadTo(c, 88, c + 14, 82);
            stroke(g, fold, new Color(0xb9a682), 0.9f);
            Path2D fold2 = new Path2D.Double();
            fold2.moveTo(c - 4, 79);
            fold2.quadTo(c + 3, 84, c + 1, 91);
            stroke(g, fold2, new Color(0xb9a682), 0.8f);
            // 얼굴
            Path2D face = new Path2D.Double();
            face.moveTo(c - 18, 44);
            face.curveTo(c - 18, 26, c + 18, 26, c + 18, 44);
            face.curveTo(c + 18, 58, c + 12, 70, c, 73);
            face.curveTo(c - 12, 70, c - 18, 58, c - 18, 44);
            face.closePath();
            fill(g, face, new RadialGradientPaint(new Point2D.Double(c - 5, 47), 27f, new float[]{0f, 1f}, new Color[]{new Color(0xfbe0c8), SKIN_SHADE}));
            // 앞머리 + 얼굴 옆 머리
            Path2D fh = new Path2D.Double();
            fh.moveTo(c - 22, 64);
            fh.curveTo(c - 26, 44, c - 22, 23, c - 3, 20);
            fh.curveTo(c + 16, 17, c + 27, 32, c + 23, 50);
            fh.curveTo(c + 22, 57, c + 21, 61, c + 19, 65);
            fh.curveTo(c + 16, 56, c + 16, 48, c + 15, 42);
            fh.curveTo(c + 6, 41, c - 2, 37, c - 7, 30);
            fh.curveTo(c - 10, 37, c - 14, 41, c - 16, 46);
            fh.curveTo(c - 17, 52, c - 17, 58, c - 18, 64);
            fh.closePath();
            fill(g, fh, vgrad(18, hairHi, 60, hair));
            Path2D s1 = new Path2D.Double();
            s1.moveTo(c - 4, 23);
            s1.curveTo(c + 3, 28, c + 9, 33, c + 14, 40);
            stroke(g, s1, UiStyle.alpha(hairHi, 0.9), 0.8f);
            Path2D s2 = new Path2D.Double();
            s2.moveTo(c - 8, 25);
            s2.curveTo(c - 14, 32, c - 17, 40, c - 18, 52);
            stroke(g, s2, UiStyle.alpha(hairHi, 0.9), 0.8f);
            Path2D shine = new Path2D.Double();
            shine.moveTo(c - 15, 30);
            shine.quadTo(c - 4, 22, c + 10, 24);
            stroke(g, shine, new Color(255, 230, 210, 70), 2f);
            // 눈썹·눈·코·입·볼
            Color brow = new Color(0x4a3029);
            Path2D bl = new Path2D.Double();
            bl.moveTo(c - 12, 45.5);
            bl.quadTo(c - 8, 43.6, c - 4, 45);
            stroke(g, bl, brow, 1.2f);
            Path2D br = new Path2D.Double();
            br.moveTo(c + 4, 45);
            br.quadTo(c + 8, 43.6, c + 12, 45.5);
            stroke(g, br, brow, 1.2f);
            eye(g, c - 8, 52, 4.4, 5.4, new Color(0x2c1b17));
            eye(g, c + 8, 52, 4.4, 5.4, new Color(0x2c1b17));
            Path2D nose = new Path2D.Double();
            nose.moveTo(c + 0.6, 56.5);
            nose.quadTo(c + 2, 60, c - 0.4, 61);
            stroke(g, nose, new Color(0xc48a6c), 0.9f);
            g.setColor(new Color(240, 130, 130, 80));
            g.fill(new Ellipse2D.Double(c - 15.5, 57.5, 7, 4));
            g.fill(new Ellipse2D.Double(c + 8.5, 57.5, 7, 4));
            Path2D lip = new Path2D.Double();
            lip.moveTo(c - 3.6, 65.6);
            lip.quadTo(c, 67.6, c + 3.6, 65.6);
            lip.quadTo(c, 68.8, c - 3.6, 65.6);
            g.setColor(new Color(0xc9707a));
            g.fill(lip);
            Path2D mouth = new Path2D.Double();
            mouth.moveTo(c - 3.8, 65.6);
            mouth.quadTo(c, 67.4, c + 3.8, 65.6);
            stroke(g, mouth, new Color(0x8e3f48), 1f);
        }

        /** 아빠: 짧은 검은 머리·둥근 안경, 남색 작업 점퍼, 겨자색 긴 목도리 */
        private static void dad(Graphics2D g, double c) {
            neck(g, c);
            // 작업 점퍼
            Path2D body = shoulders(c, 57, 78);
            fill(g, body, new GradientPaint((float) (c - 30), 84, new Color(0x3b5287), (float) (c + 50), 122, new Color(0x1d2947)));
            Color crease = new Color(0x18223c);
            Path2D armL = new Path2D.Double();
            armL.moveTo(c - 39, 92);
            armL.quadTo(c - 44, 108, c - 42, 124);
            stroke(g, armL, crease, 1.1f);
            Path2D armR = new Path2D.Double();
            armR.moveTo(c + 39, 92);
            armR.quadTo(c + 44, 108, c + 42, 124);
            stroke(g, armR, crease, 1.1f);
            // 안에 입은 회색 셔츠
            Path2D shirt = new Path2D.Double();
            shirt.moveTo(c - 9, 79);
            shirt.lineTo(c + 9, 79);
            shirt.lineTo(c + 3, 102);
            shirt.lineTo(c - 3, 102);
            shirt.closePath();
            fill(g, shirt, new Color(0xc4c8cf));
            // 지퍼·가슴 주머니
            stroke(g, new Line2D.Double(c, 100, c, 124), new Color(0x9aa3b8), 1.3f);
            RoundRectangle2D pocket = new RoundRectangle2D.Double(c + 17, 102, 15, 14, 2, 2);
            fill(g, pocket, new Color(0x2b3d68));
            stroke(g, new Line2D.Double(c + 17, 106, c + 32, 106), LINE, 1f);
            // 점퍼 깃
            Path2D collarL = new Path2D.Double();
            collarL.moveTo(c - 9, 78);
            collarL.lineTo(c - 25, 82);
            collarL.lineTo(c - 18, 97);
            collarL.lineTo(c - 4, 101);
            collarL.closePath();
            fill(g, collarL, new Color(0x2a3c66));
            Path2D collarR = new Path2D.Double();
            collarR.moveTo(c + 9, 78);
            collarR.lineTo(c + 25, 82);
            collarR.lineTo(c + 18, 97);
            collarR.lineTo(c + 4, 101);
            collarR.closePath();
            fill(g, collarR, new Color(0x22325a));
            // 겨자색 긴 목도리: 늘어진 두 자락 + 목 둘레
            Color mus = new Color(0xe0a838), musShade = new Color(0xa9761f);
            Path2D tR = new Path2D.Double();
            tR.moveTo(c + 3, 85);
            tR.curveTo(c + 6, 98, c + 9, 110, c + 10, 124);
            tR.lineTo(c + 21, 124);
            tR.curveTo(c + 19, 108, c + 16, 96, c + 14, 84);
            tR.closePath();
            fill(g, tR, hgrad(c + 3, musShade, c + 20, mus));
            Path2D tL = new Path2D.Double();
            tL.moveTo(c - 15, 83);
            tL.curveTo(c - 17, 96, c - 18, 110, c - 17, 124);
            tL.lineTo(c - 5, 124);
            tL.curveTo(c - 5, 110, c - 3, 96, c - 2, 85);
            tL.closePath();
            fill(g, tL, hgrad(c - 17, mus, c - 3, musShade));
            Color rib = new Color(0xb5822a);
            for (int i = 0; i < 5; i++) {
                double yy = 94 + i * 6.5;
                stroke(g, new Line2D.Double(c - 16.6, yy, c - 4.6, yy + 0.6), rib, 0.7f);
                stroke(g, new Line2D.Double(c + 6.6, yy + 1, c + 18.5, yy + 0.4), rib, 0.7f);
            }
            Path2D wrap = new Path2D.Double();
            wrap.moveTo(c - 19, 71);
            wrap.curveTo(c - 10, 77, c + 10, 77, c + 19, 71);
            wrap.curveTo(c + 24, 79, c + 21, 87, c + 15, 89);
            wrap.curveTo(c + 5, 92, c - 5, 92, c - 15, 89);
            wrap.curveTo(c - 21, 87, c - 24, 79, c - 19, 71);
            wrap.closePath();
            fill(g, wrap, vgrad(71, new Color(0xeab64a), 91, musShade));
            Path2D fold = new Path2D.Double();
            fold.moveTo(c - 16, 81);
            fold.quadTo(c, 87, c + 16, 81);
            stroke(g, fold, rib, 0.9f);
            // 귀
            fill(g, new Ellipse2D.Double(c - 21.5, 45, 6, 10), SKIN);
            fill(g, new Ellipse2D.Double(c + 15.5, 45, 6, 10), SKIN_SHADE);
            // 얼굴 (턱이 조금 각진)
            Path2D face = new Path2D.Double();
            face.moveTo(c - 18, 42);
            face.curveTo(c - 18, 26, c + 18, 26, c + 18, 42);
            face.curveTo(c + 18, 57, c + 15, 67, c + 6, 72);
            face.quadTo(c, 74.5, c - 6, 72);
            face.curveTo(c - 15, 67, c - 18, 57, c - 18, 42);
            face.closePath();
            fill(g, face, new RadialGradientPaint(new Point2D.Double(c - 5, 46), 27f, new float[]{0f, 1f}, new Color[]{new Color(0xf9dcc2), SKIN_SHADE}));
            // 짧고 부스스한 검은 머리
            Color hair = new Color(0x1f1b1c), hairHi = new Color(0x4a4245);
            Path2D hr = new Path2D.Double();
            hr.moveTo(c - 19, 50);
            hr.curveTo(c - 23, 36, c - 19, 22, c - 7, 19);
            hr.lineTo(c - 4, 14.5);
            hr.lineTo(c, 18.5);
            hr.lineTo(c + 5, 14);
            hr.lineTo(c + 8, 19.5);
            hr.curveTo(c + 20, 22, c + 24, 36, c + 19, 50);
            hr.lineTo(c + 17.4, 44);
            hr.curveTo(c + 16.5, 38, c + 13, 34.5, c + 9, 34.5);
            hr.lineTo(c + 5, 37.5);
            hr.lineTo(c + 1.5, 33.5);
            hr.lineTo(c - 3.5, 37);
            hr.lineTo(c - 7, 33);
            hr.curveTo(c - 12.5, 34, c - 16, 38, c - 17.2, 44);
            hr.closePath();
            fill(g, hr, vgrad(14, hairHi, 46, hair));
            Path2D shine = new Path2D.Double();
            shine.moveTo(c - 13, 27);
            shine.quadTo(c - 4, 21, c + 8, 23);
            stroke(g, shine, new Color(200, 210, 230, 60), 1.8f);
            // 눈썹 (조금 걱정스러운)
            Color brow = new Color(0x231d1d);
            stroke(g, new Line2D.Double(c - 12.5, 44.8, c - 4, 43.4), brow, 1.9f);
            stroke(g, new Line2D.Double(c + 4, 43.4, c + 12.5, 44.8), brow, 1.9f);
            eye(g, c - 8.2, 51.6, 3.6, 4.4, new Color(0x231a18));
            eye(g, c + 8.2, 51.6, 3.6, 4.4, new Color(0x231a18));
            Path2D nose = new Path2D.Double();
            nose.moveTo(c + 0.6, 55.5);
            nose.quadTo(c + 2.6, 60, c - 0.6, 61);
            stroke(g, nose, new Color(0xbf8566), 1f);
            Path2D mouth = new Path2D.Double();
            mouth.moveTo(c - 4.2, 66);
            mouth.quadTo(c, 66.9, c + 4.2, 66);
            stroke(g, mouth, new Color(0x8a4a40), 1.2f);
            // 둥근 안경
            Color frame = new Color(0x2b2420);
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                double ex = c + sgn * 8.2;
                Ellipse2D lens = new Ellipse2D.Double(ex - 6.4, 51.6 - 6.2, 12.8, 12.4);
                g.setColor(new Color(220, 235, 255, 30));
                g.fill(lens);
                stroke(g, lens, frame, 1.5f);
                Path2D glint = new Path2D.Double();
                glint.moveTo(ex - 4.2, 49);
                glint.quadTo(ex - 3.4, 47, ex - 1.4, 46.6);
                stroke(g, glint, new Color(255, 255, 255, 170), 1f);
            }
            Path2D bridge = new Path2D.Double();
            bridge.moveTo(c - 1.8, 50.8);
            bridge.quadTo(c, 49.2, c + 1.8, 50.8);
            stroke(g, bridge, frame, 1.3f);
            stroke(g, new Line2D.Double(c - 14.6, 50.6, c - 18.2, 49.2), frame, 1.3f);
            stroke(g, new Line2D.Double(c + 14.6, 50.6, c + 18.2, 49.2), frame, 1.3f);
        }

        /** 빈 자리: 어두운 실루엣 + 가장자리 빛 + 큰 물음표 */
        private static void silhouette(Graphics2D g, double c, Color rc, boolean hover) {
            Color dark = new Color(0x0b0807);
            Color rim = hover ? UiStyle.mix(rc, ScreenArt.BONE, 0.3) : UiStyle.alpha(UiStyle.mix(rc, ScreenArt.BONE, 0.5), 0.45);
            Path2D body = shoulders(c, 52, 80);
            g.setColor(dark);
            g.fill(body);
            g.fill(new RoundRectangle2D.Double(c - 7, 60, 14, 24, 6, 6));
            Ellipse2D head = new Ellipse2D.Double(c - 19, 26, 38, 46);
            g.fill(head);
            stroke(g, body, rim, 1.1f);
            stroke(g, head, rim, 1.1f);
            Font f = UiFonts.bold(30);
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics();
            String q = "?";
            g.setColor(hover ? UiStyle.mix(rc, ScreenArt.BONE, 0.45) : ScreenArt.BONE_DIM);
            g.drawString(q, (float) (c - fm.stringWidth(q) / 2.0), (float) (49 - fm.getHeight() / 2.0 + fm.getAscent()));
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(c - 7, 96);
            g2.scale(14 / 16.0, 14 / 16.0);
            ScreenArt.drawGlyph(g2, ScreenArt.Glyph.PLUS, 16, UiStyle.alpha(ScreenArt.BONE_DIM, 0.8));
            g2.dispose();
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
