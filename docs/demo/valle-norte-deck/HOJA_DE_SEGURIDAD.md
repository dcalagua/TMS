# TMS by EBIM · Hoja de seguridad y privacidad

> Para el equipo de TI de Grupo Valle Norte. Describe cómo está construido el producto; cada punto
> tiene su respaldo en la documentación técnica del repositorio (ADR y revisiones).

## 1 · Aislamiento entre empresas (multiempresa)

- Cada dato de negocio pertenece a una empresa. **Doble control:** el servicio filtra por la empresa
  del usuario en cada consulta y, además, la base de datos aplica *Row Level Security* con un rol de
  ejecución propio, de modo que una consulta que olvidara su filtro no devuelve datos de otra empresa
  (ADR-003, ADR-005).
- Los transportistas solo ven los viajes que les fueron asignados, también con políticas de base de
  datos (ADR-018).
- Pruebas automáticas de ataque entre empresas corren en cada cambio.

## 2 · Identidad y acceso

- Inicio de sesión con Supabase Auth; el backend valida cada token y resuelve usuario, empresa y rol
  en el servidor. Ocultar un botón en la pantalla nunca es la autorización.
- Permisos por rol (administrador, planificador, consulta, transportista) y por función.
- Recuperación de contraseña y suspensión de una cuenta empresarial sin borrar datos (ADR-021, ADR-031).

## 3 · Secretos y credenciales

- Credenciales de GPS, tiendas en línea, Odoo y webhooks **cifradas** (AES-GCM) en la base; se muestran
  una sola vez al crearlas y luego solo una pista de 4 caracteres.
- Webhooks firmados con HMAC sobre el cuerpo exacto, con ventana anti-repetición.
- Cambiar el servidor de una integración exige volver a ingresar su secreto (evita enviarlo a un
  servidor nuevo).

## 4 · Inteligencia artificial

- La IA **propone y explica; una persona decide**. Ninguna función de IA modifica datos por sí sola.
- **Datos mínimos:** no se envían nombres, teléfonos ni direcciones al modelo; en importaciones solo
  encabezados y muestras enmascaradas.
- Las consultas en lenguaje natural usan herramientas de **solo lectura**, con los permisos del usuario
  y solo su empresa; la respuesta muestra qué datos se consultaron.
- Cada llamada queda registrada por empresa, con **tope diario** configurable y opción de apagar la IA
  por empresa (ADR-035).

## 5 · Evidencias y documentos

- Fotos, firmas y videos de entrega en almacenamiento privado; sin enlaces públicos; tipo de archivo
  verificado por su contenido real (ADR-006, ADR-020).
- El enlace de seguimiento al cliente final usa un token de 256 bits guardado solo como hash, revocable
  y con vencimiento; no muestra precios, direcciones ni datos del conductor (ADR-029).

## 6 · Auditoría y operación

- Bitácora de auditoría de cambios de negocio y de configuración.
- Límites de tamaño y de frecuencia en las rutas públicas; protección contra archivos manipulados.
- **Revisión de seguridad del 30-11-2026** sobre las funciones nuevas: sin hallazgos críticos; 1 alto y
  7 medios corregidos con pruebas de regresión (`docs/security/REVIEW_2026-11-30_NEW_SURFACES.md`).

## 7 · Lo que todavía no tenemos (dicho con claridad)

- Certificación ISO 27001 / SOC: no la tenemos hoy. La arquitectura y los controles de esta hoja son la
  base sobre la que se construiría.
- Ambiente de producción dedicado con respaldos ensayados: en preparación, antes de la salida en vivo.
