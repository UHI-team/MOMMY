package mommy.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.net.URL;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import org.junit.jupiter.api.Test;

/**
 * 리소스에 넣은 소리 파일(sound/*.wav)이 Java Sound 로 열리는 형식인지 확인한다.
 * MP3·24비트·32비트 float 는 Clip 에서 안 열릴 수 있어서 16비트 PCM 만 받는다.
 * 파일 하나를 통째로 메모리에 올리므로 크기도 본다.
 *
 * 담당: 팀장 (배경음악 연결)
 */
class SoundFilesTest {

    static final long MAX_BYTES = 12L * 1024 * 1024;

    @Test
    void everyWavInResourcesIs16BitPcmAndNotTooBig() throws Exception {
        URL dir = SoundManager.class.getResource("sound");
        if (dir == null) return; // 소리 파일이 하나도 없으면 합성 소리만 쓴다
        File[] files = new File(dir.toURI()).listFiles((d, n) -> n.endsWith(".wav"));
        assertTrue(files != null);
        for (File f : files) {
            assertTrue(f.length() <= MAX_BYTES, f.getName() + " 가 너무 큼: " + f.length() + " 바이트");
            try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
                AudioFormat fmt = in.getFormat();
                assertEquals(AudioFormat.Encoding.PCM_SIGNED, fmt.getEncoding(), f.getName());
                assertEquals(16, fmt.getSampleSizeInBits(), f.getName());
                assertTrue(fmt.getChannels() == 1 || fmt.getChannels() == 2, f.getName());
                assertTrue(fmt.getSampleRate() == 44100f || fmt.getSampleRate() == 48000f || fmt.getSampleRate() == 22050f,
                        f.getName() + " 표본 빈도: " + fmt.getSampleRate());
            }
        }
    }
}
