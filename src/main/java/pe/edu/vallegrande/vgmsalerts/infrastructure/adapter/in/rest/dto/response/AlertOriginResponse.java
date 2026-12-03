package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

public record AlertOriginResponse(
        String id,
        @JsonProperty("emisorUsuarioId") @JsonAlias({"reporterUserId", "emisorUsuarioId"}) String reporterUserId
) {}

