package mommy.client.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import mommy.client.api.RaceView;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.RaceMap;
import mommy.common.Role;

/**
 * 경쟁 방 하나에 들어가 있는 동안의 내 쪽 상태 (RACE_START 부터 나갈 때까지).
 * 컨트롤러(EDT)가 서버 메시지로 바꾸고, 등반 화면(EDT)과 게임 루프 스레드(정상 도착)가 읽는다 → 값은 모두 volatile·불변 목록.
 *
 * 시간은 System.nanoTime 으로 잰다. 화면에 보여 주는 시간은 내 쪽 시계이고, 기록은 서버가 잰 시간(RACE_FINISH)으로 남는다.
 *
 * 담당: 팀장(경쟁 모드)
 */
final class RaceSession implements RaceView {

    private final int myId;
    private final Protocol.RaceStart start;
    /** playerId → 지금 보간한 모습 (보통 net.sampleRacers) */
    private final LongFunction<Map<Integer, PlayerState>> sampler;

    private volatile List<Protocol.RacePlayer> players = List.of();
    private volatile List<Protocol.RaceRecord> records = List.of();
    private volatile long startedNanos;
    /** 내 쪽에서 정상에 닿은 시각 (nanoTime), 아직이면 0 */
    private volatile long finishedNanos;
    /** 정상에 닿은 화면 시각 (ms), 아직이면 -1 */
    private volatile long finishedAtMs = -1;
    private volatile long finishMs = -1;
    private volatile int finishRank = -1;
    private volatile boolean finishPb;
    private volatile boolean finishRejected;

    RaceSession(int myId, Protocol.RaceStart start, LongFunction<Map<Integer, PlayerState>> sampler) {
        this.myId = myId;
        this.start = start;
        this.sampler = sampler;
        this.startedNanos = System.nanoTime();
    }

    Protocol.RaceStart start() {
        return start;
    }

    // ---------------- 컨트롤러가 바꿈 ----------------

    void setPlayers(List<Protocol.RacePlayer> list) {
        players = List.copyOf(list);
    }

    void setRecords(List<Protocol.RaceRecord> list) {
        records = List.copyOf(list);
    }

    /** R: 처음부터 다시 (시간 0) */
    void restart() {
        startedNanos = System.nanoTime();
        finishedNanos = 0;
        finishedAtMs = -1;
        finishMs = -1;
        finishRank = -1;
        finishPb = false;
        finishRejected = false;
    }

    /** 서버가 이번 정상 도착을 인정하지 않음 */
    void rejectFinish() {
        finishRejected = true;
    }

    @Override
    public boolean myFinishRejected() {
        return finishRejected;
    }

    /** 내 쪽에서 정상에 닿음 (게임 루프 스레드). 이번 도전에서 처음이면 true */
    synchronized boolean markFinished() {
        if (finishedNanos != 0) return false;
        finishedNanos = System.nanoTime();
        finishedAtMs = System.currentTimeMillis();
        return true;
    }

    /** 서버가 내 기록을 확인함 (RACE_FINISH 가 나에게) */
    void confirmFinish(long ms, int rank, boolean pb) {
        if (finishedNanos == 0) { // 내 쪽보다 서버가 먼저 (보통은 없음)
            finishedNanos = System.nanoTime();
            finishedAtMs = System.currentTimeMillis();
        }
        finishMs = ms;
        finishRank = rank;
        finishPb = pb;
    }

    /** 방 안 사람 닉네임 (모르면 "누군가") */
    String nicknameOf(int playerId) {
        for (Protocol.RacePlayer p : players) if (p.playerId() == playerId) return p.nickname();
        return "누군가";
    }

    // ---------------- RaceView (화면이 매 프레임 읽음) ----------------

    @Override
    public List<Racer> others() {
        Map<Integer, PlayerState> states = sampler.apply(System.nanoTime());
        List<Racer> out = new ArrayList<>();
        for (Protocol.RacePlayer p : players) {
            if (p.playerId() == myId) continue;
            out.add(new Racer(p.playerId(), p.nickname(), p.look() != null ? p.look() : Role.MOM,
                    states.get(p.playerId()), p.bestMs(), p.finishes()));
        }
        return out;
    }

    @Override
    public int myId() {
        return myId;
    }

    @Override
    public String roomName() {
        return start.roomName();
    }

    @Override
    public RaceMap map() {
        return start.map();
    }

    @Override
    public int maxPlayers() {
        return start.maxPlayers();
    }

    @Override
    public int playerCount() {
        return Math.max(1, players.size());
    }

    @Override
    public long myElapsedMs() {
        long end = finishedNanos != 0 ? finishedNanos : System.nanoTime();
        return Math.max(0, (end - startedNanos) / 1_000_000);
    }

    @Override
    public boolean myFinished() {
        return finishedNanos != 0;
    }

    @Override
    public long myFinishMs() {
        return finishMs;
    }

    @Override
    public int myFinishRank() {
        return finishRank;
    }

    @Override
    public boolean myFinishPersonalBest() {
        return finishPb;
    }

    @Override
    public long myFinishedAt() {
        return finishedAtMs;
    }

    @Override
    public long myBestMs() {
        for (Protocol.RacePlayer p : players) if (p.playerId() == myId) return p.bestMs();
        return -1;
    }

    @Override
    public List<Protocol.RaceRecord> records() {
        return records;
    }
}
