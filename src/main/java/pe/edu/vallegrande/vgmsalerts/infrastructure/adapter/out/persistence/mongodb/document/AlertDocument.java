package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "alerts")
@CompoundIndexes({
        @CompoundIndex(name = "alert_org_reporter_idx", def = "{'organization_id': 1, 'emisor_usuario_id': 1}"),
        @CompoundIndex(name = "alert_org_emergency_idx", def = "{'organization_id': 1, 'tipo_emergencia': 1}"),
        @CompoundIndex(name = "alert_org_status_idx", def = "{'organization_id': 1, 'estado': 1}"),
        @CompoundIndex(name = "alert_org_priority_idx", def = "{'organization_id': 1, 'prioridad': 1}"),
        @CompoundIndex(name = "alert_org_created_idx", def = "{'organization_id': 1, 'creado_en': -1}"),
        @CompoundIndex(name = "alert_org_code_partial_uq", def = "{'organization_id': 1, 'codigo': 1}", unique = true,
                partialFilter = "{'organization_id': {'$type': 'string'}, 'codigo': {'$type': 'string'}}"),
        @CompoundIndex(name = "alert_org_idempotency_partial_uq", def = "{'organization_id': 1, 'idempotency_key': 1}", unique = true,
                partialFilter = "{'organization_id': {'$type': 'string'}, 'idempotency_key': {'$type': 'string'}}")
})
public class AlertDocument extends BaseDocument {

    @org.springframework.data.annotation.Version
    @Field("version")
    private Long version;

    @Indexed(name = "alert_reporter_idx")
    @Field("emisor_usuario_id")
    private String reporterUserId;

    @Indexed(name = "alert_org_idx")
    @Field("organization_id")
    private String organizationId;

    @Field("municipalidad_id")
    private String municipalityId;

    @Field("ubigeo")
    private String ubigeo;

    @Field("codigo")
    private String code;

    @Indexed(name = "alert_emergency_idx")
    @Field("tipo_emergencia")
    private String emergencyType;

    @Field("ubicacion")
    private LocationDocument location;

    @Field("evidencias")
    private List<EvidenceDocument> evidence;

    @Indexed(name = "alert_status_idx")
    @Field("estado")
    private String alertStatus;

    @Indexed(name = "alert_priority_idx")
    @Field("prioridad")
    private String priority;

    @Field("creado_en")
    private Instant alertCreatedAt;

    @Field("actualizado_en")
    private Instant alertUpdatedAt;

    @Field("incidenteId")
    private String incidentId;

    @Field("idempotency_key")
    private String idempotencyKey;

}
