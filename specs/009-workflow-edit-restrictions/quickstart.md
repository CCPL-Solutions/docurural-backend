# Quickstart: validar HU-40

## Prerrequisitos

- Rama `feature/hu-40` con HU-33, HU-35, HU-37 y HU-38 ya integradas.
- PostgreSQL local con las migraciones V1–V7. No hay migraciones nuevas.
- Usuarios:
  - `admin` (ADMIN con permiso de aprobar);
  - `editorA` (EDITOR, autor);
  - `editorB` (EDITOR con permiso de aprobar);
  - `editorC` (EDITOR sin permiso).
- Una categoría con "Requiere aprobación" activada.

## Puerta automática

```bash
./mvnw clean verify      # pruebas + JaCoCo (≥80 % líneas, ≥65 % ramas)
```

Pruebas que cubren la historia:

- `DocumentTest`: matriz estado × rol de `isMetadataLockedFor`, `requiresChangeReason` e
  `isDeletable`.
- `DocumentCommandServiceTest`: escenarios de US1–US4 y orden de comprobaciones.
- `FieldUpdaterTest`: `changes()`.
- `DocumentControllerWebMvcTest`: 400 por `changeReason` > 500 y 409 propagados.

## Validación manual (`./mvnw spring-boot:run`, perfil local)

Obtén un token por usuario con `POST /api/auth/login`. Los contratos exactos están en
[contracts/documents-api.md](contracts/documents-api.md).

1. **Preparación**: `editorA` carga un documento en la categoría con flujo. Queda en `DRAFT`.
2. **Borrador editable (US4)**:
   - `editorA` hace `PUT /api/documents/{id}` cambiando el título → 200.
   - `editorC` repite → 403 "No tiene permisos para editar este documento".
3. **En revisión bloqueado (US1)**:
   - `editorA` hace `POST /{id}/submit`.
   - `PUT` como `editorA` y como `admin` → 409 "El documento está en revisión y no puede
     modificarse".
   - `DELETE` como `admin` → 409 "Solo se pueden eliminar documentos en borrador o sin flujo de
     aprobación".
4. **Aprobado (US3)**: `editorB` hace `POST /{id}/approve`. Luego:
   - `PUT` como `editorA` → 409 "El documento está aprobado y no puede modificarse".
   - `PUT` como `admin` sin `changeReason` → 400 "Debe indicar el motivo del cambio".
   - `PUT` como `admin` con `"changeReason": "corto"` → 400 "…al menos 10 caracteres".
   - `PUT` como `admin` con un motivo válido y el título cambiado → 200 y `workflowStatus` sigue
     `APPROVED`.
   - Revisar en base de datos:
     - `activity_log`: la última `EDIT_DOC` del documento tiene detalle
       `motivo: …; campos: title: <anterior> → <nuevo>`.
     - `document_approval_events`: hay una fila `METADATA_CHANGED` con el motivo y el ciclo
       vigente.
     - `documents.file_hash` y `file_path` no cambiaron.
   - Repetir el `PUT` con el mismo cuerpo → 200 "No se detectaron cambios…", sin fila nueva en
     ninguna de las dos tablas.
   - `DELETE` como `admin` → 409.
5. **Sin flujo (US2/US4)**: con un documento de una categoría sin flujo:
   - `PUT` como autor → 200 sin `changeReason`.
   - `DELETE` como `admin` → 200, igual que en el MVP.
6. **Borrador eliminable (US2)**: cargar otro borrador; `DELETE` como `admin` → 200 y
   `DELETE_DOC`.
7. **Archivado**: hasta HU-39 no existe la acción de archivar. El caso `ARCHIVED` se valida solo
   con las pruebas unitarias.
