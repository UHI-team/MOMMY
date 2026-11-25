package mommy.client.api;

import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import mommy.common.Role;

/**
 * 등반 맵 정보 (불변). 맵을 만드는 쪽(게임플레이 패키지)이 채우고, 연출·UI팀이 그린다.
 * 좌표는 모두 월드 좌표(m, 원점 왼쪽 아래, y 위쪽 +).
 *
 * @param width        맵 너비 (m)
 * @param height       맵 높이 (m) - 정상 높이보다 조금 크다
 * @param terrain      땅·바위·벽 같은 충돌 지형. 닫힌 단순 다각형(월드 좌표, 오목해도 됨, 자기 교차 없음) 목록
 * @param terrainKinds terrain 과 같은 순서·같은 개수의 재질 이름 (그리기용, 아래 KIND_* ). 충돌에는 영향 없음
 * @param decor        부딪히지 않는 장식(피자 상자, 배관, 간판 등). 그리기용
 * @param devices      협동 장치(문·승강판·다리). 켜짐/꺼짐에 따라 충돌 모양이 바뀐다 (12주차)
 * @param triggers     장치를 켜는 버튼·발판 (12주차)
 * @param hardZones    어려운 구간. 여기서 떨어져 세이브 포인트 아래로 가면 게임오버 (12주차)
 * @param checkpoints  체크포인트 1~3 과 정상(SUMMIT_INDEX). 번호 순서대로
 * @param momSpawnX    엄마 시작 x
 * @param dadSpawnX    아빠 시작 x
 * @param spawnY       시작 y (PlayerState 의 y = 몸 기준점)
 *
 * 담당: 팀장(형식) / 맵팀(내용)
 */
