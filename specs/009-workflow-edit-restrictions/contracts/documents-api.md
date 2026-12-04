# Contrato: restricciones de edición y eliminación por estado (HU-40)

Rutas con el `context-path` `/api`. Solo se describe lo que cambia. Las respuestas de éxito no
cambian.

## `PUT /api/documents/{id}` (ADMIN, EDITOR): MODIFICADO

Autorización sin cambios: `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")` y la regla de HU-13 en
el servicio (ADMIN, o EDITOR autor).

**Cuerpo**: el de HU-13/HU-28 más un componente opcional:

```json
{
  "title": "Acta Consejo Directivo Marzo 2026",
  "categoryId": 1,
  "responsibleArea": "Rectoría",
  "documentDate": "2026-03-15",
  "description": null,
  "sensitivityLevel": "INTERNAL",
  "changeReason": "Se corrige la fecha del acta, que se digitó mal al cargarla."
}
```

| Campo | Tipo | Reglas |
|-------|------|--------|
| `changeReason` | string, opcional | Máximo 500 caracteres en cualquier estado. **Obligatorio** con mínimo 10 caracteres (sin espacios externos) si el documento está `APPROVED`. Se ignora en `DRAFT` y `NOT_REQUIRED`. |

**Orden de evaluación**:

1. Rol.
2. Validación del cuerpo.
3. Documento activo.
4. Categoría activa.
5. Regla HU-13.
6. Estado.
7. Motivo.
8. Sensibilidad.

**Errores nuevos** (formato `ApiErrorResponseDto`):

| Código | Cuándo | Mensaje |
|--------|--------|---------|
| 400 | `changeReason` con más de 500 caracteres (cualquier estado) | `fieldErrors.changeReason`: "El motivo del cambio no puede exceder 500 caracteres" |
| 400 | Documento `APPROVED`, ADMIN, `changeReason` ausente, vacío o en blanco | `fieldErrors.changeReason`: "Debe indicar el motivo del cambio" |
| 400 | Documento `APPROVED`, ADMIN, `changeReason` con menos de 10 caracteres | `fieldErrors.changeReason`: "El motivo del cambio debe tener al menos 10 caracteres" |
| 409 | Documento `IN_REVIEW` (cualquier rol que supere HU-13, incluido ADMIN) | "El documento está en revisión y no puede modificarse" |
| 409 | Documento `APPROVED` y el actor no es ADMIN (EDITOR autor) | "El documento está aprobado y no puede modificarse" |
| 409 | Documento `ARCHIVED` (cualquier rol que supere HU-13, incluido ADMIN) | "El documento está archivado y no puede modificarse" |

Los errores existentes no cambian: 400 por campos, 403 `document.edit.forbidden` (EDITOR no autor,
evaluado **antes** que el estado) y 404.

**Efectos de una edición aceptada en `APPROVED` con cambios**:

- `EDIT_DOC` con detalle `motivo: <texto>; campos: <campo>: <anterior> → <nuevo>, …`.
- Evento `METADATA_CHANGED` (ciclo vigente, ADMIN, motivo).
- `workflowStatus` sigue `APPROVED`.

Sin cambios: respuesta "No se detectaron cambios…", sin bitácora ni evento.

## `DELETE /api/documents/{id}` (ADMIN): MODIFICADO

Autorización sin cambios: `@PreAuthorize("hasRole('ADMIN')")`.

**Error nuevo**:

| Código | Cuándo | Mensaje |
|--------|--------|---------|
| 409 | `workflowStatus` es `IN_REVIEW`, `APPROVED` o `ARCHIVED` | "Solo se pueden eliminar documentos en borrador o sin flujo de aprobación" |

`DRAFT` y `NOT_REQUIRED`: comportamiento de HU-14 sin cambios (200, `DELETE_DOC`).

## Mensajes nuevos (`messages.properties`)

| Clave | Texto |
|-------|-------|
| `document.edit.locked.in-review` | El documento está en revisión y no puede modificarse |
| `document.edit.locked.approved` | El documento está aprobado y no puede modificarse |
| `document.edit.locked.archived` | El documento está archivado y no puede modificarse |
| `document.delete.not-allowed` | Solo se pueden eliminar documentos en borrador o sin flujo de aprobación |
| `document.change-reason.required` | Debe indicar el motivo del cambio |
| `document.change-reason.min` | El motivo del cambio debe tener al menos {0} caracteres |
| `validation.document.change-reason.size` | El motivo del cambio no puede exceder {max} caracteres |
