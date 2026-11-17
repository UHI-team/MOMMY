package mommy.client.api;

import mommy.common.PlayerState;
import mommy.common.Role;

/**
 * 상대 캐릭터를 그리는 데 필요한 정보. UI 의 GamePanel 이 매 프레임 sample() 을 부른다.
 *
 * 담당: 팀장
 */
public interface OpponentView {

    /** 지금 그릴 상대 상태 (보간 결과). 아직 모르면 null */
    PlayerState sample();

    /** 상대 닉네임 */
    String nickname();

    /** 상대 역할 */
    Role role();
}
