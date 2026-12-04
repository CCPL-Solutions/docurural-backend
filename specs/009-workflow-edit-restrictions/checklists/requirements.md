# Specification Quality Checklist: Restricciones de edición y eliminación según el estado del flujo

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-12-03
**Feature**: [spec.md](../spec.md)

## Content Quality

- [x] No implementation details (languages, frameworks, APIs)
- [x] Focused on user value and business needs
- [x] Written for non-technical stakeholders
- [x] All mandatory sections completed

## Requirement Completeness

- [x] No [NEEDS CLARIFICATION] markers remain
- [x] Requirements are testable and unambiguous
- [x] Success criteria are measurable
- [x] Success criteria are technology-agnostic (no implementation details)
- [x] All acceptance scenarios are defined
- [x] Edge cases are identified
- [x] Scope is clearly bounded
- [x] Dependencies and assumptions identified

## Feature Readiness

- [x] All functional requirements have clear acceptance criteria
- [x] User scenarios cover primary flows
- [x] Feature meets measurable outcomes defined in Success Criteria
- [x] No implementation details leak into specification

## Notes

- Los estados (DRAFT, IN_REVIEW, APPROVED…), el tipo de evento (METADATA_CHANGED) y las acciones
  de bitácora (EDIT_DOC, DELETE_DOC) se usan como vocabulario de dominio del documento de HU, igual
  que en las specs 003 a 008. Los códigos 400/403/409 que aparecen en FR-012 y en Edge Cases son
  los que fija el propio documento de HU; no son detalles de implementación.
- Decisiones tomadas sin marcador de aclaración (están en Supuestos y Edge Cases):
  - El EDITOR autor de un documento Aprobado recibe 409 por estado.
  - El permiso de HU-13 se evalúa antes que el estado.
  - Los mensajes de validación del motivo se adoptan en paralelo con los de HU-38.
  - El detalle ampliado de EDIT_DOC solo aplica a documentos Aprobados.
  - El motivo se ignora fuera de Aprobado.
  - El reemplazo de archivo (criterio 7 parcial) queda para HU-34.
  - La etiqueta "Bloqueado" es responsabilidad del cliente.
