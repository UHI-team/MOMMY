package mommy.client.fps.model;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * 개발 도구: 영상팀 3D 모델 폴더(제작/3D모델/&lt;이름&gt;/idle.glb, run_00..NN.glb, texture.png)를
 * 게임 리소스(src/main/resources/mommy/client/fps/model/&lt;이름&gt;/model.mbin + texture.jpg)로 줄여 넣는다.
 *   - 프레임마다 들어 있던 텍스처는 빼고, texture.png 를 1024 JPEG 하나로
 *   - 위치는 16비트로, 같은 모양 정보(UV·면)는 한 번만
 *   - 오른손·아래팔 자리를 프레임마다 미리 찾아 둔다 (무기 붙이기)
 *
 * 실행: ./gradlew compileTestJava 뒤
 *   java -cp build/classes/java/main:build/classes/java/test mommy.client.fps.model.ModelPacker &lt;3D모델 폴더&gt; src/main/resources/mommy/client/fps/model
 *
 * 담당: 허윤(개발 도구)
 */
public final class ModelPacker {

    private ModelPacker() {
    }

    public static void main(String[] args) throws Exception {
        File src = new File(args[0]), dst = new File(args[1]);
        String[] names = args.length > 2 ? args[2].split(",") : new String[]{"MOM", "DAD", "RABBIT", "PORCELAIN", "SLICE", "ROLYPOLY", "DOCTOR"};
        for (String name : names) {
            File dir = new File(src, name);
            List<ModelLoader.Part> idleParts = ModelLoader.load(new File(dir, "idle.glb").toURI().toURL());
            ModelLoader.Part idle = merge(idleParts);
            float[] anchorUv = ModelPack.handUv(idle.positions, idle.uvs);
            List<ModelPack.Frame> frames = new ArrayList<>();
            frames.add(frame(ModelPack.KIND_IDLE, idle, anchorUv));
            for (int i = 0; i < 64; i++) {
                File f = new File(dir, String.format("run_%02d.glb", i));
                if (!f.exists()) break;
                frames.add(frame(ModelPack.KIND_RUN, merge(ModelLoader.load(f.toURI().toURL())), anchorUv));
            }
            File out = new File(dst, name);
            out.mkdirs();
            try (OutputStream os = new FileOutputStream(new File(out, "model.mbin"))) {
                ModelPack.write(os, frames);
            }
            BufferedImage tex = ImageIO.read(new File(dir, "texture.png"));
            writeJpeg(scale(tex, 1024), new File(out, "texture.jpg"), 0.86f);
            System.out.printf("%s: 프레임 %d, model.mbin %d KB, texture.jpg %d KB%n", name, frames.size(),
                    new File(out, "model.mbin").length() / 1024, new File(out, "texture.jpg").length() / 1024);
        }
    }

    private static ModelPack.Frame frame(int kind, ModelLoader.Part p, float[] anchorUv) {
        float[] hand = ModelPack.pointAtUv(p.positions, p.uvs, anchorUv[0], anchorUv[1]);
        float[] fore = ModelPack.pointAtUv(p.positions, p.uvs, anchorUv[2], anchorUv[3]);
        return new ModelPack.Frame(kind, p.positions, p.uvs, p.indices, hand, fore);
    }

    /** 재료가 여럿이면 하나로 합친다 (지금 모델은 모두 한 덩어리) */
    static ModelLoader.Part merge(List<ModelLoader.Part> parts) throws Exception {
        if (parts.size() == 1) return parts.get(0);
        int nv = 0, ni = 0;
        for (ModelLoader.Part p : parts) {
            nv += p.positions.length / 3;
            ni += p.indices.length;
        }
        float[] pos = new float[nv * 3], uv = new float[nv * 2];
        int[] idx = new int[ni];
        int vo = 0, io = 0;
        for (ModelLoader.Part p : parts) {
            int n = p.positions.length / 3;
            System.arraycopy(p.positions, 0, pos, vo * 3, n * 3);
            if (p.uvs.length >= n * 2) System.arraycopy(p.uvs, 0, uv, vo * 2, n * 2);
            for (int i = 0; i < p.indices.length; i++) idx[io + i] = p.indices[i] + vo;
            vo += n;
            io += p.indices.length;
        }
        java.lang.reflect.Constructor<ModelLoader.Part> c = ModelLoader.Part.class.getDeclaredConstructor(float[].class, float[].class,
                int[].class, BufferedImage.class, float[].class);
        c.setAccessible(true);
        return c.newInstance(pos, uv, idx, parts.get(0).texture, parts.get(0).color);
    }

    private static BufferedImage scale(BufferedImage src, int size) {
        if (src.getWidth() <= size) return src;
        BufferedImage out = new BufferedImage(size, size * src.getHeight() / src.getWidth(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, out.getWidth(), out.getHeight(), null);
        g.dispose();
        return out;
    }

    private static void writeJpeg(BufferedImage img, File f, float quality) throws Exception {
        BufferedImage rgb = img;
        if (img.getType() != BufferedImage.TYPE_INT_RGB) {
            rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.drawImage(img, 0, 0, null);
            g.dispose();
        }
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(quality);
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(f)) {
            w.setOutput(ios);
            w.write(null, new IIOImage(rgb, null, null), p);
        } finally {
            w.dispose();
        }
    }
}
