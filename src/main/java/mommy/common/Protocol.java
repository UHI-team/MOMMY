package mommy.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MOMMY 통신 프로토콜. 자세한 표는 docs/protocol.md.
 *
 * 형식: 한 메시지 = 한 줄 텍스트 "명령|값1|값2|..."
 * 전송: DataOutputStream.writeUTF(줄) / DataInputStream.readUTF()
 *       (10주차 실험: TCP 는 메시지 경계를 지켜 주지 않으므로 길이를 앞에 붙이는 writeUTF 사용)
 * 구분자: '|' (닉네임·채팅에 공백이 들어갈 수 있어서 공백 대신 '|')
 *
 * C→S : 클라이언트가 서버로 보냄, S→C : 서버가 클라이언트로 보냄.
 * 같은 이름이 양방향에 쓰이는 명령(STATE, CHECKPOINT, HELP_REQ, CHAT, LEAVE)은
 * 서버가 보낼 때 맨 앞에 "누가 했는지(playerId)"를 붙인다.
 *
 * 메시지를 만들 때는 아래의 정적 메서드(login(), state() 등)를 쓰고,
 * 받은 메시지는 Message.parse() 로 나눈 뒤 parseXxx() 로 해석한다.
 * 서버팀과 클라이언트팀이 같은 코드를 쓰므로 형식이 어긋날 일이 없다.
 *
 * 담당: 팀장(공통 코드)
 */
public final class Protocol {

    private Protocol() {
    }

    /** 값 구분자 */
    public static final String SEPARATOR = "|";
    /** split 용 정규식 */
    public static final String SEPARATOR_REGEX = "\\|";

    // ======================= 로비 =======================
    /** C→S LOGIN|닉네임 */
    public static final String LOGIN = "LOGIN";
    /** S→C LOGIN_OK|playerId|닉네임 */
    public static final String LOGIN_OK = "LOGIN_OK";
    /** S→C LOGIN_FAIL|이유 */
    public static final String LOGIN_FAIL = "LOGIN_FAIL";
    /** C→S ROOM_LIST  /  S→C ROOM_LIST|방개수|{방번호|방이름|인원|진행중(1/0)|비밀번호있음(1/0)}×방개수 */
    public static final String ROOM_LIST = "ROOM_LIST";
    /** C→S ROOM_CREATE|방이름|비밀번호  (만든 사람은 자동 입장. 비밀번호가 비면 누구나 들어올 수 있는 방) */
    public static final String ROOM_CREATE = "ROOM_CREATE";
    /** C→S ROOM_JOIN|방번호|비밀번호  (비밀번호 없는 방이면 비워 둔다) */
    public static final String ROOM_JOIN = "ROOM_JOIN";
    /**
     * S→C ROOM_STATE|방번호|방이름|비밀번호|인원|{playerId|닉네임|역할|준비(1/0)}×인원|시작지점
     * 방 안 사람에게만 가므로 비밀번호를 그대로 보낸다(친구에게 알려 줄 수 있게). 빈 값 = 비밀번호 없음.
     * 플레이어는 들어온 순서이고, 맨 앞 사람이 방장(비밀번호를 걸고 풀 수 있음)이다.
     * 시작지점(BEGIN / LAST_CLIMB / ESCAPE)은 맨 끝에 붙는다. 없으면 BEGIN 으로 본다(예전 판과 섞여도 안 깨지게).
     */
    public static final String ROOM_STATE = "ROOM_STATE";
    /** C→S ROOM_PASSWORD|비밀번호  (대기실에서 방장만. 빈 값 = 비밀번호 풀기. 바뀌면 ROOM_STATE·로비 ROOM_LIST 가 다시 간다) */
    public static final String ROOM_PASSWORD = "ROOM_PASSWORD";
    /**
     * C→S ROOM_START_AT|시작지점  (대기실에서 방장만. BEGIN=처음부터, LAST_CLIMB=마지막 등반 구간부터, ESCAPE=3D 탈출부터.
     * 바뀌면 ROOM_STATE 가 다시 간다)
     */
    public static final String ROOM_START_AT = "ROOM_START_AT";
    /** C→S ROLE|MOM 또는 ROLE|DAD */
    public static final String ROLE = "ROLE";
    /** C→S READY|1 (준비) / READY|0 (준비 취소) */
    public static final String READY = "READY";
    /** S→C START|방번호  (두 명 모두 준비 → 게임 시작, 곧 SCENE_PLAY|PROLOGUE 가 온다) */
    public static final String START = "START";
    /** C→S LEAVE (방 나가기)  /  S→C LEAVE|playerId|닉네임 (상대가 나감·끊김) */
    public static final String LEAVE = "LEAVE";

    // ======================= 진행 =======================
    /** S→C SCENE_PLAY|장면이름 (SceneId) */
    public static final String SCENE_PLAY = "SCENE_PLAY";
    /** C→S SCENE_DONE|장면이름  (다 봤거나 건너뛰기) */
    public static final String SCENE_DONE = "SCENE_DONE";
    /** S→C SCENE_PROGRESS|장면이름|다본인원|전체인원  ("상대가 아직 보는 중 1/2") */
    public static final String SCENE_PROGRESS = "SCENE_PROGRESS";
    /** S→C CLIMB_START  (등반 시작 또는 체크포인트 스토리 뒤 재개) */
    public static final String CLIMB_START = "CLIMB_START";
    /** C→S STATE|x|y|몸통각|망치각|망치길이|vx|vy  /  S→C STATE|playerId|x|y|몸통각|망치각|망치길이|vx|vy */
    public static final String STATE = "STATE";
    /** C→S CHECKPOINT|번호  /  S→C CHECKPOINT|playerId|번호  (번호 SUMMIT_INDEX = 정상) */
    public static final String CHECKPOINT = "CHECKPOINT";
    /** S→C CLEAR|걸린시간ms  (대개편: 3D 탈출을 마친 때. 첫 CLIMB_START 부터 잰 시간, 곧 SCENE_PLAY|ENDING) */
    public static final String CLEAR = "CLEAR";
    /** S→C GAME_OVER  (엔딩까지 끝, 대기실로 돌아감. 뒤이어 ROOM_STATE 가 온다) */
    public static final String GAME_OVER = "GAME_OVER";

