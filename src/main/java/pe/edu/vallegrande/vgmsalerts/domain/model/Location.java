package pe.edu.vallegrande.vgmsalerts.domain.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Location {

    @JsonProperty("latitude")
    @JsonAlias({"latitud", "lat"})

    private Double latitude;

    @JsonProperty("longitude")
    @JsonAlias({"longitud", "lng"})

    private Double longitude;

    @JsonProperty("address")
    @JsonAlias("direccion")

    private String address;

    @JsonProperty("reference")
    @JsonAlias("referencia")

    private String reference;

    public Location(Double latitude, Double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public Double getLat() {
        return latitude;
    }

    public Double getLng() {
        return longitude;
    }

    public void setLat(Double lat) {
        if (this.latitude == null) this.latitude = lat;
    }

    public void setLng(Double lng) {
        if (this.longitude == null) this.longitude = lng;
    }
}

