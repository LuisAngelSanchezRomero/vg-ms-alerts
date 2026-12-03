package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/**
 * STD-863: Tipo de persistencia propio para Evidence.
 * No reutiliza el modelo de dominio entre fronteras.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EvidenceDocument {

    @Field("tipo")
    private String type;

    @Field("contenido")
    private String content;

    @Field("url")
    private String url;

    @Field("public_id")
    private String publicId;

    @Field("descripcion")
    private String description;

    @Field("alerta_origen_id")
    private String sourceAlertId;

    @Field("creado_en")
    private Instant createdAt;
}