public record MapData(double width, double height, List<Shape> terrain, List<String> terrainKinds,
                      List<Decor> decor, List<Device> devices, List<Trigger> triggers, List<HardZone> hardZones,
                      List<Checkpoint> checkpoints,
                      double momSpawnX, double dadSpawnX, double spawnY) {

    // ---- 지형 재질 (terrainKinds 값). 연출·UI팀이 재질마다 다르게 칠한다 ----
    public static final String KIND_ROCK = "rock";       // 바위·흙 (기본)
    public static final String KIND_CONCRETE = "concrete"; // 지하 콘크리트·벽돌
    public static final String KIND_WOOD = "wood";       // 무대 나무판, 가구
    public static final String KIND_METAL = "metal";     // 배관, 환풍구, 철판
    public static final String KIND_BOX = "box";        // 쌓인 피자 상자·종이 상자
    public static final String KIND_ICE = "ice";        // (예약) 미끄러운 곳

    /**
     * 부딪히지 않는 장식 하나. (x, y) 는 장식의 가운데, w·h 는 크기(m), angle 은 회전(라디안, 반시계 +).
     * kind 는 연출·UI팀과 맞춘 이름: 예) "pizza_box", "pipe", "sign", "lamp", "curtain", "chair", "table",
     * "arcade", "poster", "chain", "crate", "mushroom", "plant", "window" (모르는 kind 는 UI 가 무난하게 그림)
     */
    public record Decor(String kind, double x, double y, double w, double h, double angle) {
    }

    // ---- 협동 장치 (12주차) ----
    public static final String DEVICE_GATE = "GATE";     // 꺼짐 = 막힌 문(offShape), 켜짐 = 열림(onShape 보통 null)
    public static final String DEVICE_LIFT = "LIFT";     // 꺼짐 = 아래 위치 판(offShape), 켜짐 = 위 위치 판(onShape)
    public static final String DEVICE_BRIDGE = "BRIDGE"; // 꺼짐 = 없음(offShape null), 켜짐 = 다리 판(onShape)
    public static final String TRIGGER_BUTTON = "BUTTON"; // 망치 머리가 area 와 겹쳐 있는 동안 눌림 (망치로 누르고 있기)
    public static final String TRIGGER_PLATE = "PLATE";   // 몸 충돌 상자가 area 와 겹쳐 있는 동안 눌림 (올라서 있기)

    /**
     * 협동 장치 하나. 연결된 버튼·발판을 "두 사람 중 누구라도" 누르고 있는 동안 켜진다(서버가 정함, DEVICE 메시지).
     * 충돌 모양은 지금 상태의 것(offShape 또는 onShape, null 이면 그 상태에선 부딪히는 것 없음)만 지형처럼 쓴다.
     * 그림은 상태가 바뀔 때 0.3~0.5 초 동안 미끄러지듯 움직이게 그려도 되지만, 충돌은 바로 바뀐다.
     *
     * @param id       장치 이름 (프로토콜 SWITCH·DEVICE 에 그대로 쓰임, '|' 없이 영문·숫자)
     * @param kind     DEVICE_GATE / DEVICE_LIFT / DEVICE_BRIDGE
     * @param offShape 꺼져 있을 때 충돌 모양 (월드 좌표 다각형, null 가능)
     * @param onShape  켜져 있을 때 충돌 모양 (null 가능)
     */
    public record Device(String id, String kind, Shape offShape, Shape onShape) {
    }

    /**
     * 장치를 켜는 곳 하나.
     *
     * @param deviceId 켤 장치 id
     * @param kind     TRIGGER_BUTTON (망치 머리로 누름) / TRIGGER_PLATE (몸으로 올라섬)
     * @param area     눌리는 영역 (월드 좌표 사각형)
     */
    public record Trigger(String deviceId, String kind, Rectangle2D area) {
    }

    /**
     * 어려운 구간 하나 ("뚝 떨어지는" 곳). 마지막으로 땅을 디딘 곳이 이 안이었는데
     * 세이브 포인트 y 보다 GameConfig.FALL_OUT_MARGIN_M 더 아래로 떨어지면 게임오버(FALL_OUT).
     * 세이브 포인트 위에서 장난치다 떨어지는 건(이 영역 밖) 게임오버가 아니라 그냥 떨어진 것.
     *
     * @param savePoint 이 구간의 세이브 포인트 체크포인트 번호 (0 = 맨 처음 시작 위치, 1~3)
     * @param area      영역 (월드 좌표 사각형)
     */
    public record HardZone(int savePoint, Rectangle2D area) {
    }

    /**
     * 체크포인트 하나. 몸 기준점 y 가 이 y 이상이 되면 도착으로 본다.
     * (x, y) 는 그 단(바위 턱) 위에 서 있을 때의 몸 기준점 위치다.
     * 그래서 (x, y + 0.5) 로 teleport 하면 그 단 위에 내려앉는다(디버그·자동 테스트가 이렇게 쓴다).
     *
     * @param index 1, 2, 3, ... GameConfig.SUMMIT_INDEX(정상)
     * @param label 화면 표시용 이름 (예: "무너진 무대", "정상")
     * @param x     단 위 서는 위치 x (깃발·등불도 여기 그린다)
     * @param y     단 위 서는 위치의 몸 기준점 y = 도착 판정 높이
     */
    public record Checkpoint(int index, String label, double x, double y) {
    }

    public MapData {
        terrain = List.copyOf(terrain);
        if (terrainKinds == null || terrainKinds.size() != terrain.size()) {
            terrainKinds = new ArrayList<>(Collections.nCopies(terrain.size(), KIND_ROCK));
        }
        terrainKinds = List.copyOf(terrainKinds);
        decor = decor == null ? List.of() : List.copyOf(decor);
        devices = devices == null ? List.of() : List.copyOf(devices);
        triggers = triggers == null ? List.of() : List.copyOf(triggers);
        hardZones = hardZones == null ? List.of() : List.copyOf(hardZones);
        checkpoints = List.copyOf(checkpoints);
    }

    /** 11주차 형식(장치·어려운 구간 없음) 생성자 */
    public MapData(double width, double height, List<Shape> terrain, List<String> terrainKinds,
                   List<Decor> decor, List<Checkpoint> checkpoints,
                   double momSpawnX, double dadSpawnX, double spawnY) {
        this(width, height, terrain, terrainKinds, decor, null, null, null, checkpoints, momSpawnX, dadSpawnX, spawnY);
    }

    /** 예전 형식(재질·장식 없음) 생성자: 재질은 모두 rock, 장식은 없음 */
    public MapData(double width, double height, List<Shape> terrain, List<Checkpoint> checkpoints,
                   double momSpawnX, double dadSpawnX, double spawnY) {
        this(width, height, terrain, null, null, null, null, null, checkpoints, momSpawnX, dadSpawnX, spawnY);
    }

    public double spawnX(Role role) {
        return role == Role.DAD ? dadSpawnX : momSpawnX;
    }

    /** 세이브 포인트(체크포인트 번호, 0 = 시작)에 섰을 때의 몸 기준점 y */
    public double savePointY(int checkpointIndex) {
        Checkpoint c = checkpointIndex <= 0 ? null : checkpoint(checkpointIndex);
        return c != null ? c.y() : spawnY;
    }

    /** id 로 장치 찾기. 없으면 null */
    public Device device(String id) {
        for (Device d : devices) {
            if (d.id().equals(id)) return d;
        }
        return null;
    }

    /** 번호로 체크포인트 찾기. 없으면 null */
    public Checkpoint checkpoint(int index) {
        for (Checkpoint c : checkpoints) {
            if (c.index() == index) return c;
        }
        return null;
    }
}
