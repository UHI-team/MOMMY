package mommy.client.fps.model;

import javafx.scene.Group;

/**
 * 3D 탈출에서 움직이는 사람·인형·박사 하나 (그리는 방법은 셋: 불러온 3D 모델 / 스프라이트 판 / 코드로 만든 둥근 모형).
 * 발 = 원점, 앞 = FX +z (월드 북쪽 -z 를 yaw 0 으로). FX 스레드에서만 쓴다.
 *
 * 담당: 허윤(화면)
 */
public interface CharacterView {

    /** 맵에 붙일 노드 */
    Group root();

    /** 손에 든 것을 붙일 자리 (열쇠). 없으면 root */
    Group holdPoint();

    /**
     * 위치·방향 맞추고 몸짓 (프레임마다).
     * @param x       월드 x (m)
     * @param y       발바닥 높이 (m)
     * @param z       월드 z (m)
     * @param yaw     도 (0 = 북쪽, + 오른쪽)
     * @param pitch   고개 위아래 (도, + 위)
     * @param dt      지난 프레임부터 (초)
     * @param timeSec 지금 시각 (초)
     */
    void update(double x, double y, double z, double yaw, double pitch, double dt, double timeSec);

    /** 보는 사람(카메라) 자리 (스프라이트 판이 카메라를 보게). 다른 방법은 무시 */
    default void setViewer(double x, double z) {
    }

    /** 팔(든 것)을 한 번 휘두른다 (상대가 좌클릭했을 때). 못 하는 모형은 무시 */
    default void swing(double timeSec) {
    }
}
