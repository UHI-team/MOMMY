package mommy.common;

import java.util.Arrays;

/**
 * 받은 한 줄 메시지를 "명령"과 "값 목록"으로 나눈 것.
 *
 * 예) "STATE|1|3.200|10.500|0.000|1.570|1.800|0.000|0.000"
 *     command() = "STATE", arg(0) = "1", arg(1) = "3.200", ...
 *
 * 담당: 팀장(공통 코드)
 */
public final class Message {

    private final String command;
    private final String[] args;
    private final String raw;

    private Message(String command, String[] args, String raw) {
        this.command = command;
        this.args = args;
        this.raw = raw;
    }

    /**
     * 한 줄을 파싱한다. 빈 값도 살리기 위해 split 의 limit 을 -1 로 준다.
     * @throws IllegalArgumentException 빈 줄이면
     */
    public static Message parse(String line) {
        if (line == null || line.isBlank()) {
            throw new IllegalArgumentException("빈 메시지");
        }
        String[] parts = line.split(Protocol.SEPARATOR_REGEX, -1);
        String cmd = parts[0].trim().toUpperCase();
        String[] rest = Arrays.copyOfRange(parts, 1, parts.length);
        return new Message(cmd, rest, line);
    }

    public String command() {
        return command;
    }

    public boolean is(String cmd) {
        return command.equals(cmd);
    }

    public int argCount() {
        return args.length;
    }

    /** i 번째 값 (0부터). 없으면 IllegalArgumentException */
    public String arg(int i) {
        if (i < 0 || i >= args.length) {
            throw new IllegalArgumentException(command + " 메시지에 " + i + "번째 값이 없음: " + raw);
        }
        return args[i];
    }

    /** i 번째 값이 없으면 기본값 */
    public String argOr(int i, String def) {
        return (i >= 0 && i < args.length) ? args[i] : def;
    }

    public int intArg(int i) {
        try {
            return Integer.parseInt(arg(i).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(command + " 메시지의 " + i + "번째 값이 정수가 아님: " + raw);
        }
    }

    public long longArg(int i) {
        try {
            return Long.parseLong(arg(i).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(command + " 메시지의 " + i + "번째 값이 정수가 아님: " + raw);
        }
    }

    public double doubleArg(int i) {
        try {
            return Double.parseDouble(arg(i).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(command + " 메시지의 " + i + "번째 값이 실수가 아님: " + raw);
        }
    }

    /** "1"/"0" (또는 true/false) */
    public boolean boolArg(int i) {
        String s = arg(i).trim();
        return s.equals("1") || s.equalsIgnoreCase("true");
    }

    /** 받은 원문 그대로 */
    public String raw() {
        return raw;
    }

    @Override
    public String toString() {
        return raw;
    }
}
