package mommy.client.game;

import mommy.client.api.CameraView;
import mommy.client.api.ClimbGame;
import mommy.client.api.ClimbListener;
import mommy.client.api.MapData;
import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 항아리 등반 게임 본체 (ClimbGame 구현).
 * [임시 뼈대] 게임플레이팀이 이 파일을 실제 구현으로 바꾼다.
 *
 * 담당: 게임플레이팀
 */
public class PotClimbGame implements ClimbGame {

    @Override
    public void setup(Role myRole) {
    }

    @Override
    public void resume() {
    }

    @Override
    public void pause() {
    }

    @Override
    public void shutdown() {
    }

    @Override
    public void setListener(ClimbListener listener) {
    }

    @Override
    public void setRepaintHook(Runnable hook) {
    }

    @Override
    public void setViewportSize(int width, int height) {
    }

    @Override
    public void setMouseScreenPosition(double screenX, double screenY) {
    }

    @Override
    public void keyPressed(int keyCode) {
    }

    @Override
    public void teleport(double x, double y) {
    }

    @Override
    public MapData getMap() {
        return null;
    }

    @Override
    public PlayerState getLocalState() {
        return null;
    }

    @Override
    public CameraView getCamera() {
        return null;
    }

    @Override
    public int getReachedCheckpoint() {
        return 0;
    }

    @Override
    public boolean isAtSummit() {
        return false;
    }
}