    // ======================= 협동·공포 (P2) =======================
    /** C→S HELP_REQ (위에 있는 사람이 손 내밀기)  /  S→C HELP_REQ|playerId|닉네임 (아래 사람에게 전달) */
    public static final String HELP_REQ = "HELP_REQ";
    /** C→S HELP_ACCEPT (아래 사람이 수락) */
    public static final String HELP_ACCEPT = "HELP_ACCEPT";
    /** S→C HELP_RESULT|대상playerId|성공(1/0)|x|y|이유 (12주차 후반부터 쓰지 않음: 순간이동 대신 HELP_STATE) */
    public static final String HELP_RESULT = "HELP_RESULT";
    /**
     * S→C HELP_STATE|도와주는playerId|도움받는playerId|상태|이유 (12주차 후반, 망치 내밀어 끌어올리기).
     * 상태: OFFER(위 사람이 E 로 망치를 길게 내밂) / HOLD(아래 사람이 F 로 망치 머리를 잡음, 매달림) / NONE(거둠·놓음, 이유 붙음).
     * C→S 는 그대로 HELP_REQ(E: 내밀기 켜기/거두기) · HELP_ACCEPT(F: 잡기/놓기).
     */
    public static final String HELP_STATE = "HELP_STATE";
    public static final String HELP_OFFER = "OFFER";
    public static final String HELP_HOLD = "HOLD";
    public static final String HELP_NONE = "NONE";
    /** S→C THREAT|종류|x|y|지속ms  (인형 등장) */
    public static final String THREAT = "THREAT";
    /** C→S CHAT|내용  /  S→C CHAT|playerId|닉네임|내용 */
    public static final String CHAT = "CHAT";

    // ======================= 12주차: 협동 장치 =======================
    /** C→S SWITCH|장치id|1/0  (내 망치·몸이 그 장치의 버튼·발판을 누르기 시작/그만) */
    public static final String SWITCH = "SWITCH";
    /** S→C DEVICE|장치id|1/0  (장치 켜짐/꺼짐. 두 사람 중 하나라도 누르고 있으면 켜짐) */
    public static final String DEVICE = "DEVICE";

    // ======================= 12주차: 박사의 인형 추격·연타 =======================
    /** S→C DOLL|인형id|종류|x|y|쫓는playerId  (나타남·위치. 초당 DOLL_UPDATE_HZ 번) */
    public static final String DOLL = "DOLL";
    /** S→C DOLL_GONE|인형id|이유  (PUSHED=밀어냄, ESCAPED=도망침, RESET=다시 시작) */
    public static final String DOLL_GONE = "DOLL_GONE";
    /** S→C MASH_START|인형id|잡힌playerId|필요횟수|제한ms  (둘 다 스페이스 연타 시작) */
    public static final String MASH_START = "MASH_START";
    /** C→S MASH  (스페이스 한 번) */
    public static final String MASH = "MASH";
    /** S→C MASH_PROGRESS|지금횟수|필요횟수 */
    public static final String MASH_PROGRESS = "MASH_PROGRESS";
    /** S→C MASH_RESULT|성공(1/0)  (실패면 곧 SCENE_PLAY|PUSHED → RESPAWN|0) */
    public static final String MASH_RESULT = "MASH_RESULT";

    // ======================= 12주차: 떨어져서 게임오버 =======================
    /** C→S FALL_OUT|구간  (어려운 구간에서 떨어져 세이브 포인트 아래로 감) */
    public static final String FALL_OUT = "FALL_OUT";
    /** S→C FALL_GAMEOVER|떨어진playerId|되돌아갈체크포인트  (게임오버 화면, GAMEOVER_SCREEN_MS 뒤 RESPAWN) */
    public static final String FALL_GAMEOVER = "FALL_GAMEOVER";
    /** S→C RESPAWN|체크포인트번호  (둘 다 그 세이브 포인트 위로. 0 = 맨 처음 시작 위치. 뒤이어 CLIMB_START) */
    public static final String RESPAWN = "RESPAWN";

    /** DOLL_GONE 이유 */
    public static final String GONE_PUSHED = "PUSHED", GONE_ESCAPED = "ESCAPED", GONE_RESET = "RESET";
    /**
     * DOLL_GONE 덧붙임: 덤벼든 인형을 몸으로 피함. 메시지는 DOLL_GONE|id|ESCAPED|DODGED 로 보내서
     * 예전 클라이언트는 ESCAPED(따돌림)로 보고, 새 클라이언트는 이 값을 보고 "피했다" 연출을 한다.
     */
    public static final String GONE_DODGED = "DODGED";
    /** DOLL 의 움직임 상태 (덧붙임 값): 쫓는 중 / 멈춰 떨며 덤벼들 준비 / 덤벼드는 중 */
    public static final String DOLL_CHASE = "CHASE", DOLL_WINDUP = "WINDUP", DOLL_LUNGE = "LUNGE";

    // ======================= 공통 =======================
    /** S→C ERROR|코드|설명 */
    public static final String ERROR = "ERROR";

