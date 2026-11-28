package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import mommy.client.fps.FpsSounds;
import mommy.common.escape.EscapeRules;

/** 3D 탈출 소리 이름마다 파일이 있고, 변형 개수가 SoundManager 가 읽는 수 안인지 (담당: 허윤) */
class EscapeSoundFilesTest {

    private static int variants(String name) {
        int n = 0;
        for (int k = 1; k <= 20; k++) {
            if (SoundManager.class.getResource("sound/" + name + k + ".wav") != null) n = k;
        }
        return n;
    }

    @Test
    void everyEscapeSoundHasFilesWithinVariantLimit() {
        List<String> names = new ArrayList<>();
        for (String floor : List.of(FpsSounds.WOOD, FpsSounds.TILE, FpsSounds.CARPET, FpsSounds.CONCRETE, FpsSounds.METAL, FpsSounds.GRAVEL)) {
            names.add(FpsSounds.stepSound(floor));
            names.add(FpsSounds.landSound(floor));
        }
        for (String kind : EscapeRules.SWING_KINDS) names.add(FpsSounds.swingSound(kind)); // none → swing
        for (String n : names) {
            assertTrue(SoundManager.hasSound(n), "소리 파일 있음: " + n);
            int v = variants(n);
            assertTrue(v >= 1 && v <= SoundManager.MAX_VARIANTS, n + " 변형 " + v + "개 (읽는 수 " + SoundManager.MAX_VARIANTS + " 안)");
        }
        assertTrue(variants("step_wood") == 6, "발소리는 재질마다 6개");
    }
}
