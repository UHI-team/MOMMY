package mommy.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import mommy.common.Message;
import mommy.common.Protocol;
import mommy.common.escape.EscapeMap;
import mommy.common.escape.EscapeRules;
import mommy.common.escape.FpsState;

/**
 * 3D 탈출(ESCAPE) 단계의 서버 판정. Room 을 모르고, 보내기·끝내기는 생성자로 받은 함수로만 한다.
 * (Room 은 DOOR 컷신이 끝나면 start 를 부르고, 받은 메시지를 handle 로 넘기고, 타이머에서 tick 을 부른다.)
 *
 *   start(둘)        → ESCAPE_START|열쇠자리|시작x|시작z  (열쇠 자리는 seed 로 만든 Random 으로 8곳 중 하나)
 *   FSTATE           → 마지막 위치를 기억하고 상대에게만 FSTATE|playerId|... 로 중계.
 *                      문이 열린 뒤 출구 구역(뒷골목)에 들어온 사람은 "나감"으로 기억 → 모두 나가면 onEscaped 한 번
 *   KEY_PICK         → 열쇠가 제자리에 있고, 그 사람의 마지막 FSTATE 가 열쇠에서 KEY_PICK_RADIUS 안(같은 층)이면
 *                      그 사람이 든다 → KEY_STATE|playerId
 *   DOOR_OPEN        → 열쇠를 든 사람이 출구 문에서 DOOR_OPEN_RADIUS 안(1층)이면 → EXIT_STATE|1
 *   FSWING           → 팔 휘두르기를 상대에게만 FSWING|playerId|분류|x|y|z 로 중계 (판정 없음, 소리용).
 *                      모르는 분류·이상한 좌표·마지막 위치에서 4 m 넘는 자리·SWING_RELAY_MIN_MS 보다 잦은 것은 버린다
 *   playerLeft       → 그 사람이 열쇠를 들고 있었으면 제자리로 (KEY_STATE|0). 남은 사람이 모두 나간 상태면 끝
 *   tick             → 인형·해피 박사 추격 (EscapeChase): 열쇠 전엔 인형 셋이 느리게, 열쇠를 집으면 광란(박사 등장).
 *                      누가 잡히면 ESCAPE_CAUGHT → 둘 다 시작 자리, 열쇠 제자리(KEY_STATE|0), 문 다시 잠김(EXIT_STATE|0)
 *
 * 스레드: 동기화하지 않는다. Room 처럼 락을 쥔 쪽에서 부른다 (Room 의 메서드는 모두 synchronized).
 * 거리 판정은 클라이언트가 보낸 마지막 FSTATE 로 한다. 이상한 값(NaN, 맵 밖)은 버린다.
 *
 * 담당: 이성수(서버·판정)
 */
public class EscapePhase {

    private final Consumer<String> sendAll;
    private final BiConsumer<Integer, String> sendToOthers;
    private final Runnable onEscaped;
    private final Random random;
    private final EscapeMap map = EscapeMap.get();

    /** 이 단계에 있는 사람 (들어온 순서) */
    private final Set<Integer> players = new LinkedHashSet<>();
    /** 사람마다 마지막으로 받은 FSTATE */
    private final Map<Integer, FpsState> last = new HashMap<>();
    /** 출구 구역에 들어간 사람 */
    private final Set<Integer> escaped = new HashSet<>();

    private boolean running;
    private boolean finished;
    private int keySpot = -1;
    /** 열쇠를 든 사람 (0 = 제자리) */
    private int keyHolder;
    private boolean exitOpen;
    private final EscapeChase chase;
    private boolean chaseEnabled = true;
    /** 마지막으로 잡은 추격자 종류 (로그·균형 시험) */
    private String lastCaughtBy = "";
    /** 마지막 tick 시각 (handle 에는 시각이 안 들어와서 열쇠 집은 시각으로 쓴다) */
    private long lastNow;
    /** 사람마다 마지막으로 중계한 FSWING 시각 (ms, 도배 막기) */
    private final Map<Integer, Long> lastSwingMs = new HashMap<>();
    /** FSWING 간격을 재는 시계 (ms). 테스트가 바꿀 수 있다 */
    private java.util.function.LongSupplier clock = System::currentTimeMillis;

    /**
     * @param sendAll      방 안 모두에게 보내기
     * @param sendToOthers (보낸 사람 playerId, 메시지) → 그 사람을 뺀 나머지에게 보내기
     * @param onEscaped    모두 출구 구역에 들어갔을 때 한 번 (흐름 팀이 ENDING 을 튼다)
     * @param seed         열쇠 자리·인형 움직임을 정하는 난수 씨앗 (테스트는 고정 값)
     */
    public EscapePhase(Consumer<String> sendAll, BiConsumer<Integer, String> sendToOthers, Runnable onEscaped, long seed) {
        this.sendAll = sendAll;
        this.sendToOthers = sendToOthers;
        this.onEscaped = onEscaped;
        this.random = new Random(mix(seed));
        this.chase = new EscapeChase(map, new Random(mix(seed + 1)));
    }

