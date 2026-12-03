package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IncidentLocationDto {

    @JsonProperty("lat")
    @JsonAlias({"lat", "latitude", "latitud"})
    private Double lat;

    @JsonProperty("lng")
    @JsonAlias({"lng", "longitude", "longitud"})
    private Double lng;

    @JsonProperty("latitude")
    private Double latitude;

    @JsonProperty("longitude")
    private Double longitude;

    @JsonProperty("address")
    @JsonAlias("direccion")
    private String address;

    @JsonProperty("reference")
    @JsonAlias("referencia")
    private String reference;
}

