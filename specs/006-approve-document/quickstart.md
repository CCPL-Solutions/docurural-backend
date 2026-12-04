# Quickstart: validar HU-37 (aprobación de documento)

Contrato: [contracts/documents-api.md](contracts/documents-api.md). Modelo y validaciones:
[data-model.md](data-model.md).

## 1. Puerta de calidad

```bash
./mvnw clean verify
```

Debe terminar en verde con JaCoCo (≥80% líneas, ≥65% ramas). Pruebas clave:

- `DocumentWorkflowServiceTest`: aprobación feliz (estado, evento con ciclo, comentario y huella,
  `APPROVE_DOC`); sin huella; comentario en blanco; acceso denegado; sin permiso (EDITOR y ADMIN);
  autoría; estados `DRAFT`/`NOT_REQUIRED`/`APPROVED`/`ARCHIVED` → 409 sin evento; 404; orden
  permiso antes que estado; ciclo sin cambios. Ejercita `Document.approve` con entidades reales.
- `DocumentViewerResolverTest`: el ADMIN ahora consulta `isActiveApprover`; READER no.
- `DocumentMapperTest`: `toApproveResponse` con y sin huella.
- `DocumentControllerWebMvcTest`: 200 con y sin cuerpo, 400 por comentario > 1000, 403, 404, 409.

## 2. Prueba manual en local

```bash
./mvnw spring-boot:run
```

No hay migración nueva. Preparación (como ADMIN): activar "Requiere aprobación" en una categoría;
dar `can_approve` a un EDITOR B; con un EDITOR A cargar un documento en esa categoría y enviarlo a
revisión (`POST /api/documents/{id}/submit`).

| # | Acción | Resultado esperado |
|---|--------|--------------------|
| 1 | EDITOR A aprueba su documento | 403 si A no es aprobador ("No tiene permisos para aprobar documentos"); si A tiene el permiso, 403 "No puede aprobar un documento que usted mismo cargó" |
| 2 | ADMIN sin `can_approve` aprueba | 403 "No tiene permisos para aprobar documentos" |
| 3 | EDITOR B aprueba con `{"comment":"Conforme"}` | 200, `workflowStatus=APPROVED`, `fileHash` igual a `documents.file_hash` |
| 4 | EDITOR B repite la aprobación | 409 "El documento ya fue procesado por otro usuario. Actualice la pantalla" |
| 5 | Retirar `can_approve` a B y, con su mismo token, aprobar otro documento en revisión | 403 inmediato |
| 6 | Documento RESTRICTED en revisión, aprobado por EDITOR B | 403 "No tiene permisos para acceder a este documento" + `ACCESS_DENIED` |
| 7 | Mismo documento, ADMIN con `can_approve` (no autor) | 200 |
| 8 | READER consulta el documento aprobado del paso 3 | lo ve (documento oficial, INTERNAL) |

Comprobación en base:

```sql
SELECT event_type, cycle_number, user_id, comment, file_hash_at_event
FROM document_approval_events WHERE document_id = :id ORDER BY created_at;   -- SUBMITTED, APPROVED (mismo ciclo)
SELECT action, detail FROM activity_log WHERE action = 'APPROVE_DOC' ORDER BY id DESC LIMIT 1;
```
