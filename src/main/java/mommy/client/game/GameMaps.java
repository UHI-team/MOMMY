package mommy.client.game;

import mommy.client.api.MapData;

/**
 * 게임이 쓸 맵을 정하는 단 한 곳. PotClimbGame.setup() 이 여기서 맵을 받는다.
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 —
 *  맵은 원작 것을 쓰지 않고 우리가 직접 만든다)
 *
 * 맵팀의 새 맵으로 바꿀 때는 current() 안의 한 줄만 바꾼다:
 *     return mommy.client.game.map.BasementCliffMap.create();
 *
 * 담당: 게임플레이팀(조작) / 맵을 바꿔 끼우는 건 팀장
 */
public final class GameMaps {

    private GameMaps() {
    }

    /** 지금 게임에 쓰는 맵 */
    public static MapData current() {
        return PizzeriaMap.create();
    }
}
