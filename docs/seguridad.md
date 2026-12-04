[← Volver al README](../README.md)

# Seguridad

El sistema implementa autenticación **stateless** basada en JWT (HS256, `com.auth0:java-jwt`):

1. El cliente envía `POST /api/auth/login` con credenciales (`email`, `password`).
2. El servidor valida las credenciales, genera un token JWT firmado y lo devuelve.
3. En cada solicitud posterior, el cliente incluye el token en la cabecera `Authorization: Bearer <token>`.
4. `JwtAuthenticationFilter` intercepta la solicitud, valida el token y puebla el `SecurityContextHolder`.
5. El control de acceso por rol se realiza con `@PreAuthorize` en los controladores.
6. Las sesiones son **STATELESS**; CSRF está deshabilitado.

El token expira a los **30 minutos** (`JWT_EXPIRATION_MS`, configurable) y **no existe mecanismo de refresh token**:
al expirar, el cliente debe volver a autenticarse. `POST /auth/logout` es informativo — registra la acción en la
bitácora, pero no invalida el token en el servidor (al ser stateless, el cliente simplemente lo descarta).

## Revocación de tokens por `tokenVersion`

Cada token incluye el claim `tokver` con el valor de `User.tokenVersion` en el momento de la emisión. En cada
solicitud, `JwtAuthenticationFilter` compara ese claim contra el valor actual del usuario en base de datos; si
difieren, la solicitud se rechaza con 401 (`CredentialsExpiredException`). Esto permite invalidar de golpe todos los
tokens vivos de un usuario (por ejemplo, al desactivar su cuenta) incrementando `User.tokenVersion`, sin necesidad de
una lista de revocación.

## Roles de usuario

| Rol      | Descripción                                                       |
|----------|-----------------------------------------------------------------------|
| `ADMIN`  | Acceso completo: gestión de usuarios, documentos y categorías.            |
| `EDITOR` | Puede cargar y editar solo sus propios documentos, y consultar las categorías. |
| `READER` | Solo puede consultar y descargar documentos.                                    |

## Permiso para aprobar documentos

Además del rol, cada usuario tiene el indicador `canApprove` (HU-32).

- **Quién lo asigna:** el `ADMIN`, al crear o editar el usuario.
- **Independiente del rol:** ser `ADMIN` no lo otorga, y un `EDITOR` puede tenerlo.
- **Nunca en `READER`:** el servicio rechaza activarlo en un lector, lo retira al cambiar el rol a `READER`, y
  un `CHECK` en la base de datos lo impide.
- **No viaja en el JWT:** `UserService.isActiveApprover(userId)` consulta el estado vigente en cada llamada, así
  que retirar el permiso surte efecto de inmediato, aunque el usuario tenga una sesión abierta.
- **Aprobador activo:** un usuario con el permiso, `ACTIVE` y con rol distinto de `READER`.

## Niveles de confidencialidad

Cada documento tiene un `SensitivityLevel`, con orden jerárquico:

```
INTERNAL < RESTRICTED < CONFIDENTIAL
```

- Cada categoría define un `defaultSensitivityLevel`; el nivel asignado a un documento nunca puede ser inferior al de
  su categoría. `Matrículas` y `Certificados` nacen como `RESTRICTED` (Ley 1581 de 2012, protección de datos
  personales).
- `EDITOR` no puede asignar niveles `RESTRICTED` ni `CONFIDENTIAL` al cargar o editar un documento.
- `EDITOR` y `READER` reciben `403 Forbidden` al intentar acceder a un documento `RESTRICTED` o `CONFIDENTIAL`; el
  intento queda registrado en la bitácora como la acción `ACCESS_DENIED`.

## Visibilidad según el estado del flujo (HU-42)

La regla vive en `DocumentViewer` y se aplica con `DocumentSpecifications.visibleTo` en el listado, la búsqueda y el
dashboard, y con `DocumentAccessValidator` en el acceso directo (ficha, `/view`, `/download`). La sensibilidad se
evalúa primero (HU-29 prevalece). `DocumentViewerResolver` arma el visor en cada solicitud y consulta `can_approve`
en la base para `ADMIN` y `EDITOR` (nunca para `READER`).

| Visor                          | INTERNAL oficial | INTERNAL en Borrador o En revisión, propio | INTERNAL en Borrador o En revisión, ajeno | RESTRICTED / CONFIDENTIAL |
|--------------------------------|:----------------:|:------------------------------------------:|:-----------------------------------------:|:-------------------------:|
| `ADMIN` (con o sin `canApprove`) | Sí               | Sí                                         | Sí                                        | Sí                        |
| `EDITOR` aprobador activo      | Sí               | Sí                                         | Sí                                        | No                        |
| `EDITOR`                       | Sí               | Sí                                         | No                                        | No                        |
| `READER`                       | Sí               | —                                          | No                                        | No                        |

