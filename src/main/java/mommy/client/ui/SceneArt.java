package mommy.client.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * 컷신 그림 공장. 그림 이름(Art)을 받아 Java2D 로 직접 그린 BufferedImage 를 만들어 준다.
 * 화면(JavaFX·Swing)과 분리되어 있어서 화면 없는 테스트(headless)에서도 PNG 로 뽑아 확인할 수 있다.
 * JavaFX 쪽에서는 SwingFXUtils.toFXImage 로 바꿔서 보여 준다.
 *
 * 모든 그림은 1280×720 기준 좌표로 그리고, 요청한 크기에 맞게 g.scale 로 늘리거나 줄인다.
 * 실제 그리는 코드는 장(場)별로 나눠 두었다:
 *   NightArt(밤의 집·전화·침실), PizzeriaArt(피자가게·인형·추락), MemoryArt(기억 조각), MorningArt(아침),
 *   PushedArt(12주차: 박사의 인형들이 다시 밀어 떨어뜨림)
 *
 * 담당: 연출·UI팀
 */
public final class SceneArt {

    public static final int BASE_W = 1280;
    public static final int BASE_H = 720;

    /** 컷신 그림 목록 */
    public enum Art {
        HOUSE_NIGHT,    // 밤, 불 켜진 창문에 엄마·아빠 실루엣
        PHONE,          // 울리는 전화기
        PIZZERIA_RAIN,  // 비 오는 밤의 피자가게 간판
        DARK_INSIDE,    // 손전등 원뿔 속 어두운 가게 안
        DOLL_IN_DARK,   // 손전등 끝에 앉아 있는 인형 실루엣, 빛나는 눈
        DOLL_CLOSE,     // 더 가까이 다가온 인형
        DOLL_SCARE,     // 점프스케어 (인형 얼굴이 화면 가득)
        FALLING,        // 어둠 속으로 떨어지는 두 사람
        CLIFF_BOTTOM,   // 낭떠러지 아래, 항아리에 들어간 엄마·아빠
        MEMORY_DRAWING, // 기억 조각 1: 아들의 크레용 그림
        MEMORY_PHOTO,   // 기억 조각 2: 인형을 안은 아들 사진
        MEMORY_SHOE,    // 기억 조각 3: 바위 틈의 작은 운동화
        SUNRISE,        // 정상의 일출
        DOLL_SUNLIGHT,  // 햇빛 속의 인형
        WALK_HOME,      // 셋이 집으로
        BEDROOM_NIGHT,  // 밤의 침실, 잠에서 깬 엄마
        BEDROOM_DOLL,   // 침실 구석 의자 위의 인형
        BLACK,          // 어둠 (빛나는 두 눈만)
        PUSHED_GRAB,    // 낭떠러지 끝에서 박사의 인형 넷이 항아리를 움켜쥐고 민다 (멀리 박사의 안경)
        PUSHED_SCARE,   // 점프스케어: 실밥 뜯긴 입을 벌린 토끼가 화면 가득
        PUSHED_FALL,    // 굴러떨어지는 항아리 둘, 위에서 내려다보는 인형 넷과 박사 실루엣
        PUSHED_BOTTOM,  // 다시 맨 아래 + 까마득한 위의 눈빛·안경
        // ---- 대개편: DOOR 컷신 (DoorArt) ----
        DOOR_OPEN,      // 동트는 뒷골목, 살짝 열린 가게 뒷문 앞의 엄마·아빠 (뒷모습), 깨진 항아리 조각
        DOOR_SLAM,      // 어둠 속에서 철문이 쾅 닫힘 (문틈 빛 한 줄, 먼지)
        DOOR_DARK,      // 완전한 어둠과 멀리 작은 눈빛 둘
        DOOR_RUSH,      // 손전등 빛 끝에서 달려드는 인형 넷과 해피 박사
        // ---- 대개편: 새 ENDING, 슬픈 엔딩 (SadEndingArt) ----
        END_OUTSIDE,    // 잿빛 새벽, 불 꺼진 가게 앞에 주저앉은 엄마와 선 아빠 (먼 모습)
        END_MOM,        // 길바닥에 주저앉아 얼굴을 감싸고 우는 엄마
        END_DAD,        // 말없이 담배를 피우는 아빠 옆모습
        END_TEAR        // 아빠 눈가의 눈물 한 방울
    }

    private SceneArt() {
    }

    /** 그림 한 장을 w×h 크기로 그려서 돌려준다 */
    public static BufferedImage render(Art art, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            UiStyle.smooth(g);
            g.scale(w / (double) BASE_W, h / (double) BASE_H);
            switch (art) {
                case HOUSE_NIGHT -> NightArt.house(g);
                case PHONE -> NightArt.phone(g);
                case BEDROOM_NIGHT -> NightArt.bedroom(g, false);
                case BEDROOM_DOLL -> NightArt.bedroom(g, true);
                case BLACK -> NightArt.black(g);
                case PIZZERIA_RAIN -> PizzeriaArt.exterior(g);
                case DARK_INSIDE -> PizzeriaArt.inside(g);
                case DOLL_IN_DARK -> PizzeriaArt.dollInDark(g, false);
                case DOLL_CLOSE -> PizzeriaArt.dollInDark(g, true);
                case DOLL_SCARE -> PizzeriaArt.scare(g);
                case FALLING -> PizzeriaArt.falling(g);
                case CLIFF_BOTTOM -> PizzeriaArt.cliffBottom(g);
                case MEMORY_DRAWING -> MemoryArt.drawing(g);
                case MEMORY_PHOTO -> MemoryArt.photo(g);
                case MEMORY_SHOE -> MemoryArt.shoe(g);
                case SUNRISE -> MorningArt.sunrise(g);
                case DOLL_SUNLIGHT -> MorningArt.dollSunlight(g);
                case WALK_HOME -> MorningArt.walkHome(g);
                case PUSHED_GRAB -> PushedArt.grab(g);
                case PUSHED_SCARE -> PushedArt.scare(g);
                case PUSHED_FALL -> PushedArt.fall(g);
                case PUSHED_BOTTOM -> PushedArt.bottom(g);
                case DOOR_OPEN -> DoorArt.open(g);
                case DOOR_SLAM -> DoorArt.slam(g);
                case DOOR_DARK -> DoorArt.dark(g);
                case DOOR_RUSH -> DoorArt.rush(g);
                case END_OUTSIDE -> SadEndingArt.outside(g);
                case END_MOM -> SadEndingArt.mom(g);
                case END_DAD -> SadEndingArt.dad(g);
                case END_TEAR -> SadEndingArt.tear(g);
            }
            // 모든 그림에 공통으로: 가장자리 어둡게 + 필름 잡티
            if (art != Art.BLACK && art != Art.DOOR_DARK) {
                boolean scare = art == Art.DOLL_SCARE || art == Art.PUSHED_SCARE || art == Art.DOOR_RUSH;
                ArtKit.vignette(g, scare ? 0.9 : 0.65);
                ArtKit.grain(g, art.ordinal() * 31L + 5, 2600, scare ? 90 : 40);
            }
        } finally {
            g.dispose();
        }
        return img;
    }
}
