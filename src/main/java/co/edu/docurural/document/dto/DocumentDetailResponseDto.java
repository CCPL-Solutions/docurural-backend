package co.edu.docurural.document.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Schema(description = "Respuesta con el detalle completo de un documento.")
public record DocumentDetailResponseDto(
        @Schema(description = "Identificador único del documento.")
        Long id,
        @Schema(description = "Título del documento.")
        String title,
        @Schema(description = "Descripción o resumen del documento.")
        String description,
        @Schema(description = "Categoría a la que pertenece el documento.")
        CategoryRef category,
        @Schema(description = "Área responsable del documento.")
        String responsibleArea,
        @Schema(description = "Fecha asociada al documento.")
        LocalDate documentDate,
        @Schema(description = "Formato del archivo del documento.")
        String fileFormat,
        @Schema(description = "Tamaño del archivo en bytes.")
        Long fileSizeBytes,
        @Schema(description = "Nombre original del archivo cargado.")
        String originalFileName,
        @Schema(description = "Usuario que cargó el documento.")
        UploadedByRef uploadedBy,
        @Schema(description = "Fecha y hora de creación del registro.")
        LocalDateTime createdAt,
        @Schema(description = "Hash SHA-256 del archivo (64 caracteres hex). Null para documentos históricos.",
                nullable = true,
                example = "b1946ac92492d2347c6235b4d2611184e8b5f4e7f7c7f72f7f6f6f9f4c3b2a1d")
        String fileHash,
        @Schema(description = "Nivel de sensibilidad del documento.", example = "INTERNAL",
                allowableValues = {"INTERNAL", "RESTRICTED", "CONFIDENTIAL"})
        String sensitivityLevel,
        @Schema(description = "Estado del documento en el flujo de aprobación", example = "DRAFT",
                allowableValues = {"NOT_REQUIRED", "DRAFT", "IN_REVIEW", "APPROVED", "ARCHIVED"})
        String workflowStatus,
        @Schema(description = "Fecha y hora del envío a revisión del ciclo en curso. Solo informada si workflowStatus = IN_REVIEW.",
                nullable = true, example = "2026-11-29T10:15:30")
        LocalDateTime submittedAt,
        @Schema(description = "true si el usuario autenticado puede aprobar o devolver el documento en este momento: "
                + "el documento está IN_REVIEW; el usuario está activo, es ADMIN o EDITOR y tiene permiso de aprobar "
                + "(leído de la base en cada consulta); no es quien lo cargó; y, si es RESTRICTED o CONFIDENTIAL, "
                + "es ADMIN. En cualquier otro caso, false.",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
        boolean canApprove) {

    @Schema(description = "Referencia resumida de la categoría del documento.")
    public record CategoryRef(
            @Schema(description = "Identificador único de la categoría.")
            Long id,
            @Schema(description = "Nombre de la categoría.")
            String name
    ) {
    }

    @Schema(description = "Referencia resumida del usuario que cargó el documento.")
    public record UploadedByRef(
            @Schema(description = "Identificador único del usuario.")
            Long id,
            @Schema(description = "Nombre completo del usuario.")
            String fullName
    ) {
    }
}
