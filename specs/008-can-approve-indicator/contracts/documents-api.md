# Contrato: indicador `canApprove` en la ficha del documento

Rutas con el `context-path` `/api`. Solo se describe lo que cambia.

## `GET /api/documents/{id}` (ADMIN, EDITOR, READER) — MODIFICADO (aditivo)

Autorización, control de acceso (HU-29 + HU-42), registro de `ACCESS_DENIED`, códigos de error y
el resto de campos: **sin cambios**.

**200 OK** — `DocumentDetailResponseDto` con un componente nuevo al final:

```json
{
  "id": 48,
  "title": "Acta Consejo Directivo Marzo 2026",
  "...": "resto de campos sin cambios",
  "workflowStatus": "IN_REVIEW",
  "submittedAt": "2026-12-03T09:40:11",
  "canApprove": true
}
```

| Campo | Tipo | Nulo | Descripción |
|-------|------|------|-------------|
| `canApprove` | boolean | nunca (siempre presente) | `true` solo si: el documento está `IN_REVIEW`; el usuario autenticado está activo, es ADMIN o EDITOR y tiene `canApprove` (leído de la base en cada consulta, no del JWT); no es quien cargó el documento; y, si el documento es `RESTRICTED` o `CONFIDENTIAL`, es ADMIN. En cualquier otro caso, `false`. |

Uso previsto por el cliente: mostrar los botones "Aprobar" y "Devolver con observaciones" solo
cuando `canApprove = true` (HU-37 y HU-38, criterio 1). El backend sigue validando cada acción:
si entre la consulta y la acción otro aprobador resolvió el documento, `POST /approve` y
`POST /return` responden el `409` existente ("El documento ya fue procesado por otro usuario.
Actualice la pantalla").

Errores: sin cambios (`403` acceso denegado con `ACCESS_DENIED`, `404` inexistente o eliminado).
El cálculo del indicador no produce errores nuevos ni registra entradas en la bitácora.

## Sin cambios

- `GET /api/documents`, `GET /api/documents/search`, `GET /api/documents/filter-options` y los
  endpoints del dashboard: **no** incluyen `canApprove`.
- `POST /api/documents/{id}/approve` y `POST /api/documents/{id}/return`: mismo comportamiento,
  orden de comprobaciones, mensajes y códigos.
- `POST /api/auth/login` y el JWT: no incluyen el permiso de aprobar.
