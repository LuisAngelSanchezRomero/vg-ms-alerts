package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import pe.edu.vallegrande.vgmsalerts.domain.vo.Status;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AlertDetailResponse extends AlertResponse {
    private Status recordStatus;
}