    // ERROR 코드
    public static final String ERR_BAD_REQUEST = "BAD_REQUEST";
    public static final String ERR_NOT_LOGGED_IN = "NOT_LOGGED_IN";
    public static final String ERR_ROOM_NOT_FOUND = "ROOM_NOT_FOUND";
    public static final String ERR_ROOM_FULL = "ROOM_FULL";
    public static final String ERR_ROOM_PLAYING = "ROOM_PLAYING";
    public static final String ERR_NOT_IN_ROOM = "NOT_IN_ROOM";
    public static final String ERR_ROLE_TAKEN = "ROLE_TAKEN";
    public static final String ERR_WRONG_PASSWORD = "WRONG_PASSWORD";
    public static final String ERR_NOT_ROOM_OWNER = "NOT_ROOM_OWNER";
    public static final String ERR_ROLE_REQUIRED = "ROLE_REQUIRED";
    public static final String ERR_HELP_INVALID = "HELP_INVALID";
    public static final String ERR_HELP_EXPIRED = "HELP_EXPIRED";

    /** THREAT 종류: 인형 */
    public static final String THREAT_DOLL = "DOLL";

    // =================================================================
    // 기본 도구
    // =================================================================

    /**
     * 명령과 값들을 '|'로 이어 한 줄을 만든다.
     * double 은 소수 셋째 자리까지(Locale.ROOT, 소수점은 항상 '.'), boolean 은 1/0,
     * enum 은 name(), null 은 빈 문자열, 문자열은 clean() 으로 '|'·줄바꿈을 없앤다.
     */
    public static String build(String command, Object... values) {
        StringBuilder sb = new StringBuilder(command);
        for (Object v : values) {
            sb.append(SEPARATOR).append(format(v));
        }
        return sb.toString();
    }

    private static String format(Object v) {
        if (v == null) return "";
        if (v instanceof Double || v instanceof Float) {
            return String.format(Locale.ROOT, "%.3f", ((Number) v).doubleValue());
        }
        if (v instanceof Boolean b) return b ? "1" : "0";
        if (v instanceof Enum<?> e) return e.name();
        if (v instanceof Number) return v.toString();
        return clean(v.toString());
    }

    /** 사용자가 입력한 글에서 구분자 '|'와 줄바꿈을 없앤다 ('|' → '/'). */
    public static String clean(String text) {
        if (text == null) return "";
        return text.replace('|', '/').replace('\r', ' ').replace('\n', ' ').trim();
    }

    /** clean 한 뒤 최대 길이로 자른다 */
    public static String clean(String text, int maxLen) {
        String s = clean(text);
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }

    // =================================================================
    // C→S 메시지 만들기
    // =================================================================

    /** C→S LOGIN|닉네임|판. 판(PROTOCOL_VERSION 2)은 경쟁 모드를 아는지 서버에 알린다. 예전 서버는 읽지 않고 넘긴다 */
    public static String login(String nickname) {
        return build(LOGIN, clean(nickname, GameConfig.NICKNAME_MAX), GameConfig.PROTOCOL_VERSION);
    }

    public static String roomListRequest() {
        return ROOM_LIST;
    }

    public static String roomCreate(String roomName) {
        return roomCreate(roomName, "");
    }

    /** 비밀번호가 비거나 null 이면 누구나 들어올 수 있는 방 */
    public static String roomCreate(String roomName, String password) {
        return build(ROOM_CREATE, clean(roomName, GameConfig.ROOM_NAME_MAX), cleanPassword(password));
    }

    /** C→S ROOM_CREATE|방이름|비밀번호|RACE|제한시간(분)|최대인원 (경쟁 방 만들기) */
    public static String roomCreateRace(String roomName, String password, int minutes, int maxPlayers) {
        return build(ROOM_CREATE, clean(roomName, GameConfig.ROOM_NAME_MAX), cleanPassword(password), MODE_RACE,
                minutes, maxPlayers);
    }

    public static String roomJoin(int roomId) {
        return roomJoin(roomId, "");
    }

    public static String roomJoin(int roomId, String password) {
        return build(ROOM_JOIN, roomId, cleanPassword(password));
    }

    /** 대기실에서 방장이 비밀번호를 걸거나(바꾸거나) 푼다(빈 값) */
    public static String roomPassword(String password) {
        return build(ROOM_PASSWORD, cleanPassword(password));
    }

    /** 대기실에서 방장이 시작 지점을 고른다 */
    public static String roomStartAt(StartPoint startPoint) {
        return build(ROOM_START_AT, (startPoint == null ? StartPoint.BEGIN : startPoint).toWire());
    }

    /** 비밀번호 다듬기: '|'·줄바꿈 없애고 앞뒤 공백 빼고 최대 길이로 자름. null 은 "" */
    public static String cleanPassword(String password) {
        return clean(password, GameConfig.ROOM_PASSWORD_MAX);
    }

    public static String leave() {
        return LEAVE;
    }

    public static String role(Role role) {
        return build(ROLE, Role.toWire(role));
    }

    public static String ready(boolean ready) {
        return build(READY, ready);
    }

    public static String sceneDone(SceneId scene) {
        return build(SCENE_DONE, scene);
    }

    /** C→S STATE (내 상태, playerId 없음) */
    public static String state(PlayerState s) {
        return build(STATE, s.x(), s.y(), s.bodyAngle(), s.hammerAngle(), s.hammerLen(), s.vx(), s.vy());
    }

    public static String checkpoint(int index) {
        return build(CHECKPOINT, index);
    }

    public static String helpRequest() {
        return HELP_REQ;
    }

    public static String helpAccept() {
        return HELP_ACCEPT;
    }

