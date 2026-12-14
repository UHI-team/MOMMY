package mommy.client.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

import mommy.client.api.UserActions;
import mommy.common.Role;
import mommy.common.SceneId;

/**
 * UI 테스트 공용 도구: 화면 없이(headless) 부품을 BufferedImage 에 그려 build/ui-preview 에 PNG 로 저장.
 * 저장된 PNG 를 열어서 글자 깨짐·뒤집힘·밝기를 눈으로 확인한다.
 *
 * 담당: 연출·UI팀
 */
final class UiTestSupport {

    static final File OUT = new File("build/ui-preview");

    private UiTestSupport() {
    }

    /** 부품을 w×h 크기로 배치하고 그린 그림 */
    static BufferedImage paint(JComponent c, int w, int h) {
        c.setSize(w, h);
        layoutAll(c);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            c.paint(g);
        } finally {
            g.dispose();
        }
        return img;
    }

    /** 화면에 붙지 않은 부품도 자식 크기가 정해지도록 위에서부터 배치 */
    static void layoutAll(Component c) {
        if (c instanceof Container cont) {
            cont.doLayout();
            for (Component child : cont.getComponents()) layoutAll(child);
        }
    }

    static File save(BufferedImage img, String name) {
        OUT.mkdirs();
        File f = new File(OUT, name + ".png");
        try {
            ImageIO.write(img, "png", f);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return f;
    }

    /** EDT 에서 실행하고 끝날 때까지 기다린다 (Swing 규칙대로) */
    static void onEdt(Runnable r) {
        try {
            SwingUtilities.invokeAndWait(r);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) throw re;
            if (cause instanceof Error err) throw err;
            throw new RuntimeException(cause);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    /** 영역 평균 밝기 (0~255) */
    static double brightness(BufferedImage img, int x0, int y0, int x1, int y1) {
        long sum = 0;
        int n = 0;
        for (int y = Math.max(0, y0); y < Math.min(img.getHeight(), y1); y += 2) {
            for (int x = Math.max(0, x0); x < Math.min(img.getWidth(), x1); x += 2) {
                int rgb = img.getRGB(x, y);
                sum += ((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff);
                n++;
            }
        }
        return n == 0 ? 0 : sum / (3.0 * n);
    }

    /** 사용자 행동을 기록만 하는 가짜 컨트롤러 */
    static class RecordingActions implements UserActions {
        // 대개편: 정상 단계의 [F]
        @Override
        public void restartRace() {
            calls.add("restartRace");
        }

        @Override
        public void createRaceRoom(String roomName, String password, int minutes, int maxPlayers) {
            calls.add("createRace " + roomName + " " + minutes + " " + maxPlayers);
        }

        @Override
        public void startRaceMatch() {
            calls.add("startRaceMatch");
        }

        @Override
        public void summitKey() {
            calls.add("summitKey");
        }

        final List<String> calls = new ArrayList<>();
        final List<SceneId> finished = new ArrayList<>();

        @Override
        public void connect(String host, int port, String nickname) {
            calls.add("connect " + host + " " + port + " " + nickname);
        }

        @Override
        public void refreshRooms() {
            calls.add("refresh");
        }

        @Override
        public void createRoom(String roomName) {
            calls.add("create " + roomName);
        }

        @Override
        public void joinRoom(int roomId) {
            calls.add("join " + roomId);
        }

        @Override
        public void createRoom(String roomName, String password) {
            calls.add("create " + roomName + " pw=" + password);
        }

        @Override
        public void joinRoom(int roomId, String password) {
            calls.add("join " + roomId + " pw=" + password);
        }

        @Override
        public void setRoomPassword(String password) {
            calls.add("password " + password);
        }

        @Override
        public void setStartPoint(mommy.common.StartPoint startPoint) {
            calls.add("start " + startPoint);
        }

        @Override
        public void leaveRoom() {
            calls.add("leave");
        }

        @Override
        public void selectRole(Role role) {
            calls.add("role " + role);
        }

        @Override
        public void setReady(boolean ready) {
            calls.add("ready " + ready);
        }

        @Override
        public void cutsceneFinished(SceneId scene) {
            finished.add(scene);
        }

        @Override
        public void requestHelp() {
            calls.add("help");
        }

        @Override
        public void acceptHelp() {
            calls.add("accept");
        }

        @Override
        public void sendChat(String text) {
            calls.add("chat " + text);
        }

        @Override
        public void quit() {
            calls.add("quit");
        }

        @Override
        public void mash() {
            calls.add("mash");
        }

        long count(String call) {
            return calls.stream().filter(call::equals).count();
        }
    }
}