Oficial = `NOT_REQUIRED`, `APPROVED` o `ARCHIVED`. El detalle del `ACCESS_DENIED` por estado es
`document_id: X, workflow_status: Y, user_role: Z`.

## Envío a revisión (HU-35)

`POST /documents/{id}/submit` aplica tres controles, en este orden:

1. **Rol:** `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")`; un `READER` recibe `403`.
2. **Acceso:** la misma regla de visibilidad de HU-29 y HU-42 (`DocumentAccessValidator`). Un documento que el
   usuario no puede ver responde `403` y registra `ACCESS_DENIED`; por eso un `EDITOR` autor de un documento
   `RESTRICTED` no puede enviarlo (solo un `ADMIN`).
3. **Autoría:** solo el autor del documento o un `ADMIN`. El permiso `canApprove` **no** autoriza a enviar
   documentos ajenos.

La nota para el revisor no se escribe en los logs de la aplicación.

## Aprobación — visto bueno digital (HU-37)

`POST /documents/{id}/approve` aplica cuatro controles, en este orden, y solo después comprueba el estado (`409`):

1. **Rol:** `@PreAuthorize("hasAnyRole('ADMIN', 'EDITOR')")`; un `READER` recibe `403`.
2. **Acceso:** la misma regla de visibilidad de HU-29 y HU-42. Un aprobador no `ADMIN` no ve documentos
   `RESTRICTED`/`CONFIDENTIAL`, recibe `403` y se registra `ACCESS_DENIED`.
3. **Permiso vigente:** `canApprove`, estado `ACTIVE` y rol distinto de `READER`, leídos de la base en cada
   solicitud (no del JWT). Un `ADMIN` sin la casilla no aprueba; retirar el permiso o desactivar al usuario surte
   efecto aunque su token siga vigente.
4. **Separación de funciones:** nadie aprueba un documento que cargó, aunque sea `ADMIN` con permiso (D-03).

El permiso se evalúa antes que el estado para no revelar el estado del documento a quien no podría aprobarlo. El
comentario del aprobador no se escribe en los logs de la aplicación.

## Devolución con observaciones (HU-38)

`POST /documents/{id}/return` aplica exactamente los mismos controles que la aprobación, en el mismo orden y con los
mismos mensajes (`assertCanResolveReview`): rol, acceso, permiso vigente leído de la base y separación de funciones.
Las observaciones se validan antes, en el controlador. No se escriben en los logs de la aplicación ni en el `detail`
de la bitácora: solo quedan en `document_approval_events`.

## Edición y eliminación según el estado del flujo (HU-40)

Las reglas viven en `Document` (`isMetadataLockedFor`, `requiresChangeReason`, `isDeletable`) y las aplica
`DocumentCommandServiceImpl`, con la fila del documento bloqueada como en las transiciones.

| Acción | `ADMIN` | `EDITOR` | `READER` |
|--------|---------|----------|----------|
| Editar metadatos en Borrador o Sin flujo | Sí | Solo si es el autor | No |
| Editar metadatos en Aprobado | Sí, con motivo | No (409) | No |
| Editar metadatos En revisión o Archivado | No (409) | No (409) | No |
| Eliminar (lógico) en Borrador o Sin flujo | Sí | No | No |
| Eliminar En revisión, Aprobado o Archivado | No (409) | No | No |

El permiso de HU-13 se comprueba antes que el estado: un EDITOR que no es el autor recibe `403` sin conocer el
estado del documento. El motivo del cambio se registra en la bitácora y en el historial, pero no en los logs de la
aplicación.

## Rutas públicas

Las siguientes rutas no requieren autenticación (evaluadas sin el context-path `/api`):

```
POST /auth/login
GET  /version
GET  /actuator/health
/v3/api-docs/**
/swagger-ui/**, /swagger-ui.html, /swagger-resources/**, /webjars/**
```

El resto de rutas exige un token JWT válido (`anyRequest().authenticated()`).

## CORS

Métodos permitidos `GET, POST, PUT, PATCH, DELETE, OPTIONS`; headers permitidos `Authorization`, `Content-Type`,
`X-Requested-With`; se expone `Authorization` para que el frontend pueda leerlo; `allowCredentials: true`; orígenes
configurables vía `CORS_ALLOWED_ORIGINS` (por defecto, el dev server de Angular en `http://localhost:4200`).