    public static String chat(String text) {
        return build(CHAT, clean(text, GameConfig.CHAT_MAX));
    }

    /** C→S SWITCH|장치id|1/0 */
    public static String switchState(String deviceId, boolean pressed) {
        return build(SWITCH, deviceId, pressed);
    }

    /** C→S MASH */
    public static String mash() {
        return MASH;
    }

    /** C→S FALL_OUT|구간 */
    public static String fallOut(int section) {
        return build(FALL_OUT, section);
    }

    // =================================================================
    // S→C 메시지 만들기
    // =================================================================

    public static String loginOk(int playerId, String nickname) {
        return build(LOGIN_OK, playerId, nickname);
    }

    public static String loginFail(String reason) {
        return build(LOGIN_FAIL, reason);
    }

    public static String roomList(List<RoomSummary> rooms) {
        StringBuilder sb = new StringBuilder(ROOM_LIST).append(SEPARATOR).append(rooms.size());
        for (RoomSummary r : rooms) {
            sb.append(SEPARATOR).append(r.roomId())
              .append(SEPARATOR).append(clean(r.name()))
              .append(SEPARATOR).append(r.playerCount())
              .append(SEPARATOR).append(r.playing() ? "1" : "0")
              .append(SEPARATOR).append(r.locked() ? "1" : "0");
        }
        // 경쟁 모드(판 2): 방마다 {모드|제한시간(분)|최대인원} 을 맨 뒤에 덧붙인다. 예전 클라이언트는 앞 5칸씩만 읽고 넘긴다
        for (RoomSummary r : rooms) {
            sb.append(SEPARATOR).append(r.race() ? MODE_RACE : MODE_STORY)
              .append(SEPARATOR).append(r.raceMinutes())
              .append(SEPARATOR).append(r.maxPlayers());
        }
        return sb.toString();
    }

    public static String roomState(RoomState room) {
        StringBuilder sb = new StringBuilder(ROOM_STATE)
                .append(SEPARATOR).append(room.roomId())
                .append(SEPARATOR).append(clean(room.name()))
                .append(SEPARATOR).append(cleanPassword(room.password()))
                .append(SEPARATOR).append(room.players().size());
        for (RoomState.Player p : room.players()) {
            sb.append(SEPARATOR).append(p.playerId())
              .append(SEPARATOR).append(clean(p.nickname()))
              .append(SEPARATOR).append(Role.toWire(p.role()))
              .append(SEPARATOR).append(p.ready() ? "1" : "0");
        }
        sb.append(SEPARATOR).append(room.startPoint().toWire()); // 맨 끝 (예전 클라이언트는 읽지 않고 넘긴다)
        return sb.toString();
    }

    public static String start(int roomId) {
        return build(START, roomId);
    }

    /** S→C LEAVE|playerId|닉네임 */
    public static String left(int playerId, String nickname) {
        return build(LEAVE, playerId, nickname);
    }

    public static String scenePlay(SceneId scene) {
        return build(SCENE_PLAY, scene);
    }

    public static String sceneProgress(SceneId scene, int done, int total) {
        return build(SCENE_PROGRESS, scene, done, total);
    }

    public static String climbStart() {
        return CLIMB_START;
    }

    /** S→C STATE (상대에게 중계, 맨 앞에 playerId) */
    public static String relayState(int playerId, PlayerState s) {
        return build(STATE, playerId, s.x(), s.y(), s.bodyAngle(), s.hammerAngle(), s.hammerLen(), s.vx(), s.vy());
    }

    /** S→C CHECKPOINT|playerId|번호 */
    public static String checkpointReached(int playerId, int index) {
        return build(CHECKPOINT, playerId, index);
    }

    public static String clear(long elapsedMs) {
        return build(CLEAR, elapsedMs);
    }

    public static String gameOver() {
        return GAME_OVER;
    }

    /** S→C HELP_REQ|playerId|닉네임 */
    public static String helpOffered(int fromPlayerId, String fromNickname) {
        return build(HELP_REQ, fromPlayerId, fromNickname);
    }

    /** S→C HELP_STATE|도와주는playerId|도움받는playerId|OFFER/HOLD/NONE|이유 */
    public static String helpState(int helperId, int targetId, String state, String reason) {
        return build(HELP_STATE, helperId, targetId, state, reason == null ? "" : reason);
    }

    public static String helpResult(int targetPlayerId, boolean ok, double x, double y, String reason) {
        return build(HELP_RESULT, targetPlayerId, ok, x, y, reason);
    }

    public static String threat(String kind, double x, double y, int durationMs) {
        return build(THREAT, kind, x, y, durationMs);
    }

    /** S→C CHAT|playerId|닉네임|내용 */
    public static String chatFrom(int playerId, String nickname, String text) {
        return build(CHAT, playerId, nickname, clean(text, GameConfig.CHAT_MAX));
    }

    /** S→C DEVICE|장치id|1/0 */
    public static String device(String deviceId, boolean on) {
        return build(DEVICE, deviceId, on);
    }

    /** S→C DOLL|인형id|종류|x|y|쫓는playerId */
    public static String doll(int dollId, String kind, double x, double y, int targetPlayerId) {
        return build(DOLL, dollId, kind, x, y, targetPlayerId);
    }

    /** S→C DOLL|인형id|종류|x|y|쫓는playerId|상태 (상태 = DOLL_CHASE/WINDUP/LUNGE, 예전 클라이언트는 무시) */
    public static String doll(int dollId, String kind, double x, double y, int targetPlayerId, String mode) {
        return build(DOLL, dollId, kind, x, y, targetPlayerId, mode);
    }

