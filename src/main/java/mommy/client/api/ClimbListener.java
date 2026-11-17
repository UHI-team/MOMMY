package mommy.client.api;

/**
 * 게임플레이 쪽에서 생긴 일을 알리는 콜백 (구현: 팀장의 ClientController).
 * 게임 루프 스레드에서 불린다(EDT 아님).
 *
 * 담당: 팀장
 */
public interface ClimbListener {

    /**
     * 체크포인트에 처음 도착했을 때 한 번 부른다. 번호는 항상 올라가는 순서로 하나씩
     * (끌어올려주기로 여러 개를 건너뛰었으면 건너뛴 번호마다 차례로) 부른다.
     * index == GameConfig.SUMMIT_INDEX 이면 정상 도착.
     */
    void onCheckpointReached(int index);
}
