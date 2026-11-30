# Quickstart: validar HU-35 (envío de documento a revisión)

Contrato: [contracts/documents-api.md](contracts/documents-api.md). Modelo y validaciones:
[data-model.md](data-model.md).

## 1. Puerta de calidad

```bash
./mvnw clean verify
```

Debe terminar en verde con JaCoCo (≥80% líneas, ≥65% ramas). Pruebas clave:
`DocumentWorkflowServiceTest` (autoría, acceso, estados, ciclos, nota, evento y bitácora; ejercita
el método de dominio `Document.submitForReview` con entidades reales), `DocumentQueryServiceTest`
(`submittedAt` solo en `IN_REVIEW`), `DocumentMapperTest`, `DocumentControllerWebMvcTest`
(200, 400 por nota larga, 403, 404, 409 y cuerpo omitido).

## 2. Migración en local

```bash
./mvnw spring-boot:run
```

Flyway aplica `V7`. Comprobar que la tabla existe vacía y con sus índices:

```sql
SELECT COUNT(*) FROM document_approval_events;               -- 0
SELECT indexname FROM pg_indexes WHERE tablename = 'document_approval_events';
```

## 3. Escenarios manuales

Preparación: un ADMIN activa "Requiere aprobación" en una categoría (HU-31); el EDITOR A carga un
documento en ella (queda `DRAFT`, `cycleNumber = 0`). Tokens de ADMIN, EDITOR A, EDITOR B
(aprobador) y READER.

| # | Acción | Esperado |
|---|--------|----------|
| 1 | EDITOR A: `POST /api/documents/{id}/submit` con `{"note":"Revisar pág. 2"}` | 200; `IN_REVIEW`, `cycleNumber = 1`, `submittedAt` presente |
| 2 | `GET /api/documents/{id}` | `workflowStatus = IN_REVIEW`, `submittedAt` igual al del paso 1 |
| 3 | Repetir el paso 1 | 409 "El documento ya no está en borrador. Actualice la pantalla" |
| 4 | Con otro borrador de A: EDITOR B envía | 403 "No tiene permisos para enviar este documento" |
| 5 | READER envía | 403 por rol |
| 6 | ADMIN envía el borrador del paso 4 sin cuerpo | 200; evento sin nota |
| 7 | Nota de 501 caracteres | 400; el documento sigue `DRAFT` |
| 8 | Documento `NOT_REQUIRED` | 409 |
| 9 | Documento eliminado o id inexistente | 404 |
| 10 | EDITOR A envía un borrador RESTRICTED suyo | 403 "No tiene permisos para acceder a este documento" + `ACCESS_DENIED` |
| 11 | Dos envíos simultáneos (autor y ADMIN) del mismo borrador | uno 200, otro 409; un solo evento |

Verificación en base tras el paso 1:

```sql
SELECT document_id, cycle_number, event_type, user_id, comment
  FROM document_approval_events WHERE document_id = :id;   -- 1 fila SUBMITTED, ciclo 1
SELECT action, detail FROM activity_log
 WHERE document_id = :id AND action = 'SUBMIT_DOC';        -- 1 fila, "cycle_number: 1"
```

El reenvío tras una devolución (ciclo 2) se valida en unitarias hasta que exista HU-38; en local
puede simularse dejando el documento en `DRAFT` con `cycle_number = 1`.
