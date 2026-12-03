package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AlertApiResponse<T> {
    private boolean success;
    private T data;
    private String message;
    private Instant timestamp;

    public static <T> AlertApiResponse<T> success(T data, String message) {
        return new AlertApiResponse<>(true, data, message, Instant.now());
    }

    public static <T> AlertApiResponse<T> error(String message) {
        return new AlertApiResponse<>(false, null, message, Instant.now());
    }
}

