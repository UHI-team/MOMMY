package mommy.client.ui;

import java.util.List;

import mommy.client.ui.SceneArt.Art;
import mommy.client.ui.SoundManager.Sfx;
import mommy.common.SceneId;

/**
 * 컷신 대본: 장면(SceneId)마다 "그림 + 자막 + 시간 + 소리" 슬라이드 목록.
 * 자막을 고치거나 슬라이드를 늘리려면 이 파일만 고치면 된다.
 *
 * 스토리 요약
 *   프롤로그  피자 먹으러 간 아들이 돌아오지 않는다 → 경찰 신고 → 엄마·아빠가 피자가게로
 *   피자가게  어둡고 추운 가게, "마미~" 하는 아들 목소리, 소리를 따라가니 낡은 인형
 *   추락      인형에서 "마미~", 무서운 얼굴(점프스케어), 인형이 두 사람을 낭떠러지로 민다
 *   떠밀림    (12주차) 등반 중 박사의 인형에게 붙잡혀 연타에 실패 → 인형들이 다시 맨 아래로 밀어 떨어뜨림, 처음부터
 *   기억 1~3  등반 중 바위 틈에서 아들의 흔적을 찾는다 (그림, 사진, 운동화)
 *   닫힌 문   (대개편) 정상에서 큰 망치로 항아리를 깨고 나와 가게 뒷문으로 → 문이 쾅 닫힘 → 어둠 속 "마미?" → 인형들과 해피 박사가 달려듦
 *             (끝나면 3D 1인칭 탈출)
 *   엔딩      (대개편: 슬픈 엔딩) 가게를 빠져나온 잿빛 새벽, 주저앉아 우는 엄마("우리 준이… 이제 어떡해…"),
 *             말없이 담배를 피우는 아빠의 눈물 한 방울
 *   (에필로그는 대개편에서 없앴다)
 *
 * 영상 파일(video/장면이름.mp4)이 있으면 영상을 틀고, 없으면 여기 슬라이드를 보여 준다(CutscenePanel).
 * DOOR.mp4·새 ENDING.mp4 는 영상팀이 만든다. 그 전까지는 아래 슬라이드가 대신 나온다.
 *
 * 담당: 연출·UI팀
 */
public final class CutsceneScript {

    /**
     * 슬라이드 한 장.
     *
     * @param art        그림
     * @param subtitle   하단 자막 (줄바꿈 \n 가능, 빈 문자열이면 자막 없음)
     * @param durationMs 이 슬라이드를 보여 주는 시간
     * @param fadeMs     앞 슬라이드에서 넘어오는 페이드 시간 (0 이면 갑자기 바뀜)
     * @param sound      슬라이드가 시작될 때 낼 소리 (없으면 null)
     * @param flash      시작할 때 화면이 하얗게 번쩍이는지 (점프스케어)
     */
    public record Slide(Art art, String subtitle, int durationMs, int fadeMs, Sfx sound, boolean flash) {

        /** 보통 슬라이드 (1초 페이드, 소리 없음) */
        static Slide of(Art art, String subtitle, int durationMs) {
            return new Slide(art, subtitle, durationMs, 1000, null, false);
        }

        /** 소리가 있는 슬라이드 */
        static Slide of(Art art, String subtitle, int durationMs, Sfx sound) {
            return new Slide(art, subtitle, durationMs, 1000, sound, false);
        }
    }

    private CutsceneScript() {
    }

