package mommy.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import mommy.common.PlayerState;
import mommy.server.GameServer;
import mommy.server.ServerLog;

/**
 * 12주차 통합 테스트: 진짜 서버 + 진짜 클라이언트 통신(ServerConnection) 2개로
 * 협동 장치, 박사의 인형 추격·연타(성공/실패), 떨어져서 게임오버를 끝까지 돌려 본다.
 * 화면·물리는 빼고, 클라이언트가 보낼 메시지를 직접 보낸다. 정체 시간은 1초로 줄여서 빨리 확인한다.
 *
 * 담당: 팀장 (서버팀·네트워크팀 결과를 함께 검증)
 */
class CoopRulesEndToEndTest {

    private GameServer server;
    private EndToEndTest t;

    @BeforeEach
    void setUp() throws Exception {
        server = new GameServer(0, 1, new ServerLog(false)); // 정체 1초면 인형 등장
        server.start();
        t = new EndToEndTest();
        t.server = server;
        t.mom = new EndToEndTest.Bot("엄마");
        t.dad = new EndToEndTest.Bot("아빠");
        t.mom.net.connect("127.0.0.1", server.getPort());
        t.dad.net.connect("127.0.0.1", server.getPort());
        t.lobbyToClimb();
        // 둘 다 가만히 서 있음 (엄마가 더 낮음 → 인형은 엄마를 쫓는다)
        PlayerState momAt = new PlayerState(5, 3, 0, 1.0, 1.5, 0, 0);
        PlayerState dadAt = new PlayerState(8, 6, 0, 1.0, 1.5, 0, 0);
        t.mom.net.startStateStream(() -> momAt);
        t.dad.net.startStateStream(() -> dadAt);
    }

    @AfterEach
    void tearDown() {
        t.mom.net.disconnect();
        t.dad.net.disconnect();
        server.stop();
    }

    @Test
    void switchOpensDeviceForBothWhileAnyoneHoldsIt() throws Exception {
        t.mom.net.sendSwitch("gate1", true);
        t.mom.await("DEVICE:gate1:1");
        t.dad.await("DEVICE:gate1:1");
        t.dad.net.sendSwitch("gate1", true);
        Thread.sleep(200); // 두 사람은 다른 연결이라, 아빠의 누름이 엄마의 뗌보다 먼저 서버에 닿게 (부하가 클 때 순서가 바뀌던 것)
        t.mom.net.sendSwitch("gate1", false); // 아빠가 아직 누르고 있음 → 계속 열림
        t.dad.net.sendSwitch("gate1", false);
        t.mom.await("DEVICE:gate1:0");
        t.dad.await("DEVICE:gate1:0");
        assertEquals(1, t.mom.history.stream().filter(e -> e.equals("DEVICE:gate1:0")).count(), "닫힘은 둘 다 뗐을 때 한 번만");
    }

    @Test
    void dollChasesLowerPlayerAndMashingTogetherPushesItAway() throws Exception {
        String doll = t.mom.awaitLong(e -> e.startsWith("DOLL:"), "인형 등장", 6000);
        assertTrue(doll.matches("DOLL:(RABBIT|PORCELAIN|SLICE|ROLYPOLY):" + t.mom.myId), "인형(넷 중 무작위)이 더 낮은 엄마를 쫓아야 함: " + doll);
        t.mom.awaitLong(e -> e.startsWith("MASH_START"), "붙잡힘", 15000);
        t.dad.awaitLong(e -> e.startsWith("MASH_START"), "붙잡힘(아빠 화면)", 2000);
        Thread.sleep(mommy.common.GameConfig.CATCH_SCARE_MS + 200); // 점프스케어가 끝나야 센다
        // 둘이 연타 (사람당 초당 14번 제한이라 70 ms 간격으로)
        for (int i = 0; i < 20; i++) {
            t.mom.net.sendMash();
            t.dad.net.sendMash();
            Thread.sleep(75);
        }
        t.mom.await("MASH_RESULT:1");
        t.dad.await("MASH_RESULT:1");
        t.mom.await("DOLL_GONE:PUSHED");
    }

    @Test
    void failedMashPlaysPushedSceneAndSendsBothToTheVeryStart() throws Exception {
        t.mom.awaitLong(e -> e.startsWith("MASH_START"), "붙잡힘", 20000);
        // 아무도 연타 안 함 → 5초 뒤 실패
        t.mom.awaitLong(e -> e.equals("MASH_RESULT:0"), "연타 실패", 8000);
        for (EndToEndTest.Bot b : List.of(t.mom, t.dad)) {
            b.await("SCENE_PLAY:PUSHED"); // Bot 은 컷신을 바로 다 본 것으로 보낸다
            b.await("RESPAWN:0");
            b.await("CLIMB_START");
        }
    }

    @Test
    void fallingOutOfAHardZoneIsGameOverAndBothRespawnAtTheSharedSavePoint() throws Exception {
        // 둘 다 체크포인트 1 도착 → 스토리 1 → 등반 재개
        t.mom.net.reachCheckpoint(1);
        t.dad.net.reachCheckpoint(1);
        t.mom.await("SCENE_PLAY:STORY_1");
        t.mom.await("CLIMB_START");
        t.dad.net.reachCheckpoint(2); // 아빠만 2 → 둘 다 도착한 건 1
        t.mom.net.sendFallOut(1);
        String go = t.dad.await(e -> e.startsWith("FALL_GAMEOVER"), "게임오버");
        assertEquals("FALL_GAMEOVER:" + t.mom.myId + ":1", go);
        for (EndToEndTest.Bot b : List.of(t.mom, t.dad)) {
            b.awaitLong(e -> e.equals("RESPAWN:1"), "세이브 포인트 1 로", 6000);
            b.await("CLIMB_START");
        }
        assertTrue(t.mom.history.indexOf("FALL_GAMEOVER:" + t.mom.myId + ":1") < t.mom.history.indexOf("RESPAWN:1"));
    }
}
