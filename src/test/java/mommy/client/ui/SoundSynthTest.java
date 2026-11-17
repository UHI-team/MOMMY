package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import mommy.client.ui.SoundManager.Sfx;

/**
 * 소리 합성 함수 확인 (실제로 소리를 내지는 않는다).
 *
 * 담당: 연출·UI팀
 */
class SoundSynthTest {

    @Test
    void lengthsMatchDurations() {
        assertEquals(SoundSynth.samples(8.0) * 2, SoundSynth.drone().length);
        assertEquals(SoundSynth.samples(0.95) * 2, SoundSynth.heartbeat().length);
        assertEquals(SoundSynth.samples(1.4) * 2, SoundSynth.jumpscare().length);
        assertEquals(SoundSynth.samples(2.6) * 2, SoundSynth.mommyMotif().length);
        assertEquals(SoundSynth.samples(1.6) * 2, SoundSynth.chime().length);
        assertEquals(SoundSynth.samples(2.6) * 2, SoundSynth.clearJingle().length);
        assertEquals(SoundSynth.samples(2.4) * 2, SoundSynth.phoneRing().length);
    }

    @Test
    void everySoundIsAudible() {
        for (Sfx s : Sfx.values()) {
            byte[] data = SoundSynth.make(s);
            assertTrue(data.length > 0 && data.length % 2 == 0, s + " 길이");
            assertTrue(peak(data) > 5000, s + " 너무 작음: " + peak(data));
        }
    }

    @Test
    void jumpscareIsLouderThanDrone() {
        assertTrue(peak(SoundSynth.jumpscare()) > peak(SoundSynth.drone()));
        assertTrue(rms(SoundSynth.jumpscare()) > rms(SoundSynth.drone()));
    }

    /** 반복 재생하는 배경음은 끝과 처음이 이어져야 툭 끊기는 소리가 안 난다 */
    @Test
    void droneLoopsSmoothly() {
        byte[] d = SoundSynth.drone();
        int first = sample(d, 0), last = sample(d, d.length / 2 - 1);
        assertTrue(Math.abs(first - last) < 1500, "이음매 차이 " + Math.abs(first - last));
    }

    @Test
    void silentManagerNeverThrows() {
        SoundManager m = SoundManager.silent();
        m.play(Sfx.JUMPSCARE);
        m.loop(Sfx.DRONE);
        assertTrue(m.toggleMute());
        assertFalse(m.toggleMute());
        m.stop(Sfx.DRONE);
        m.stopAllLoops();
    }

    private static int sample(byte[] d, int i) {
        return (short) ((d[2 * i] & 0xff) | (d[2 * i + 1] << 8));
    }

    private static int peak(byte[] d) {
        int p = 0;
        for (int i = 0; i < d.length / 2; i++) p = Math.max(p, Math.abs(sample(d, i)));
        return p;
    }

    private static double rms(byte[] d) {
        double s = 0;
        int n = d.length / 2;
        for (int i = 0; i < n; i++) {
            double v = sample(d, i);
            s += v * v;
        }
        return Math.sqrt(s / n);
    }
}
