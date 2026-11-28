package mommy.server;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntFunction;

import mommy.common.GameConfig;
import mommy.common.Message;
import mommy.common.PlayerState;
import mommy.common.Protocol;

/**
 * 정상 단계 (대개편): 정상에 놓인 큰 쇠망치 하나로 두 사람이 차례로 자기 항아리를 깬다.
 *
 * <pre>
 *   start ─▶ SUMMIT_START|망치x|망치y
 *   HAMMER_PICK  (F)  : 아무도 안 들고 있고, 항아리가 안 깨졌고, 항아리 바닥이 망치에서 1.2 m(+여유 0.4) 안 → HAMMER_STATE|나|x|y
 *   POT_HIT           : 든 사람만, 0.3초 간격, 안 깨진 항아리만 → POT_STATE|나|맞은횟수|깨짐  (5번이면 깨짐)
 *   HAMMER_DROP|x|y (F): 든 사람만 → HAMMER_STATE|0|x|y  (자리가 이상하거나 3 m 넘게 멀면 든 사람 항아리 바닥 자리로)
 *   둘 다 깨짐 ─(SUMMIT_DOOR_DELAY_MS)─▶ onAllBroken  (Room 이 SCENE_PLAY|DOOR)
 * </pre>
 *
 * 한 사람이 깨고 나서도 망치를 내려놓아야 상대가 주울 수 있다 (사용자 요청: "한 명이 쓰고 내려놔야 다른 사람이 쓸 수 있다").
 * 거리 판정은 Room 이 넘겨 주는 마지막 STATE(positionOf) 로 한다. 서버는 맵을 모르므로 망치 첫 자리는 GameConfig 값이다.
 *
 * 동시성: Room 이 SUMMIT 단계일 때 만들고, Room 의 락 안에서만 부른다(따로 synchronized 하지 않는다).
 * 시각은 Room 이 넘겨 준 now(ms) 하나로만 판정한다(테스트가 미래 시각을 넣어 바로 확인할 수 있게).
 *
 * 담당: 서버팀 (게임 진행·판정)
 */
final class SummitPhase {

    /** 한 사람의 항아리 */
    private static final class Pot {
        int hits;
        boolean broken;
        /** 마지막으로 센 POT_HIT 시각 (아직 없으면 아주 옛날) */
        long lastHitAt = Long.MIN_VALUE / 4;
    }

    private final Consumer<String> sendAll;
    /** (playerId, 설명) → 그 사람에게만 ERROR|HAMMER_INVALID|설명 */
    private final BiConsumer<Integer, String> refuse;
    /** playerId → 마지막으로 받은 STATE (없으면 null) */
    private final IntFunction<PlayerState> positionOf;
    private final Runnable onAllBroken;
    private final Consumer<String> log;

    /** 사람마다 항아리 (들어온 순서) */
    private final Map<Integer, Pot> pots = new LinkedHashMap<>();
    /** 큰 망치를 든 사람 (0 = 바닥에 놓여 있음) */
    private int holder;
    /** 바닥에 놓인 자리 (m). 누가 들고 있는 동안은 마지막으로 놓였던 자리 */
    private double hammerX = GameConfig.SUMMIT_HAMMER_X, hammerY = GameConfig.SUMMIT_HAMMER_Y;
    /** 둘 다 깨진 시각 (아직이면 -1) */
    private long allBrokenAt = -1;
    /** onAllBroken 을 이미 불렀는지 (한 번만) */
    private boolean finished;

    /**
     * @param sendAll     방 안 모두에게 보내기 (Room.sendAll, 락 안)
     * @param refuse      한 사람에게만 거절 알리기 (playerId, 설명)
     * @param positionOf  playerId → 마지막 STATE
     * @param onAllBroken 둘 다 깨지고 잠깐 뒤 한 번 (Room 이 DOOR 컷신을 튼다)
     * @param log         방 로그
     */
    SummitPhase(Consumer<String> sendAll, BiConsumer<Integer, String> refuse, IntFunction<PlayerState> positionOf,
                Runnable onAllBroken, Consumer<String> log) {
        this.sendAll = sendAll;
        this.refuse = refuse;
        this.positionOf = positionOf;
        this.onAllBroken = onAllBroken;
        this.log = log;
    }

    /** 정상 단계 시작: 항아리를 새로 세고 SUMMIT_START|망치x|망치y */
    void start(List<Integer> playerIds) {
        pots.clear();
        for (int id : playerIds) {
            pots.put(id, new Pot());
        }
        holder = 0;
        hammerX = GameConfig.SUMMIT_HAMMER_X;
        hammerY = GameConfig.SUMMIT_HAMMER_Y;
        allBrokenAt = -1;
        finished = false;
        log.accept("둘 다 정상 도착 → 정상 단계: 큰 망치로 항아리 깨기 (" + GameConfig.POT_HITS_TO_BREAK + "번)");
        sendAll.accept(Protocol.summitStart(hammerX, hammerY));
    }

    /**
     * 정상 단계 메시지 하나 (HAMMER_PICK / HAMMER_DROP / POT_HIT).
     * @return 이 단계의 명령이었으면 true
     */
    boolean handle(int playerId, Message m, long now) {
        switch (m.command()) {
            case Protocol.HAMMER_PICK -> pick(playerId);
            case Protocol.HAMMER_DROP -> drop(playerId, m);
            case Protocol.POT_HIT -> hit(playerId, now);
            default -> {
                return false;
            }
        }
        return true;
    }

