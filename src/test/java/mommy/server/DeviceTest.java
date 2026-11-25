package mommy.server;

import org.junit.jupiter.api.Test;

import mommy.common.GameConfig;
import mommy.common.Protocol;
import mommy.common.SceneId;

/**
 * 협동 장치 테스트 (12주차): SWITCH|장치id|1/0 → DEVICE|장치id|1/0.
 * 장치는 "두 사람 중 하나라도 누르고 있으면 켜짐". 바뀔 때만 알리고,
 * CLIMB_START 뒤에는 알고 있는 장치를 전부 다시 보내며, RESPAWN 하면 모든 스위치를 뗀 것으로 친다.
 *
 * 게임오버 화면 시간(RESPAWN)은 서버 타이머를 끄고 tick 을 직접 불러 확인한다.
 *
 * 담당: 서버팀
 */
class DeviceTest extends ServerTestBase {

    private TestClient a;
    private TestClient b;

    @Override
    protected boolean runTimer() {
        return false; // tick 은 테스트가 직접 부른다
    }

    private void climb() throws Exception {
        a = login("허윤");
        b = login("이성수");
        startClimbing(a, b);
    }

    @Test
    void deviceIsOnWhileEitherPlayerPresses() throws Exception {
        climb();
        a.send(Protocol.switchState("gate1", true)); // a 가 버튼을 누름 → 켜짐
        expectNext("DEVICE|gate1|1", a, b);

        b.send(Protocol.switchState("gate1", true)); // 둘 다 누름 → 이미 켜져 있으니 알림 없음
        expectNothing(b, a);
        a.send(Protocol.switchState("gate1", false)); // a 만 뗌 → b 가 누르고 있으니 그대로 켜짐
        expectNothing(a, b);
        b.send(Protocol.switchState("gate1", false)); // 둘 다 뗌 → 꺼짐
        expectNext("DEVICE|gate1|0", a, b);
        b.send(Protocol.switchState("gate1", false)); // 이미 뗀 것을 또 뗌 → 무시
        expectNothing(b, a);

        // 장치마다 따로 센다
        b.send(Protocol.switchState("lift2", true));
        expectNext("DEVICE|lift2|1", a, b);
        a.send(Protocol.switchState("gate1", true));
        expectNext("DEVICE|gate1|1", a, b);
    }

    @Test
    void allKnownDevicesAreResentAfterClimbStart() throws Exception {
        climb();
        a.send(Protocol.switchState("gate1", true));   // 켜짐 (계속 누르고 있음)
        expectNext("DEVICE|gate1|1", a, b);
        b.send(Protocol.switchState("lift2", true));
        expectNext("DEVICE|lift2|1", a, b);
        b.send(Protocol.switchState("lift2", false));  // 꺼짐
        expectNext("DEVICE|lift2|0", a, b);
        b.send(Protocol.switchState("bridge3", true)); // 켜짐
        expectNext("DEVICE|bridge3|1", a, b);

        // 체크포인트 스토리 컷신
        a.send(Protocol.checkpoint(1));
        b.send(Protocol.checkpoint(1));
        waitScene(SceneId.STORY_1, a, b);

        // 컷신이 시작되기 직전에 뗀 것이 늦게 와도 반영한다 (안 그러면 켜진 채로 남음)
        b.send(Protocol.switchState("bridge3", false));
        expectNext("DEVICE|bridge3|0", a, b);

        // 등반 재개: CLIMB_START 바로 뒤에 알고 있는 장치를 처음 알게 된 순서대로 전부 다시
        bothDone(SceneId.STORY_1, a, b);
        for (TestClient c : new TestClient[] {a, b}) {
            c.waitFor(Protocol.CLIMB_START);
            expectNext("DEVICE|gate1|1", c);
            expectNext("DEVICE|lift2|0", c);
            expectNext("DEVICE|bridge3|0", c);
        }
    }

    @Test
    void respawnReleasesEverySwitch() throws Exception {
        climb();
        a.send(Protocol.switchState("gate1", true));
        expectNext("DEVICE|gate1|1", a, b);

        b.send(Protocol.fallOut(0)); // b 가 떨어짐 → 게임오버
        expectNext("FALL_GAMEOVER|" + b.id + "|0", a, b);
        long gameOverEnds = Room.now() + GameConfig.GAMEOVER_SCREEN_MS; // 받은 뒤 시각 + 3초 ≥ 서버가 정한 끝 시각

        // 게임오버 화면 중의 SWITCH 는 무시 (처음 보는 장치도 기억하지 않음)
        b.send(Protocol.switchState("lift2", true));
        expectNothing(b, a);

        room().tick(gameOverEnds); // 게임오버 화면이 끝남
        for (TestClient c : new TestClient[] {a, b}) {
            expectNext("RESPAWN|0", c);
            expectNext("CLIMB_START", c);
            expectNext("DEVICE|gate1|0", c); // a 가 누르던 것도 뗀 것으로 → 꺼짐
        }
        expectNothing(a, b); // lift2 는 모르는 장치라 보내지 않는다

        // 서버는 a 가 뗀 것으로 기억하므로, a 의 늦은 "뗌"은 바뀐 게 없고 다시 누르면 켜진다
        a.send(Protocol.switchState("gate1", false));
        expectNothing(a, b);
        a.send(Protocol.switchState("gate1", true));
        expectNext("DEVICE|gate1|1", a, b);
    }

    @Test
    void badOrOutOfGameSwitchIsHandledQuietly() throws Exception {
        a = login("허윤");
        b = login("이성수");
        TestClient lobby = login("구경꾼");

        lobby.send(Protocol.switchState("gate1", true)); // 방 밖: 늦게 온 메시지일 수 있어서 조용히 무시
        expectNothing(lobby);

        twoInRoom(a, b);
        a.send(Protocol.switchState("gate1", true)); // 대기실: 무시
        expectNothing(a, b);

        a.send("SWITCH||1"); // 빈 장치 id
        a.waitForError(Protocol.ERR_BAD_REQUEST);
        a.send(Protocol.switchState("x".repeat(GameRules.DEVICE_ID_MAX + 1), true)); // 너무 긴 id
        a.waitForError(Protocol.ERR_BAD_REQUEST);
    }
}
