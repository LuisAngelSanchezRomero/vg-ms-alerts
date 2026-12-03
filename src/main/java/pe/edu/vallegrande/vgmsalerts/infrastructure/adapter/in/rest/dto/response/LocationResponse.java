package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LocationResponse {
    @JsonProperty("latitude") @JsonAlias("latitud")
    private Double latitude;

    @JsonProperty("longitude") @JsonAlias("longitud")
    private Double longitude;

    @JsonProperty("address") @JsonAlias("direccion")
    private String address;

    @JsonProperty("reference") @JsonAlias("referencia")
    private String reference;
}

