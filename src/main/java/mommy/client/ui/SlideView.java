package mommy.client.ui;

import java.awt.image.BufferedImage;
import java.net.URL;

import javax.swing.JComponent;

/**
 * 컷신 그림을 보여 주는 화면 부품. 구현은 두 가지다.
 *  - FxSlideView    : OpenJFX(JFXPanel) 로 그림을 페이드 전환하고, mp4 영상도 재생할 수 있다 (기본)
 *  - SwingSlideView : JavaFX 를 못 쓰는 환경(초기화 실패, 화면 없는 테스트)에서 쓰는 순수 Swing 대체품
 * 자막·버튼·시간 진행은 CutscenePanel 이 맡고, 이 부품은 "그림 보여 주기"만 한다.
 * 모든 메서드는 EDT 에서 부른다.
 *
 * 담당: 연출·UI팀
 */
interface SlideView {

    /** CutscenePanel 에 붙일 Swing 부품 */
    JComponent component();

    /** 그림을 fadeMs 동안 서서히 바꿔 보여 준다 (0 이면 바로) */
    void showImage(BufferedImage image, int fadeMs);

    /** 화면 전체를 하얗게 번쩍였다가 ms 동안 사라지게 (점프스케어) */
    void flash(int ms);

    /** 그림 위 가운데에 띄울 글 (예: "상대가 아직 보는 중 (1/2)"). null 이면 지움 */
    void setOverlayText(String text);

    /** mp4 영상을 재생할 수 있는지 */
    boolean canPlayVideo();

    /** 영상 재생. 끝나면 onEnd, 실패하면 onError 를 EDT 에서 부른다 */
    void playVideo(URL video, Runnable onEnd, Runnable onError);

    /** 재생 중인 영상·애니메이션을 멈춘다 */
    void stopAll();
}
