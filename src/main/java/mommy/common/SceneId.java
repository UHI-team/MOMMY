package mommy.common;

/**
 * 컷신(장면) 목록. 서버가 SCENE_PLAY|이름 으로 보내면 두 클라이언트가 같은 장면을 재생하고,
 * 다 보면 SCENE_DONE|이름 을 보낸다. 둘 다 SCENE_DONE 을 보내야 서버가 다음 단계로 넘어간다.
 *
 * 진행 순서 (대개편):
 *   PROLOGUE → PIZZERIA → FALL → (등반) → (정상: 큰 망치로 항아리 깨기) → DOOR → (3D 탈출) → ENDING
 * 등반 중 두 사람이 모두 체크포인트 k(1~3)에 도착하면 STORY_k 를 재생하고 다시 등반으로 돌아간다(P2).
 * 인형 연타에 실패하면 PUSHED 를 재생하고 둘 다 맨 처음(RESPAWN|0)으로 돌아간다(12주차).
 * 대개편에서 EPILOGUE(아이 인형을 데리고 간 그날 밤)는 없앴다. ENDING 은 슬픈 엔딩으로 바뀌었다.
 *
 * 담당: 팀장(공통 코드). 장면의 그림·자막 내용은 연출·UI팀이 만든다.
 */
public enum SceneId {
    PROLOGUE("프롤로그: 실종"),
    PIZZERIA("피자가게: 만남"),
    FALL("추락"),
    STORY_1("체크포인트 1"),
    STORY_2("체크포인트 2"),
    STORY_3("체크포인트 3"),
    /** 대개편: 탈출한 뒤의 슬픈 엔딩 (밖에서 주저앉아 우는 엄마, 말없이 담배를 피우는 아빠의 눈물) */
    ENDING("엔딩: 남겨진 사람들"),
    /** 12주차: 인형 연타에 실패하면 인형이 두 사람을 다시 낭떠러지 맨 아래로 밀어 떨어뜨린다 (그 뒤 둘 다 처음부터) */
    PUSHED("다시 떠밀림"),
    /** 대개편: 둘 다 항아리를 깨고 가게 문으로 들어가자 문이 쾅 닫히고, 어둠 속 "마미?" 뒤 인형들과 해피 박사가 달려든다 (끝나면 3D 탈출) */
    DOOR("닫힌 문");

    private final String title;

    SceneId(String title) {
        this.title = title;
    }

    /** 화면에 보여 줄 장면 제목 */
    public String title() {
        return title;
    }

    /** 체크포인트 번호(1~3)에 해당하는 스토리 장면. 범위 밖이면 null. */
    public static SceneId storyFor(int checkpointIndex) {
        return switch (checkpointIndex) {
            case 1 -> STORY_1;
            case 2 -> STORY_2;
            case 3 -> STORY_3;
            default -> null;
        };
    }

    /** 체크포인트 스토리 장면인지 */
    public boolean isStory() {
        return this == STORY_1 || this == STORY_2 || this == STORY_3;
    }

    /** 문자열을 SceneId 로. 모르는 값이면 null. */
    public static SceneId parse(String s) {
        if (s == null) return null;
        try {
            return valueOf(s.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