    /** S→C DOLL_GONE|인형id|이유 */
    public static String dollGone(int dollId, String reason) {
        return build(DOLL_GONE, dollId, reason);
    }

    /** S→C DOLL_GONE|인형id|ESCAPED|DODGED (덤벼든 인형을 피함) */
    public static String dollDodged(int dollId) {
        return build(DOLL_GONE, dollId, GONE_ESCAPED, GONE_DODGED);
    }

    /** S→C MASH_START|인형id|잡힌playerId|필요횟수|제한ms */
    public static String mashStart(int dollId, int targetPlayerId, int required, int durationMs) {
        return build(MASH_START, dollId, targetPlayerId, required, durationMs);
    }

    /** S→C MASH_PROGRESS|지금횟수|필요횟수 */
    public static String mashProgress(int count, int required) {
        return build(MASH_PROGRESS, count, required);
    }

    /** S→C MASH_RESULT|1/0 */
    public static String mashResult(boolean success) {
        return build(MASH_RESULT, success);
    }

    /** S→C FALL_GAMEOVER|떨어진playerId|되돌아갈체크포인트 */
    public static String fallGameOver(int playerId, int respawnCheckpoint) {
        return build(FALL_GAMEOVER, playerId, respawnCheckpoint);
    }

    /** S→C RESPAWN|체크포인트번호 (0 = 맨 처음) */
    public static String respawn(int checkpointIndex) {
        return build(RESPAWN, checkpointIndex);
    }

    public static String error(String code, String description) {
        return build(ERROR, code, description);
    }

    // =================================================================
    // 받은 메시지 해석 (복잡한 것만)
    // =================================================================

    /** C→S STATE|x|y|... 를 PlayerState 로 (서버가 씀) */
    public static PlayerState parseClientState(Message m) {
        return readState(m, 0);
    }

    /** S→C STATE|playerId|x|y|... 의 PlayerState 부분 (클라이언트가 씀). playerId 는 m.intArg(0) */
    public static PlayerState parseRelayedState(Message m) {
        return readState(m, 1);
    }

    private static PlayerState readState(Message m, int from) {
        return new PlayerState(
                m.doubleArg(from), m.doubleArg(from + 1), m.doubleArg(from + 2),
                m.doubleArg(from + 3), m.doubleArg(from + 4),
                m.doubleArg(from + 5), m.doubleArg(from + 6));
    }

    /** S→C ROOM_LIST 해석 */
    public static List<RoomSummary> parseRoomList(Message m) {
        int n = m.intArg(0);
        List<RoomSummary> list = new ArrayList<>(n);
        boolean extras = m.argCount() >= 1 + n * 8; // 경쟁 모드를 아는 서버면 뒤에 {모드|분|최대} 가 붙어 있다
        for (int i = 0; i < n; i++) {
            int base = 1 + i * 5;
            boolean race = false;
            int minutes = 0;
            int max = GameConfig.MAX_PLAYERS;
            if (extras) {
                int e = 1 + n * 5 + i * 3;
                race = MODE_RACE.equals(m.arg(e));
                minutes = m.intArg(e + 1);
                max = m.intArg(e + 2);
            }
            list.add(new RoomSummary(m.intArg(base), m.arg(base + 1), m.intArg(base + 2), m.boolArg(base + 3),
                    m.boolArg(base + 4), race, minutes, max));
        }
        return list;
    }

