package mommy.client.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import mommy.client.api.ClientUi;
import mommy.client.api.ClimbGame;
import mommy.client.api.NetworkClient;
import mommy.client.fps.EscapeGame;
import mommy.common.Role;
import mommy.common.RoomState;
import mommy.common.SceneId;

/**
 * 컨트롤러가 3D 탈출 이벤트를 화면·네트워크·EscapeGame 에 잘 잇는지 (가짜 네트워크·화면으로).
 * (담당: 허윤)
 */
class ClientControllerEscapeTest {

    private final List<String> calls = new CopyOnWriteArrayList<>();
    private EscapeGame shown;

    @SuppressWarnings("unchecked")
    private <T> T fake(Class<T> type) {
        InvocationHandler h = (proxy, m, args) -> {
            if (m.getDeclaringClass() == Object.class) {
                return switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> type.getSimpleName();
                };
            }
            calls.add(type.getSimpleName() + "." + m.getName());
            if (m.getName().equals("showEscape")) shown = (EscapeGame) args[0];
            Class<?> r = m.getReturnType();
            if (r == boolean.class) return false;
            if (r == int.class) return 0;
            if (r == long.class) return 0L;
            if (r == double.class) return 0.0;
            return null;
        };
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, h);
    }

    @Test
    void escapeEventsReachGameScreenAndNetwork() {
        NetworkClient net = fake(NetworkClient.class);
        ClientController c = new ClientController(net, fake(ClimbGame.class), fake(ClientUi.class), null);
        c.onLoginOk(1, "허윤");
        c.onRoomState(new RoomState(7, "방", List.of(new RoomState.Player(1, "허윤", Role.MOM, true),
                new RoomState.Player(2, "이성수", Role.DAD, true)), ""));
        c.onGameStart(7);
        c.onScenePlay(SceneId.FALL);

        c.onEscapeStart(3, 10.0, 26.6);
        assertTrue(c.isEscaping());
        assertNotNull(shown, "탈출 화면을 띄움");
        assertTrue(calls.contains("NetworkClient.startEscapeStream"), "FSTATE 송신 시작");
        assertEquals(Role.MOM, shown.myRole());
        assertEquals("이성수", shown.opponentName());
        assertEquals(Role.DAD, shown.opponentRole());
        assertEquals(3, shown.keySpot());
        assertTrue(shown.isActive());

        c.onKeyState(2);
        assertEquals(2, shown.keyHolder());
        c.onExitState(true);
        assertTrue(shown.isExitOpen());
        c.onFDoll(1, "DOCTOR", 26.5, 8.2, 90);
        assertEquals(1, shown.chasers().size());
        c.onEscapeCaught(1);
        assertTrue(shown.caughtWasMe());

        c.onScenePlay(SceneId.ENDING); // 둘 다 나감 → 엔딩
        assertFalse(c.isEscaping());
        assertFalse(shown.isActive());
        assertTrue(calls.contains("NetworkClient.stopEscapeStream"));
    }

    @Test
    void leavingDuringEscapeStopsIt() {
        NetworkClient net = fake(NetworkClient.class);
        ClientController c = new ClientController(net, fake(ClimbGame.class), fake(ClientUi.class), null);
        c.onLoginOk(1, "허윤");
        c.onRoomState(new RoomState(7, "방", List.of(new RoomState.Player(1, "허윤", Role.MOM, true),
                new RoomState.Player(2, "이성수", Role.DAD, true)), ""));
        c.onGameStart(7);
        c.onEscapeStart(0, 10.0, 26.6);
        c.onPlayerLeft(2, "이성수");
        assertFalse(c.isEscaping());
        assertFalse(shown.isActive());
        // 탈출 중이 아니면 FDOLL 은 무시
        c.onFDoll(1, "DOCTOR", 1, 1, 0);
        assertTrue(shown.chasers().isEmpty());
    }
}
