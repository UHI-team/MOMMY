package mommy.server;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 서버 로그. 한 줄 앞에 시각을 붙여 콘솔에 찍고, 등록된 곳(서버 로그 창)에도 넘겨 준다.
 *
 * 여러 스레드(접속 스레드, 사용자 스레드, 타이머)가 동시에 부르므로
 * 받는 쪽 목록은 CopyOnWriteArrayList 를 쓴다(읽기가 많고 등록은 처음 한 번뿐).
 *
 * 담당: 서버팀
 */
public class ServerLog {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final boolean console;
    private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();

    /** 콘솔에도 찍는 로그 */
    public ServerLog() {
        this(true);
    }

    /** @param console true 면 System.out 에도 찍는다 */
    public ServerLog(boolean console) {
        this.console = console;
    }

    /** 로그 한 줄을 받을 곳을 추가한다 (예: 서버 로그 창) */
    public void addListener(Consumer<String> listener) {
        listeners.add(listener);
    }

    public void log(String message) {
        String line = "[" + LocalTime.now().format(TIME) + "] " + message;
        if (console) {
            System.out.println(line);
        }
        for (Consumer<String> l : listeners) {
            l.accept(line);
        }
    }
}
