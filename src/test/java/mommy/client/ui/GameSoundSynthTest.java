package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

/** 조작 소리 합성 확인 (진짜 녹음 파일이 오기 전까지 쓰는 임시 소리). 담당: 팀장(통합) */
class GameSoundSynthTest {

    private static final String[] NAMES = {"hit", "hardhit", "clunk", "scrape", "impact", "whoosh", "jump", "fall", "splash"};

    @Test
    void everyGameSoundIsShortAndNotSilent() {
        for (String name : NAMES) {
            for (int v = 0; v < 4; v++) {
                byte[] pcm = SoundSynth.game(name, v);
                double seconds = pcm.length / 2.0 / SoundSynth.SAMPLE_RATE;
                assertTrue(seconds > 0.05 && seconds < 2.5, name + " 길이: " + seconds);
                boolean loud = false;
                for (int i = 0; i + 1 < pcm.length; i += 2) {
                    short sample = (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8));
                    if (Math.abs(sample) > 3000) {
                        loud = true;
                        break;
                    }
                }
                assertTrue(loud, name + " 이 너무 조용함");
            }
        }
    }

    @Test
    void variantsDifferSoRepeatsAreLessMonotonous() {
        assertFalse(Arrays.equals(SoundSynth.game("hit", 0), SoundSynth.game("hit", 3)));
        assertArrayEquals(SoundSynth.game("hit", 1), SoundSynth.game("hit", 1)); // 같은 변형은 늘 같은 소리
    }

    @Test
    void unknownNameStillMakesASound() {
        assertTrue(SoundSynth.game("처음보는소리", 0).length > 0);
    }
}
