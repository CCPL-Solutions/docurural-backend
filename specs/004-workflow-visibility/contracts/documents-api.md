# Contrato: visibilidad por estado del flujo (HU-42)

No hay endpoints nuevos ni cambios de autorización por rol (`@PreAuthorize` intacto). La búsqueda
del repositorio se sirve hoy desde `GET /api/documents` con `q`; no existe
`GET /api/documents/search`. Los ejemplos muestran solo lo que cambia.

## `GET /api/documents` (ADMIN, EDITOR, READER)

Parámetro nuevo:

| Parámetro | Tipo | Valores | Notas |
|-----------|------|---------|-------|
| `workflowStatus` | string, opcional | `NOT_REQUIRED`, `DRAFT`, `IN_REVIEW`, `APPROVED`, `ARCHIVED` (sin distinguir mayúsculas) | Combinable con `q`, `categoryId`, `responsibleArea`, `dateFrom`, `dateTo`, `uploadedBy`. |

Comportamiento:

- Resultados, `totalDocuments`, `totalPages` y paginación solo incluyen documentos visibles (FR-001/FR-003).
- Filtrar por un estado no visible devuelve `200` con lista vacía (FR-011).
- `uploadedBy` sigue ignorándose para roles distintos de ADMIN.

Cada elemento de `documents` añade `workflowStatus`; `activeFilters` añade `workflowStatus`:

```json
{
  "documents": [
    { "id": 48, "title": "Acta Consejo Directivo Marzo 2026", "category": "Actas",
      "sensitivityLevel": "INTERNAL", "workflowStatus": "IN_REVIEW" }
  ],
  "activeFilters": { "categoryId": 1, "categoryName": "Actas", "workflowStatus": "IN_REVIEW" }
}
```

Errores nuevos:

| Código | Cuándo | Mensaje |
|--------|--------|---------|
| 400 | `workflowStatus` no es uno de los cinco valores | "El estado del flujo indicado no es válido" |

## `GET /api/documents/filter-options` (ADMIN, EDITOR, READER)

Añade `workflowStatuses`:

```json
{ "categories": [ ... ], "users": null,
  "workflowStatuses": ["NOT_REQUIRED", "APPROVED", "ARCHIVED"] }
```

ADMIN y EDITOR reciben los cinco valores en el orden del enum; READER, los tres oficiales.

## `GET /api/documents/{id}`, `/{id}/view`, `/{id}/download`

| Caso | Respuesta | Bitácora |
|------|-----------|----------|
| Documento inexistente o eliminado | 404 (sin cambios) | — |
| RESTRICTED/CONFIDENTIAL y viewer no ADMIN | 403 "No tiene permisos para acceder a este documento" (sin cambios) | `ACCESS_DENIED` · `document_id: 47, sensitivity_level: RESTRICTED, user_role: EDITOR` |
| DRAFT/IN_REVIEW y viewer no es autor, aprobador activo ni ADMIN | **403** mismo mensaje | `ACCESS_DENIED` · `document_id: 48, workflow_status: DRAFT, user_role: READER` |
| Visible | 200 (sin cambios); `view`/`download` registran `VIEW`/`DOWNLOAD` | sin cambios |

`/{id}/approval-history` no existe todavía (HU-41); cuando se cree debe invocar
`DocumentAccessValidator.validateAccess`.

## `GET /api/dashboard/stats` (ADMIN, EDITOR, READER)

Misma forma de respuesta. `summary.totalActiveDocuments`, `summary.documentsUploadedThisMonth`,
`summary.topCategory`, `categoryDistribution` (incluidos sus porcentajes) y `recentDocuments` se calculan sobre los documentos visibles para el usuario
(FR-008). Para EDITOR y READER dejan de contarse los RESTRICTED y CONFIDENTIAL.
