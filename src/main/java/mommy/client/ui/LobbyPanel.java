package mommy.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.RoomSummary;

/**
 * 로비 화면 (Grok 초안 lobby_mock_2 배치).
 * 배경: 인형들이 웅크린 피자 가게 창고(bg/lobby.jpg). 왼쪽 위 MOMMY 로고,
 * 가운데 "방 목록" 판(방 번호·이름·인원·상태 알약, [입장] [새로고침]),
 * 오른쪽 판(초안의 채팅 자리)에는 내 이름 + 새 방 이름 + 비밀번호(선택) + [방 만들기] + 안내.
 * 꽉 찼거나 게임 중인 방은 흐리게 표시하고 들어갈 수 없게 막는다. 방을 두 번 누르면 바로 입장.
 * 비밀번호가 걸린 방은 이름 앞에 자물쇠를 그리고, 고르면 [입장] 위에 "이 방 비밀번호" 칸이 나온다.
 *
 * 담당: 연출·UI팀
 */
public class LobbyPanel extends JPanel {

    private final UserActions actions;
    private String welcomeName = "";
    private final RoomTableModel model = new RoomTableModel();
    private final JTable table;
    private final JScrollPane scroll;
    private final JTextField roomNameField = new ScreenArt.LabeledField("", ScreenArt.Glyph.PLUS, "새 방 이름 (비우면 자동)", 0, true);
    private final JTextField createPwField = new ScreenArt.LabeledField("", ScreenArt.Glyph.LOCK, "비밀번호 (선택 · 비우면 누구나)", 0, true);
    private final JTextField joinPwField = new ScreenArt.LabeledField("", ScreenArt.Glyph.LOCK, "이 방 비밀번호", 0, true);
    /** 비밀번호 칸을 띄워 둔 방 번호 (다른 방을 고르면 칸을 비운다) */
    private int joinPwRoomId = -1;
    private final DarkButton refreshButton = new DarkButton("새로고침", 19);
    private final DarkButton createButton = new DarkButton("방 만들기", 19);
    private final DarkButton joinButton = new DarkButton("입장", 19);
    // ---- 방 종류 (스토리 2인 / 경쟁 최대 8명) ----
    private final DarkButton storyModeButton = new DarkButton("스토리 · 2인", 15);
    private final DarkButton raceModeButton = new DarkButton("경쟁 · 최대 8명", 15);
    private final DarkButton timeButton = new DarkButton("", 15);
    private final DarkButton maxButton = new DarkButton("", 15);
    /** 지금 고른 방 종류 */
    private boolean raceMode;
    private int raceMinutes = GameConfig.RACE_DEFAULT_MINUTES;
    private int raceMax = GameConfig.RACE_MAX_PLAYERS;
    private final ScreenArt.Cover background = new ScreenArt.Cover("lobby", 0.25, 0.45f);

    /** doLayout 이 정한 판 자리 */
    private int listX, listY, listW, listH, sideX, sideY, sideW, sideH, logoW;
    /** 방 만들기 칸 아래 끝 (안내 글은 그 아래부터) */
    private int formBottom;

