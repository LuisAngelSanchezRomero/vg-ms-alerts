package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.mapping.Field;

/**
 * STD-863: Tipo de persistencia propio para Location.
 * No reutiliza el modelo de dominio entre fronteras.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LocationDocument {

    @Field("latitud")
    private Double latitude;

    @Field("longitud")
    private Double longitude;

    @Field("direccion")
    private String address;

    @Field("referencia")
    private String reference;
}
