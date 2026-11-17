package mommy.client.api;

import mommy.common.Role;

/**
 * 항아리 등반 게임 본체 (구현: 게임플레이팀, mommy.client.game.PotClimbGame).
 *
 * - 60Hz 게임 루프(자기 스레드)에서 dyn4j 로 "내 캐릭터만" 물리 계산한다.
 *   상대 캐릭터는 물리 계산하지 않는다(받은 STATE 로 그리기만, 서로 부딪히지 않음).
 * - 마우스 위치로 망치를 움직여 지형을 짚고 몸을 끌어올린다(Getting Over It 식).
 * - 그리기는 연출·UI팀의 GamePanel 이 ClimbView 의 값을 읽어서 한다.
 *
 * 호출 순서: setup(role) → resume() → (컷신이면 pause() → resume()) → ... → shutdown()
 *
 * 담당: 팀장(인터페이스) / 게임플레이팀(구현)
 */
public interface ClimbGame extends ClimbView {

    /** 맵·물리 월드·캐릭터를 만들고 역할별 시작 위치에 둔다. 루프는 멈춘 상태. 다시 부르면 처음부터. */
    void setup(Role myRole);

    /** 60Hz 루프 시작 또는 재개 */
    void resume();

    /** 루프 일시 정지 (상태 유지). 컷신 동안 */
    void pause();

    /** 루프 스레드 종료. 게임이 끝났거나 상대가 나갔을 때. 다음 판에 setup() 을 다시 부를 수 있어야 한다. 여러 번 불러도 안전해야 한다 */
    void shutdown();

    void setListener(ClimbListener listener);

    /** 매 틱이 끝날 때 부를 콜백 (UI 가 repaint 를 건다). 게임 루프 스레드에서 불림 */
    void setRepaintHook(Runnable hook);

    /** 게임 화면(GamePanel) 크기. 마우스 좌표 → 월드 좌표 변환에 필요 */
    void setViewportSize(int width, int height);

    /** GamePanel 안에서의 마우스 위치 (px). mouseMoved/mouseDragged 때마다 UI 가 넘겨준다 */
    void setMouseScreenPosition(double screenX, double screenY);

    /** UI 가 쓰지 않는 키 입력을 넘겨준다 (KeyEvent.VK_*). 디버그 키 등 */
    void keyPressed(int keyCode);

    /** 순간이동 (속도 0). 끌어올려주기 결과(HELP_RESULT)나 디버그용. 아무 스레드에서 불러도 됨 */
    void teleport(double x, double y);
}
