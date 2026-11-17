package mommy.client.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;

/**
 * 접속 화면 (화면초안 ①의 위쪽): 닉네임, 서버 IP, 포트, [접속], 메시지 줄.
 * 입력값을 먼저 확인하고(닉네임 1~12자, 포트 숫자) 문제가 없으면 UserActions.connect 를 부른다.
 * 접속 결과는 컨트롤러가 showLobby(성공) 또는 showConnectScreen(실패 메시지)로 알려 준다.
 *
 * 담당: 연출·UI팀
 */
public class ConnectPanel extends JPanel {

    private final UserActions actions;
    private final JTextField nickField;
    private final JTextField hostField;
    private final JTextField portField;
    private final DarkButton connectButton = new DarkButton("접속", 22);
    private final JLabel messageLabel = UiStyle.label(" ", 15);

    public ConnectPanel(UserActions actions, String host, int port, String nickname) {
        super(new GridBagLayout());
        this.actions = actions;
        setOpaque(true);
        setBackground(UiStyle.BG);

        nickField = UiStyle.field(nickname != null ? nickname : "", 16);
        hostField = UiStyle.field(host != null ? host : GameConfig.DEFAULT_HOST, 16);
        portField = UiStyle.field(String.valueOf(port > 0 ? port : GameConfig.DEFAULT_PORT), 16);

        JPanel card = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                UiStyle.smooth(g);
                g.setColor(new Color(20, 16, 24, 225));
                g.fill(new RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, 22, 22));
                g.setColor(UiStyle.BORDER);
                g.draw(new RoundRectangle2D.Double(0, 0, getWidth() - 1, getHeight() - 1, 22, 22));
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(26, 34, 26, 34));

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 6, 6, 6);
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 3;
        c.anchor = GridBagConstraints.WEST;
        JLabel title = UiStyle.title("MOMMY", 56);
        title.setForeground(UiStyle.ACCENT_LIGHT);
        card.add(title, c);
        c.gridy++;
        card.add(UiStyle.hint("2인 협동 공포 등반  ·  엄마와 아빠가 아들을 찾아 나선다"), c);

        c.gridwidth = 1;
        addRow(card, c, 2, "닉네임", nickField);
        addRow(card, c, 3, "서버 IP", hostField);
        addRow(card, c, 4, "포트", portField);

        c.gridx = 2;
        c.gridy = 2;
        c.gridheight = 3;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(6, 16, 6, 6);
        connectButton.setPreferredSize(new Dimension(130, 130));
        connectButton.setAccent(UiStyle.ACCENT_LIGHT);
        card.add(connectButton, c);

        c.gridx = 0;
        c.gridy = 5;
        c.gridheight = 1;
        c.gridwidth = 3;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(14, 6, 2, 6);
        messageLabel.setForeground(UiStyle.ACCENT_LIGHT);
        card.add(messageLabel, c);
        c.gridy = 6;
        c.insets = new Insets(2, 6, 0, 6);
        card.add(UiStyle.hint("다른 PC의 서버에 접속하려면 그 PC의 IP(예: 192.168.0.49)를 넣으세요."), c);

        add(card);

        connectButton.addActionListener(e -> tryConnect());
        nickField.addActionListener(e -> tryConnect());
        hostField.addActionListener(e -> tryConnect());
        portField.addActionListener(e -> tryConnect());
    }

    private static void addRow(JPanel card, GridBagConstraints c, int row, String name, JTextField field) {
        c.gridx = 0;
        c.gridy = row;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(6, 6, 6, 12);
        JLabel l = UiStyle.label(name, 16);
        l.setForeground(UiStyle.TEXT_DIM);
        card.add(l, c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(6, 6, 6, 6);
        field.setPreferredSize(new Dimension(260, 38));
        card.add(field, c);
    }

    /** 입력값 확인 후 접속 요청 */
    private void tryConnect() {
        if (!connectButton.isEnabled()) return;
        String nick = nickField.getText().trim();
        String host = hostField.getText().trim();
        String portText = portField.getText().trim();
        if (nick.isEmpty() || nick.length() > GameConfig.NICKNAME_MAX) {
            showMessage("닉네임은 1~" + GameConfig.NICKNAME_MAX + "자로 정해 주세요.", true);
            return;
        }
        if (nick.contains("|")) {
            showMessage("닉네임에 '|' 는 쓸 수 없어요.", true);
            return;
        }
        if (host.isEmpty()) {
            showMessage("서버 IP를 넣어 주세요.", true);
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portText);
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            showMessage("포트는 1~65535 사이 숫자예요.", true);
            return;
        }
        connectButton.setEnabled(false);
        connectButton.setText("접속 중");
        showMessage(host + ":" + port + " 에 접속하는 중…", false);
        actions.connect(host, port, nick);
    }

    /** showConnectScreen 때: 메시지를 보여 주고 다시 누를 수 있게 */
    public void reset(String message) {
        connectButton.setEnabled(true);
        connectButton.setText("접속");
        showMessage(message, true);
    }

    private void showMessage(String message, boolean error) {
        messageLabel.setForeground(error ? UiStyle.ACCENT_LIGHT : UiStyle.GOLD);
        messageLabel.setText(message == null || message.isBlank() ? " " : message);
    }

    String messageText() {
        return messageLabel.getText();
    }

    /** 배경: 어두운 그라데이션 + 오른쪽 구석의 인형 실루엣 (빛나는 눈) */
    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        g.setPaint(new GradientPaint(0, 0, new Color(0x120e16), 0, h, new Color(0x050407)));
        g.fillRect(0, 0, w, h);
        double dollH = h * 0.42;
        DollArt.draw(g, w - dollH * 0.45, h - dollH * 0.42, dollH, 0.12, 0.65, true, false);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h / 2.0), (float) (Math.max(w, h) * 0.7),
                new float[]{0f, 1f}, new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 200)}));
        g.fillRect(0, 0, w, h);
        g.dispose();
    }
}
