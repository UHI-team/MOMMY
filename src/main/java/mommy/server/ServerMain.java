package mommy.server;

import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import mommy.common.GameConfig;
import mommy.common.RoomSummary;

/**
 * 서버 실행 진입점.
 *
 * 옵션
 *   --port N             포트 (기본 30000)
 *   --nogui              로그 창 없이 콘솔에만 로그
 *   --threat-seconds N   박사의 인형 정체 시간(초) (기본 45, 시연할 때 짧게)
 *
 * 예) ./gradlew runServer --args="--port 30000 --nogui --threat-seconds 10"
 *
 * 기본은 수업 예제처럼 로그 창(ServerWindow)을 띄우고 바로 서버를 시작한다.
 * 화면이 없는 환경(GraphicsEnvironment.isHeadless())이면 저절로 콘솔 모드가 된다.
 * 로그는 어느 모드든 콘솔에도 찍힌다.
 *
 * 담당: 서버팀
 */
public class ServerMain {

    public static void main(String[] args) {
        int port = GameConfig.DEFAULT_PORT;
        int threatSeconds = GameConfig.THREAT_IDLE_SECONDS;
        boolean gui = true;
        // 경쟁 모드 최고 기록 파일 (서버를 다시 켜도 남게). 기본은 홈 폴더
        int raceStageSeconds = 0;
        String recordsFile = java.nio.file.Paths.get(System.getProperty("user.home"), "mommy-records.txt").toString();

        // ---- 옵션 읽기 ----
        try {
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--port" -> port = intOption(args, ++i, "--port");
                    case "--nogui" -> gui = false;
                    case "--threat-seconds" -> threatSeconds = intOption(args, ++i, "--threat-seconds");
                    case "--race-stage-seconds" -> raceStageSeconds = intOption(args, ++i, "--race-stage-seconds");
                    case "--records" -> {
                        if (++i >= args.length) throw new IllegalArgumentException("--records 뒤에 파일 경로");
                        recordsFile = args[i];
                    }
                    case "--help", "-h" -> {
                        printUsage();
                        return;
                    }
                    default -> throw new IllegalArgumentException("모르는 옵션: " + args[i]);
                }
            }
            if (port < 0 || port > 65535) throw new IllegalArgumentException("포트는 0~65535");
            if (threatSeconds < 1) throw new IllegalArgumentException("--threat-seconds 는 1 이상");
        } catch (IllegalArgumentException e) { // 숫자가 아님, 값이 빠짐, 모르는 옵션
            System.err.println("옵션 오류: " + e.getMessage());
            printUsage();
            System.exit(2);
            return;
        }
        if (gui && GraphicsEnvironment.isHeadless()) {
            System.out.println("화면이 없는 환경이라 콘솔 모드로 실행합니다");
            gui = false;
        }

        ServerLog log = new ServerLog(); // 콘솔에는 항상 찍는다
        GameServer server = new GameServer(port, threatSeconds, log);
        if (raceStageSeconds > 0) server.setRaceStageMs(raceStageSeconds * 1000L);
        server.setRecordsFile(recordsFile.equals("-") ? null : java.nio.file.Paths.get(recordsFile));

        if (gui) {
            ServerWindow window = createWindow(server);
            log.addListener(window::appendLog);
        }

        try {
            server.start();
        } catch (IOException e) {
            log.log("서버를 시작하지 못했습니다 (포트 " + port + "): " + e.getMessage());
            if (gui) {
                JOptionPane.showMessageDialog(null, "서버 시작 실패 (포트 " + port + ")\n" + e.getMessage(),
                        "MOMMY 서버", JOptionPane.ERROR_MESSAGE);
            }
            System.exit(1);
            return;
        }
        // Ctrl+C 로 끌 때도 접속한 사람들의 소켓을 닫고 끝낸다
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "ServerShutdown"));

        if (!gui) {
            runConsole(server);
        }
        // main 이 끝나도 AcceptServer 스레드(데몬 아님)와 Swing 창이 살아 있어서 서버는 계속 돈다
    }

    /** 로그 창을 EDT 에서 만들고 띄운다 */
    private static ServerWindow createWindow(GameServer server) {
        ServerWindow[] holder = new ServerWindow[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                holder[0] = new ServerWindow(server);
                holder[0].setVisible(true);
            });
        } catch (InterruptedException | InvocationTargetException e) {
            throw new IllegalStateException("서버 창을 만들지 못했습니다", e);
        }
        return holder[0];
    }

    /**
     * 콘솔 모드: 표준 입력으로 간단한 명령을 받는다.
     *   status : 접속자 수와 방 목록
     *   quit   : 서버 끄기
     * 표준 입력이 없으면(EOF) 그냥 돌아간다. 서버는 계속 돈다.
     */
    private static void runConsole(GameServer server) {
        System.out.println("콘솔 명령: status (접속·방 보기), quit (서버 끄기)");
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                switch (line.trim().toLowerCase()) {
                    case "status" -> printStatus(server);
                    case "quit", "exit" -> {
                        System.exit(0); // 종료 훅이 server.stop() 을 부른다
                        return;
                    }
                    case "" -> {
                    }
                    default -> System.out.println("모르는 명령입니다. status 또는 quit");
                }
            }
        } catch (IOException e) {
            // 표준 입력을 못 읽어도 서버는 계속 돈다
        }
    }

    private static void printStatus(GameServer server) {
        System.out.println("접속 " + server.getConnectionCount() + "명, 로그인 " + server.getPlayerCount() + "명");
        for (RoomSummary r : server.getRoomSummaries()) {
            System.out.println("  " + r.roomId() + ". " + r.name() + " (" + r.playerCount() + "/"
                    + GameConfig.MAX_PLAYERS + ")" + (r.playing() ? " 게임 중" : " 대기"));
        }
    }

    /** args[i] 를 정수로 읽는다. 값이 없거나 숫자가 아니면 IllegalArgumentException */
    private static int intOption(String[] args, int i, String name) {
        if (i >= args.length) {
            throw new IllegalArgumentException(name + " 다음에 숫자가 필요합니다");
        }
        try {
            return Integer.parseInt(args[i]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " 값이 숫자가 아닙니다: " + args[i]);
        }
    }

    private static void printUsage() {
        System.out.println("""
                사용법: ServerMain [--port N] [--nogui] [--threat-seconds N] [--records 파일] [--race-stage-seconds N]
                  --port N             포트 (기본 %d)
                  --nogui              로그 창 없이 콘솔만
                  --threat-seconds N   박사의 인형 정체 시간(초) (기본 %d)
                  --records 파일       경쟁 모드 최고 총점 파일 (기본 ~/mommy-records.txt, - 면 저장 안 함)
                  --race-stage-seconds N  경쟁 스테이지 길이(초, 기본 300) — 시연·시험용
                """.formatted(GameConfig.DEFAULT_PORT, GameConfig.THREAT_IDLE_SECONDS));
    }
}