    /** 장면의 슬라이드 목록 (항상 1장 이상) */
    public static List<Slide> slidesFor(SceneId scene) {
        return switch (scene) {
            case PROLOGUE -> List.of(
                    Slide.of(Art.HOUSE_NIGHT, "밤 아홉 시.\n피자를 먹으러 간 아들이 아직 돌아오지 않았다.", 5200),
                    Slide.of(Art.PHONE, "엄마: 여보세요, 경찰이죠? 우리 아들이… 집에 오지 않아요.", 5200, Sfx.RING),
                    Slide.of(Art.PIZZERIA_RAIN, "경찰을 기다릴 수 없었다.\n엄마와 아빠는 아들이 갔던 피자가게로 향했다.", 5600));
            case PIZZERIA -> List.of(
                    Slide.of(Art.DARK_INSIDE, "가게 안은 불이 꺼져 있었다.\n숨을 쉴 때마다 하얀 입김이 났다. 이상할 만큼 추웠다.", 5600),
                    Slide.of(Art.DARK_INSIDE, "그때, 어둠 속 어딘가에서 아들의 목소리가 들렸다.\n\"마미~\"", 5200, Sfx.MOMMY),
                    Slide.of(Art.DOLL_IN_DARK, "소리를 따라가자…\n낡은 무대 위에 인형 하나가 앉아 있었다.", 5600));
            case FALL -> List.of(
                    Slide.of(Art.DOLL_CLOSE, "아빠: 이 인형… 어디서 본 것 같은데.\n그 순간, 인형에서 소리가 났다. \"마미~\"", 5000, Sfx.MOMMY),
                    new Slide(Art.DOLL_SCARE, "", 1700, 0, Sfx.JUMPSCARE, true),
                    Slide.of(Art.FALLING, "인형이 두 사람을 낭떠러지 아래로 밀어 떨어뜨렸다.", 4600),
                    Slide.of(Art.CLIFF_BOTTOM, "정신을 차려 보니 깊은 낭떠러지 아래.\n깨진 항아리와 낡은 망치 한 자루… 올라가야 한다.", 6000));
            case STORY_1 -> List.of(
                    Slide.of(Art.MEMORY_DRAWING, "바위 틈에 구겨진 종이가 끼어 있었다.\n크레용으로 그린 그림. 엄마, 아빠, 그리고 나.", 5400),
                    Slide.of(Art.MEMORY_DRAWING, "엄마: 우리 아들이 일곱 살 때 그려 준 그림이야…\n이게 왜 여기에 있지?", 4800));
            case STORY_2 -> List.of(
                    Slide.of(Art.MEMORY_PHOTO, "빛바랜 사진 한 장.\n생일날, 피자가게 앞에서 인형을 꼭 안고 웃는 아들.", 5400),
                    Slide.of(Art.MEMORY_PHOTO, "아빠: …저 인형이랑 똑같이 생겼어.", 4200));
            case STORY_3 -> List.of(
                    Slide.of(Art.MEMORY_SHOE, "작은 운동화 한 짝.\n아들이 그날 신고 나간 신발이었다.", 5200),
                    Slide.of(Art.MEMORY_SHOE, "위에서 희미한 목소리가 들렸다.\n\"마미… 추워…\"", 4800, Sfx.MOMMY));
            case DOOR -> List.of( // 대개편: 둘 다 항아리를 깸 → 가게 뒷문 → 문이 닫힘 → 3D 탈출로
                    Slide.of(Art.DOOR_OPEN, "깨진 항아리를 뒤로하고, 두 사람은 처음으로 두 발로 섰다.\n가게 뒷문이 조금 열려 있었다. 준이가 저 안에 있을지도 모른다.", 5600),
                    new Slide(Art.DOOR_SLAM, "쾅—\n등 뒤에서 문이 닫혔다.", 2600, 0, Sfx.SLAM, false),
                    Slide.of(Art.DOOR_DARK, "어둠 속 어딘가에서 작은 목소리가 들렸다.\n\"마미?\"", 4200, Sfx.MOMMY),
                    new Slide(Art.DOOR_RUSH, "", 1600, 0, Sfx.JUMPSCARE, true),
                    Slide.of(Art.DOOR_RUSH, "인형들과 해피 박사가 어둠 속에서 달려들었다.\n열쇠 두 개를 찾아, 이 가게를 빠져나가야 한다.", 4200));
            case ENDING -> List.of( // 대개편: 슬픈 엔딩 (탈출한 뒤)
                    Slide.of(Art.END_OUTSIDE, "가게를 빠져나왔을 때, 하늘은 잿빛으로 밝아 오고 있었다.\n둘뿐이었다.", 5600),
                    Slide.of(Art.END_MOM, "엄마: 우리 준이… 이제 어떡해…", 5600),
                    Slide.of(Art.END_DAD, "아빠는 아무 말 없이 담배에 불을 붙였다.", 5200),
                    new Slide(Art.END_TEAR, "", 4200, 1800, null, false),
                    new Slide(Art.BLACK, "", 3000, 2200, null, false));
            case PUSHED -> List.of( // 12주차: 인형 연타에 실패 → 박사의 인형들이 다시 밀어 떨어뜨림 → 둘 다 맨 처음으로
                    Slide.of(Art.PUSHED_GRAB, "밀어내지 못했다.\n인형들의 차가운 손이 항아리를 움켜쥐었다.", 4200, Sfx.HEARTBEAT),
                    new Slide(Art.PUSHED_SCARE, "", 1500, 0, Sfx.JUMPSCARE, true),
                    Slide.of(Art.PUSHED_FALL, "인형들이 두 사람을 다시 낭떠러지 맨 아래로 밀어 떨어뜨렸다.\n어둠 저편에서 안경 두 알이 하얗게 빛났다.", 5000),
                    Slide.of(Art.PUSHED_BOTTOM, "다시 맨 아래.\n처음부터 올라가야 한다.", 3800));
        };
    }
}
