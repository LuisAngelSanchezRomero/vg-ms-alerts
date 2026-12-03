package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "audit_logs")
@CompoundIndexes({
        @CompoundIndex(name = "org_action_timestamp_idx", def = "{'organization_id': 1, 'action': 1, 'timestamp': -1}"),
        @CompoundIndex(name = "actor_action_timestamp_idx", def = "{'actor_id': 1, 'action': 1, 'timestamp': -1}"),
        @CompoundIndex(name = "audit_timestamp_idx", def = "{'timestamp': -1}")
})
public class AuditLogDocument {

    @Id
    private String id;

    @Field("actor_id")
    private String actorId;

    @Field("organization_id")
    private String organizationId;

    @Field("action")
    private String action;

    @Field("resource_id")
    private String resourceId;

    @Field("result")
    private String result;

    @Field("details")
    private String details;

    @Field("timestamp")
    private Instant timestamp;
}
