package mommy.server;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import mommy.common.Message;

/**
 * 3D 1인칭 탈출 단계 (ESCAPE) — 임시 버전.
 *
 * 진짜 EscapePhase 는 3D 팀이 만든다(열쇠 자리 고르기, FSTATE 중계, 열쇠·문 판정, 둘 다 출구에 들어가면 탈출).
 * 흐름 팀은 같은 이름·같은 생성자·같은 메서드로 이 임시 버전을 만들어 Room 에 연결해 두었다. 팀장이 브랜치를 합칠 때
 * 3D 팀의 파일로 바뀐다(Room·UserService 쪽 연결은 그대로).
 *
 * 임시 버전이 하는 일
 *   start      : ESCAPE_START|0|0|0 을 둘에게
 *   FSTATE     : 보낸 사람을 뺀 사람에게 FSTATE|playerId|... 로 그대로 넘김 (맞는지 확인은 안 함)
 *   KEY_PICK   : 무시
 *   DOOR_OPEN  : 바로 탈출(onEscaped). Room 이 CLEAR → SCENE_PLAY|ENDING 을 보낸다
 *
 * 동시성: Room 의 락 안에서만 불린다. 메시지 이름은 명세 3장 그대로 문자열로 쓴다(Protocol 상수는 3D 팀이 추가).
 *
 * 담당: 3D 1인칭 팀 (임시 버전: 흐름 팀)
 */
public class EscapePhase {

    private final Consumer<String> sendAll;
    private final BiConsumer<Integer, String> sendToOthers;
    private final Runnable onEscaped;
    private final List<Integer> players = new ArrayList<>();
    private boolean escaped;

    /**
     * @param sendAll      방 안 모두에게
     * @param sendToOthers (보낸 사람 playerId, 메시지) → 그 사람을 뺀 모두에게
     * @param onEscaped    둘 다 탈출했을 때 한 번 (Room 이 CLEAR → SCENE_PLAY|ENDING)
     * @param seed         열쇠 자리를 고를 난수 씨앗 (임시 버전은 안 씀)
     */
    public EscapePhase(Consumer<String> sendAll, BiConsumer<Integer, String> sendToOthers, Runnable onEscaped, long seed) {
        this.sendAll = sendAll;
        this.sendToOthers = sendToOthers;
        this.onEscaped = onEscaped;
    }

    /** 탈출 단계 시작: ESCAPE_START|열쇠자리|시작x|시작z (임시: 0|0|0) */
    public void start(List<Integer> playerIds) {
        players.clear();
        players.addAll(playerIds);
        escaped = false;
        sendAll.accept("ESCAPE_START|0|0|0");
    }

    /**
     * FSTATE / KEY_PICK / DOOR_OPEN 하나.
     * @return 이 단계의 명령이었으면 true
     */
    public boolean handle(int playerId, Message m) {
        switch (m.command()) {
            case "FSTATE" -> {
                String rest = m.raw().substring(m.command().length()); // "|x|y|z|yaw|pitch"
                sendToOthers.accept(playerId, "FSTATE|" + playerId + rest);
            }
            case "KEY_PICK" -> {
                // 임시 버전: 열쇠 없음
            }
            case "DOOR_OPEN" -> {
                if (!escaped) {
                    escaped = true;
                    onEscaped.run();
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** 서버 타이머 (0.1초마다). 임시 버전은 할 일 없음 */
    public void tick(long nowMs) {
        // 임시 버전: 추격 없음
    }

    /** 나간 사람 정리 */
    public void playerLeft(int playerId) {
        players.remove(Integer.valueOf(playerId));
    }
}
