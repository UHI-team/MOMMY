package mommy.client.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import mommy.client.api.RaceView;
import mommy.common.PlayerState;
import mommy.common.Protocol;
import mommy.common.Protocol.RacePhase;
import mommy.common.RaceMap;
import mommy.common.Role;

/**
 * 경쟁 방 하나에 들어가 있는 동안의 내 쪽 상태 (RACE_START 부터 나갈 때까지).
 * 컨트롤러(EDT)가 서버 메시지로 바꾸고, 등반 화면(EDT)과 게임 루프 스레드(장애물 시간)가 읽는다 → 값은 모두 volatile·불변 목록.
 *
 * 남은 시간은 RACE_PHASE 를 받은 시각(nanoTime)부터 빼서 센다(서버 시계와 몇십 ms 다를 수 있음).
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
    private volatile Protocol.RacePhaseInfo phase;
    private volatile long phaseAtNanos;

    RaceSession(int myId, Protocol.RaceStart start, LongFunction<Map<Integer, PlayerState>> sampler) {
        this.myId = myId;
        this.start = start;
        this.sampler = sampler;
        this.phase = new Protocol.RacePhaseInfo(RacePhase.WAIT, 0, Math.max(1, start.minutes() / 5), RaceMap.CLIFF, 0,
                myId, null);
        this.phaseAtNanos = System.nanoTime();
    }

    Protocol.RaceStart start() {
        return start;
    }

    Protocol.RacePhaseInfo phaseInfo() {
        return phase;
    }

    // ---------------- 컨트롤러가 바꿈 ----------------

    void setPlayers(List<Protocol.RacePlayer> list) {
        players = List.copyOf(list);
    }

    void setRecords(List<Protocol.RaceRecord> list) {
        records = List.copyOf(list);
    }

    void setPhase(Protocol.RacePhaseInfo p) {
        phase = p;
        phaseAtNanos = System.nanoTime();
    }

    /** 방 안 사람 닉네임 (모르면 "누군가") */
    String nicknameOf(int playerId) {
        for (Protocol.RacePlayer p : players) if (p.playerId() == playerId) return p.nickname();
        return "누군가";
    }

    /**
     * 장애물 시계 (ms). 모두가 같은 장애물을 보도록 "단계가 끝날 때까지 남은 시간"으로 센다:
     * 진행 중에는 큰 수 − 남은 시간(모두 같은 값), 대기 중에는 받은 뒤 지난 시간.
     */
    long hazardClockMs() {
        Protocol.RacePhaseInfo p = phase;
        if (p.phase() == RacePhase.WAIT) return phaseAgeMs();
        return 100_000_000L - remainingMs();
    }

    // ---------------- RaceView (화면이 매 프레임 읽음) ----------------

    @Override
    public List<Racer> others() {
        Map<Integer, PlayerState> states = sampler.apply(System.nanoTime());
        List<Racer> out = new ArrayList<>();
        for (Protocol.RacePlayer p : players) {
            if (p.playerId() == myId) continue;
            out.add(new Racer(p.playerId(), p.nickname(), p.look() != null ? p.look() : Role.MOM,
                    states.get(p.playerId()), p.total(), p.stages()));
        }
        return out;
    }

    @Override
    public List<Standing> standings(PlayerState me) {
        Protocol.RacePhaseInfo ph = phase;
        boolean live = ph.phase() == RacePhase.PLAY;
        RaceMap map = ph.map();
        Map<Integer, PlayerState> states = live ? sampler.apply(System.nanoTime()) : Map.of();
        List<Standing> out = new ArrayList<>();
        for (Protocol.RacePlayer p : players) {
            boolean mine = p.playerId() == myId;
            PlayerState s = mine ? me : states.get(p.playerId());
            int cur = live && s != null ? map.points(s.y()) : 0;
            out.add(new Standing(p.playerId(), p.nickname(), p.look(), mine, cur, p.total(), p.stages()));
        }
        out.sort(Comparator.comparingInt(Standing::live).reversed().thenComparing(Standing::nickname));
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
    public int minutes() {
        return start.minutes();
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
    public RacePhase phase() {
        return phase.phase();
    }

    @Override
    public int stage() {
        return phase.stage();
    }

    @Override
    public int stageCount() {
        return phase.stageCount();
    }

    @Override
    public RaceMap map() {
        return phase.map();
    }

    @Override
    public RaceMap nextMap() {
        return phase.nextMap();
    }

    @Override
    public long remainingMs() {
        Protocol.RacePhaseInfo p = phase;
        if (p.phase() == RacePhase.WAIT) return 0;
        return Math.max(0, p.remainingMs() - phaseAgeMs());
    }

    @Override
    public long phaseAgeMs() {
        return Math.max(0, (System.nanoTime() - phaseAtNanos) / 1_000_000);
    }

    @Override
    public boolean amOwner() {
        return phase.ownerId() == myId;
    }

    @Override
    public String ownerName() {
        return nicknameOf(phase.ownerId());
    }

    @Override
    public List<Protocol.RaceRecord> records() {
        return records;
    }
}
