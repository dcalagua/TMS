/**
 * Etiquetas de presentación de los enums que transporta la API.
 *
 * Los valores en sí (`AVAILABLE`, `READY_FOR_PLANNING`, …) son contrato: nunca se traducen,
 * nunca se envían traducidos y nunca se comparan contra texto traducido. Solo su presentación
 * pasa por aquí. La traducción al inglés vive en el diccionario de `lib/i18n.ts`, que ya
 * contiene el par español→inglés de cada una de estas etiquetas.
 */
import type { AuditAction, AuditAggregateType } from "../shared/api/auditApi";
import { t } from "./i18n";

/** Diccionario ENUM → etiqueta en español. El inglés lo resuelve t() sobre el valor. */
export const ENUM_LABELS = {
  // `satisfies`: una acción o un tipo que el backend agregue sin etiqueta aquí no compila (F-02).
  auditAction: {
    ACCRUAL_ADJUSTED: "Provisión ajustada",
    ACCRUAL_CONSUMED: "Provisión consumida por una factura",
    ACCRUAL_CREATED: "Provisión creada",
    ACCRUAL_JOURNAL_EXPORTED: "Asiento de provisiones exportado",
    ACCRUAL_REVERSED: "Provisión revertida o cerrada",
    ACTIVATE: "Activación",
    APPOINTMENT_BOOKED: "Cita reservada",
    APPOINTMENT_CANCELLED: "Cita cancelada",
    APPOINTMENT_NO_SHOW: "No se presentó a la cita",
    APPOINTMENT_RESCHEDULED: "Cita movida",
    ASSIGN_ORDER: "Pedido asignado",
    AUTO_PLAN: "Planificación automática",
    CANCEL: "Cancelación",
    CLAIM_ACCEPTED: "Reclamo aceptado",
    CLAIM_CANCELLED: "Reclamo anulado",
    CLAIM_CLOSED: "Reclamo cerrado",
    CLAIM_EVIDENCE_ADDED: "Evidencia de reclamo adjuntada",
    CLAIM_OPENED: "Reclamo abierto",
    CLAIM_PARTIALLY_ACCEPTED: "Reclamo con acuerdo parcial",
    CLAIM_REJECTED: "Reclamo rechazado",
    CLAIM_SUBMITTED: "Reclamo enviado a revisión",
    CLAIM_UPDATED: "Reclamo corregido",
    COD_ADJUSTED: "Cobranza corregida",
    COD_COLLECTED: "Cobro registrado",
    COD_EXPECTATION_REMOVED: "Cobro contra entrega retirado",
    COD_EXPECTATION_SET: "Cobro contra entrega fijado",
    COD_HANDOVER_CONFIRMED: "Liquidación de caja confirmada",
    COD_HANDOVER_RECORDED: "Liquidación de caja registrada",
    COD_HANDOVER_REJECTED: "Liquidación de caja rechazada",
    COLLECTION_TASK_ASSIGNED: "Tarea de cobro asignada a un viaje",
    COLLECTION_TASK_UNASSIGNED: "Tarea de cobro retirada del viaje",
    CONFIRM: "Confirmación",
    COST_ACTUAL_RECORDED: "Costo real registrado",
    COST_ALLOCATED: "Costo repartido entre pedidos",
    COST_CLOSED: "Costo cerrado",
    COST_ESTIMATED: "Costo estimado",
    COST_REOPENED: "Costo reabierto",
    CREATE: "Creación",
    CREDENTIAL_CREATE: "Credencial emitida",
    CREDENTIAL_REVOKE: "Credencial revocada",
    CREDENTIAL_ROTATE: "Credencial rotada",
    CREDIT_NOTE_RECEIVED: "Nota de crédito recibida",
    DEACTIVATE: "Desactivación",
    DEBIT_NOTE_RECEIVED: "Nota de débito recibida",
    DELIVERY_RESULT_RECORDED: "Entrega registrada",
    DISPATCH_OVERRIDDEN: "Despacho forzado sin el almacén",
    DRIVER_CHANGE: "Cambio de conductor",
    GL_MAPPING_CHANGED: "Cuenta contable modificada",
    IMPORT_EXECUTED: "Importación ejecutada",
    INVOICE_APPROVED: "Factura aprobada",
    INVOICE_EXPORTED: "Factura exportada",
    INVOICE_MATCHED: "Factura comparada",
    INVOICE_RECEIVED: "Factura recibida",
    INVOICE_REJECTED: "Factura rechazada",
    MATERIAL_PROFILE_CREATED: "Perfil de material creado",
    MATERIAL_PROFILE_UPDATED: "Perfil de material actualizado",
    MOVE_ORDER: "Pedido movido",
    ORDER_HOLD_PLACED: "Retención aplicada",
    ORDER_HOLD_RELEASED: "Retención levantada",
    ORDER_REDELIVERY_CREATED: "Reedición creada",
    ORDER_RELEASED: "Pedido liberado",
    ORDER_REOPENED: "Pedido reabierto",
    ORDER_RESCHEDULED: "Pedido reprogramado",
    PAYABLE_HOLD_PLACED: "Pago retenido",
    PAYABLE_HOLD_RELEASED: "Retención de pago levantada",
    PAYABLE_SCHEDULED: "Pago programado",
    PAYMENT_RECORDED: "Pago registrado",
    PAYMENT_REQUESTED: "Pago por confirmar",
    PAYMENT_REQUEST_REJECTED: "Pago manual rechazado",
    PENALTY_ACCEPTED: "Penalidad aceptada",
    REMOVE_ORDER: "Pedido retirado",
    RESOURCE_BLOCKED: "Bloqueo de disponibilidad",
    RESOURCE_RELEASED: "Bloqueo de disponibilidad levantado",
    RETENTION_OVERRIDDEN: "Retención fiscal modificada",
    ROLES_CHANGED: "Roles modificados",
    SHIPMENT_CANCELLED: "Envío cancelado",
    SHIPMENT_COMPLETED: "Envío completado",
    SHIPMENT_CONFIRMED: "Envío confirmado",
    SHIPMENT_DISPATCHED: "Envío despachado",
    SHIPMENT_READY: "Envío listo para despacho",
    TENDER_ACCEPTED: "Oferta aceptada",
    TENDER_CANCELLED: "Oferta retirada",
    TENDER_EXPIRED: "Oferta vencida",
    TENDER_REJECTED: "Oferta rechazada",
    TENDER_SENT: "Oferta enviada",
    TOLERANCE_POLICY_CHANGED: "Tolerancia modificada",
    TRACKING_LINK_CREATED: "Enlace de seguimiento generado",
    TRACKING_LINK_REVOKED: "Enlace de seguimiento revocado",
    UPDATE: "Modificación",
    VEHICLE_CHANGE: "Cambio de vehículo",
    WATERFALL_ENDED: "Cascada terminada",
    WATERFALL_STARTED: "Cascada iniciada",
  } satisfies Record<AuditAction, string>,
  auditAggregateType: {
    APPOINTMENT: "Cita de muelle",
    APP_USER: "Usuario",
    CARRIER: "Transportista",
    CARRIER_INVOICE: "Factura de transportista",
    COD_HANDOVER: "Liquidación de caja",
    COLLECTION_TASK: "Tarea de cobro",
    COMPANY: "Empresa",
    DRIVER: "Conductor",
    FLEET_DOCUMENT: "Documento de flota",
    FLEET_DOCUMENT_POLICY: "Política de documentos de flota",
    FREIGHT_ACCRUAL: "Provisión de flete",
    FREIGHT_CLAIM: "Reclamo de carga",
    GL_ACCOUNT_MAPPING: "Cuenta contable",
    GPS_PROVIDER_CONNECTION: "Conexión de proveedor GPS",
    INTEGRATION_CLIENT: "Credencial de integración",
    LOCATION: "Ubicación",
    LOCATION_RESOURCE: "Puerta o muelle",
    MASTER_DATA_IMPORT_BATCH: "Importación de maestros",
    MATERIAL_PROFILE: "Perfil de material",
    MEMBERSHIP: "Acceso",
    ORDER_IMPORT_BATCH: "Importación de pedidos",
    OWN_FLEET_COST_PROFILE: "Costo de flota propia",
    PLANNING_RUN: "Corrida de planificación",
    RATE_CARD: "Tarifa",
    SHIPMENT: "Envío",
    TOLERANCE_POLICY: "Política de tolerancia",
    TRANSPORT_ORDER: "Pedido",
    TRIP: "Viaje",
    TRIP_COST: "Costo del viaje",
    VEHICLE: "Vehículo",
    WEBHOOK_SUBSCRIPTION: "Suscripción webhook",
  } satisfies Record<AuditAggregateType, string>,
  appointmentPurpose: {
    DELIVERY: "Entrega",
    PICKUP: "Recojo",
  },
  appointmentStatus: {
    ARRIVED: "En la puerta",
    CANCELLED: "Cancelada",
    COMPLETED: "Atendida",
    CONFIRMED: "Confirmada",
    NO_SHOW: "No se presentó",
    REQUESTED: "Solicitada",
    RESCHEDULED: "Reprogramada",
  },
  dayOfWeek: {
    FRIDAY: "Vie",
    MONDAY: "Lun",
    SATURDAY: "Sáb",
    SUNDAY: "Dom",
    THURSDAY: "Jue",
    TUESDAY: "Mar",
    WEDNESDAY: "Mié",
  },
  /**
   * V47: por qué un conductor y un vehículo no pueden ejecutar un envío.
   *
   * Nueve y no un genérico, porque el sistema sabe la causa y cada una la resuelve otra persona.
   */
  resourceRejectionReason: {
    CARRIER_MISMATCH: "Transportista no coincide",
    DRIVER_UNAVAILABLE: "Conductor no disponible",
    INSUFFICIENT_REPOSITION_TIME: "Sin tiempo para desplazarse",
    LICENSE_INVALID: "Licencia no vigente",
    COMPLIANCE_DOCUMENT_EXPIRED: "Documento de flota vencido",
    COMPLIANCE_DOCUMENT_UNRECORDED: "Documento obligatorio sin registrar",
    MAINTENANCE_BLOCK: "Vehículo en taller",
    ROUTING_UNKNOWN: "Tramo sin medir",
    SHIFT_CONFLICT: "Fuera del turno",
    TRIP_OVERLAP: "Envíos solapados",
    VEHICLE_UNAVAILABLE: "Vehículo no disponible",
  },
  /** V47: el estado del día de trabajo. */
  workAssignmentStatus: {
    CANCELLED: "Cancelado",
    CONFIRMED: "Confirmado",
    PLANNED: "Planificado",
  },
  /** V46: dónde está una factura de transportista en la auditoría de flete. */
  invoiceStatus: {
    APPROVED: "Aprobada",
    DISCREPANCY: "Con diferencias",
    EXPORTED: "Exportada",
    MATCHED: "Cuadrada",
    MATCHING: "Cuadrando",
    RECEIVED: "Recibida",
    REJECTED: "Rechazada",
    UNDER_REVIEW: "En revisión",
    // Fase 65: el pago que el ERP informa. TMS lo registra; no mueve dinero.
    SCHEDULED: "Programada",
    PARTIALLY_PAID: "Pago parcial",
    PAID: "Pagada",
    ON_HOLD: "Retenida",
  },
  /**
   * V46: el veredicto de la comparación.
   *
   * `UNMATCHABLE` no dice que la factura esté mal: dice que TMS **no tiene con qué compararla**.
   */
  matchStatus: {
    DISCREPANCY: "Con diferencias",
    MATCHED: "Cuadra",
    UNMATCHABLE: "Sin comparación posible",
  },
  /** V46: por qué una factura no cuadra. */
  discrepancyType: {
    CURRENCY_MISMATCH: "Moneda distinta",
    DUPLICATE_INVOICE: "Factura duplicada",
    LINE_AMOUNT: "Importe de línea",
    MISSING_EXPECTED_COST: "Sin coste esperado",
    PENALTY: "Penalidad a aceptar",
    TOTAL_AMOUNT: "Importe total",
    UNMATCHED_TRIP: "Envío sin identificar",
  },
  /**
   * Fase 50: de qué componente del flete habla una línea de factura. `FREIGHT` es el todo incluido
   * y el valor por defecto; `PENALTY` queda fuera de la comparación.
   */
  chargeCode: {
    FREIGHT: "Flete (todo incluido)",
    BASE: "Base",
    DISTANCE: "Distancia",
    WEIGHT: "Peso",
    VOLUME: "Volumen",
    PALLETS: "Pallets",
    LOADING_METERS: "Metros lineales",
    STOP_OFF: "Parada adicional",
    FUEL_SURCHARGE: "Recargo combustible",
    WAITING_TIME: "Tiempo de espera",
    TOLL: "Peaje",
    OTHER_ACCESSORIAL: "Otro accesorio",
    PENALTY: "Penalidad",
  },
  /**
   * ADR-027: la clase interna del comprobante. El código del país (01/07/08 en Perú, 01/04/05 en
   * Ecuador) lo trae el régimen fiscal del servidor; aquí sólo la palabra.
   */
  documentKind: {
    INVOICE: "Factura",
    CREDIT_NOTE: "Nota de crédito",
    DEBIT_NOTE: "Nota de débito",
  },
  /** ADR-027: las retenciones que conoce el producto, por país. */
  withholdingKind: {
    PE_DETRACTION: "Detracción (SPOT)",
    PE_RETENTION: "Retención del IGV",
    EC_INCOME_TAX_WITHHOLDING: "Retención en la fuente (IR)",
    EC_VAT_WITHHOLDING: "Retención de IVA",
  },
  /** ADR-027: a qué se aplica la tasa de una retención. */
  withholdingBase: {
    TOTAL: "Total",
    SUBTOTAL: "Subtotal",
    VAT: "Impuesto",
  },
  /** ADR-027: el régimen fiscal de la empresa. */
  taxRegime: {
    PE: "Perú",
    EC: "Ecuador",
    GENERIC: "Genérico",
  },
  /** V66: a qué se refiere una penalidad. */
  penaltyReferenceType: {
    TRIP_EXCEPTION: "Incidencia del viaje",
    DELIVERY_FAILED: "Entrega fallida",
    LATE_ARRIVAL: "Demora",
    OTHER: "Otra",
    FREIGHT_CLAIM: "Reclamo de carga",
  },
  /** V71: para qué es un reclamo de carga. */
  claimType: {
    DAMAGE: "Daño",
    SHORTAGE: "Faltante",
    LOSS: "Pérdida",
    DELAY: "Demora",
    WRONG_DELIVERY: "Entrega equivocada",
    OTHER: "Otro",
  },
  /** V71: dónde está un reclamo. */
  claimStatus: {
    OPEN: "Abierto",
    UNDER_REVIEW: "En revisión",
    ACCEPTED: "Aceptado",
    PARTIALLY_ACCEPTED: "Acuerdo parcial",
    REJECTED: "Rechazado",
    CLOSED: "Cerrado",
    CANCELLED: "Anulado",
  },
  /** V71: la decisión, que sobrevive al cierre. */
  claimResolution: {
    ACCEPTED: "Aceptado",
    PARTIALLY_ACCEPTED: "Acuerdo parcial",
    REJECTED: "Rechazado",
  },
  /** V71: cómo se recupera un reclamo aceptado. TMS no mueve dinero. */
  recoveryMethod: {
    PENALTY: "Penalidad en la factura",
    CREDIT_NOTE: "Nota de crédito del transportista",
  },
  /** V71: qué es una fila del centro de incidencias. */
  incidentKind: {
    EXCEPTION: "Incidencia",
    CLAIM: "Reclamo",
  },
  /** Fase 50: contra qué cifra se comparó una factura o una línea. */
  expectedBasis: {
    ACTUAL: "Contra costo real",
    ESTIMATED: "Contra estimado",
    MIXED: "Mixto",
  },
  // Provisiones de flete (V65, ADR-023).
  accrualStatus: {
    OPEN: "Abierta",
    PARTIALLY_SETTLED: "Consumida en parte",
    SETTLED: "Liquidada",
    REVERSED: "Revertida",
  },
  accrualBasis: {
    ESTIMATED: "Estimado",
    ACTUAL: "Costo real",
  },
  accrualEntryType: {
    ACCRUE: "Provisión",
    ADJUST: "Ajuste",
    CONSUME: "Consumo",
    REVERSE: "Reversión",
  },
  accrualSourceType: {
    TRIP_DISPATCHED: "Despacho del viaje",
    TRIP_COMPLETED: "Entrega del viaje",
    TRIP_COST_ACTUAL: "Cierre del costo real",
    INVOICE_APPROVED: "Factura aprobada",
    MANUAL: "Manual",
  },
  unaccruedReason: {
    NO_CARRIER: "Sin transportista",
    NO_TRIP_COST: "Sin costo del viaje",
    NOT_CALCULABLE: "Costo no calculable",
    PENDING_SWEEP: "Pendiente de provisionar",
  },
  glConcept: {
    FREIGHT_EXPENSE: "Gasto de flete",
    FREIGHT_ACCRUAL: "Provisión de flete",
    VAT_CREDIT: "Impuesto (crédito fiscal)",
    WITHHOLDING_PAYABLE: "Retención por pagar",
    CARRIER_PAYABLE: "Cuenta por pagar al transportista",
  },
  glScopeType: {
    COMPANY: "Toda la empresa",
    ORIGIN: "Origen",
    ROUTE: "Ruta",
  },
  // Cuentas por pagar (fase 65): vencimientos y pagos que informa el ERP.
  agingBucket: {
    NOT_DUE: "Por vencer",
    DAYS_1_30: "1–30 días",
    DAYS_31_60: "31–60",
    DAYS_61_90: "61–90",
    DAYS_OVER_90: "Más de 90",
    NO_DUE_DATE: "Sin vencimiento",
  },
  paymentSource: {
    INTEGRATION: "Integración",
    OPERATOR: "Registro manual",
  },
  /** V93 (ADR-041): cómo pagó el cliente en la puerta. */
  cashPaymentMethod: {
    CASH: "Efectivo",
    TRANSFER: "Transferencia",
    YAPE_PLIN: "Yape/Plin",
    CHECK: "Cheque",
    CREDIT: "Crédito",
  },
  codHandoverStatus: {
    PENDING: "Por confirmar",
    CONFIRMED: "Confirmada",
    REJECTED: "Rechazada",
  },
  /** V98 (ADR-046): una deuda que se cobra en una parada sin entrega. */
  collectionTaskStatus: {
    OPEN: "Pendiente",
    PARTIAL: "Parcial",
    COLLECTED: "Cobrada",
    CANCELLED: "Anulada",
  },
  collectionDocumentType: {
    INVOICE: "Factura",
    RECEIPT: "Boleta",
    DEBIT_NOTE: "Nota de débito",
    OTHER: "Otro",
  },
  /** «Mi caja» del portal: si la oficina ya contó lo que el conductor rinde. */
  portalCashHandoverStatus: {
    NOT_COUNTED: "Sin contar",
    PENDING: "Contado, por confirmar",
    CONFIRMED: "Confirmado",
  },
  paymentRequestStatus: {
    PENDING: "Por confirmar",
    CONFIRMED: "Confirmada",
    REJECTED: "Rechazada",
  },
  /** Lo que el transportista ve de su factura en el portal: menos detalle que la oficina. */
  portalInvoiceStatus: {
    IN_REVIEW: "En revisión",
    APPROVED: "Aprobada",
    SCHEDULED: "Programada",
    PARTIALLY_PAID: "Pago parcial",
    PAID: "Pagada",
    ON_HOLD: "En espera",
    REJECTED: "Rechazada",
  },
  /** V42/JOB 12: por qué un envío no puede salir hoy. */
  /**
   * JOB 23: por qué aparece un aviso. Deliberadamente separado de `blockerReason` — un bloqueador
   * detiene un camión y un aviso no, y compartir vocabulario sería el primer paso para acabar
   * mezclándolos en un solo panel.
   */
  advisoryType: {
    SETTLEMENT_DISCREPANCY_OPEN: "Diferencia en factura sin resolver",
    STOP_ETA_MISSES_WINDOW: "La llegada estimada se sale de la ventana",
    DISPATCH_MISMATCH: "El despacho del almacén no coincide con el plan",
    AWAITING_WAREHOUSE_DISPATCH: "Esperando el despacho del almacén",
    EXTERNAL_DISPATCH_UNMATCHED: "Despacho del almacén sin envío asociado",
    ORDER_HOLD_ON_COMMITTED_TRIP: "Pedido retenido en un envío comprometido",
  },
  /** ADR-013 §1: quién despacha un envío en esta empresa. */
  dispatchConfirmationMode: {
    EXTERNAL_REQUIRED: "Requiere confirmación del almacén (WMS)",
    HYBRID: "Híbrido: el primero que confirme",
    MANUAL: "Despacho manual (TMS)",
  },
  /** ADR-026 / D-08: cómo se reparte el costo de un viaje entre sus pedidos. */
  costAllocationBasis: {
    WEIGHT: "Por peso (kg)",
    EFFECTIVE_VOLUME: "Por volumen efectivo (m³)",
    FLOOR_AREA: "Por piso ocupado (m²)",
    PALLETS: "Por pallets",
    STOPS: "Por paradas (y peso dentro de la parada)",
    EQUAL: "Partes iguales por pedido",
  },
  /** ADR-029: la placa en el enlace de seguimiento del cliente. */
  trackingPlateDisplay: {
    MASKED: "Parcial: solo los tres últimos caracteres",
    HIDDEN: "Oculta",
  },
  /** ADR-029: el estado de un enlace de seguimiento, visto desde la oficina. */
  trackingLinkState: {
    ACTIVE: "Activo",
    EXPIRED: "Caducado",
    REVOKED: "Revocado",
  },
  /** ADR-026: de dónde sale el costo que se repartió. */
  allocationCostSource: {
    INVOICED: "Facturado",
    ACTUAL: "Real cerrado",
    ESTIMATED: "Estimado",
  },
  /** ADR-026: por qué se agrupa el reporte de costo para servir. */
  costToServeGroupBy: {
    CUSTOMER: "Cliente",
    DESTINATION: "Destino",
    ROUTE: "Ruta",
  },
  /** ADR-023 / D-07: cuándo nace la provisión de flete. */
  accrualTrigger: {
    DISPATCHED: "Al despachar el viaje",
    DELIVERED: "Al entregar (completar) el viaje",
  },
  /** ADR-013 §2: quién movió el envío a "en ruta". */
  dispatchSource: {
    INTEGRATION: "Confirmación del almacén (WMS)",
    OPERATOR: "Despacho manual (TMS)",
    OPERATOR_OVERRIDE: "Override manual con motivo",
    DRIVER: "Conductor (app)",
  },
  /** ADR-013 §5: cómo compara lo que salió con el plan. */
  dispatchVerificationStatus: {
    MATCHED: "Coincide con el plan",
    MISMATCH: "Con diferencias",
    OVERRIDDEN: "Despachado con override",
    UNVERIFIED: "Sin verificar",
  },
  /** WAREHOUSE_EXECUTION_V1 §4.1: qué hizo TMS con un documento de despacho. */
  dispatchDocumentOutcome: {
    APPLIED: "Despachó el envío",
    RECONCILED: "Conciliado con el plan",
    RECORDED_UNMATCHED: "Sin envío asociado",
    UNAPPLIED: "No aplicado",
  },
  /** ADR-013 §5 y §13: cada diferencia entre el plan y lo despachado. */
  dispatchDiscrepancyCode: {
    CARRIER_MISMATCH: "Transportista distinto",
    DISPATCH_BLOCKER: "Bloqueo de despacho",
    DISPATCH_TIME: "Hora de despacho distinta",
    DRIVER_MISMATCH: "Conductor distinto",
    EXTRA_ORDER: "Pedido no planificado",
    GEOMETRY_VARIANCE: "Huella distinta (informativa)",
    MISSING_ORDER: "Pedido no despachado",
    NOT_APPLIED: "No se pudo aplicar",
    QUANTITY_UNCOMPARABLE: "Cantidad no comparable",
    QUANTITY_VARIANCE: "Diferencia de cantidad",
    TRIP_CANCELLED: "Envío cancelado",
    TRIP_NOT_COMMITTED: "Envío no confirmado",
    UNKNOWN_LOAD: "Carga distinta",
    UNKNOWN_TRANSPORT_REFERENCE: "Envío desconocido",
    VEHICLE_MISMATCH: "Placa distinta",
    WAREHOUSE_MISMATCH: "Almacén distinto",
  },
  discrepancySeverity: {
    ERROR: "Error",
    INFO: "Informativa",
    WARNING: "Advertencia",
  },
  dispatchOrderMatch: {
    EXTRA: "No planificado",
    MATCHED: "Coincide",
    UNCOMPARABLE: "No comparable",
    UNKNOWN: "Desconocido",
    VARIANCE: "Con diferencia",
  },
  /**
   * Contrato v1.1 §7.3: por qué el almacén no calculó la huella de un pedido. Un motivo nuevo
   * se muestra con su código: el catálogo es del emisor y crece.
   */
  dispatchGeometryReason: {
    DIMENSION_UOM_NOT_CONVERTIBLE: "Unidad de medida de las dimensiones no convertible",
    DIMENSION_UOM_NOT_DECLARED: "Sin unidad de medida de las dimensiones",
    ITEM_TALLER_THAN_VEHICLE: "Más alto que el vehículo",
    MAX_TOP_LOAD_UOM_DIFFERS: "Carga máxima encima en otra unidad",
    NEST_INCREMENT_MISSING: "Sin incremento de anidado",
    PROFILE_INCOMPLETE: "Perfil físico incompleto",
    QUANTITY_NOT_IN_BASE_UOM: "Cantidad fuera de la unidad base",
    QUANTITY_NOT_WHOLE: "Cantidad no entera",
    STACK_LIMIT_NOT_DECLARED: "Sin límite de apilado",
    STACK_MODE_NOT_DECLARED: "Sin modo de apilado",
    UNIT_WEIGHT_MISSING: "Sin peso unitario",
    UOM_NOT_COUNTABLE: "Unidad no contable",
  },
  /** ADR-013 §13.10: hitos del almacén. Informan; nunca mueven el ciclo de vida. */
  warehouseMilestoneType: {
    LOAD_CANCELLED: "Carga cancelada",
    LOAD_READY: "Carga lista",
    LOADING_STARTED: "Carga iniciada",
  },
  /**
   * ADR-015: los documentos que viajan con un pedido. ADR-028: `REMISSION_GUIDE` es la guía de
   * cualquier país; las GRE son sus alias peruanos. La etiqueta por país (SRI 06, SUNAT 09/31) la
   * arma `logisticsDocumentLabel`, no este diccionario.
   */
  logisticsDocumentType: {
    DELIVERY_NOTE: "Nota de entrega",
    GRE_REMITENTE: "Guía de remisión remitente",
    GRE_TRANSPORTISTA: "Guía de remisión transportista",
    INVOICE: "Factura",
    OTHER: "Otro documento",
    REMISSION_GUIDE: "Guía de remisión",
  },
  /**
   * ADR-018: el mismo tipo de documento, con la etiqueta corta del portal y del monitor de entrega.
   * Corta a propósito: va en una tarjeta de móvil y en una celda de tabla, al lado del número.
   */
  deliveryDocumentType: {
    DELIVERY_NOTE: "Guía de remisión / Nota de entrega",
    GRE_REMITENTE: "GRE remitente",
    GRE_TRANSPORTISTA: "GRE transportista",
    INVOICE: "Factura",
    OTHER: "Otro",
    REMISSION_GUIDE: "Guía de remisión",
  },
  /** ADR-018 §4: qué pasó con un documento en un viaje. Sin estado parcial. */
  documentDeliveryStatus: {
    DELIVERED: "Entregado",
    NOT_DELIVERED: "No entregado",
    PENDING: "Pendiente",
    REJECTED: "Rechazado",
  },
  /** ADR-018 §4: por qué un documento se rechazó o no se entregó. */
  documentDeliveryReason: {
    ADDRESS_NOT_FOUND: "Dirección no encontrada",
    CUSTOMER_ABSENT: "Cliente ausente",
    CUSTOMER_CLOSED: "Local cerrado",
    CUSTOMER_REFUSED: "Cliente rechazó",
    DOCUMENT_ERROR: "Error en el documento",
    GOODS_REJECTED: "Mercadería rechazada",
    OTHER: "Otro",
  },
  /** ADR-018 §4: dónde el documento y la entrega de la mercadería (ADR-009) no cuentan lo mismo. */
  documentInconsistency: {
    DOCUMENT_DELIVERED_GOODS_FAILED: "Documento entregado, mercadería no",
    GOODS_DELIVERED_DOCUMENT_NOT: "Mercadería entregada, documento no",
  },
  documentDeliveryEventType: {
    REPORTED: "Reporte del transportista",
    RETURNED: "Cargo recibido en oficina",
  },
  /**
   * ADR-014: si un pedido puede liberarse ahora. No es un estado del pedido; se deriva al leer.
   */
  eligibility: {
    BLOCKED: "Bloqueado",
    ELIGIBLE: "Elegible",
    WARNING: "Con aviso",
  },
  /** ADR-014: por qué un pedido no es simplemente elegible. */
  schedulingReason: {
    ACTIVE_BLOCKING_HOLD: "Retención activa",
    CUTOFF_MISSED: "Corte vencido",
    FREQUENCY_OVERRIDE: "Fuera de frecuencia",
    MISSING_CAPACITY: "Sin peso, volumen ni pallets",
    MISSING_DESTINATION: "Destino no válido",
    MISSING_ORIGIN: "Origen no válido",
    ROUTE_AMBIGUOUS: "Ruta ambigua",
    ROUTE_NOT_CONFIGURED: "Origen sin rutas",
    ROUTE_NOT_FOUND: "Sin ruta al destino",
  },
  /** ADR-014: cómo se resolvió la ruta del pedido. */
  routeResolution: {
    AMBIGUOUS: "Ambigua",
    NOT_CONFIGURED: "Sin rutas en el origen",
    NOT_FOUND: "No encontrada",
    RESOLVED: "Resuelta",
  },
  /** V54: quién tiene que actuar para levantar una retención. */
  holdType: {
    ADDRESS: "Dirección",
    COMMERCIAL: "Comercial",
    CUSTOMER: "Cliente",
    INTEGRATION: "Integración",
    INVENTORY: "Inventario",
    MANUAL: "Manual",
    OTHER: "Otro",
    TRANSPORT: "Transporte",
  },
  /** V61 (ADR-025 §4): códigos con que el almacén (EWM) pone una retención por integración. */
  holdReasonCode: {
    WAREHOUSE_CANCELLED: "El almacén anuló su pedido",
    WAREHOUSE_SHORT_CLOSED: "El almacén cerró el pedido con saldo",
  },
  blockerReason: {
    AWAITING_CARRIER_VEHICLE: "Falta vehículo del transportista",
    DRIVER_UNAVAILABLE: "Conductor no disponible",
    VEHICLE_UNAVAILABLE: "Vehículo no disponible",
  },
  /** V42: por qué un vehículo o un conductor no puede trabajar. */
  unavailabilityReason: {
    ABSENCE: "Ausencia",
    HOLIDAY: "Vacaciones",
    INSPECTION: "Inspección",
    MAINTENANCE: "Mantenimiento",
    MEDICAL: "Baja médica",
    OTHER: "Otro",
    REPAIR: "Reparación",
    TRAINING: "Capacitación",
  },
  resourceType: {
    BAY: "Bahía",
    DOCK: "Muelle",
    DOOR: "Puerta",
    YARD: "Patio",
  },
  costComponentReason: {
    DISTANCE_UNKNOWN: "Sin distancia conocida",
    FLOOR_AREA_UNKNOWN: "Sin geometría medida (piso desconocido)",
    LOAD_WIDTH_UNKNOWN: "Vehículo sin ancho de carga",
    PALLETS_UNKNOWN: "Sin pallets declarados",
    STOPS_UNKNOWN: "Sin paradas registradas",
    VOLUME_UNKNOWN: "Sin volumen declarado",
    WAITING_NOT_RECORDED: "Espera no registrada",
    WEIGHT_UNKNOWN: "Sin peso declarado",
  },
  costQuantitySource: {
    EFFECTIVE_GEOMETRY: "Geometría efectiva de la carga",
    LINEHAUL_SUBTOTAL: "Subtotal del flete",
    MEASURED_ROUTE: "Recorrido medido del viaje",
    ORDER_DECLARED_TOTALS: "Totales declarados de los pedidos",
    RECORDED_WAITING: "Espera registrada",
    ROUTE_REFERENCE: "Distancia de referencia de la ruta",
    TRIP_STOPS: "Paradas del viaje",
  },
  deliveryResult: {
    DELIVERED: "Entregado",
    FAILED: "Entrega fallida",
    NOT_ATTEMPTED: "No intentada",
    PARTIAL: "Entrega parcial",
    REJECTED: "Rechazado",
  },
  departureTimeliness: {
    LATE: "Salió tarde",
    NOT_APPLICABLE: "No aplica",
    NOT_SCHEDULED: "Sin salida planificada",
    ON_TIME: "A tiempo",
    OVERDUE: "Salida vencida",
    SCHEDULED: "Programado",
  },
  /** V72: los papeles de flota. Nombre internacional; el local va en la etiqueta. */
  fleetDocumentType: {
    REGISTRATION: "Matrícula",
    TECHNICAL_INSPECTION: "Revisión técnica (RTV / CITV)",
    MANDATORY_INSURANCE: "Seguro obligatorio (SPPAT / SOAT)",
    OPERATING_PERMIT: "Permiso de operación (ANT / MTOP / MTC)",
    CARGO_INSURANCE: "Póliza de carga",
    VEHICLE_OTHER: "Otro documento del vehículo",
    MEDICAL_CERTIFICATE: "Certificado médico",
    DEFENSIVE_DRIVING_COURSE: "Curso de manejo defensivo",
    DRIVER_OTHER: "Otro documento del conductor",
  },
  /** V72: estado derivado al leer. */
  fleetDocumentStatus: {
    EXPIRED: "Vencido",
    EXPIRING_SOON: "Por vencer",
    UNRECORDED: "Sin registrar",
    VALID: "Vigente",
  },
  fleetDocumentSubject: {
    DRIVER: "Conductor",
    VEHICLE: "Vehículo",
  },
  /** V72: lo que hace un papel vencido. */
  complianceEnforcement: {
    BLOCK: "Bloquea",
    WARN: "Avisa",
  },
  /** V72: tramos de antigüedad del vencimiento. */
  fleetDocumentAgeing: {
    EXPIRED_OVER_90: "Vencido hace más de 90 días",
    EXPIRED_31_90: "Vencido hace 31 a 90 días",
    EXPIRED_1_30: "Vencido hace 1 a 30 días",
    DUE_0_7: "Vence en 7 días o menos",
    DUE_8_30: "Vence en 8 a 30 días",
    DUE_31_90: "Vence en 31 a 90 días",
    DUE_OVER_90: "Vence en más de 90 días",
    NO_DATE: "Sin fecha de vencimiento",
  },
  /** V73: combustible del tipo de vehículo. */
  fuelType: {
    CNG: "GNV (gas natural)",
    DIESEL: "Diésel",
    ELECTRIC: "Eléctrico",
    GASOLINE: "Gasolina",
    HYBRID: "Híbrido",
    LPG: "GLP",
    OTHER: "Otro",
  },
  /** V73: por qué un viaje tiene o no huella. */
  emissionStatus: {
    CALCULATED: "Calculada",
    NO_DISTANCE: "Sin recorrido medible",
    NO_FACTOR: "Sin factor de emisión",
    NO_VEHICLE: "Sin vehículo",
  },
  driverLicenseStatus: {
    EXPIRED: "Vencida",
    EXPIRING_SOON: "Por vencer",
    UNRECORDED: "Sin registrar",
    VALID: "Vigente",
  },
  evidenceType: {
    DOCUMENT: "Documento",
    PHOTO: "Foto",
    SIGNATURE: "Firma",
    VIDEO: "Video",
  },
  locationRole: {
    DESTINATION: "Destino",
    ORIGIN: "Origen",
  },
  locationType: {
    BRANCH: "Sucursal",
    CUSTOMER: "Cliente",
    DELIVERY_POINT: "Punto de entrega",
    DISTRIBUTION_CENTER: "Centro de distribución",
    HUB: "Hub",
    OTHER: "Otro",
    PLANT: "Planta",
    STORE: "Tienda",
    WAREHOUSE: "Almacén",
  },
  orderFulfillmentStatus: {
    DELIVERED: "Entregado",
    FAILED: "Fallido",
    NOT_ATTEMPTED: "No intentado",
    PARTIALLY_DELIVERED: "Entrega parcial",
    PENDING: "Pendiente",
    REJECTED: "Rechazado",
  },
  orderPriority: {
    HIGH: "Alta",
    LOW: "Baja",
    NORMAL: "Normal",
    URGENT: "Urgente",
  },
  rescheduleReason: {
    CUSTOMER_REQUEST: "Pedido del cliente",
    CUSTOMER_ABSENT: "Cliente ausente",
    NO_STOCK: "Sin stock",
    ADDRESS_ISSUE: "Problema de dirección",
    NO_CAPACITY: "Sin capacidad",
    CREDIT_HOLD: "Bloqueo de crédito",
    WEATHER_OR_ROAD: "Clima o vía",
    OTHER: "Otro",
  },
  redeliveryMode: {
    REOPEN: "Reabrir el mismo pedido (actual)",
    REDELIVERY_ORDER: "Crear un pedido de reedición (-R1, -R2…)",
  },
  orderStatus: {
    CANCELLED: "Cancelado",
    DELIVERED: "Entregado",
    DELIVERY_FAILED: "Entrega fallida",
    IN_EXECUTION: "En ruta",
    NOT_READY: "No listo",
    PARTIALLY_DELIVERED: "Entregado parcialmente",
    PLANNED: "Planificado",
    READY_FOR_PLANNING: "Listo para planificar",
  },
  planningRunStatus: {
    CANCELLED: "Cancelada",
    CONFIRMED: "Confirmada",
    DRAFT: "Borrador",
  },
  rateCardScope: {
    CARRIER: "Transportista",
    LANE: "Carril (origen-destino)",
    ORIGIN: "Origen",
    ROUTE: "Ruta",
  },
  rateComponent: {
    BASE: "Base",
    DISTANCE: "Distancia",
    FUEL_SURCHARGE: "Recargo por combustible",
    LOADING_METERS: "Metros lineales",
    MAXIMUM_ADJUSTMENT: "Ajuste al máximo",
    MINIMUM_ADJUSTMENT: "Ajuste al mínimo",
    OTHER_ACCESSORIAL: "Accesorio",
    PALLETS: "Pallets",
    STOP_OFF: "Paradas adicionales",
    TOLL: "Peajes",
    VOLUME: "Volumen",
    WAITING_TIME: "Tiempo de espera",
    WEIGHT: "Peso",
  },
  stopExecutionStatus: {
    ARRIVED: "En el punto",
    COMPLETED: "Atendida",
    FAILED: "No atendida",
    IN_SERVICE: "En atención",
    PENDING: "Sin iniciar",
    SKIPPED: "Omitida",
  },
  /** Quién registró un hecho de la ejecución (V70): la oficina, el transportista desde el portal… */
  transportEventSource: {
    CARRIER_PORTAL: "Transportista (portal)",
    INTEGRATION: "Integración",
    OPERATOR: "Oficina",
    SYSTEM: "Sistema",
  },
  tenderResponseSource: {
    INTEGRATION: "Confirmado por el transportista",
    OPERATOR: "Registrado por nosotros",
  },
  tenderStatus: {
    ACCEPTED: "Aceptada",
    CANCELLED: "Retirada",
    DRAFT: "Borrador",
    EXPIRED: "Vencida",
    REJECTED: "Rechazada",
    SENT: "Esperando respuesta",
  },
  transportEventType: {
    ARRIVED_AT_STOP: "Llegada a la parada",
    DELIVERY_RECORDED: "Entrega registrada",
    EXCEPTION_REPORTED: "Incidencia reportada",
    EXCEPTION_RESOLVED: "Incidencia resuelta",
    SERVICE_STARTED: "Inicio de atención",
    STOP_COMPLETED: "Parada atendida",
    STOP_FAILED: "Parada no atendida",
    STOP_SKIPPED: "Parada omitida",
    TENDER_ACCEPTED: "Oferta aceptada",
    TENDER_CANCELLED: "Oferta retirada",
    TENDER_EXPIRED: "Oferta vencida",
    TENDER_REJECTED: "Oferta rechazada",
    TENDER_SENT: "Oferta enviada al transportista",
    TRIP_CANCELLED: "Viaje cancelado",
    TRIP_COMPLETED: "Viaje cerrado",
    TRIP_CONFIRMED: "Viaje confirmado",
    TRIP_DISPATCHED: "Salida",
    TRIP_READY: "Listo para salir",
    WAREHOUSE_DISPATCH_CONFIRMED: "Despacho confirmado por el almacén",
    WAREHOUSE_LOAD_CANCELLED: "Carga cancelada en el almacén",
    WAREHOUSE_LOAD_READY: "Carga lista en el almacén",
    WAREHOUSE_LOADING_STARTED: "Carga iniciada en el almacén",
  },
  tripExceptionStatus: {
    OPEN: "Abierta",
    RESOLVED: "Resuelta",
  },
  tripExceptionType: {
    ADDRESS_NOT_FOUND: "Dirección no encontrada",
    CUSTOMER_CLOSED: "Cliente cerrado",
    DELIVERY_FAILED: "Entrega fallida",
    DELIVERY_REJECTED: "Entrega rechazada",
    LOAD_DISCREPANCY: "Diferencia en la carga",
    OTHER: "Otra",
    TRAFFIC_DELAY: "Demora por tráfico",
    VEHICLE_BREAKDOWN: "Avería del vehículo",
  },
  tripStatus: {
    CANCELLED: "Cancelado",
    COMPLETED: "Completado",
    CONFIRMED: "Confirmado",
    DRAFT: "Borrador",
    IN_TRANSIT: "En ruta",
    READY_FOR_DISPATCH: "Listo para salir",
  },
  vehicleAvailability: {
    AVAILABLE: "Disponible",
    IN_MAINTENANCE: "En mantenimiento",
    OUT_OF_SERVICE: "Fuera de servicio",
  },
  waterfallCandidateStatus: {
    ACCEPTED: "Aceptó",
    EXPIRED: "Sin respuesta",
    OFFERED: "Ofertado",
    PENDING: "En espera",
    REJECTED: "Rechazó",
    SKIPPED: "No ofertado",
  },
  waterfallStatus: {
    ACTIVE: "En curso",
    ACCEPTED: "Aceptada",
    CANCELLED: "Detenida",
    EXHAUSTED: "Agotada",
  },
  /** `TripCapacityView.bindingDimension` (V62): la dimensión que llena el camión. */
  capacityDimension: {
    FLOOR: "Piso",
    HEIGHT: "Alto",
    PALLETS: "Pallets",
    VOLUME: "Volumen",
    WEIGHT: "Peso",
  },
  /**
   * Los roles del catálogo (`tms.role`, V3 y V57). El nombre que trae el servidor está en inglés;
   * aquí se presenta por su código, y un rol que esta versión no conoce cae al nombre del servidor
   * (ver `roleLabel`).
   */
  roleCode: {
    CARRIER_DRIVER: "Conductor del transportista",
    CARRIER_OPERATOR: "Operador del transportista",
    COMPANY_ADMIN: "Administrador de la empresa",
    ORGANIZATION_ADMIN: "Administrador de la organización",
    PLANNER: "Planificador",
    VIEWER: "Consulta",
  },
  /** La descripción de cada rol, por el mismo motivo que `roleCode`. */
  roleDescription: {
    CARRIER_DRIVER: "Conductor de un transportista, ligado a un conductor de la flota: ve solo los viajes que tiene asignados, los inicia, registra paradas, entregas y documentos. No ve facturas.",
    CARRIER_OPERATOR: "Usuario de un transportista: ve todos los viajes asignados a su transportista, registra su ejecución y consulta sus facturas.",
    COMPANY_ADMIN: "Control total de una empresa: datos maestros, flota, pedidos, planificación y los accesos de esa empresa.",
    ORGANIZATION_ADMIN: "Control total de una organización: sus empresas, usuarios, accesos y datos operativos.",
    PLANNER: "Lee datos maestros y flota, gestiona pedidos y arma viajes en una empresa.",
    VIEWER: "Acceso de solo lectura a los datos operativos de una empresa.",
  },
  /** Para quién es un alcance de credencial (`IntegrationScopeGroup`): cómo se agrupan en el formulario. */
  integrationScopeGroup: {
    CARRIER: "Transportista y telemetría",
    ERP: "ERP",
    FINANCE: "Finanzas",
    WAREHOUSE: "Almacén (EWM)",
  },
  stackMode: {
    NESTABLE: "Anidable",
    NONE: "Sin apilar",
    STACKABLE: "Apilable",
  },
  vehicleBodyType: {
    CONTAINER: "Portacontenedor",
    CURTAIN_SIDER: "Cortina lateral",
    DRY_VAN: "Furgón seco",
    FLATBED: "Plataforma",
    OTHER: "Otro",
    REFRIGERATED: "Refrigerado",
    TANKER: "Cisterna",
  },
} as const;

