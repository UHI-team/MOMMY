package mommy.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import mommy.common.GameConfig;
import mommy.common.Protocol;

/**
 * 경쟁 모드 역대 최고 총점 (제한 시간(분)마다 RACE_RECORDS_KEEP 개, 닉네임마다 가장 높은 점수 하나).
 * 서버를 껐다 켜도 남도록 파일 하나에 적는다 (한 줄 = 분|닉네임|총점). 파일이 null 이면 메모리에만 (테스트).
 *
 * 동시성: 모든 메서드 synchronized. 경쟁 방 락 안에서 불리지만 이 클래스는 방을 부르지 않으므로
 * 락 순서는 "방 → 기록" 하나뿐이다.
 *
 * 담당: 서버팀(경쟁 모드)
 */
public class RaceRecords {

    private final Path file;
    private final ServerLog log;
    private final Map<Integer, List<Protocol.RaceRecord>> byMinutes = new TreeMap<>();

    /** @param file 기록 파일 (없으면 새로 만든다). null 이면 파일 없이 메모리에만 */
    public RaceRecords(Path file, ServerLog log) {
        this.file = file;
        this.log = log;
        load();
    }

    private List<Protocol.RaceRecord> list(int minutes) {
        return byMinutes.computeIfAbsent(minutes, k -> new ArrayList<>());
    }

    /** 그 제한 시간의 기록 (높은 순) */
    public synchronized List<Protocol.RaceRecord> top(int minutes) {
        return List.copyOf(list(minutes));
    }

    /** 그 닉네임의 최고 총점 (없으면 -1) */
    public synchronized int bestOf(int minutes, String nickname) {
        for (Protocol.RaceRecord r : list(minutes)) {
            if (r.nickname().equals(nickname)) return r.points();
        }
        return -1;
    }

    /**
     * 한 판 총점을 넣는다. 그 닉네임의 예전 점수보다 높을 때만 바꾼다. 0점은 넣지 않는다.
     * @return 이번 점수의 순위 (1 ~ RACE_RECORDS_KEEP). 순위표에 못 들거나 예전 점수가 더 높으면 0
     */
    public synchronized int submit(int minutes, String nickname, int points) {
        if (points <= 0) return 0;
        List<Protocol.RaceRecord> list = list(minutes);
        int old = -1;
        for (Protocol.RaceRecord r : list) {
            if (r.nickname().equals(nickname)) old = r.points();
        }
        if (old >= points) return 0;
        list.removeIf(r -> r.nickname().equals(nickname));
        list.add(new Protocol.RaceRecord(nickname, points));
        sort(list);
        int rank = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).nickname().equals(nickname)) rank = i + 1;
        }
        if (rank > 0) save();
        return rank;
    }

    private static void sort(List<Protocol.RaceRecord> list) {
        list.sort((a, b) -> Integer.compare(b.points(), a.points()));
        while (list.size() > GameConfig.RACE_RECORDS_KEEP) list.remove(list.size() - 1);
    }

    private void load() {
        if (file == null || !Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] p = line.split("\\|");
                if (p.length < 3) continue;
                try {
                    list(Integer.parseInt(p[0].trim())).add(new Protocol.RaceRecord(p[1], Integer.parseInt(p[2].trim())));
                } catch (NumberFormatException e) {
                    // 망가진 줄(예전 판의 맵|닉네임|ms 줄 포함)은 건너뛴다
                }
            }
            for (List<Protocol.RaceRecord> list : byMinutes.values()) sort(list);
            log.log("경쟁 기록 읽음: " + file);
        } catch (IOException e) {
            log.log("경쟁 기록 파일을 못 읽음 (" + file + "): " + e.getMessage());
        }
    }

    private void save() {
        if (file == null) return;
        List<String> lines = new ArrayList<>();
        for (Map.Entry<Integer, List<Protocol.RaceRecord>> e : byMinutes.entrySet()) {
            for (Protocol.RaceRecord r : e.getValue()) {
                lines.add(e.getKey() + "|" + Protocol.clean(r.nickname()) + "|" + r.points());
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
