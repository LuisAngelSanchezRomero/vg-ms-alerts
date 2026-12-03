package pe.edu.vallegrande.vgmsalerts.domain.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum EmergencyType {
    TRAFFIC_ACCIDENT("ACCIDENTE_TRANSITO"),
    FIRE("INCENDIO"),
    HEALTH("SALUD"),
    ROBBERY("ROBO"),
    VIOLENCE("VIOLENCIA"),
    SECURITY("SEGURIDAD"),
    NATURAL_DISASTER("DESASTRE_NATURAL"),
    MEDICAL_EMERGENCY("EMERGENCIA_MEDICA"),
    EXPLOSION("EXPLOSION"),
    PANIC("PANICO"),
    MEDICAL("MEDICA"),
    GENDER_VIOLENCE("VIOLENCIA_GENERO"),
    OTHER("OTRO");

    private final String value;

    EmergencyType(String value) {
        this.value = value;
    }

    @JsonValue
    public String getValue() {
        return value;
    }

    @JsonCreator
    public static EmergencyType fromValue(String value) {
        if (value == null) {
            return null;
        }
        for (EmergencyType type : values()) {
            if (type.name().equalsIgnoreCase(value) || type.value.equalsIgnoreCase(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown emergency type: " + value);
    }
}
