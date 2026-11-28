# Quickstart: validar HU-42 (visibilidad según el estado del flujo)

Contrato de referencia: [contracts/documents-api.md](contracts/documents-api.md). Modelo y matriz
de visibilidad: [data-model.md](data-model.md).

## 1. Puerta de calidad

```bash
./mvnw clean verify
```

Debe terminar en verde con los umbrales de JaCoCo (≥80% líneas, ≥65% ramas). Pruebas clave:
`DocumentViewerTest` (matriz completa), `DocumentViewerResolverTest`, `DocumentAccessValidatorTest`,
`DocumentSearchServiceTest`, `DocumentQueryServiceTest`, `DashboardServiceTest`,
`DocumentMapperTest`, `DocumentControllerWebMvcTest`.

## 2. Migración correctiva en local

```bash
./mvnw spring-boot:run
```

Flyway aplica `V6`. Comprobar:

```sql
SELECT workflow_status, COUNT(*) FROM documents GROUP BY workflow_status;
```

Esperado: ningún `APPROVED`; los documentos preexistentes en `NOT_REQUIRED`.

## 3. Datos de prueba

Con `POST /api/users` y `PUT /api/categories/{id}` (como ADMIN):

- `editorA` (EDITOR), `editorB` (EDITOR), `approver` (EDITOR con `canApprove: true`), `reader`
  (READER).
- Categoría "Actas" con `requiresApproval: true`.
- Como `editorA`, cargar en Actas el documento **D1** (INTERNAL → queda `DRAFT`).
- Como ADMIN, cargar en Actas el documento **D2** con sensibilidad `RESTRICTED`.

## 4. Escenarios

| # | Solicitud | Como | Esperado |
|---|-----------|------|----------|
| 1 | `GET /api/documents` | reader, editorB | D1 y D2 ausentes; `totalDocuments` no los cuenta |
| 2 | `GET /api/documents` | editorA, approver | D1 presente con `workflowStatus: DRAFT`; D2 ausente |
| 3 | `GET /api/documents` | admin | D1 y D2 presentes |
| 4 | `GET /api/documents/{D1}` y `/download` | reader | 403 "No tiene permisos para acceder a este documento"; `activity_log` con `ACCESS_DENIED` y `workflow_status: DRAFT, user_role: READER` |
| 5 | `GET /api/documents/{D2}` | editorA | 403; detalle con `sensitivity_level: RESTRICTED` (HU-29 primero) |
| 6 | `GET /api/documents/{D1}/view` | approver | 200 y entrada `VIEW` |
| 7 | `GET /api/documents?workflowStatus=DRAFT&categoryId={Actas}` | approver | solo D1; `activeFilters.workflowStatus = DRAFT` |
| 8 | `GET /api/documents?workflowStatus=DRAFT` | reader | 200 con lista vacía |
| 9 | `GET /api/documents?workflowStatus=FOO` | cualquiera | 400 "El estado del flujo indicado no es válido" |
| 10 | `GET /api/documents/filter-options` | reader / editorB | `workflowStatuses` con 3 / 5 valores |
| 11 | `GET /api/dashboard/stats` | reader | totales, distribución y `recentDocuments` sin D1 ni D2 (ni ningún RESTRICTED) |
| 12 | `PUT /api/users/{approver}` con `canApprove: false`, luego `GET /api/documents` con **el mismo token** | approver | D1 ya no aparece |

## 5. Regresión (SC-005)

Con una base sin documentos `DRAFT`/`IN_REVIEW`, comparar para cada rol la respuesta de
`GET /api/documents` (con y sin `q`) y `GET /api/documents/{id}` antes y después: deben coincidir
salvo el campo `workflowStatus`. En el dashboard solo ADMIN debe coincidir; EDITOR y READER pierden
los RESTRICTED/CONFIDENTIAL (cambio intencional, Q2).

## 6. Rendimiento (FR-012)

Con ~10.000 documentos de prueba, como `editorB`:

```sql
EXPLAIN ANALYZE SELECT ... -- consulta generada por GET /api/documents?q=acta&workflowStatus=APPROVED
```

O medir la respuesta HTTP: debe quedar muy por debajo de 3 s.
