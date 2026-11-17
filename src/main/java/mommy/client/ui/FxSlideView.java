package mommy.client.ui;

import java.awt.image.BufferedImage;
import java.net.URL;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;

import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.embed.swing.JFXPanel;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;

/**
 * OpenJFX 로 만든 컷신 그림 화면. Swing 창 안에 JFXPanel 을 넣고, 그 안의 JavaFX 장면(Scene)에
 *   - 그림 두 장(ImageView)을 겹쳐 FadeTransition 으로 교차 페이드
 *   - 흰 사각형으로 번쩍임(점프스케어)
 *   - MediaView 로 mp4 영상 재생 (resources/mommy/client/ui/video/<장면>.mp4 가 있을 때)
 * 을 한다.
 *
 * 스레드: 이 클래스의 메서드는 EDT 에서 불리고, JavaFX 부품은 반드시 JavaFX 스레드에서 만져야 하므로
 *         모든 작업을 Platform.runLater 로 넘긴다. JavaFX → Swing 알림은 SwingUtilities.invokeLater.
 *
 * 주의: Platform.setImplicitExit(false) 를 꼭 해야 한다. 안 하면 컷신이 끝나고 JFXPanel 이
 *       화면에서 빠질 때 JavaFX 가 "창이 다 닫혔다"며 스스로 종료되어 다음 컷신을 못 튼다.
 *
 * 담당: 연출·UI팀
 */
class FxSlideView implements SlideView {

    private final JFXPanel panel;

    // 아래는 JavaFX 스레드에서만 만진다
    private ImageView front;
    private ImageView back;
    private Rectangle flashRect;
    private Label overlay;
    private MediaView mediaView;
    private MediaPlayer player;

    private FxSlideView() {
        panel = new JFXPanel(); // 여기서 JavaFX 가 처음 초기화된다
        Platform.setImplicitExit(false);
        Platform.runLater(this::buildScene);
    }

    /** 만들어 보고, JavaFX 를 쓸 수 없는 환경이면 null (그러면 Swing 대체품을 쓴다) */
    static SlideView tryCreate() {
        try {
            return new FxSlideView();
        } catch (Throwable e) {
            System.err.println("[UI] JavaFX 초기화 실패, Swing 슬라이드로 대체합니다: " + e);
            return null;
        }
    }

    /** JavaFX 스레드: 장면 구성 */
    private void buildScene() {
        StackPane root = new StackPane();
        root.setStyle("-fx-background-color: black;");
        StackPane images = new StackPane();
        front = makeImageView(root);
        back = makeImageView(root);
        images.getChildren().addAll(back, front);

        mediaView = new MediaView();
        mediaView.setPreserveRatio(true);
        mediaView.fitWidthProperty().bind(root.widthProperty());
        mediaView.fitHeightProperty().bind(root.heightProperty());
        mediaView.setVisible(false);

        flashRect = new Rectangle();
        flashRect.setFill(Color.WHITE);
        flashRect.setOpacity(0);
        flashRect.setMouseTransparent(true);
        flashRect.widthProperty().bind(root.widthProperty());
        flashRect.heightProperty().bind(root.heightProperty());

        overlay = new Label();
        overlay.setFont(Font.font(UiFonts.family(), FontWeight.BOLD, 22));
        overlay.setTextFill(Color.web("#e8e2ea"));
        overlay.setStyle("-fx-background-color: rgba(0,0,0,0.68); -fx-background-radius: 10; -fx-padding: 12 30 12 30;");
        overlay.setVisible(false);

        root.getChildren().addAll(images, mediaView, flashRect, overlay);
        panel.setScene(new Scene(root, Color.BLACK));
    }

    private static ImageView makeImageView(StackPane root) {
        ImageView v = new ImageView();
        v.setPreserveRatio(true);
        v.setSmooth(true);
        v.fitWidthProperty().bind(root.widthProperty());
        v.fitHeightProperty().bind(root.heightProperty());
        v.setOpacity(0);
        return v;
    }

    @Override
    public JComponent component() {
        return panel;
    }

    @Override
    public void showImage(BufferedImage image, int fadeMs) {
        Platform.runLater(() -> {
            Image fx = SwingFXUtils.toFXImage(image, null);
            ImageView incoming = back, outgoing = front;
            incoming.setImage(fx);
            incoming.toFront();
            if (fadeMs <= 0) {
                incoming.setOpacity(1);
                outgoing.setOpacity(0);
            } else {
                FadeTransition in = new FadeTransition(Duration.millis(fadeMs), incoming);
                in.setFromValue(0);
                in.setToValue(1);
                FadeTransition out = new FadeTransition(Duration.millis(fadeMs), outgoing);
                out.setToValue(0);
                in.play();
                out.play();
            }
            front = incoming;
            back = outgoing;
        });
    }

    @Override
    public void flash(int ms) {
        Platform.runLater(() -> {
            flashRect.setOpacity(1);
            FadeTransition f = new FadeTransition(Duration.millis(ms), flashRect);
            f.setFromValue(1);
            f.setToValue(0);
            f.play();
        });
    }

    @Override
    public void setOverlayText(String text) {
        Platform.runLater(() -> {
            overlay.setText(text == null ? "" : text);
            overlay.setVisible(text != null);
        });
    }

    @Override
    public boolean canPlayVideo() {
        return true;
    }

    @Override
    public void playVideo(URL video, Runnable onEnd, Runnable onError) {
        Platform.runLater(() -> {
            try {
                disposePlayer();
                MediaPlayer p = new MediaPlayer(new Media(video.toExternalForm()));
                p.setOnEndOfMedia(() -> SwingUtilities.invokeLater(onEnd));
                p.setOnError(() -> SwingUtilities.invokeLater(onError));
                player = p;
                mediaView.setMediaPlayer(p);
                mediaView.setVisible(true);
                p.play();
            } catch (Exception e) {
                System.err.println("[UI] 영상 재생 실패, 그림 슬라이드로 대체: " + e.getMessage());
                SwingUtilities.invokeLater(onError);
            }
        });
    }

    @Override
    public void stopAll() {
        Platform.runLater(this::disposePlayer);
    }

    /** JavaFX 스레드: 영상 정리 */
    private void disposePlayer() {
        if (player != null) {
            player.stop();
            player.dispose();
            player = null;
        }
        if (mediaView != null) {
            mediaView.setMediaPlayer(null);
            mediaView.setVisible(false);
        }
    }
}
