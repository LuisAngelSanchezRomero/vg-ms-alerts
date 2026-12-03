package pe.edu.vallegrande.vgmsgateway.exception;

import reactor.core.Exceptions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * STD-074 with SEC-018: the full technical cause for an internal log, passed as the last argument of the log call.
 * The copy keeps every cause type and stack frame; in the messages it masks what may be personal data or a secret
 * (quoted values, emails, URI credentials, query strings, tokens, runs of 6+ digits such as a DNI or a phone).
 * Suppressed exceptions are left out: Reactor keeps the request URL there, with its query.
 * Never sent to a client: the responses stay generic ({@link GatewayExceptionHandler}).
 */
public final class MaskedCauseException extends RuntimeException {

    private static final int MAX_DEPTH = 16;
    private static final List<Map.Entry<Pattern, String>> MASKS = List.of(
            Map.entry(Pattern.compile("\"[^\"]*\""), "\"***\""),
            Map.entry(Pattern.compile("(?<=://)[^/@\\s]+@"), "***@"),
            Map.entry(Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+"), "***@***"),
            Map.entry(Pattern.compile("(?i)bearer\\s+\\S+|eyJ[\\w-]*\\.[\\w-]*\\.[\\w-]*"), "***"),
            Map.entry(Pattern.compile("\\?\\S+"), "?***"),
            Map.entry(Pattern.compile("\\d{6,}"), "***"));

    private MaskedCauseException(Throwable original, MaskedCauseException cause) {
        // toString() = class name plus message, the same text the log would print for the original.
        super(mask(original.toString()), cause, false, true);
        setStackTrace(stackTrace(original));
    }

    /** null stays null, so the result can go to a log call as is. */
    public static Throwable of(Throwable ex) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable t = ex; t != null && chain.size() < MAX_DEPTH && !chain.contains(t); t = t.getCause()) {
            chain.add(t);
        }
        MaskedCauseException copy = null;
        for (int i = chain.size() - 1; i >= 0; i--) {
            copy = new MaskedCauseException(chain.get(i), copy);
        }
        return copy;
    }

    /** A Reactor checkpoint leaves one frame in the exception and moves the stack to a suppressed one. */
    private static StackTraceElement[] stackTrace(Throwable original) {
        return Arrays.stream(original.getSuppressed()).filter(Exceptions::isTraceback).findFirst()
                .orElse(original).getStackTrace();
    }

    static String mask(String message) {
        String masked = message;
        for (Map.Entry<Pattern, String> rule : MASKS) {
            masked = rule.getKey().matcher(masked).replaceAll(rule.getValue());
        }
        return masked;
    }
}
