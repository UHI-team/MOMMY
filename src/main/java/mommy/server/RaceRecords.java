package mommy.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import mommy.common.GameConfig;
import mommy.common.Protocol;
import mommy.common.RaceMap;

/**
 * 경쟁 모드 최고 기록 (맵마다 RACE_RECORDS_KEEP 개, 닉네임마다 가장 좋은 기록 하나).
 * 서버를 껐다 켜도 남도록 파일 하나에 적는다 (한 줄 = 맵|닉네임|ms). 파일이 null 이면 메모리에만 (테스트).
 *
 * 동시성: 모든 메서드 synchronized. 경쟁 방 락 안에서 불리지만 이 클래스는 방을 부르지 않으므로
 * 락 순서는 "방 → 기록" 하나뿐이다.
 *
 * 담당: 서버팀(경쟁 모드)
 */
public class RaceRecords {

    private final Path file;
    private final ServerLog log;
    private final Map<RaceMap, List<Protocol.RaceRecord>> byMap = new EnumMap<>(RaceMap.class);

    /** @param file 기록 파일 (없으면 새로 만든다). null 이면 파일 없이 메모리에만 */
    public RaceRecords(Path file, ServerLog log) {
        this.file = file;
        this.log = log;
        for (RaceMap m : RaceMap.values()) byMap.put(m, new ArrayList<>());
        load();
    }

    /** 그 맵의 기록 (빠른 순) */
    public synchronized List<Protocol.RaceRecord> top(RaceMap map) {
        return List.copyOf(byMap.get(map));
    }

    /** 그 닉네임의 그 맵 최고 기록 (없으면 -1) */
    public synchronized long bestOf(RaceMap map, String nickname) {
        for (Protocol.RaceRecord r : byMap.get(map)) {
            if (r.nickname().equals(nickname)) return r.ms();
        }
        return -1;
    }

    /**
     * 완주 기록을 넣는다. 그 닉네임의 예전 기록보다 빠를 때만 바꾼다.
     * @return 이번 기록의 순위 (1 ~ RACE_RECORDS_KEEP). 순위표에 못 들거나 예전 기록보다 느리면 0
     */
    public synchronized int submit(RaceMap map, String nickname, long ms) {
        List<Protocol.RaceRecord> list = byMap.get(map);
        long old = -1;
        for (Protocol.RaceRecord r : list) {
            if (r.nickname().equals(nickname)) old = r.ms();
        }
        if (old >= 0 && old <= ms) return 0; // 내 예전 기록이 더 좋다
        list.removeIf(r -> r.nickname().equals(nickname));
        list.add(new Protocol.RaceRecord(nickname, ms));
        list.sort((a, b) -> Long.compare(a.ms(), b.ms()));
        while (list.size() > GameConfig.RACE_RECORDS_KEEP) list.remove(list.size() - 1);
        int rank = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).nickname().equals(nickname)) rank = i + 1;
        }
        if (rank > 0) save();
        return rank;
    }

    private void load() {
        if (file == null || !Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] p = line.split("\\|");
                if (p.length < 3) continue;
                RaceMap map = RaceMap.parse(p[0]);
                if (map == null) continue;
                try {
                    byMap.get(map).add(new Protocol.RaceRecord(p[1], Long.parseLong(p[2].trim())));
                } catch (NumberFormatException e) {
                    // 망가진 줄은 건너뛴다
                }
            }
            for (List<Protocol.RaceRecord> list : byMap.values()) {
                list.sort((a, b) -> Long.compare(a.ms(), b.ms()));
                while (list.size() > GameConfig.RACE_RECORDS_KEEP) list.remove(list.size() - 1);
            }
            log.log("경쟁 기록 읽음: " + file);
        } catch (IOException e) {
            log.log("경쟁 기록 파일을 못 읽음 (" + file + "): " + e.getMessage());
        }
    }

    private void save() {
        if (file == null) return;
        List<String> lines = new ArrayList<>();
        for (Map.Entry<RaceMap, List<Protocol.RaceRecord>> e : byMap.entrySet()) {
            for (Protocol.RaceRecord r : e.getValue()) {
                lines.add(e.getKey().toWire() + "|" + Protocol.clean(r.nickname()) + "|" + r.ms());
            }
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.log("경쟁 기록 파일에 못 씀 (" + file + "): " + e.getMessage());
        }
    }
}
