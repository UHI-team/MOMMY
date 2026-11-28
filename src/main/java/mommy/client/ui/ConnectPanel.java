package mommy.client.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;

import mommy.client.api.UserActions;
import mommy.common.GameConfig;

/**
 * 접속 화면 = 게임 표지 (Grok 초안 title_mock 배치).
 * 배경: 무대 위 단추 눈 인형(bg/title.jpg). 왼쪽 어두운 자리에 MOMMY 로고와 접속 판
 * (닉네임 입력칸, 장밋빛 [접속] 버튼, 메시지 줄)을 얹는다.
 * 서버는 팀 서버(GameConfig.PUBLIC_HOST) 하나라서 플레이어에게는 서버 IP·포트 칸을 보여 주지 않는다.
 * 개발할 때 --host / --port 로 다른 서버를 주면(예: local-demo 의 127.0.0.1) 그때만 서버 IP·포트 칸이 보인다.
 * 입력값을 먼저 확인하고(닉네임 1~12자, 포트 숫자) 문제가 없으면 UserActions.connect 를 부른다.
 * 접속 결과는 컨트롤러가 showLobby(성공) 또는 showConnectScreen(실패 메시지)로 알려 준다.
 *
 * 담당: 연출·UI팀
 */
public class ConnectPanel extends JPanel {

    private static final String TAGLINE = "2인 협동 공포 등반  ·  엄마와 아빠가 아들을 찾아 나선다";
    private static final String IP_HINT = "다른 PC의 서버에 접속하려면 그 PC의 IP(예: 192.168.0.49)를 넣으세요.";
    private static final String PUBLIC_HINT = "닉네임만 정하고 [접속]을 누르면 팀 서버로 들어가요.";

    private final UserActions actions;
    private final JTextField nickField;
    private final JTextField hostField;
    private final JTextField portField;
    private final DarkButton connectButton = new DarkButton("접속", 22);
    /** 서버 IP·포트 칸을 보여 줄지 (팀 서버가 아닌 곳을 줬을 때만, 개발용) */
    private final boolean showServer;
    private final JLabel messageLabel = UiStyle.label(" ", 14);
    private final ScreenArt.Cover background = new ScreenArt.Cover("title", 0.72, 0.55f);

    /** doLayout 이 정한 자리 (paint 에서 판·로고를 같은 자리에 그린다) */
    private int cardX, cardY, cardW, cardH, logoX, logoY, logoW;

    public ConnectPanel(UserActions actions, String host, int port, String nickname) {
        super(null);
        this.actions = actions;
        setOpaque(true);
        setBackground(UiStyle.BG);

        String h = host != null && !host.isBlank() ? host.trim() : GameConfig.PUBLIC_HOST;
        int p = port > 0 ? port : GameConfig.DEFAULT_PORT;
        showServer = !(GameConfig.PUBLIC_HOST.equals(h) && p == GameConfig.DEFAULT_PORT);
        nickField = new ScreenArt.LabeledField(nickname != null ? nickname : "", ScreenArt.Glyph.PERSON, "닉네임", 72, false);
        hostField = new ScreenArt.LabeledField(h, ScreenArt.Glyph.SERVER, "서버 IP", 72, false);
        portField = new ScreenArt.LabeledField(String.valueOf(p), ScreenArt.Glyph.PLUG, "포트", 72, false);
        hostField.setVisible(showServer);
        portField.setVisible(showServer);
        connectButton.setBaseFill(ScreenArt.ROSE);
        connectButton.setAccent(UiStyle.ACCENT_LIGHT);
        connectButton.setForeground(ScreenArt.BONE);
        messageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        messageLabel.setForeground(UiStyle.ACCENT_LIGHT);

        add(nickField);
        add(hostField);
        add(portField);
        add(connectButton);
        add(messageLabel);

        connectButton.addActionListener(e -> tryConnect());
        nickField.addActionListener(e -> tryConnect());
        hostField.addActionListener(e -> tryConnect());
        portField.addActionListener(e -> tryConnect());
    }

    /** 초안 비율대로 자리 잡기: 로고는 왼쪽 위, 접속 판은 그 아래 */
    @Override
    public void doLayout() {
        int w = getWidth(), h = getHeight();
        cardW = Math.max(360, Math.min(440, (int) (w * 0.31)));
        cardX = Math.max(24, (int) (w * 0.095));
        int fieldH = 42, gap = 10, pad = 22, buttonH = 52;
        int rows = showServer ? 3 : 1; // 플레이어 화면은 닉네임 한 칸
        cardH = pad + fieldH * rows + gap * (rows - 1) + 16 + buttonH + 8 + 24 + pad - 6;
        cardY = Math.max(150, Math.min((int) (h * 0.40), h - cardH - 52));
        double aspect = ScreenArt.logoAspect();
        logoW = (int) Math.min(w * 0.45, (cardY - h * 0.05 - 34) / aspect);
        logoX = cardX - (int) (logoW * 0.07);
        logoY = (int) Math.max(8, h * 0.05);

        int fx = cardX + pad, fw = cardW - pad * 2, y = cardY + pad;
        nickField.setBounds(fx, y, fw, fieldH);
        if (showServer) {
            y += fieldH + gap;
            hostField.setBounds(fx, y, fw, fieldH);
            y += fieldH + gap;
            portField.setBounds(fx, y, fw, fieldH);
        }
        y += fieldH + 16;
        connectButton.setBounds(fx, y, fw, buttonH);
        y += buttonH + 8;
        messageLabel.setBounds(cardX + 8, y, cardW - 16, 24);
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
        showMessage(showServer ? host + ":" + port + " 에 접속하는 중…" : "서버에 접속하는 중…", false);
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

    /** 테스트용: 서버 IP·포트 칸이 보이는지 */
    boolean serverFieldsVisible() {
        return hostField.isVisible() && portField.isVisible();
    }

    /** 테스트용: 닉네임 칸 */
    JTextField nickField() {
        return nickField;
    }

    /** 배경 그림 + 로고 + 접속 판 (부품은 그 위에 그려진다) */
    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        UiStyle.smooth(g);
        int w = getWidth(), h = getHeight();
        background.paint(g, w, h);
        // 왼쪽을 조금 더 어둡게 해서 글자가 잘 보이게
        g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0, 0, 0, 120), (float) (w * 0.55), 0, new Color(0, 0, 0, 0)));
        g.fillRect(0, 0, w, h);

        BufferedImage logo = ScreenArt.logo(logoW);
        g.drawImage(logo, logoX, logoY, null);
        Font tagFont = UiFonts.plain(15);
        g.setFont(tagFont);
        FontMetrics fm = g.getFontMetrics();
        int tagY = Math.min(cardY - 14, logoY + logo.getHeight() + fm.getAscent() - 4);
        ScreenArt.text(g, TAGLINE, cardX + 4, tagY, tagFont, ScreenArt.BONE_DIM);

        ScreenArt.panel(g, cardX, cardY, cardW, cardH, 16);

        Font hintFont = UiFonts.plain(13);
        g.setFont(hintFont);
        fm = g.getFontMetrics();
        String hint = ScreenArt.ellipsize(showServer ? IP_HINT : PUBLIC_HINT, fm, Math.max(cardW, (int) (w * 0.5)));
        ScreenArt.text(g, hint, cardX + 4, cardY + cardH + 22, hintFont, new Color(0x8f8473));
        g.dispose();
    }
}
