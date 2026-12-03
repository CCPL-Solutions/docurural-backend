# Quickstart: validar el indicador `canApprove`

## Prerrequisitos

- Rama `feature/hu-37-38-can-approve` con la implementación.
- PostgreSQL local y perfil `local` configurados como para HU-37/HU-38.
- Usuarios: ADMIN aprobador (`adminA`), EDITOR aprobador (`editorB`), EDITOR sin permiso
  (`editorC`), READER (`readerD`). Una categoría con "Requiere aprobación" activa.

## 1. Puerta de calidad

```bash
./mvnw clean verify
```

Esperado: verde, umbrales JaCoCo cumplidos. Las pruebas nuevas cubren la matriz de SC-001
(`DocumentViewerTest`, `DocumentQueryServiceTest`, `DocumentMapperTest`,
`DocumentControllerWebMvcTest`) y la prueba de coherencia indicador ↔ aprobar/devolver
(`DocumentWorkflowServiceTest`, ver [research.md](research.md) R4).

## 2. Validación manual

```bash
./mvnw spring-boot:run
```

| # | Paso | Resultado esperado |
|---|------|--------------------|
| 1 | `editorC` carga un documento INTERNAL en la categoría con flujo y lo envía (`POST /api/documents/{id}/submit`) | `IN_REVIEW` |
| 2 | `GET /api/documents/{id}` como `editorB` | `canApprove: true` |
| 3 | `GET /api/documents/{id}` como `adminA` | `canApprove: true` |
| 4 | `GET /api/documents/{id}` como `editorC` (autor, sin permiso) | `canApprove: false` |
| 5 | `adminA` retira el permiso a `editorB`; `editorB` repite el paso 2 con el mismo token | `canApprove: false` |
| 6 | `adminA` devuelve el permiso; `editorB` aprueba (`POST /approve`) | `200`; luego `GET` como `editorB` y `adminA` → `canApprove: false` (APPROVED) |
| 7 | `GET` como `readerD` del documento aprobado | `canApprove: false` |
| 8 | `GET` de un documento `NOT_REQUIRED` y de un `DRAFT` propio como `editorB` | `canApprove: false` |
| 9 | `editorB` carga un documento RESTRICTED con flujo, lo envía; `GET` como `adminA` | `canApprove: true`; como `editorB` → `403` (sin cambios) |
| 10 | Revisar `activity_log` tras los `GET` exitosos | ninguna entrada nueva por calcular el indicador |
| 11 | `GET /api/documents` y `/api/documents/search` | sin el campo `canApprove` |

Contrato de referencia: [contracts/documents-api.md](contracts/documents-api.md).
