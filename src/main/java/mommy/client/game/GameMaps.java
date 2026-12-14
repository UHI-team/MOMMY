package mommy.client.game;

import mommy.client.api.MapData;

/**
 * 게임이 쓸 맵을 정하는 단 한 곳. PotClimbGame.setup() 이 여기서 맵을 받는다.
 * (조작 로직 출처: griffpatch "Getting Over It v1.4", https://scratch.mit.edu/projects/389464290, CC BY-SA 2.0 —
 *  맵은 원작 것을 쓰지 않고 우리가 직접 만든다)
 *
 * 다른 맵으로 바꿀 때는 current() 안의 한 줄만 바꾼다. (예전 연습 맵: PizzeriaMap.create())
 *
 * 담당: 게임플레이팀(조작) / 맵을 바꿔 끼우는 건 팀장
 */
public final class GameMaps {

    private GameMaps() {
    }

    /** 지금 게임에 쓰는 맵: 맵팀의 피자가게 지하 낭떠러지 (12주차에 PizzeriaMap 에서 바꿈) */
    public static MapData current() {
        return mommy.client.game.map.BasementCliffMap.create();
    }

    /**
     * 경쟁 모드 맵. 지하 낭떠러지는 협동 장치를 모두 켠 채로(PotClimbGame.setRace 가 켠다) 혼자서도 오를 수 있고,
     * 피자가게 계단은 장치가 없는 예전 연습 맵, 인형 공장 탑은 경쟁 전용 맵이다. 정상 높이는 RaceMap.finishY() 와 같아야 한다 (GameMapsTest).
     */
    public static MapData race(mommy.common.RaceMap map) {
        if (map == null) return current();
        return switch (map) {
            case CLIFF -> mommy.client.game.map.BasementCliffMap.create();
            case PIZZERIA -> PizzeriaMap.create();
            case TOWER -> mommy.client.game.map.TowerMap.create();
        };
    }
}
