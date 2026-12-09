package mommy.client.fps;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Array;
import java.util.Optional;

/**
 * 맥에서 커서를 가운데로 되돌린 뒤 마우스가 잠깐 멈추는 것 막기.
 *
 * macOS 는 프로그램이 커서를 옮기면(CGWarpMouseCursorPosition, JavaFX Robot 이 쓰는 것) 그 뒤 약 0.25초 동안
 * 진짜 마우스 움직임을 버린다. 둘러보다가 커서가 가운데서 멀어져 되돌릴 때마다 시선이 "툭" 멈추던 까닭이 이것이다.
 * 되돌린 바로 뒤 CGAssociateMouseAndMouseCursorPosition(true) 를 부르면 그 멈춤이 없어진다 (GLFW·SDL 이 쓰는 방법).
 *
 * Java 에서 그 함수를 부르려고 Foreign Function API(java.lang.foreign)를 쓴다. Java 21 에서는 미리보기 API 라 컴파일에서
 * 직접 쓸 수 없어서 리플렉션으로 닿는다 (Java 21.0.7·25.0.2 에서 --enable-preview 없이 동작 확인, 2026-12-09).
 * 맥이 아니거나 못 찾으면 아무것도 안 한다. 경고 없이 쓰려면 JVM 옵션 --enable-native-access=ALL-UNNAMED (build.gradle·scripts/package.sh).
 *
 * 담당: 이성수
 */
final class MacCursor {

    private static final MethodHandle ASSOCIATE = load();

    private MacCursor() {
    }

    /** 맥에서 쓸 수 있나 (CoreGraphics 함수를 찾음) */
    static boolean available() {
        return ASSOCIATE != null;
    }

    /** 커서를 옮긴 바로 뒤에 부른다 (어느 스레드든). 맥이 아니면 아무것도 안 한다 */
    static void afterWarp() {
        if (ASSOCIATE == null) return;
        try {
            Object r = ASSOCIATE.invoke(1);
            if (r instanceof Integer i && i != 0) System.err.println("[3D] CGAssociateMouseAndMouseCursorPosition 오류 " + i);
        } catch (Throwable e) {
            // 한 번 실패해도 게임은 그대로 (되돌린 뒤 잠깐 멈출 뿐)
        }
    }

    private static MethodHandle load() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("mac")) return null;
        if (Boolean.getBoolean("mommy.fps.noMacCursor")) return null; // 개발용: 끄고 비교
        try {
            Class<?> linkerC = Class.forName("java.lang.foreign.Linker");
            Class<?> arenaC = Class.forName("java.lang.foreign.Arena");
            Class<?> lookupC = Class.forName("java.lang.foreign.SymbolLookup");
            Class<?> layoutC = Class.forName("java.lang.foreign.MemoryLayout");
            Class<?> valueLayoutC = Class.forName("java.lang.foreign.ValueLayout");
            Class<?> descC = Class.forName("java.lang.foreign.FunctionDescriptor");
            Class<?> segC = Class.forName("java.lang.foreign.MemorySegment");
            Class<?> optC = Class.forName("java.lang.foreign.Linker$Option");

            Object linker = linkerC.getMethod("nativeLinker").invoke(null);
            Object arena = arenaC.getMethod("global").invoke(null);
            Object lookup = lookupC.getMethod("libraryLookup", String.class, arenaC)
                    .invoke(null, "/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics", arena);
            Optional<?> sym = (Optional<?>) lookupC.getMethod("find", String.class)
                    .invoke(lookup, "CGAssociateMouseAndMouseCursorPosition");
            if (sym.isEmpty()) return null;
            // CGError CGAssociateMouseAndMouseCursorPosition(boolean_t connected)  — 둘 다 32비트 정수
            Object jInt = valueLayoutC.getField("JAVA_INT").get(null);
            Object args = Array.newInstance(layoutC, 1);
            Array.set(args, 0, jInt);
            Object desc = descC.getMethod("of", layoutC, args.getClass()).invoke(null, jInt, args);
            Object noOpts = Array.newInstance(optC, 0);
            return (MethodHandle) linkerC.getMethod("downcallHandle", segC, descC, noOpts.getClass())
                    .invoke(linker, sym.get(), desc, noOpts);
        } catch (Throwable e) {
            return null; // 못 찾음·막힘 → 예전처럼 (되돌린 뒤 잠깐 멈출 뿐)
        }
    }
}