    /** 추격을 켜고 끈다 (기본 켬, 테스트·혼자 시험용). 끄면 tick 이 아무것도 하지 않는다 */
    public void setChaseEnabled(boolean on) {
        chaseEnabled = on;
    }

    // ==================================================================
    // Room 이 부르는 것
    // ==================================================================

    /** 탈출 시작: 상태를 비우고 열쇠 자리를 고른 뒤 ESCAPE_START 를 모두에게 */
    public void start(List<Integer> playerIds) {
        players.clear();
        players.addAll(playerIds);
        last.clear();
        lastSwingMs.clear();
        escaped.clear();
        keyHolder = 0;
        exitOpen = false;
        finished = false;
        running = true;
        keySpot = random.nextInt(map.keySpots().size());
        chase.reset();
        log("시작: 사람 " + players + ", 열쇠 자리 " + keySpot + " (" + map.keySpot(keySpot).label() + ")");
        sendAll.accept(Protocol.escapeStart(keySpot, EscapeMap.START_X, EscapeMap.START_Z));
    }

    /**
     * ESCAPE 메시지 처리. FSTATE·KEY_PICK·DOOR_OPEN·FSWING 이면 (단계가 끝났거나 모르는 사람이어도) true,
     * 그 밖의 명령이면 false (Room 이 다른 곳으로 넘긴다).
     */
    public boolean handle(int playerId, Message m) {
        switch (m.command()) {
            case Protocol.FSTATE -> onFstate(playerId, m);
            case Protocol.KEY_PICK -> onKeyPick(playerId);
            case Protocol.DOOR_OPEN -> onDoorOpen(playerId);
            case Protocol.FSWING -> onSwing(playerId, m);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** 서버 타이머 (Room 의 0.1초 tick): 인형·박사 추격 */
    public void tick(long nowMs) {
        lastNow = nowMs;
        if (!running || !chaseEnabled) return;
        Set<Integer> inside = new LinkedHashSet<>(players);
        inside.removeAll(escaped);
        EscapeChase.Event ev = chase.tick(nowMs, last, inside);
        for (String line : chase.takeMessages()) sendAll.accept(line);
        if (ev != null && ev.caughtPlayerId() != 0) {
            lastCaughtBy = ev.byKind();
            caught(ev.caughtPlayerId());
        }
    }

    /** 사람이 나감·끊김 */
    public void playerLeft(int playerId) {
        if (!players.remove(playerId)) return;
        last.remove(playerId);
        escaped.remove(playerId);
        log("나감: " + playerId);
        if (keyHolder == playerId) {
            keyHolder = 0;
            chase.keyReturned();
            if (running) sendAll.accept(Protocol.keyState(0));
        }
        if (players.isEmpty()) {
            running = false;
            return;
        }
        checkAllEscaped();
    }

    // ==================================================================
    // 메시지별 처리
    // ==================================================================

    private void onFstate(int playerId, Message m) {
        if (!running || !players.contains(playerId)) return;
        FpsState s;
        try {
            s = Protocol.parseClientFstate(m);
        } catch (IllegalArgumentException e) {
            return; // 초당 30번 오는 메시지라 로그 없이 버린다
        }
        if (!plausible(s)) return;
        s = new FpsState(s.x(), s.y(), s.z(), FpsState.wrapDegrees(s.yaw()),
                Math.max(-EscapeRules.PITCH_LIMIT, Math.min(EscapeRules.PITCH_LIMIT, s.pitch())));
        last.put(playerId, s);
        sendToOthers.accept(playerId, Protocol.relayFstate(playerId, s));
        if (exitOpen && !escaped.contains(playerId) && EscapeMap.inExitZone(s.x(), s.y(), s.z())) {
            escaped.add(playerId);
            log(playerId + " 밖으로 나옴 (" + escaped.size() + "/" + players.size() + ")");
            checkAllEscaped();
        }
    }

    private void onKeyPick(int playerId) {
        if (!running || !players.contains(playerId)) return;
        if (keyHolder != 0) {
            log("KEY_PICK 무시: 이미 " + keyHolder + " 이(가) 들고 있음");
            return;
        }
        FpsState s = last.get(playerId);
        EscapeMap.KeySpot k = map.keySpot(keySpot);
        if (s == null || k == null) return;
        double d = s.horizontalDistance(k.x(), k.z());
        if (d > EscapeRules.KEY_PICK_RADIUS || Math.abs(s.y() - k.y()) > EscapeRules.SAME_FLOOR_DY) {
            log(String.format(Locale.ROOT, "KEY_PICK 무시: %d 이(가) 열쇠에서 %.2f m (높이 차 %.2f)", playerId, d, s.y() - k.y()));
            return;
        }
        keyHolder = playerId;
        log("열쇠 주움: " + playerId + " → 곧 광란 (박사 등장)");
        sendAll.accept(Protocol.keyState(playerId));
        if (chaseEnabled) chase.keyPicked(playerId, lastNow);
    }

    private void onDoorOpen(int playerId) {
        if (!running || !players.contains(playerId) || exitOpen) return;
        if (playerId != keyHolder) {
            log("DOOR_OPEN 무시: " + playerId + " 은(는) 열쇠가 없음");
            return;
        }
        FpsState s = last.get(playerId);
        if (s == null) return;
        double d = s.horizontalDistance(EscapeMap.doorX(), EscapeMap.doorZ());
        if (d > EscapeRules.DOOR_OPEN_RADIUS || EscapeMap.levelOf(s.y()) != EscapeMap.F1) {
            log(String.format(Locale.ROOT, "DOOR_OPEN 무시: 문에서 %.2f m", d));
            return;
        }
        exitOpen = true;
        log("출구 문 열림 (" + playerId + ")");
        sendAll.accept(Protocol.exitState(true));
    }

    /** 팔 휘두르기: 상대에게만 중계 (게임 판정 없음). 이상하거나 너무 잦으면 버린다 */
    private void onSwing(int playerId, Message m) {
        if (!running || !players.contains(playerId)) return;
        String kind;
        double x, y, z;
        try {
            kind = m.arg(0);
            x = m.doubleArg(1);
            y = m.doubleArg(2);
            z = m.doubleArg(3);
        } catch (RuntimeException e) {
            return;
        }
        if (!EscapeRules.SWING_KINDS.contains(kind) || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
        FpsState s = last.get(playerId);
        if (s == null || Math.hypot(x - s.x(), z - s.z()) > 4.0 || Math.abs(y - s.y()) > 4.0) return; // 주먹은 1.5 m 밖에 안 닿는다
        long now = clock.getAsLong();
        Long prev = lastSwingMs.get(playerId);
        if (prev != null && now - prev < EscapeRules.SWING_RELAY_MIN_MS) return;
        lastSwingMs.put(playerId, now);
        sendToOthers.accept(playerId, Protocol.relayFswing(playerId, kind, x, y, z));
    }

    /** 테스트용: FSWING 간격 시계 바꾸기 */
    void setClock(java.util.function.LongSupplier c) {
        clock = c;
    }

    /** 누가 잡힘 → 둘 다 시작 자리로, 열쇠는 제자리로, 문은 다시 잠김 (추격자는 EscapeChase 가 조용한 상태로 되돌림) */
    private void caught(int playerId) {
        log("잡힘: " + playerId + " (" + lastCaughtBy + ") → 둘 다 처음 자리로, 열쇠 제자리");
        sendAll.accept(Protocol.escapeCaught(playerId));
        last.clear();          // 옛 위치로 다시 잡히지 않게 (곧 시작 자리 FSTATE 가 온다)
        escaped.clear();
        if (keyHolder != 0) {
            keyHolder = 0;
            sendAll.accept(Protocol.keyState(0));
        }
        if (exitOpen) {
            exitOpen = false;
            sendAll.accept(Protocol.exitState(false));
        }
    }

    private void checkAllEscaped() {
        if (!running || finished || players.isEmpty() || !escaped.containsAll(players)) return;
        finished = true;
        running = false;
        log("모두 탈출");
        onEscaped.run();
    }

    /**
     * 씨앗 섞기 (MurmurHash3 fmix64). java.util.Random 은 1, 2, 3 처럼 붙은 씨앗의 첫 값이 거의 같아서
     * (방 번호·시각을 씨앗으로 쓰면 열쇠가 늘 같은 자리) 한 번 흩어서 넣는다.
     */
    static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    /** 좌표가 맵 근처의 유한한 값인지 */
    private static boolean plausible(FpsState s) {
        if (!s.isFinite()) return false;
        double slack = EscapeRules.POSITION_SLACK;
        return s.x() >= -slack && s.x() <= EscapeMap.W + slack
                && s.z() >= -slack && s.z() <= EscapeMap.H + slack
                && s.y() >= EscapeMap.B1_FLOOR - slack && s.y() <= EscapeMap.OUTSIDE_H + slack;
    }

    // ==================================================================
    // 조회 (테스트·로그)
    // ==================================================================

    public boolean isRunning() {
        return running;
    }

    public boolean isFinished() {
        return finished;
    }

    public int keySpot() {
        return keySpot;
    }

    public int keyHolder() {
        return keyHolder;
    }

    public boolean isExitOpen() {
        return exitOpen;
    }

    public Set<Integer> escapedPlayers() {
        return Set.copyOf(escaped);
    }

    /** 지금 추격자들 (테스트용 복사본) */
    List<EscapeChase.Chaser> chasers() {
        return new ArrayList<>(chase.chasers());
    }

    EscapeChase chase() {
        return chase;
    }

    String lastCaughtBy() {
        return lastCaughtBy;
    }

    private static void log(String msg) {
        System.out.println("[escape] " + msg);
    }
}