    /** S→C ROOM_STATE 해석 */
    public static RoomState parseRoomState(Message m) {
        int roomId = m.intArg(0);
        String name = m.arg(1);
        String password = m.arg(2);
        int n = m.intArg(3);
        List<RoomState.Player> players = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int base = 4 + i * 4;
            players.add(new RoomState.Player(m.intArg(base), m.arg(base + 1),
                    Role.parse(m.arg(base + 2)), m.boolArg(base + 3)));
        }
        StartPoint startPoint = StartPoint.parse(m.argOr(4 + n * 4, "")); // 예전 서버면 없음 → BEGIN
        return new RoomState(roomId, name, players, password, startPoint);
    }

    // =================================================================
    // 대개편: 흐름·정상 망치 팀 (정상의 큰 망치로 자기 항아리 깨기). 자세한 표는 docs/protocol.md 7장
    //   둘 다 정상 → SUMMIT_START → (HAMMER_PICK / POT_HIT / HAMMER_DROP …) → 둘 다 깨짐 → SCENE_PLAY|DOOR
    // =================================================================
    /** S→C SUMMIT_START|망치x|망치y  (둘 다 정상 → 정상 단계 시작. 큰 망치가 놓인 자리, m) */
    public static final String SUMMIT_START = "SUMMIT_START";
    /** C→S HAMMER_PICK  (F: 큰 망치 줍기. 서버가 아무도 안 들고 있고 가까운지 본다) */
    public static final String HAMMER_PICK = "HAMMER_PICK";
    /** C→S HAMMER_DROP|x|y  (F 다시: 큰 망치를 이 자리에 내려놓기, m) */
    public static final String HAMMER_DROP = "HAMMER_DROP";
    /** S→C HAMMER_STATE|들고있는playerId(0=바닥)|x|y  (줍거나 내려놓을 때마다. x, y 는 바닥에 놓인 자리) */
    public static final String HAMMER_STATE = "HAMMER_STATE";
    /** C→S POT_HIT  (큰 망치를 든 사람이 자기 항아리를 세게 내려침. 클라이언트가 세기로 판정, 서버는 든 사람·간격 확인) */
    public static final String POT_HIT = "POT_HIT";
    /** S→C POT_STATE|playerId|맞은횟수|깨짐(1/0) */
    public static final String POT_STATE = "POT_STATE";
    /** ERROR 코드: 큰 망치를 주울 수 없음 (상대가 들고 있음, 멂, 이미 깸 …) */
    public static final String ERR_HAMMER_INVALID = "HAMMER_INVALID";

    /** C→S HAMMER_PICK */
    public static String hammerPick() {
        return HAMMER_PICK;
    }

    /** C→S HAMMER_DROP|x|y */
    public static String hammerDrop(double x, double y) {
        return build(HAMMER_DROP, x, y);
    }

    /** C→S POT_HIT */
    public static String potHit() {
        return POT_HIT;
    }

    /** S→C SUMMIT_START|망치x|망치y */
    public static String summitStart(double hammerX, double hammerY) {
        return build(SUMMIT_START, hammerX, hammerY);
    }

    /** S→C HAMMER_STATE|들고있는playerId(0=바닥)|x|y */
    public static String hammerState(int holderId, double x, double y) {
        return build(HAMMER_STATE, holderId, x, y);
    }

    /** S→C POT_STATE|playerId|맞은횟수|깨짐(1/0) */
    public static String potState(int playerId, int hits, boolean broken) {
        return build(POT_STATE, playerId, hits, broken);
    }

    // ===== 3D 탈출 (ESCAPE) =====
    // 문이 쾅 닫힌 뒤(SCENE_PLAY|DOOR 다음) 1인칭 3D 건물에서 열쇠 둘(1층·지하)을 찾아 출구 문 자물쇠 둘에 꽂고 나가는 단계.
    // 좌표는 m (x 동쪽, y 위, z 남쪽), 각도는 도. 맵·판정 값은 mommy.common.escape (EscapeMap, EscapeRules).
    // 이 구역의 상수·만들기·해석은 3D 팀이 관리한다 (위쪽 구역과 섞지 않는다).
    // =================================================================

    /**
     * S→C ESCAPE_START|열쇠0자리|시작x|시작z|열쇠1자리  (탈출 시작. 엄마는 시작 자리 왼쪽, 아빠는 오른쪽에 선다).
     * 열쇠는 둘(1층 하나·지하 하나). 맨 끝 열쇠1자리가 없으면(예전 판) 열쇠 하나짜리로 본다(-1).
     */
    public static final String ESCAPE_START = "ESCAPE_START";
    /** C→S FSTATE|x|y|z|yaw|pitch (초당 30번)  /  S→C FSTATE|playerId|x|y|z|yaw|pitch (상대에게만) */
    public static final String FSTATE = "FSTATE";
    /** C→S KEY_PICK|열쇠번호  (E: 열쇠 줍기. 서버가 마지막 FSTATE 로 거리를 잰다. 번호가 없으면 가장 가까운 것) */
    public static final String KEY_PICK = "KEY_PICK";
    /** S→C KEY_STATE|들고있는playerId|열쇠번호  (0 = 제자리, -1 = 출구 문 자물쇠에 꽂힘. 번호가 없으면 0번) */
    public static final String KEY_STATE = "KEY_STATE";
    /**
     * S→C KEY_MOVE|열쇠번호|새자리  (제자리에 놓인 열쇠가 같은 층의 다른 자리로 옮겨짐. 새자리 = EscapeMap.keySpots 번호.
     * 잡혀서 돌아갈 때, 그리고 아무도 근처에 없을 때 EscapeRules.KEY_SHUFFLE_MS 마다. 예전 클라이언트는 무시한다)
     */
    public static final String KEY_MOVE = "KEY_MOVE";
    /** C→S DOOR_OPEN  (열쇠 든 사람이 출구 문 앞에서 E → 든 열쇠를 자물쇠에 꽂는다. 둘 다 꽂히면 문이 열림) */
    public static final String DOOR_OPEN = "DOOR_OPEN";
    /** S→C EXIT_STATE|열림(1/0) */
    public static final String EXIT_STATE = "EXIT_STATE";
    /** S→C FDOLL|id|종류|x|z|yaw  (2단계: 3D 맵을 돌아다니는 인형·해피 박사, 초당 10번. y 는 그 자리 바닥 높이) */
    public static final String FDOLL = "FDOLL";
    /** S→C ESCAPE_CAUGHT|잡힌playerId  (점프스케어 뒤 둘 다 시작 자리로, 손에 든 열쇠는 제자리로. 뒤이어 KEY_STATE|0|i. 꽂은 열쇠는 그대로) */
    public static final String ESCAPE_CAUGHT = "ESCAPE_CAUGHT";

    /**
     * C→S FSWING|분류|x|y|z  (좌클릭 팔 휘두르기. 분류 = none(헛손질)·wood·metal·box·wall·soft·plastic, x y z = 맞은 자리)
     * S→C FSWING|playerId|분류|x|y|z  (상대에게만 중계. 받은 쪽은 그 자리에서 타격음을 거리에 따라 듣는다. 게임 판정 없음)
     */
    public static final String FSWING = "FSWING";

    /** FDOLL 종류: 해피 박사 */
    public static final String FDOLL_DOCTOR = "DOCTOR";

    /** S→C ESCAPE_START|열쇠0자리|시작x|시작z|열쇠1자리 */
    public static String escapeStart(int keySpot0, double startX, double startZ, int keySpot1) {
        return build(ESCAPE_START, keySpot0, startX, startZ, keySpot1);
    }

    /** S→C ESCAPE_START (열쇠 하나짜리, 예전 형식) */
    public static String escapeStart(int keySpot, double startX, double startZ) {
        return build(ESCAPE_START, keySpot, startX, startZ);
    }

    /** C→S FSTATE|x|y|z|yaw|pitch (내 상태, playerId 없음) */
    public static String fstate(mommy.common.escape.FpsState s) {
        return build(FSTATE, s.x(), s.y(), s.z(), s.yaw(), s.pitch());
    }

    /** S→C FSTATE|playerId|x|y|z|yaw|pitch (상대에게 중계) */
    public static String relayFstate(int playerId, mommy.common.escape.FpsState s) {
        return build(FSTATE, playerId, s.x(), s.y(), s.z(), s.yaw(), s.pitch());
    }

    /** C→S KEY_PICK (가장 가까운 열쇠) */
    public static String keyPick() {
        return KEY_PICK;
    }

    /** C→S KEY_PICK|열쇠번호 */
    public static String keyPick(int keyIndex) {
        return build(KEY_PICK, keyIndex);
    }

    /** S→C KEY_STATE|들고있는playerId (0번 열쇠, 0 = 제자리) */
    public static String keyState(int holderPlayerId) {
        return build(KEY_STATE, holderPlayerId);
    }

    /** S→C KEY_STATE|들고있는playerId|열쇠번호 (0 = 제자리, -1 = 자물쇠에 꽂힘) */
    public static String keyState(int holderPlayerId, int keyIndex) {
        return build(KEY_STATE, holderPlayerId, keyIndex);
    }

    /** S→C KEY_MOVE|열쇠번호|새자리 */
    public static String keyMove(int keyIndex, int spot) {
        return build(KEY_MOVE, keyIndex, spot);
    }

    /** C→S DOOR_OPEN */
    public static String doorOpen() {
        return DOOR_OPEN;
    }

    /** S→C EXIT_STATE|1/0 */
    public static String exitState(boolean open) {
        return build(EXIT_STATE, open);
    }

    /** S→C FDOLL|id|종류|x|z|yaw */
    public static String fdoll(int id, String kind, double x, double z, double yaw) {
        return build(FDOLL, id, kind, x, z, yaw);
    }

    /** S→C ESCAPE_CAUGHT|잡힌playerId */
    public static String escapeCaught(int playerId) {
        return build(ESCAPE_CAUGHT, playerId);
    }

    /** C→S FSWING|분류|x|y|z */
    public static String fswing(String kind, double x, double y, double z) {
        return build(FSWING, kind, x, y, z);
    }

    /** S→C FSWING|playerId|분류|x|y|z (상대에게 중계) */
    public static String relayFswing(int playerId, String kind, double x, double y, double z) {
        return build(FSWING, playerId, kind, x, y, z);
    }

    /** C→S FSTATE|x|y|z|yaw|pitch 해석 (서버가 씀) */
    public static mommy.common.escape.FpsState parseClientFstate(Message m) {
        return readFstate(m, 0);
    }

    /** S→C FSTATE|playerId|x|y|z|yaw|pitch 의 상태 부분 (클라이언트가 씀). playerId 는 m.intArg(0) */
    public static mommy.common.escape.FpsState parseRelayedFstate(Message m) {
        return readFstate(m, 1);
    }

    private static mommy.common.escape.FpsState readFstate(Message m, int from) {
        return new mommy.common.escape.FpsState(m.doubleArg(from), m.doubleArg(from + 1), m.doubleArg(from + 2),
                m.doubleArg(from + 3), m.doubleArg(from + 4));
    }

    // =================================================================
    // 경쟁 모드 (RACE): 최대 8명, 제한 시간(5·10·15분) 동안 5분마다 맵이 바뀌는 스테이지. 자세한 표는 docs/protocol.md 9장
    //   ROOM_CREATE|이름|비번|RACE|분|최대 → RACE_START(나) + RACE_PHASE(나) + RACE_RECORDS(나) + RACE_JOINED(남) + RACE_PLAYERS(모두)
    //   방장 RACE_GO → COUNTDOWN → PLAY(스테이지 1) → BREAK → PLAY(2) … → RESULT(우승 화면) → WAIT(다시 연습)
    //   점수 = 스테이지가 끝나는 순간 각자의 "지금 높이"(최고 높이가 아님). 총점이 가장 높은 사람이 우승
    // =================================================================
    /** ROOM_CREATE 네 번째 값: 경쟁 방 / 스토리 방 (ROOM_LIST 덧붙임 값에도 씀) */
    public static final String MODE_RACE = "RACE";
    public static final String MODE_STORY = "STORY";
    /** S→C RACE_START|방번호|방이름|제한시간(분)|최대인원|내모습(MOM/DAD)|자리번호|비밀번호 (경쟁 방에 들어감) */
    public static final String RACE_START = "RACE_START";
    /** S→C RACE_PHASE|단계|스테이지(0부터)|스테이지수|맵|남은ms|방장id|다음맵(-=없음)  (단계가 바뀔 때 모두에게, 들어올 때 나에게) */
    public static final String RACE_PHASE = "RACE_PHASE";
    /** S→C RACE_PLAYERS|n|{id|닉네임|모습|총점|스테이지별점수(쉼표, -1=안 함)}… (들어오고 나가고 스테이지가 끝날 때마다) */
    public static final String RACE_PLAYERS = "RACE_PLAYERS";
    /** S→C RACE_JOINED|id|닉네임  (누가 들어왔다. 들어온 사람 빼고 모두에게) */
    public static final String RACE_JOINED = "RACE_JOINED";
    /** C→S RACE_GO  (방장: 대기 중에 판 시작) */
    public static final String RACE_GO = "RACE_GO";
    /** S→C RACE_RECORDS|제한시간(분)|n|{닉네임|총점}…  (그 제한 시간의 역대 최고 총점, 들어갈 때와 판이 끝날 때) */
    public static final String RACE_RECORDS = "RACE_RECORDS";

    /** 경쟁 방 단계 */
    public enum RacePhase {
        /** 판을 기다리는 중: 자유롭게 연습 (방장이 [G]로 시작) */
        WAIT,
        /** 3·2·1 (맨 아래에 세우고 멈춤) */
        COUNTDOWN,
        /** 스테이지 진행 중 */
        PLAY,
        /** 스테이지 끝: 점수를 보여 주고 다음 맵으로 */
        BREAK,
        /** 판 끝: 우승 화면 */
        RESULT;

        public static RacePhase parse(String s) {
            try {
                return valueOf(s);
            } catch (RuntimeException e) {
                return WAIT;
            }
        }
    }

    /** 경쟁 방 안 한 사람 (RACE_PLAYERS). stages = 스테이지별 점수 (-1 = 그 스테이지에 없었음), 판을 시작하기 전에는 빈 목록 */
    public record RacePlayer(int playerId, String nickname, Role look, int total, List<Integer> stages) {
        public RacePlayer {
            stages = stages == null ? List.of() : List.copyOf(stages);
        }

        /** 스테이지 i 점수 (없으면 -1) */
        public int stage(int i) {
            return i >= 0 && i < stages.size() ? stages.get(i) : -1;
        }
    }

    /** 최고 총점 한 줄 (RACE_RECORDS) */
    public record RaceRecord(String nickname, int points) {
    }

    /** RACE_START 내용 */
    public record RaceStart(int roomId, String roomName, int minutes, int maxPlayers, Role look, int slot,
                            String password) {
    }

    /** RACE_PHASE 내용 (nextMap 은 없으면 null) */
    public record RacePhaseInfo(RacePhase phase, int stage, int stageCount, RaceMap map, long remainingMs, int ownerId,
                                RaceMap nextMap) {
    }

    public static String raceStart(int roomId, String roomName, int minutes, int maxPlayers, Role look, int slot,
                                   String password) {
        return build(RACE_START, roomId, clean(roomName), minutes, maxPlayers, Role.toWire(look), slot,
                cleanPassword(password));
    }

    public static RaceStart parseRaceStart(Message m) {
        Role look = Role.parse(m.arg(4));
        return new RaceStart(m.intArg(0), m.arg(1), m.intArg(2), m.intArg(3), look != null ? look : Role.MOM,
                m.intArg(5), m.argOr(6, ""));
    }

    public static String racePhase(RacePhaseInfo p) {
        return build(RACE_PHASE, p.phase().name(), p.stage(), p.stageCount(), p.map().toWire(),
                Math.max(0, p.remainingMs()), p.ownerId(), p.nextMap() != null ? p.nextMap().toWire() : "-");
    }

    public static RacePhaseInfo parseRacePhase(Message m) {
        RaceMap map = RaceMap.parse(m.arg(3));
        return new RacePhaseInfo(RacePhase.parse(m.arg(0)), m.intArg(1), m.intArg(2), map != null ? map : RaceMap.CLIFF,
                m.longArg(4), m.intArg(5), RaceMap.parse(m.argOr(6, "-")));
    }

    public static String racePlayers(List<RacePlayer> players) {
        StringBuilder sb = new StringBuilder(RACE_PLAYERS).append(SEPARATOR).append(players.size());
        for (RacePlayer p : players) {
            StringBuilder st = new StringBuilder();
            for (int v : p.stages()) {
                if (st.length() > 0) st.append(',');
                st.append(v);
            }
            sb.append(SEPARATOR).append(p.playerId())
              .append(SEPARATOR).append(clean(p.nickname()))
              .append(SEPARATOR).append(Role.toWire(p.look()))
              .append(SEPARATOR).append(p.total())
              .append(SEPARATOR).append(st);
        }
        return sb.toString();
    }

    public static List<RacePlayer> parseRacePlayers(Message m) {
        int n = m.intArg(0);
        List<RacePlayer> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int b = 1 + i * 5;
            Role look = Role.parse(m.arg(b + 2));
            List<Integer> stages = new ArrayList<>();
            String st = m.argOr(b + 4, "");
            if (!st.isBlank()) {
                for (String v : st.split(",")) stages.add(Integer.parseInt(v.trim()));
            }
            list.add(new RacePlayer(m.intArg(b), m.arg(b + 1), look != null ? look : Role.MOM, m.intArg(b + 3), stages));
        }
        return list;
    }

    public static String raceJoined(int playerId, String nickname) {
        return build(RACE_JOINED, playerId, clean(nickname));
    }

    /** C→S RACE_GO */
    public static String raceGo() {
        return RACE_GO;
    }

    public static String raceRecords(int minutes, List<RaceRecord> records) {
        StringBuilder sb = new StringBuilder(RACE_RECORDS).append(SEPARATOR).append(minutes)
                .append(SEPARATOR).append(records.size());
        for (RaceRecord r : records) {
            sb.append(SEPARATOR).append(clean(r.nickname())).append(SEPARATOR).append(r.points());
        }
        return sb.toString();
    }

    public static List<RaceRecord> parseRaceRecords(Message m) {
        int n = m.intArg(1);
        List<RaceRecord> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new RaceRecord(m.arg(2 + i * 2), m.intArg(3 + i * 2)));
        }
        return list;
    }

    /** 남은 시간(ms)을 "4:05" 모양으로 (올림) */
    public static String formatClock(long ms) {
        long s = (Math.max(0, ms) + 999) / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** 점수를 "123점" 으로 */
    public static String formatPoints(int points) {
        return points < 0 ? "-" : points + "점";
    }
}
