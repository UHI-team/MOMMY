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
 *   start(둘)        → ESCAPE_START|열쇠0자리|시작x|시작z|열쇠1자리  (열쇠 둘: 1층 후보 중 하나, 지하 후보 중 하나)
 *   FSTATE           → 마지막 위치를 기억하고 상대에게만 FSTATE|playerId|... 로 중계.
 *                      문이 열린 뒤 출구 구역(뒷골목)에 들어온 사람은 "나감"으로 기억 → 모두 나가면 onEscaped 한 번
 *   KEY_PICK|i       → 그 열쇠가 제자리에 있고, 그 사람의 마지막 FSTATE 가 열쇠에서 KEY_PICK_RADIUS 안(같은 층)이면
 *                      그 사람이 든다 → KEY_STATE|playerId|i  (번호가 없으면 닿는 것 중 가장 가까운 열쇠)
 *                      열쇠가 하나씩 나올 때마다 건물이 깨어난다 (EscapeChase: 하나 → 인형이 늘고 빨라짐, 둘 → 해피 박사)
 *   DOOR_OPEN        → 열쇠를 든 사람이 출구 문에서 DOOR_OPEN_RADIUS 안(1층)이면 든 열쇠를 자물쇠에 꽂는다 → KEY_STATE|-1|i.
 *                      자물쇠 둘이 다 차면 → EXIT_STATE|1
 *   FSWING           → 팔 휘두르기를 상대에게만 FSWING|playerId|분류|x|y|z 로 중계 (판정 없음, 소리용).
 *                      모르는 분류·이상한 좌표·마지막 위치에서 4 m 넘는 자리·SWING_RELAY_MIN_MS 보다 잦은 것은 버린다
 *   playerLeft       → 그 사람이 열쇠를 들고 있었으면 같은 층의 새 자리로 (KEY_MOVE|i|자리, KEY_STATE|0|i). 남은 사람이 모두 나간 상태면 끝
 *   열쇠 옮기기      → 놓여 있는 열쇠는 KEY_SHUFFLE_MS(+흔들림)마다, 아무도 근처에 없으면 같은 층의 다른 자리로 옮겨진다
 *                      (KEY_MOVE|i|자리). 그래서 열쇠 자리를 외워 둘 수 없다
 *   tick             → 인형·해피 박사 추격 (EscapeChase): 열쇠 전엔 인형 셋이 느리게, 열쇠를 집으면 광란(박사 등장).
 *                      누가 잡히면 ESCAPE_CAUGHT → 둘 다 시작 자리, 손에 든 열쇠는 같은 층의 새 자리로(KEY_MOVE, KEY_STATE|0|i).
 *                      자물쇠에 이미 꽂은 열쇠는 그대로 (꽂아 두면 지켜진다)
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
    /** 열쇠마다 놓인 자리 (EscapeMap.keySpots 번호) */
    private final int[] keySpots = new int[EscapeRules.KEY_COUNT];
    /** 열쇠마다 든 사람 (0 = 제자리, KEY_IN_DOOR = 자물쇠에 꽂힘) */
    private final int[] keyHolders = new int[EscapeRules.KEY_COUNT];
    /** 열쇠마다 다음에 저절로 옮길 시각 (ms, 0 = 아직 안 정함) */
    private final long[] nextShuffleAt = new long[EscapeRules.KEY_COUNT];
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
        java.util.Arrays.fill(keyHolders, 0);
        java.util.Arrays.fill(nextShuffleAt, 0);
        exitOpen = false;
        finished = false;
        running = true;
        chooseKeySpots();
        chase.reset();
        log("시작: 사람 " + players + ", 열쇠 자리 " + keySpots[0] + " (" + map.keySpot(keySpots[0]).label() + "), "
                + keySpots[1] + " (" + map.keySpot(keySpots[1]).label() + ")");
        sendAll.accept(Protocol.escapeStart(keySpots[0], EscapeMap.START_X, EscapeMap.START_Z, keySpots[1]));
    }

    /** 열쇠 자리 고르기: 0번은 1층 후보 중 하나, 1번은 지하 후보 중 하나 (지하로 꼭 내려가야 한다) */
    private void chooseKeySpots() {
        List<Integer> f1 = new ArrayList<>(), b1 = new ArrayList<>();
        for (EscapeMap.KeySpot k : map.keySpots()) {
            (EscapeMap.levelOf(k.y()) == EscapeMap.B1 ? b1 : f1).add(k.index());
        }
        if (f1.isEmpty()) f1 = b1;
        if (b1.isEmpty()) b1 = f1;
        keySpots[0] = f1.get(random.nextInt(f1.size()));
        int second;
        do {
            second = b1.get(random.nextInt(b1.size()));
        } while (second == keySpots[0] && b1.size() > 1);
        keySpots[1] = second;
    }

    /**
     * ESCAPE 메시지 처리. FSTATE·KEY_PICK·DOOR_OPEN·FSWING 이면 (단계가 끝났거나 모르는 사람이어도) true,
     * 그 밖의 명령이면 false (Room 이 다른 곳으로 넘긴다).
     */
    public boolean handle(int playerId, Message m) {
        switch (m.command()) {
            case Protocol.FSTATE -> onFstate(playerId, m);
            case Protocol.KEY_PICK -> onKeyPick(playerId, m);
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
        if (!running) return;
        shuffleKeys(nowMs);
        if (!chaseEnabled) return;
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
        for (int i = 0; i < keyHolders.length; i++) {
            if (keyHolders[i] != playerId) continue;
            keyHolders[i] = 0;
            if (running) {
                moveKey(i);
                sendAll.accept(Protocol.keyState(0, i));
            }
        }
        syncChaseKeys();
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

    private void onKeyPick(int playerId, Message m) {
        if (!running || !players.contains(playerId)) return;
        FpsState s = last.get(playerId);
        if (s == null) return;
        int wanted = -1;
        if (m.argCount() > 0) {
            try {
                wanted = m.intArg(0);
            } catch (RuntimeException e) {
                return;
            }
            if (wanted < 0 || wanted >= keyHolders.length) return;
        }
        int pick = -1;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < keyHolders.length; i++) {
            if (wanted >= 0 && i != wanted) continue;
            EscapeMap.KeySpot k = map.keySpot(keySpots[i]);
            if (keyHolders[i] != 0 || k == null) continue;
            double d = s.horizontalDistance(k.x(), k.z());
            if (d > EscapeRules.KEY_PICK_RADIUS || Math.abs(s.y() - k.y()) > EscapeRules.SAME_FLOOR_DY) {
                log(String.format(Locale.ROOT, "KEY_PICK 무시: %d 이(가) 열쇠 %d 에서 %.2f m (높이 차 %.2f)", playerId, i, d, s.y() - k.y()));
                continue;
            }
            if (d < best) {
                best = d;
                pick = i;
            }
        }
        if (pick < 0) return;
        keyHolders[pick] = playerId;
        log("열쇠 " + pick + " 주움: " + playerId + " (밖에 나온 열쇠 " + keysOut() + "/" + keyHolders.length + ")");
        sendAll.accept(Protocol.keyState(playerId, pick));
        syncChaseKeys();
    }

    private void onDoorOpen(int playerId) {
        if (!running || !players.contains(playerId) || exitOpen) return;
        boolean holds = false;
        for (int h : keyHolders) holds |= h == playerId;
        if (!holds) {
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
        for (int i = 0; i < keyHolders.length; i++) {
            if (keyHolders[i] != playerId) continue;
            keyHolders[i] = EscapeRules.KEY_IN_DOOR;
            log("열쇠 " + i + " 를 자물쇠에 꽂음 (" + playerId + ")");
            sendAll.accept(Protocol.keyState(EscapeRules.KEY_IN_DOOR, i));
        }
        syncChaseKeys();
        if (keysInDoor() == keyHolders.length) {
            exitOpen = true;
            log("출구 문 열림 (" + playerId + ")");
            sendAll.accept(Protocol.exitState(true));
        }
    }

    /** 제자리에 없는 열쇠 수 (든 것 + 꽂은 것) */
    private int keysOut() {
        int n = 0;
        for (int h : keyHolders) if (h != 0) n++;
        return n;
    }

    private int keysInDoor() {
        int n = 0;
        for (int h : keyHolders) if (h == EscapeRules.KEY_IN_DOOR) n++;
        return n;
    }

    /** 추격에 지금 열쇠 상황을 알린다 (든 사람들, 나온 열쇠 수 → 건물이 깨어나는 단계) */
    private void syncChaseKeys() {
        Set<Integer> holders = new HashSet<>();
        for (int h : keyHolders) if (h > 0) holders.add(h);
        chase.setKeys(holders, keysOut(), lastNow);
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

    /** 누가 잡힘 → 둘 다 시작 자리로, 손에 든 열쇠는 제자리로 (꽂은 열쇠·열린 문은 그대로. 추격자는 EscapeChase 가 잠깐 쉬게 함) */
    private void caught(int playerId) {
        log("잡힘: " + playerId + " (" + lastCaughtBy + ") → 둘 다 처음 자리로, 열쇠 제자리");
        sendAll.accept(Protocol.escapeCaught(playerId));
        last.clear();          // 옛 위치로 다시 잡히지 않게 (곧 시작 자리 FSTATE 가 온다)
        escaped.clear();
        for (int i = 0; i < keyHolders.length; i++) {
            if (keyHolders[i] <= 0) continue; // 꽂은 열쇠는 그대로
            keyHolders[i] = 0;
            moveKey(i);
            sendAll.accept(Protocol.keyState(0, i));
        }
        syncChaseKeys();
    }

    // ==================================================================
    // 열쇠 옮기기
    // ==================================================================

    /** 놓여 있는 열쇠를 때가 되면 같은 층의 다른 자리로 (지금 자리 근처에 사람이 있으면 다음 tick 에 다시 본다) */
    private void shuffleKeys(long nowMs) {
        for (int i = 0; i < keyHolders.length; i++) {
            if (nextShuffleAt[i] == 0) {
                nextShuffleAt[i] = nowMs + shuffleDelay();
                continue;
            }
            if (keyHolders[i] != 0 || nowMs < nextShuffleAt[i]) continue;
            EscapeMap.KeySpot k = map.keySpot(keySpots[i]);
            if (k != null && someoneNear(k)) continue;
            moveKey(i);
            nextShuffleAt[i] = nowMs + shuffleDelay();
        }
    }

    private long shuffleDelay() {
        return EscapeRules.KEY_SHUFFLE_MS + (long) (random.nextDouble() * EscapeRules.KEY_SHUFFLE_JITTER_MS);
    }

    /**
     * i 번 열쇠를 같은 층의 다른 자리로 옮기고 KEY_MOVE 를 보낸다. 지금 자리·다른 열쇠 자리는 빼고,
     * 근처에 사람이 없는 자리를 먼저 고른다 (눈앞에 갑자기 나타나지 않게). 고를 곳이 없으면 그대로 둔다
     */
    private void moveKey(int i) {
        EscapeMap.KeySpot cur = map.keySpot(keySpots[i]);
        if (cur == null) return;
        int level = EscapeMap.levelOf(cur.y());
        List<Integer> clear = new ArrayList<>(), any = new ArrayList<>();
        for (EscapeMap.KeySpot k : map.keySpots()) {
            if (EscapeMap.levelOf(k.y()) != level || k.index() == keySpots[i]) continue;
            boolean taken = false;
            for (int j = 0; j < keySpots.length; j++) taken |= j != i && keySpots[j] == k.index();
            if (taken) continue;
            any.add(k.index());
            if (!someoneNear(k)) clear.add(k.index());
        }
        List<Integer> from = clear.isEmpty() ? any : clear;
        if (from.isEmpty()) return;
        int spot = from.get(random.nextInt(from.size()));
        log("열쇠 " + i + " 옮김: " + cur.label() + " → " + map.keySpot(spot).label());
        keySpots[i] = spot;
        sendAll.accept(Protocol.keyMove(i, spot));
    }

    /** 누가 그 열쇠 자리에서 KEY_SHUFFLE_CLEAR_M 안(같은 층)에 있나 */
    private boolean someoneNear(EscapeMap.KeySpot k) {
        for (FpsState s : last.values()) {
            if (EscapeMap.levelOf(s.y()) != EscapeMap.levelOf(k.y())) continue;
            if (s.horizontalDistance(k.x(), k.z()) < EscapeRules.KEY_SHUFFLE_CLEAR_M) return true;
        }
        return false;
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

    /** 0번 열쇠 자리 (예전 이름) */
    public int keySpot() {
        return keySpots[0];
    }

    public int keySpot(int i) {
        return keySpots[i];
    }

    /** 0번 열쇠를 든 사람 (예전 이름) */
    public int keyHolder() {
        return keyHolders[0];
    }

    /** i 번 열쇠를 든 사람 (0 = 제자리, KEY_IN_DOOR = 꽂힘) */
    public int keyHolder(int i) {
        return keyHolders[i];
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
