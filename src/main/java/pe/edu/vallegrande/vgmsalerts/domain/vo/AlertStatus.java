package pe.edu.vallegrande.vgmsalerts.domain.vo;

import java.util.Arrays;
import java.util.Optional;

/** Business states and their existing persisted/API representations. */
public enum AlertStatus {
    PENDING("PENDIENTE"), IN_PROCESS("EN_PROCESO"), ATTENDED("ATENDIDA"),
    DISCARDED("DESCARTADA"), CANCELLED("CANCELADA"), RESOLVED("RESUELTA");

    private final String value;
    AlertStatus(String value) { this.value = value; }
    public String value() { return value; }

    public static Optional<AlertStatus> fromValue(String value) {
        if (value == null || value.isBlank()) return Optional.empty();
        return Arrays.stream(values())
                .filter(status -> status.value.equalsIgnoreCase(value) || status.name().equalsIgnoreCase(value))
                .findFirst();
    }

    public boolean isResolved() { return this == RESOLVED || this == ATTENDED; }
}

