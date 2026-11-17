package mommy.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;
import mommy.common.RoomSummary;

/**
 * 로비 화면: 방 목록(번호·이름·인원·상태), [새로고침], 방 이름 + [방 만들기], [입장](더블클릭도 됨).
 * 꽉 찼거나 게임 중인 방은 흐리게 표시하고 들어갈 수 없게 막는다.
 *
 * 담당: 연출·UI팀
 */
public class LobbyPanel extends JPanel {

    private final UserActions actions;
    private final JLabel welcome = UiStyle.label(" ", 16);
    private final RoomTableModel model = new RoomTableModel();
    private final JTable table;
    private final JTextField roomNameField = UiStyle.field("", 18);
    private final DarkButton refreshButton = new DarkButton("새로고침", 15);
    private final DarkButton createButton = new DarkButton("방 만들기", 15);
    private final DarkButton joinButton = new DarkButton("입장", 18);

    public LobbyPanel(UserActions actions) {
        super(new BorderLayout(0, 16));
        this.actions = actions;
        setBackground(UiStyle.BG);
        setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        // 위: 제목 + 환영 + 새로고침
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JPanel titles = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        titles.setOpaque(false);
        titles.add(UiStyle.title("로비", 30));
        titles.add(Box.createHorizontalStrut(18));
        welcome.setForeground(UiStyle.TEXT_DIM);
        titles.add(welcome);
        top.add(titles, BorderLayout.WEST);
        top.add(refreshButton, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        // 가운데: 방 목록 표
        table = new JTable(model) {
            @Override
            protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                if (getRowCount() == 0) {
                    Graphics2D g = (Graphics2D) g0.create();
                    UiStyle.smooth(g);
                    g.setFont(UiFonts.plain(16));
                    g.setColor(UiStyle.TEXT_DIM);
                    String s = "아직 방이 없어요. 아래에서 방을 만들어 보세요.";
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString(s, (getWidth() - fm.stringWidth(s)) / 2, Math.max(60, getHeight() / 2));
                    g.dispose();
                }
            }
        };
        table.setFillsViewportHeight(true);
        table.setRowHeight(34);
        table.setFont(UiFonts.plain(16));
        table.getTableHeader().setFont(UiFonts.bold(14));
        table.getTableHeader().setReorderingAllowed(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setShowVerticalLines(false);
        table.setDefaultRenderer(Object.class, new RoomRenderer());
        int[] widths = {70, 560, 90, 130}; // 번호, 방 이름, 인원, 상태 (남는 폭은 방 이름이 가져감)
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            if (i != 1) table.getColumnModel().getColumn(i).setMinWidth(widths[i]);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.setColumnHeaderView(table.getTableHeader()); // 화면에 붙기 전(미리보기 PNG)에도 머리줄이 보이게
        scroll.setBorder(BorderFactory.createLineBorder(UiStyle.BORDER));
        scroll.getViewport().setBackground(UiStyle.FIELD);
        add(scroll, BorderLayout.CENTER);

        // 아래: 방 만들기 + 입장
        JPanel bottom = new JPanel(new BorderLayout(12, 0));
        bottom.setOpaque(false);
        JPanel create = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        create.setOpaque(false);
        JLabel nameLabel = UiStyle.label("새 방 이름", 15);
        nameLabel.setForeground(UiStyle.TEXT_DIM);
        create.add(nameLabel);
        create.add(roomNameField);
        create.add(createButton);
        bottom.add(create, BorderLayout.WEST);
        joinButton.setAccent(UiStyle.ACCENT_LIGHT);
        joinButton.setEnabled(false);
        bottom.add(joinButton, BorderLayout.EAST);
        add(bottom, BorderLayout.SOUTH);

        refreshButton.addActionListener(e -> actions.refreshRooms());
        createButton.addActionListener(e -> createRoom());
        roomNameField.addActionListener(e -> createRoom());
        joinButton.addActionListener(e -> joinSelected());
        table.getSelectionModel().addListSelectionListener(e -> updateJoinButton());
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) joinSelected();
            }
        });
    }

    /** 내 닉네임 표시 */
    public void setMe(String nickname) {
        welcome.setText(nickname + " 님, 함께할 방을 고르거나 새로 만드세요.");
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
    }

    private void joinSelected() {
        RoomSummary r = selectedRoom();
        if (r != null && r.joinable()) actions.joinRoom(r.roomId());
    }

    private void createRoom() {
        String name = roomNameField.getText().trim();
        if (name.length() > GameConfig.ROOM_NAME_MAX) name = name.substring(0, GameConfig.ROOM_NAME_MAX);
        actions.createRoom(name); // 비어 있으면 컨트롤러가 "닉네임의 방" 으로 만든다
        roomNameField.setText("");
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
                case 1 -> r.name();
                case 2 -> r.playerCount() + " / " + GameConfig.MAX_PLAYERS;
                default -> statusText(r);
            };
        }
    }

    /** 표 칸 그리기: 못 들어가는 방은 흐리게, 상태는 색으로 */
    private class RoomRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, value, selected, false, row, col);
            RoomSummary r = model.rooms.get(row);
            setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            setHorizontalAlignment(col == 1 ? SwingConstants.LEFT : SwingConstants.CENTER);
            setBackground(selected ? new Color(0x4a2430) : (row % 2 == 0 ? UiStyle.FIELD : new Color(0x1b1720)));
            Color fg = r.joinable() ? UiStyle.TEXT : new Color(0x6a6270);
            if (col == 3) fg = r.playing() ? UiStyle.ACCENT_LIGHT : r.joinable() ? UiStyle.OK : new Color(0x7a7280);
            setForeground(fg);
            setFont(col == 1 ? UiFonts.bold(16) : UiFonts.plain(15));
            return this;
        }
    }
}