    public LobbyPanel(UserActions actions) {
        super(null);
        this.actions = actions;
        setOpaque(true);
        setBackground(UiStyle.BG);

        // 가운데: 방 목록 표 (머리줄 없이, 판 위에 비쳐 보이게)
        table = new JTable(model) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                UiStyle.smooth(g);
                int rh = getRowHeight();
                for (int i = 0; i < getRowCount(); i++) {
                    if (isRowSelected(i)) {
                        g.setColor(new Color(156, 79, 90, 95));
                        g.fill(new RoundRectangle2D.Double(1, i * rh + 2, getWidth() - 2, rh - 4, 8, 8));
                        g.setColor(new Color(0xc98a8f));
                        g.draw(new RoundRectangle2D.Double(1, i * rh + 2, getWidth() - 3, rh - 5, 8, 8));
                    }
                    g.setColor(new Color(ScreenArt.FRAME.getRed(), ScreenArt.FRAME.getGreen(), ScreenArt.FRAME.getBlue(), 110));
                    g.draw(new Line2D.Double(6, (i + 1) * rh - 0.5, getWidth() - 6, (i + 1) * rh - 0.5));
                }
                g.dispose();
                super.paintComponent(g0);
                if (getRowCount() == 0) {
                    g = (Graphics2D) g0.create();
                    UiStyle.smooth(g);
                    g.setFont(UiFonts.plain(16));
                    g.setColor(ScreenArt.BONE_DIM);
                    String msg = "아직 방이 없어요. 오른쪽에서 방을 만들어 보세요.";
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString(msg, (getWidth() - fm.stringWidth(msg)) / 2, Math.max(60, getHeight() / 3));
                    g.dispose();
                }
            }
        };
        table.setOpaque(false);
        table.setFillsViewportHeight(true);
        table.setRowHeight(46);
        table.setFont(UiFonts.plain(16));
        table.setTableHeader(null);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setShowGrid(false);
        table.setIntercellSpacing(new java.awt.Dimension(0, 0));
        table.setDefaultRenderer(Object.class, new RoomRenderer());
        int[] widths = {56, 300, 64, 132}; // 번호, 방 이름, 인원, 상태 (남는 폭은 방 이름이 가져감)
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            if (i != 1) {
                table.getColumnModel().getColumn(i).setMinWidth(widths[i]);
                table.getColumnModel().getColumn(i).setMaxWidth(widths[i]);
            }
        }
        scroll = new JScrollPane(table);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        add(scroll);

        joinButton.setIcon(ScreenArt.icon(ScreenArt.Glyph.ENTER, 22, ScreenArt.BONE));
        joinButton.setBaseFill(new Color(0x3a2a24));
        joinButton.setAccent(UiStyle.ACCENT_LIGHT);
        joinButton.setForeground(ScreenArt.BONE);
        joinButton.setEnabled(false);
        refreshButton.setIcon(ScreenArt.icon(ScreenArt.Glyph.REFRESH, 22, ScreenArt.BONE));
        refreshButton.setBaseFill(new Color(0x3a2a24));
        refreshButton.setForeground(ScreenArt.BONE);
        createButton.setIcon(ScreenArt.icon(ScreenArt.Glyph.PLUS, 20, ScreenArt.BONE));
        createButton.setBaseFill(ScreenArt.ROSE);
        createButton.setForeground(ScreenArt.BONE);
        add(joinButton);
        add(refreshButton);
        add(roomNameField);
        add(createPwField);
        add(createButton);
        for (DarkButton b : new DarkButton[] {storyModeButton, raceModeButton, timeButton, maxButton}) {
            b.setForeground(ScreenArt.BONE);
            add(b);
        }
        storyModeButton.addActionListener(e -> setRaceMode(false));
        raceModeButton.addActionListener(e -> setRaceMode(true));
        timeButton.addActionListener(e -> {
            int[] all = GameConfig.RACE_MINUTES;
            int k = 0;
            for (int i = 0; i < all.length; i++) if (all[i] == raceMinutes) k = i;
            raceMinutes = all[(k + 1) % all.length];
            updateModeButtons();
        });
        maxButton.addActionListener(e -> {
            raceMax = raceMax >= GameConfig.RACE_MAX_PLAYERS ? GameConfig.RACE_MIN_PLAYERS : raceMax + 1;
            updateModeButtons();
        });
        updateModeButtons();
        joinPwField.setVisible(false);
        add(joinPwField);

        refreshButton.addActionListener(e -> actions.refreshRooms());
        createButton.addActionListener(e -> createRoom());
        roomNameField.addActionListener(e -> createRoom());
        createPwField.addActionListener(e -> createRoom());
        joinPwField.addActionListener(e -> joinSelected());
        joinButton.addActionListener(e -> joinSelected());
        table.getSelectionModel().addListSelectionListener(e -> updateJoinButton());
        // 방을 고른 채 Enter 로도 입장 (버튼·두 번 누르기와 같은 동작)
        table.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "joinRoom");
        table.getActionMap().put("joinRoom", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                joinSelected();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) joinSelected();
            }
        });
    }

    /** 초안 비율대로 자리 잡기 */
    @Override
    public void doLayout() {
        int w = getWidth(), h = getHeight();
        logoW = (int) Math.max(220, Math.min(w * 0.25, h * 0.42));
        listX = (int) (w * 0.225);
        listW = (int) (w * 0.42);
        listY = (int) Math.max(h * 0.215, 120);
        listH = (int) (h * 0.875) - listY;
        sideX = listX + listW + (int) Math.max(18, w * 0.03);
        sideW = w - sideX - (int) Math.max(18, w * 0.02);
        sideY = listY + (int) (h * 0.03);
        sideH = listH - (int) (h * 0.015);

        int pad = 20, buttonH = 54;
        int pwH = joinPwField.isVisible() ? 52 : 0; // 비밀번호 칸이 뜨면 표를 그만큼 줄인다
        scroll.setBounds(listX + pad, listY + 66, listW - pad * 2, listH - 66 - buttonH - pad * 2 - pwH);
        int bw = (listW - pad * 2 - 16) / 2;
        int by = listY + listH - pad - buttonH;
        joinPwField.setBounds(listX + pad, by - 52, listW - pad * 2, 44);
        joinButton.setBounds(listX + pad, by, bw, buttonH);
        refreshButton.setBounds(listX + pad + bw + 16, by, bw, buttonH);

        int fy = sideY + 150;
        int half = (sideW - pad * 2 - 10) / 2;
        // 방 종류: [스토리 · 2인] [경쟁 · 최대 8명], 경쟁이면 그 아래 [맵] [인원]
        storyModeButton.setBounds(sideX + pad, fy - 6, half, 40);
        raceModeButton.setBounds(sideX + pad + half + 10, fy - 6, half, 40);
        int oy = fy + 42;
        timeButton.setBounds(sideX + pad, oy, half, 38);
        maxButton.setBounds(sideX + pad + half + 10, oy, half, 38);
        timeButton.setVisible(raceMode);
        maxButton.setVisible(raceMode);
        int ry = raceMode ? oy + 46 : fy + 42;
        roomNameField.setBounds(sideX + pad, ry, sideW - pad * 2, 44);
        createPwField.setBounds(sideX + pad, ry + 52, sideW - pad * 2, 44);
        createButton.setBounds(sideX + pad, ry + 108, sideW - pad * 2, 50);
        formBottom = ry + 108 + 50;
    }

    /** 배경 + 로고 + 두 판 + 글자 (부품은 그 위에 그려진다) */
    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        background.paint(g, w, h);

        BufferedImage logo = ScreenArt.logo(logoW);
        int lx = (int) Math.max(8, w * 0.02), ly = (int) Math.max(4, h * 0.02);
        g.drawImage(logo, lx, ly, null);
        Font sub = UiFonts.bold(13);
        g.setFont(sub);
        String subText = "2인 협동 공포 등반";
        int sw = g.getFontMetrics().stringWidth(subText);
        int subY = Math.min(listY - 10, ly + logo.getHeight() + 6);
        ScreenArt.text(g, subText, lx + (logo.getWidth() - sw) / 2.0, subY, sub, ScreenArt.BONE_DIM);

        // 가운데 방 목록 판
        ScreenArt.panel(g, listX, listY, listW, listH, 12);
        ScreenArt.ornamentTitle(g, "방 목록", listX + listW / 2.0, listY + 46, UiFonts.bold(28), Math.min(90, listW * 0.18));

        // 오른쪽 판: 내 이름 + 새 방 만들기 + 안내
        ScreenArt.panel(g, sideX, sideY, sideW, sideH, 12);
        int pad = 20;
        g.translate(sideX + pad, sideY + 20);
        ScreenArt.drawGlyph(g, ScreenArt.Glyph.CHAT, 22, ScreenArt.BONE_DIM);
        g.translate(-(sideX + pad), -(sideY + 20));
        ScreenArt.text(g, "새 방 만들기", sideX + pad + 32, sideY + 39, UiFonts.bold(20), ScreenArt.BONE);
        g.setColor(new Color(ScreenArt.FRAME.getRed(), ScreenArt.FRAME.getGreen(), ScreenArt.FRAME.getBlue(), 160));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new Line2D.Double(sideX + 12, sideY + 56, sideX + sideW - 12, sideY + 56));

        Font nameFont = UiFonts.bold(18);
        g.setFont(nameFont);
        FontMetrics fm = g.getFontMetrics();
        String who = welcomeName.isEmpty() ? "어서 오세요" : ScreenArt.ellipsize(welcomeName, fm, sideW - pad * 2 - 30) + " 님,";
        ScreenArt.text(g, who, sideX + pad, sideY + 92, nameFont, new Color(0xd98b8b));
        ScreenArt.text(g, "함께할 방을 고르거나 새로 만드세요.", sideX + pad, sideY + 120, UiFonts.plain(14), ScreenArt.BONE_DIM);

        int ty = formBottom + 36;
        g.setColor(new Color(ScreenArt.FRAME.getRed(), ScreenArt.FRAME.getGreen(), ScreenArt.FRAME.getBlue(), 120));
        g.draw(new Line2D.Double(sideX + 12, ty - 18, sideX + sideW - 12, ty - 18));
        String[] tips = raceMode ? new String[] {
                "끝날 때 높이가 점수 · 5분마다 새 맵!",
                "총점 1등이 우승, 방장이 [G] 로 시작해요.",
                "벽돌·나무통·쇠공, 남의 망치를 조심하세요."} : new String[] {
                "방을 두 번 누르면 바로 들어가요.",
                "한 방에 두 사람: 엄마와 아빠.",
                "꽉 찼거나 게임 중인 방은 못 들어가요.",
                "자물쇠 방은 비밀번호가 맞아야 들어가요.",
                "어둠 속에서는 서로를 놓치지 마세요."};
        Font tipFont = UiFonts.plain(14);
        g.setFont(tipFont);
        fm = g.getFontMetrics();
        for (int i = 0; i < tips.length; i++) {
            int y = ty + 8 + i * (raceMode ? 23 : 26);
            if (y > sideY + sideH - 14) break;
            g.setColor(i == tips.length - 1 ? new Color(0xc0565e) : ScreenArt.FRAME);
            g.fillOval(sideX + pad, y - 9, 6, 6);
            ScreenArt.text(g, ScreenArt.ellipsize(tips[i], fm, sideW - pad * 2 - 14), sideX + pad + 14, y,
                    tipFont, i == tips.length - 1 ? new Color(0xc0565e) : new Color(0xbdb19b));
        }
        g.dispose();
    }

    /** 내 닉네임 표시 */
    public void setMe(String nickname) {
        welcomeName = nickname != null ? nickname : "";
        repaint();
    }

    /** 방 목록 갱신 (선택해 둔 방은 그대로 선택 유지) */
    public void setRooms(List<RoomSummary> rooms) {
        RoomSummary selected = selectedRoom();
        model.setRooms(rooms != null ? rooms : List.of());
        if (selected != null) {
            for (int i = 0; i < model.rooms.size(); i++) {
                if (model.rooms.get(i).roomId() == selected.roomId()) {
                    table.getSelectionModel().setSelectionInterval(i, i);
                    break;
                }
            }
        }
        updateJoinButton();
    }

    private RoomSummary selectedRoom() {
        int row = table.getSelectedRow();
        return (row >= 0 && row < model.rooms.size()) ? model.rooms.get(row) : null;
    }

    private void updateJoinButton() {
        RoomSummary r = selectedRoom();
        joinButton.setEnabled(r != null && r.joinable());
        // 비밀번호 방을 고르면 [입장] 위에 비밀번호 칸
        boolean needPw = r != null && r.joinable() && r.locked();
        if (!needPw || r.roomId() != joinPwRoomId) joinPwField.setText("");
        joinPwRoomId = needPw ? r.roomId() : -1;
        if (joinPwField.isVisible() != needPw) {
            joinPwField.setVisible(needPw);
            doLayout();
            repaint();
        }
    }

    private void joinSelected() {
        RoomSummary r = selectedRoom();
        if (r == null || !r.joinable()) return;
        if (!r.locked()) {
            actions.joinRoom(r.roomId());
            return;
        }
        String pw = joinPwField.getText().trim();
        if (pw.isEmpty()) {
            joinPwField.requestFocusInWindow(); // 비밀번호부터 넣게
            return;
        }
        actions.joinRoom(r.roomId(), pw);
    }

    private void createRoom() {
        String name = roomNameField.getText().trim();
        if (name.length() > GameConfig.ROOM_NAME_MAX) name = name.substring(0, GameConfig.ROOM_NAME_MAX);
        String pw = createPwField.getText().trim();
        if (pw.length() > GameConfig.ROOM_PASSWORD_MAX) pw = pw.substring(0, GameConfig.ROOM_PASSWORD_MAX);
        // 이름이 비어 있으면 컨트롤러가 "닉네임의 방" 으로 만든다
        if (raceMode) actions.createRaceRoom(name, pw, raceMinutes, raceMax);
        else if (pw.isEmpty()) actions.createRoom(name);
        else actions.createRoom(name, pw);
        roomNameField.setText("");
        createPwField.setText("");
    }

    /** 방 종류 고르기 (스토리 / 경쟁) */
    void setRaceMode(boolean race) {
        raceMode = race;
        updateModeButtons();
        doLayout();
        repaint();
    }

    private void updateModeButtons() {
        storyModeButton.setBaseFill(raceMode ? new Color(0x2a201c) : ScreenArt.ROSE);
        raceModeButton.setBaseFill(raceMode ? ScreenArt.ROSE : new Color(0x2a201c));
        timeButton.setBaseFill(new Color(0x3a2a24));
        maxButton.setBaseFill(new Color(0x3a2a24));
        timeButton.setText("시간: " + raceMinutes + "분 (" + Math.max(1, raceMinutes / 5) + "스테이지)");
        maxButton.setText("인원: 최대 " + raceMax + "명");
        createButton.setText(raceMode ? "경쟁 방 만들기" : "방 만들기");
        repaint();
    }

    /** 테스트용 */
    boolean isRaceMode() {
        return raceMode;
    }

    /** 테스트용 */
    void setRaceOptions(int minutes, int max) {
        raceMinutes = minutes;
        raceMax = max;
        updateModeButtons();
    }

    /** 테스트용: [방 만들기] 누르기 */
    void clickCreate() {
        createRoom();
    }

    /** 테스트용 */
    JTextField createPasswordField() {
        return createPwField;
    }

    /** 테스트용 */
    JTextField joinPasswordField() {
        return joinPwField;
    }

    /** 테스트용: [입장] 누르기 */
    void clickJoin() {
        joinSelected();
    }

    /** 테스트용: 첫 줄 선택 */
    void selectRow(int row) {
        table.getSelectionModel().setSelectionInterval(row, row);
    }

    boolean isJoinEnabled() {
        return joinButton.isEnabled();
    }

    /** 상태 글자 */
    static String statusText(RoomSummary r) {
        if (r.race()) {
            if (r.playerCount() >= r.maxPlayers()) return "꽉 참";
            return r.playing() ? "경쟁 중 · 입장" : "대기 중 · 입장";
        }
        if (r.playing()) return "게임 중";
        if (r.playerCount() >= GameConfig.MAX_PLAYERS) return "꽉 참";
        return "입장 가능";
    }

    /** 방 목록 표의 데이터 */
    private static class RoomTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"번호", "방 이름", "인원", "상태"};
        private List<RoomSummary> rooms = new ArrayList<>();

        void setRooms(List<RoomSummary> list) {
            rooms = new ArrayList<>(list);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rooms.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int row, int col) {
            RoomSummary r = rooms.get(row);
            return switch (col) {
                case 0 -> "#" + r.roomId();
                case 1 -> r.race() ? "[경쟁 · " + r.raceMinutes() + "분] " + r.name() : r.name();
                case 2 -> r.playerCount() + "/" + r.maxPlayers();
                default -> statusText(r);
            };
        }
    }

    /** 표 칸 그리기: 못 들어가는 방은 흐리게, 상태는 색 알약으로 */
    private class RoomRenderer extends JComponent implements TableCellRenderer {
        private RoomSummary room;
        private int col;
        private String text = "";

        RoomRenderer() {
            setOpaque(false);
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int col) {
            this.room = model.rooms.get(row);
            this.col = col;
            this.text = value != null ? value.toString() : "";
            return this;
        }

        @Override
        protected void paintComponent(Graphics g0) {
            if (room == null) return;
            Graphics2D g = (Graphics2D) g0.create();
            UiStyle.smooth(g);
            int w = getWidth(), h = getHeight();
            boolean ok = room.joinable();
            if (col == 3) {
                Color base = room.race() && ok ? new Color(0x8a6a2f)
                        : room.playing() ? new Color(0xa8323c) : ok ? new Color(0x6f8a4f) : new Color(0x6a625a);
                ScreenArt.pill(g, text, 6, (h - 28) / 2.0, w - 12, 28, base, UiFonts.bold(14));
            } else {
                Font f = col == 1 ? UiFonts.bold(17) : col == 2 ? UiFonts.plain(17) : UiFonts.plain(14);
                g.setFont(f);
                FontMetrics fm = g.getFontMetrics();
                Color fg = col == 0 ? new Color(0x8f8473) : ok ? ScreenArt.BONE : new Color(0x7a7064);
                int lockW = 0;
                if (col == 1 && room.locked()) { // 비밀번호 방: 이름 앞 자물쇠
                    g.translate(8, (h - 16) / 2.0);
                    ScreenArt.drawGlyph(g, ScreenArt.Glyph.LOCK, 16, ok ? UiStyle.GOLD : new Color(0x7a7064));
                    g.translate(-8, -(h - 16) / 2.0);
                    g.setFont(f);
                    lockW = 22;
                }
                String s = col == 1 ? ScreenArt.ellipsize(text, fm, w - 16 - lockW) : text;
                int x = col == 1 ? 8 + lockW : (w - fm.stringWidth(s)) / 2;
                ScreenArt.text(g, s, x, (h - fm.getHeight()) / 2.0 + fm.getAscent(), f, fg);
            }
            g.dispose();
        }
    }
}
