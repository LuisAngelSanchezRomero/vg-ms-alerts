package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class IncidentDto {
    private String id;
    @JsonProperty("municipalityId") @JsonAlias("municipalidadId")
    private String municipalityId;
    private String ubigeo;
}

