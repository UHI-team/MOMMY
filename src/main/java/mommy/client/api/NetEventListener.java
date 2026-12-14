package mommy.client.api;

import java.util.List;

import mommy.common.RoomState;
import mommy.common.RoomSummary;
import mommy.common.SceneId;

/**
 * 서버에서 온 이벤트를 받는 쪽 (구현: 팀장의 ClientController).
 * NetworkClient 구현은 모든 메서드를 Swing EDT 에서 불러야 한다.
 * STATE 는 여기로 오지 않는다(NetworkClient.sampleOpponent 로 꺼내 감).
 *
 * 메시지 ↔ 메서드 대응은 docs/protocol.md 참고.
 *
 * 담당: 팀장
 */
public interface NetEventListener {

    /** LOGIN_OK|playerId|닉네임 */
    default void onLoginOk(int myPlayerId, String nickname) {
    }

    /** LOGIN_FAIL|이유 */
    default void onLoginFail(String reason) {
    }

    /** ROOM_LIST */
    default void onRoomList(List<RoomSummary> rooms) {
    }

    /** ROOM_STATE */
    default void onRoomState(RoomState room) {
    }

    /** START|방번호 */
    default void onGameStart(int roomId) {
    }

    /** SCENE_PLAY|장면 */
    default void onScenePlay(SceneId scene) {
    }

    /** SCENE_PROGRESS|장면|다본인원|전체 */
    default void onSceneProgress(SceneId scene, int done, int total) {
    }

    /** CLIMB_START */
    default void onClimbStart() {
    }

    /** CHECKPOINT|playerId|번호 (나 자신 포함, 두 사람 모두에게 온다) */
    default void onCheckpoint(int playerId, int index) {
    }

    /** CLEAR|걸린시간ms */
    default void onClear(long elapsedMs) {
    }

    /** GAME_OVER */
    default void onGameOver() {
    }

    /** HELP_REQ|playerId|닉네임 (상대가 손을 내밂) */
    default void onHelpRequest(int fromPlayerId, String fromNickname) {
    }

    /** HELP_STATE|도와주는playerId|도움받는playerId|OFFER/HOLD/NONE|이유 (12주차 후반: 망치 내밀어 끌어올리기) */
    default void onHelpState(int helperId, int targetId, String state, String reason) {
    }

    /** HELP_RESULT|대상|성공|x|y|이유 (12주차 후반부터 서버가 보내지 않음) */
    default void onHelpResult(int targetPlayerId, boolean ok, double x, double y, String reason) {
    }

    /** THREAT|종류|x|y|지속ms */
    default void onThreat(String kind, double x, double y, int durationMs) {
    }

    /** CHAT|playerId|닉네임|내용 (내가 보낸 것도 돌아온다) */
    default void onChat(int playerId, String nickname, String text) {
    }

    /** LEAVE|playerId|닉네임 (상대가 나갔거나 끊김) */
    default void onPlayerLeft(int playerId, String nickname) {
    }

    /** ERROR|코드|설명 */
    default void onError(String code, String description) {
    }

    // ---------------- 12주차 ----------------

    /** DEVICE|장치id|1/0 */
    default void onDeviceState(String deviceId, boolean on) {
    }

    /** DOLL|인형id|종류|x|y|쫓는playerId (나타남·위치 갱신, 초당 10번) */
    default void onDoll(int dollId, String kind, double x, double y, int targetPlayerId) {
    }

    /** DOLL 의 덤벼들기 상태 (Protocol.DOLL_CHASE/WINDUP/LUNGE). onDoll 바로 뒤에 온다 */
    default void onDollMode(int dollId, String mode) {
    }

    /** DOLL_GONE|인형id|이유 (덤벼든 인형을 피했으면 이유 = Protocol.GONE_DODGED) */
    default void onDollGone(int dollId, String reason) {
    }

    /** MASH_START|인형id|잡힌playerId|필요횟수|제한ms */
    default void onMashStart(int dollId, int targetPlayerId, int required, int durationMs) {
    }

    /** MASH_PROGRESS|지금횟수|필요횟수 */
    default void onMashProgress(int count, int required) {
    }

