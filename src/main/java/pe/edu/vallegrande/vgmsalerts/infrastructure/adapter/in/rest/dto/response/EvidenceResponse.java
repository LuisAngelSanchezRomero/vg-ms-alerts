package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EvidenceResponse {
    @JsonProperty("type") @JsonAlias("tipo")
    private String type;

    @JsonProperty("content") @JsonAlias("contenido")
    private String content;

    private String url;
    private String publicId;

    @JsonProperty("description") @JsonAlias("descripcion")
    private String description;

    @JsonProperty("sourceAlertId") @JsonAlias("alertaOrigenId")
    private String sourceAlertId;

    @JsonProperty("createdAt") @JsonAlias("creadoEn")
    private Instant createdAt;
}