    /** 둘 다 깨지고 SUMMIT_DOOR_DELAY_MS 가 지났으면 onAllBroken 을 한 번 부른다 */
    void tick(long now) {
        if (!finished && allBrokenAt >= 0 && now - allBrokenAt >= GameConfig.SUMMIT_DOOR_DELAY_MS) {
            finished = true;
            log.accept("둘 다 항아리를 깸 → 가게 문으로 (DOOR)");
            onAllBroken.run();
        }
    }

    /** 나간 사람 정리 (보통은 Room 이 곧 게임을 끝내지만, 들고 있던 망치는 바닥에 둔다) */
    void playerLeft(int playerId) {
        if (holder == playerId) {
            holder = 0;
        }
        pots.remove(playerId);
    }

    // ------------------------------------------------------------------

    /** HAMMER_PICK: 아무도 안 들고 있고, 내 항아리가 안 깨졌고, 망치가 가까우면 줍는다 */
    private void pick(int id) {
        Pot pot = pots.get(id);
        if (pot == null) {
            return;
        }
        if (holder == id) {
            return; // 이미 들고 있음 (키를 두 번 누른 것)
        }
        if (holder != 0) {
            refuse.accept(id, "상대가 망치를 쓰는 중입니다");
            return;
        }
        if (pot.broken) {
            refuse.accept(id, "이미 항아리를 깼습니다. 상대가 쓰게 두세요");
            return;
        }
        PlayerState s = positionOf.apply(id);
        if (s == null) {
            refuse.accept(id, "아직 위치 정보가 없습니다");
            return;
        }
        double d = distanceToHammer(s);
        if (d > GameConfig.SUMMIT_PICK_RADIUS + GameConfig.SUMMIT_PICK_TOLERANCE) {
            log.accept(String.format(Locale.ROOT, "#%d 큰 망치를 주우려 했지만 멂 (%.2fm)", id, d));
            refuse.accept(id, String.format(Locale.ROOT, "망치가 너무 멉니다 (%.1f m)", d));
            return;
        }
        holder = id;
        log.accept(String.format(Locale.ROOT, "#%d 큰 망치를 주움 (%.2fm)", id, d));
        sendAll.accept(Protocol.hammerState(holder, hammerX, hammerY));
    }

    /** HAMMER_DROP|x|y: 든 사람만. 자리가 이상하면 든 사람 항아리 바닥 자리에 둔다 */
    private void drop(int id, Message m) {
        if (holder != id) {
            return; // 들고 있지 않음 (늦게 온 중복 등)
        }
        double x = number(m, 0), y = number(m, 1);
        PlayerState s = positionOf.apply(id);
        if (s != null) {
            double px = s.x(), py = s.y() + GameConfig.BODY_BOTTOM; // 항아리 바닥 가운데
            if (!Double.isFinite(x) || !Double.isFinite(y) || Math.hypot(x - px, y - py) > GameConfig.SUMMIT_DROP_MAX_M) {
                x = px;
                y = py;
            }
        } else if (!Double.isFinite(x) || !Double.isFinite(y)) {
            x = hammerX; // 위치도 자리도 모르면 원래 자리
            y = hammerY;
        }
        holder = 0;
        hammerX = x;
        hammerY = y;
        log.accept(String.format(Locale.ROOT, "#%d 큰 망치를 내려놓음 (%.1f, %.1f)", id, x, y));
        sendAll.accept(Protocol.hammerState(0, hammerX, hammerY));
    }

    /** POT_HIT: 든 사람만, 안 깨진 항아리만, POT_HIT_INTERVAL_MS 간격. 정해진 횟수면 깨짐 */
    private void hit(int id, long now) {
        Pot pot = pots.get(id);
        if (pot == null || holder != id || pot.broken) {
            return; // 망치를 안 들었거나 이미 깸 (조용히 버림)
        }
        if (now - pot.lastHitAt < GameConfig.POT_HIT_INTERVAL_MS) {
            return; // 너무 빠름
        }
        pot.lastHitAt = now;
        pot.hits++;
        pot.broken = pot.hits >= GameConfig.POT_HITS_TO_BREAK;
        log.accept("#" + id + " 항아리를 내려침 " + pot.hits + "/" + GameConfig.POT_HITS_TO_BREAK + (pot.broken ? " → 깨짐!" : ""));
        sendAll.accept(Protocol.potState(id, pot.hits, pot.broken));
        if (pot.broken && allBroken()) {
            allBrokenAt = now;
        }
    }

    private boolean allBroken() {
        if (pots.isEmpty()) {
            return false;
        }
        for (Pot p : pots.values()) {
            if (!p.broken) return false;
        }
        return true;
    }

    /** 항아리 바닥 가운데(몸 기준점 + BODY_BOTTOM)에서 바닥에 놓인 망치까지 (m) */
    private double distanceToHammer(PlayerState s) {
        return Math.hypot(s.x() - hammerX, s.y() + GameConfig.BODY_BOTTOM - hammerY);
    }

    private static double number(Message m, int i) {
        try {
            return Double.parseDouble(m.argOr(i, "").trim());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    // ---------------- 조회 (테스트용) ----------------

    int holder() {
        return holder;
    }

    int hits(int playerId) {
        Pot p = pots.get(playerId);
        return p == null ? 0 : p.hits;
    }

    boolean broken(int playerId) {
        Pot p = pots.get(playerId);
        return p != null && p.broken;
    }
}