    /** MASH_RESULT|1/0 */
    default void onMashResult(boolean success) {
    }

    /** FALL_GAMEOVER|떨어진playerId|되돌아갈체크포인트 */
    default void onFallGameOver(int playerId, int respawnCheckpoint) {
    }

    /** RESPAWN|체크포인트번호 (0 = 맨 처음) */
    default void onRespawn(int checkpointIndex) {
    }

    // ---------------- 대개편: 정상의 큰 망치 (흐름 팀) ----------------

    /** SUMMIT_START|망치x|망치y (둘 다 정상 → 정상 단계 시작) */
    default void onSummitStart(double hammerX, double hammerY) {
    }

    /** HAMMER_STATE|들고있는playerId(0=바닥)|x|y */
    default void onHammerState(int holderId, double x, double y) {
    }

    /** POT_STATE|playerId|맞은횟수|깨짐 */
    default void onPotState(int playerId, int hits, boolean broken) {
    }

    /** 서버와 연결이 끊김 (서버 종료, 네트워크 오류) */
    default void onDisconnected(String reason) {
    }

    // ===== 3D 탈출 (ESCAPE) =====  (3D 팀. FSTATE 는 여기로 오지 않는다: NetworkClient.sampleEscapeOpponent)

    /** ESCAPE_START|열쇠자리번호|시작x|시작z (열쇠 하나짜리, 예전 형식) */
    default void onEscapeStart(int keySpot, double startX, double startZ) {
    }

    /** ESCAPE_START|열쇠0자리|시작x|시작z|열쇠1자리 (열쇠1자리 -1 = 열쇠 하나짜리) */
    default void onEscapeStart(int keySpot0, double startX, double startZ, int keySpot1) {
        onEscapeStart(keySpot0, startX, startZ);
    }

    /** KEY_STATE|들고있는playerId (0번 열쇠, 0 = 제자리) */
    default void onKeyState(int holderPlayerId) {
    }

    /** KEY_STATE|들고있는playerId|열쇠번호 (0 = 제자리, -1 = 출구 문 자물쇠에 꽂힘) */
    default void onKeyState(int holderPlayerId, int keyIndex) {
        if (keyIndex == 0) onKeyState(holderPlayerId);
    }

    /** KEY_MOVE|열쇠번호|새자리 (놓인 열쇠가 같은 층의 다른 자리로 옮겨짐) */
    default void onKeyMove(int keyIndex, int spot) {
    }

    /** EXIT_STATE|1/0 */
    default void onExitState(boolean open) {
    }

    /** FDOLL|id|종류|x|z|yaw (초당 10번. 종류 GONE = 치움) */
    default void onFDoll(int id, String kind, double x, double z, double yaw) {
    }

    /** ESCAPE_CAUGHT|잡힌playerId */
    default void onEscapeCaught(int playerId) {
    }

    /** FSWING|playerId|분류|x|y|z (상대가 팔을 휘두름, 소리용) */
    default void onEscapeSwing(int playerId, String kind, double x, double y, double z) {
    }

    // ===== 경쟁 모드 (RACE): 최대 8명, 정상까지 누가 빨리. 모두 EDT =====
    /** RACE_START: 경쟁 방에 들어감 → 바로 맨 아래에서 시작 */
    default void onRaceStart(mommy.common.Protocol.RaceStart start) {
    }

    /** RACE_PLAYERS: 방 안 사람 목록 (들어오고 나가고 완주할 때마다) */
    default void onRacePlayers(List<mommy.common.Protocol.RacePlayer> players) {
    }

    /** RACE_JOINED: 누가 들어왔다 */
    default void onRaceJoined(int playerId, String nickname) {
    }

    /** RACE_FINISH: 누가 정상에 닿았다 (rank 0 = 순위 밖) */
    default void onRaceFinish(int playerId, String nickname, long ms, int rank, boolean personalBest) {
    }

    /** RACE_RECORDS: 그 맵 최고 기록 */
    default void onRaceRecords(mommy.common.RaceMap map, List<mommy.common.Protocol.RaceRecord> records) {
    }
}
