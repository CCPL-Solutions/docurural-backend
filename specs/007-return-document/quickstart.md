# Quickstart: validar la devolución de documentos (HU-38)

## Prerrequisitos

- Rama `feature/hu-38`, JDK 17, PostgreSQL local con migraciones V1–V7 aplicadas.
- Usuarios: **A** EDITOR autor; **B** EDITOR con `can_approve = true`; **C** ADMIN sin
  `can_approve`; **D** READER.
- Una categoría con `requires_approval = true` y un documento de A en ella, enviado a revisión
  (HU-35) → `IN_REVIEW`, ciclo 1.

## Puerta de calidad

```bash
./mvnw clean verify     # pruebas + umbrales JaCoCo
```

Pruebas que cubren la HU: `DocumentWorkflowServiceTest` (casos `returnToAuthor_*`),
`ReturnObservationsValidatorTest`, `DocumentMapperTest`, `DocumentControllerWebMvcTest`.

## Escenarios manuales (`./mvnw spring-boot:run`)

Contrato completo en [contracts/documents-api.md](contracts/documents-api.md).

| # | Acción | Resultado esperado |
|---|--------|--------------------|
| 1 | B: `POST /api/documents/{id}/return` con `{"comment":"Falta la firma del rector en la página 2."}` | 200, `workflowStatus: DRAFT`, `cycleNumber: 1`, mensaje "Documento devuelto al autor con sus observaciones" |
| 2 | Consultar `document_approval_events` y `activity_log` | Un evento `RETURNED` (ciclo 1, usuario B, observaciones) y una entrada `RETURN_DOC` |
| 3 | Repetir el paso 1 | 409 "El documento ya fue procesado por otro usuario. Actualice la pantalla" |
| 4 | A: `POST /api/documents/{id}/submit` | 200, `IN_REVIEW`, `cycleNumber: 2`; los eventos del ciclo 1 siguen ahí |
| 5 | B: devolver con `{}`, `{"comment":"   "}`, `{"comment":"corto"}` y 1001 caracteres | 400 con "Debe indicar el motivo…", "Debe indicar el motivo…", "…al menos 10 caracteres" y "…no pueden exceder 1000 caracteres"; el documento sigue `IN_REVIEW` |
| 6 | A devuelve su propio documento (dar a A el permiso antes) | 403 "No puede aprobar un documento que usted mismo cargó" |
| 7 | C (ADMIN sin permiso) devuelve | 403 "No tiene permisos para aprobar documentos" |
| 8 | D (READER) devuelve | 403 por rol |
| 9 | B aprueba (HU-37) y luego intenta devolver | 409 "El documento ya fue procesado…" |
| 10 | Documento RESTRICTED `IN_REVIEW`: B devuelve | 403 "No tiene permisos para acceder a este documento" + `ACCESS_DENIED` |
| 11 | Documento inexistente o eliminado | 404 |
