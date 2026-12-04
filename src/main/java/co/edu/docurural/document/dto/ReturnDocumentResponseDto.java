package co.edu.docurural.document.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Resultado de la devolución de un documento al autor.")
public record ReturnDocumentResponseDto(
        @Schema(description = "Identificador único del documento.", example = "48")
        Long id,
        @Schema(description = "Estado del documento en el flujo de aprobación tras devolverlo.", example = "DRAFT")
        String workflowStatus,
        @Schema(description = "Ciclo de revisión que se cerró con la devolución.", example = "1")
        int cycleNumber,
        @Schema(description = "Id del usuario que devolvió el documento.", example = "7")
        Long returnedBy,
        @Schema(description = "Fecha y hora de la devolución.", example = "2026-12-03T10:15:42")
        LocalDateTime returnedAt,
        @Schema(description = "Observaciones registradas.",
                example = "Falta la firma del rector en la página 2 y la fecha del acta no coincide.")
        String comment,
        @Schema(description = "Mensaje de confirmación.", example = "Documento devuelto al autor con sus observaciones")
        String message) {
}
