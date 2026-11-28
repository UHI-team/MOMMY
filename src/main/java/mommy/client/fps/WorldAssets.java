package mommy.client.fps;

import java.nio.IntBuffer;
import java.util.concurrent.CompletableFuture;

import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.shape.VertexFormat;

import mommy.common.escape.EscapeMap;

/**
 * 맵 메시 굽기(WorldMeshBuilder)를 앱이 켜질 때 배경 스레드에서 미리 해 두고, 결과를 JavaFX 노드로 바꾼다.
 * 굽기는 1초 남짓 걸려서 탈출이 시작될 때 하면 화면이 멈춘다 → prepare() 를 일찍(EscapePanel 을 만들 때) 부른다.
 *
 * 담당: 허윤(화면)
 */
final class WorldAssets {

    private WorldAssets() {
    }

    private static CompletableFuture<WorldMeshBuilder.Result[]> baking;

    /** 굽기 시작 (여러 번 불러도 한 번만) */
    static synchronized CompletableFuture<WorldMeshBuilder.Result[]> prepare() {
        // 이미 화면을 만들며 그림 배열을 놓아준 결과면 새로 굽는다 (화면을 하나 더 만드는 개발 도구용)
        if (baking != null && baking.isDone() && !baking.isCompletedExceptionally() && baking.join()[0].diffuse == null) baking = null;
        if (baking == null) {
            baking = CompletableFuture.supplyAsync(() -> {
                long t0 = System.nanoTime();
                WorldMeshBuilder.Result[] r = new WorldMeshBuilder(EscapeMap.get()).build();
                StringBuilder b = new StringBuilder();
                String[] names = {"1층 서", "1층 동", "지하 서", "지하 동"};
                for (int i = 0; i < r.length; i++) {
                    b.append(String.format(" %s 면 %d개 %dx%d %.0fpx/m", names[i], r[i].quadCount, r[i].atlasW, r[i].atlasH, r[i].density));
                }
                System.out.printf("[3D] 맵 굽기 %.0f ms (%s)%n", (System.nanoTime() - t0) / 1e6, b);
                return r;
            });
        }
        return baking;
    }

    /** FX 스레드: 구운 결과 하나를 MeshView 로 */
    static MeshView toMeshView(WorldMeshBuilder.Result r) {
        TriangleMesh mesh = new TriangleMesh(VertexFormat.POINT_NORMAL_TEXCOORD);
        mesh.getPoints().setAll(r.points);
        mesh.getNormals().setAll(r.normals);
        mesh.getTexCoords().setAll(r.texCoords);
        mesh.getFaces().setAll(r.faces);
        PhongMaterial m = new PhongMaterial(Color.WHITE);
        m.setDiffuseMap(image(r.diffuse, r.atlasW, r.atlasH));
        m.setSelfIlluminationMap(image(r.glow, r.atlasW, r.atlasH));
        m.setSpecularColor(Color.rgb(20, 20, 20));
        MeshView view = new MeshView(mesh);
        view.setMaterial(m);
        view.setCullFace(CullFace.BACK);
        return view;
    }

    static WritableImage image(int[] argb, int w, int h) {
        WritableImage img = new WritableImage(w, h);
        img.getPixelWriter().setPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), IntBuffer.wrap(argb), w);
        return img;
    }
}