export type EnumGroup = keyof typeof ENUM_LABELS;

/**
 * Etiqueta traducida de un valor de enum. Si el backend introduce un valor que esta versión
 * del frontend no conoce, devuelve el valor crudo en lugar de una celda vacía: es feo, pero
 * es información, y avisa de que hay que actualizar la tabla.
 */
export function enumLabel<G extends EnumGroup>(group: G, value: string | null | undefined): string {
  if (!value) return "-";
  const dict = ENUM_LABELS[group] as Record<string, string>;
  const label = dict[value];
  return label === undefined ? value : t(label);
}

/**
 * El nombre de un rol para mostrar: la etiqueta en español de su código y, para un rol que esta
 * versión no conoce, el nombre que trajo el servidor antes que el código crudo.
 */
export function roleLabel(code: string, serverName?: string | null): string {
  const known = (ENUM_LABELS.roleCode as Record<string, string>)[code];
  if (known !== undefined) return t(known);
  return serverName || code;
}

/** La descripción de un rol, con la misma caída al texto del servidor. */
export function roleDescription(code: string, serverDescription?: string | null): string | null {
  const known = (ENUM_LABELS.roleDescription as Record<string, string>)[code];
  if (known !== undefined) return t(known);
  return serverDescription ?? null;
}

/** Opciones {value,label} de un grupo completo, para selects y filtros. */
export function enumOptions<G extends EnumGroup>(group: G): { value: string; label: string }[] {
  return Object.entries(ENUM_LABELS[group] as Record<string, string>)
    .map(([value, label]) => ({ value, label: t(label) }));
}
