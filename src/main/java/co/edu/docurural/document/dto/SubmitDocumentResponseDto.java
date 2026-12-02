package co.edu.docurural.document.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Resultado del envío de un documento a revisión.")
public record SubmitDocumentResponseDto(
        @Schema(description = "Identificador único del documento.", example = "48")
        Long id,
        @Schema(description = "Estado del documento en el flujo de aprobación tras el envío.", example = "IN_REVIEW")
        String workflowStatus,
        @Schema(description = "Ciclo de revisión abierto por este envío.", example = "1")
        int cycleNumber,
        @Schema(description = "Fecha y hora del envío a revisión.", example = "2026-11-29T10:15:30")
        LocalDateTime submittedAt,
        @Schema(description = "Mensaje de confirmación.", example = "Documento enviado a revisión")
        String message) {
}
