package mommy.client.fps;

import java.util.ArrayList;
import java.util.List;

import mommy.common.escape.EscapeMap.Box;
import mommy.common.escape.EscapeMap.DecorDoll;
import mommy.common.escape.EscapeMap.Part;
import mommy.common.escape.EscapeMap.Surface;

/**
 * 장식 인형 (선반에 앉은 인형) 을 상자 몇 개로 만든다. 맵 메시에 같이 구워 넣으므로 그리기 비용이 거의 없다.
 * 모양은 우리가 만든 것: 천 몸통 + 도자기 머리(단추 눈, 꿰맨 입) + 변형마다 귀·머리카락·모자.
 *
 * variant: 0 토끼 귀, 1 검은 머리카락, 2 노란 고깔모자, 3 통통한 몸
 * facing: 얼굴이 보는 쪽 (0 북 -z, 1 동 +x, 2 남 +z, 3 서 -x)
 *
 * 담당: 허윤(화면)
 */
final class DollModel {

    private DollModel() {
    }

    private static final Surface[] BODY = {Surface.FABRIC_PINK, Surface.FABRIC_BLUE, Surface.FABRIC_BROWN, Surface.FABRIC_CREAM};

    static List<Part> build(DecorDoll d) {
        List<Part> out = new ArrayList<>();
        double s = d.scale();
        int v = Math.floorMod(d.variant(), 4);
        Surface body = BODY[Math.floorMod(d.variant() * 3 + (int) (d.x() * 7), 4)];
        double bw = (v == 3 ? 0.26 : 0.2) * s, bd = 0.14 * s, bh = 0.22 * s, hs = 0.18 * s;
        // 몸통 (엉덩이가 바닥에)
        add(out, d, body, -bw / 2, 0, -bd / 2, bw / 2, bh, bd / 2, -1);
        // 다리 둘 (앞으로 뻗음)
        double lw = 0.06 * s;
        add(out, d, body, -bw / 2 + 0.01 * s, 0, -bd / 2 - 0.15 * s, -bw / 2 + 0.01 * s + lw, lw, -bd / 2, -1);
        add(out, d, body, bw / 2 - 0.01 * s - lw, 0, -bd / 2 - 0.15 * s, bw / 2 - 0.01 * s, lw, -bd / 2, -1);
        // 팔 둘
        double aw = 0.05 * s;
        add(out, d, body, -bw / 2 - aw, bh * 0.25, -aw / 2, -bw / 2, bh * 0.95, aw / 2, -1);
        add(out, d, body, bw / 2, bh * 0.25, -aw / 2, bw / 2 + aw, bh * 0.95, aw / 2, -1);
        // 머리 (앞면에 얼굴)
        double hy = bh;
        add(out, d, Surface.DOLL_FACE, -hs / 2, hy, -hs / 2, hs / 2, hy + hs, hs / 2, 0);
        switch (v) {
            case 0 -> { // 토끼 귀
                double ew = 0.035 * s;
                add(out, d, body, -hs / 2 + 0.02 * s, hy + hs, -0.015 * s, -hs / 2 + 0.02 * s + ew, hy + hs + 0.16 * s, 0.015 * s, -1);
                add(out, d, body, hs / 2 - 0.02 * s - ew, hy + hs, -0.015 * s, hs / 2 - 0.02 * s, hy + hs + 0.13 * s, 0.015 * s, -1);
            }
            case 1 -> { // 머리카락 (위·뒤)
                add(out, d, Surface.BLACK, -hs / 2 - 0.01 * s, hy + hs, -hs / 2 - 0.01 * s, hs / 2 + 0.01 * s, hy + hs + 0.03 * s, hs / 2 + 0.01 * s, -1);
                add(out, d, Surface.BLACK, -hs / 2 - 0.01 * s, hy + 0.02 * s, hs / 2, hs / 2 + 0.01 * s, hy + hs, hs / 2 + 0.025 * s, -1);
            }
            case 2 -> { // 고깔모자
                add(out, d, Surface.PLASTIC_YELLOW, -0.05 * s, hy + hs, -0.05 * s, 0.05 * s, hy + hs + 0.12 * s, 0.05 * s, -1);
                add(out, d, Surface.PLASTIC_RED, -0.02 * s, hy + hs + 0.12 * s, -0.02 * s, 0.02 * s, hy + hs + 0.16 * s, 0.02 * s, -1);
            }
            default -> { // 통통한 몸: 배 단추
                add(out, d, Surface.BLACK, -0.02 * s, bh * 0.45, -bd / 2 - 0.005 * s, 0.02 * s, bh * 0.55, -bd / 2, -1);
            }
        }
        return out;
    }

    /**
     * 인형 기준 좌표(앞 = -z, 오른쪽 = +x, 위 = +y) 상자를 facing 으로 돌려 맵 좌표 Part 로.
     * faceFront ≥ 0 이면 그 상자의 앞면에 얼굴 그림(facing 방향).
     */
    private static void add(List<Part> out, DecorDoll d, Surface surface, double lx0, double ly0, double lz0,
                            double lx1, double ly1, double lz1, int faceFront) {
        double[] a = rotate(lx0, lz0, d.facing()), b = rotate(lx1, lz1, d.facing());
        Box box = new Box(d.x() + Math.min(a[0], b[0]), d.y() + ly0, d.z() + Math.min(a[1], b[1]),
                d.x() + Math.max(a[0], b[0]), d.y() + ly1, d.z() + Math.max(a[1], b[1]));
        out.add(new Part(box, surface, faceFront >= 0 ? d.facing() : -1));
    }

    /** (x, z) 를 facing 쪽으로 90도씩 돌린다 */
    static double[] rotate(double x, double z, int facing) {
        return switch (Math.floorMod(facing, 4)) {
            case 1 -> new double[]{-z, x};
            case 2 -> new double[]{-x, -z};
            case 3 -> new double[]{z, -x};
            default -> new double[]{x, z};
        };
    }
}
