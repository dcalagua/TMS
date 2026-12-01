import { useQuery } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { Controller, useForm, useWatch, type Validate } from "react-hook-form";
import {
  Alert, Autocomplete, Box, Button, MenuItem, TextField, Typography,
} from "@mui/material";
import { CheckRounded, PlaceRounded } from "@mui/icons-material";
import { applyApiFieldErrors } from "../../shared/api/formErrors";
import type { ApiError } from "../../shared/api/httpClient";
import {
  createLocation, LOCATION_ROLES, LOCATION_TYPES, updateLocation,
  type LocationRequest, type LocationRole, type LocationType, type LocationView,
} from "../../shared/api/locationsApi";
import { fetchZones } from "../../shared/api/zonesApi";
import { LocationPickerMap } from "../../shared/maps/LocationPickerMap";
import {
  ActiveBadge, FormDrawer, FormMeta, FormRow, FormSection, OptionCard, SectionIndex,
} from "../../shared/ui/components";
import { enumLabel } from "../../lib/enums";
import { companyDefaultCountry, companyDefaultTimeZone } from "../../shared/api/meApi";
import { useCompany } from "../../shared/company/CompanyContext";
import { t } from "../../lib/i18n";
import { fmtDateTime } from "../../lib/locale";
import { LocationFrequencyPanel } from "./LocationFrequencyPanel";
import { OriginShipmentNumberingPanel } from "./OriginShipmentNumberingPanel";
import type { GeocodeCandidate, GeoPrecision, GeoSource } from "../../shared/api/geocodingApi";
import { GeocodeCandidatesPanel } from "./GeocodeCandidatesPanel";
import { GeoSourceBadge } from "./geoProvenance";

const FORM_ID = "location-form";

/** Casa con la restricción de `code` del backend; vive junto al campo que valida. */
const CODE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_-]{0,31}$/;

// `Intl.supportedValuesOf` está disponible en los navegadores modernos; una lista vacía solo
// significa que el campo de zona horaria cae a texto libre con la validación de abajo.
const TIME_ZONES: string[] = typeof Intl.supportedValuesOf === "function" ? Intl.supportedValuesOf("timeZone") : [];

function isValidTimeZone(value: string): boolean {
  try {
    Intl.DateTimeFormat(undefined, { timeZone: value });
    return true;
  } catch {
    return false;
  }
}

/** El mapa solo necesita un par válido; un valor a medio escribir o inválido significa
 * simplemente que todavía no hay marcador. */
function parseCoordinate(value: string | undefined): number | null {
  if (value === undefined || value.trim() === "") return null;
  const parsed = Number(value);
  return Number.isNaN(parsed) ? null : parsed;
}

interface LocationFormValues {
  code: string;
  name: string;
  type: LocationType;
  roles: LocationRole[];
  zoneId: string;
  address: string;
  addressReference: string;
  district: string;
  province: string;
  department: string;
  country: string;
  timeZone: string;
  latitude: string;
  longitude: string;
  serviceTimeMinutes: string;
  externalSystem: string;
  externalReference: string;
  contactName: string;
  contactPhone: string;
  deliveryInstructions: string;
  contactEmail: string;
}

interface LocationFormDrawerProps {
  companyId: string;
  /** `null` crea una ubicación nueva; si no, el formulario edita esta. */
  location: LocationView | null;
  /**
   * Marcado por defecto en una ubicación nueva. Orígenes y Destinos son vistas filtradas de
   * este mismo maestro, así que "Nuevo origen" tiene que abrir este drawer ya diciendo lo que
   * el operador pidió — si no, crearía un lugar que no aparece en la lista desde la que lo creó.
   */
  presetRole?: LocationRole;
  onClose: () => void;
  onSaved: () => void;
}

const KNOWN_FIELDS = new Set<keyof LocationFormValues>([
  "code", "name", "type", "roles", "zoneId", "address", "addressReference", "district", "province",
  "department", "country", "timeZone", "latitude", "longitude", "serviceTimeMinutes",
  "externalSystem", "externalReference", "contactName", "contactPhone", "deliveryInstructions",
  "contactEmail",
]);

/**
 * Crear y editar comparten un formulario: los campos y la validación son idénticos. Diecisiete
 * campos son demasiados para una lista plana, así que van agrupados como piensa un operador un
 * lugar: qué es, cómo puede usarse, dónde está, cómo se le da servicio y cómo lo llama otro
 * sistema.
 *
 * El uso operacional son dos casillas redactadas como frases —"puede utilizarse como origen"— y
 * no una lista de códigos de rol. Son los únicos campos de este formulario con consecuencia en
 * otro sitio: marcarlos es lo que hace que el lugar se pueda elegir en pedidos, rutas y
 * planificación.
 */
export function LocationFormDrawer({ companyId, location, presetRole, onClose, onSaved }: LocationFormDrawerProps) {
  const isEdit = location !== null;
  const [formError, setFormError] = useState<string | null>(null);
  // V79: cómo se obtuvieron las coordenadas que hay ahora en el formulario. `null` es «no se
  // tocaron»: no se envía nada y el backend conserva el origen que ya tenían.
  const [geo, setGeo] = useState<{ source: GeoSource; precision: GeoPrecision | null } | null>(null);
  const [chosenCandidate, setChosenCandidate] = useState<GeocodeCandidate | null>(null);
  const [candidates, setCandidates] = useState<GeocodeCandidate[]>([]);
  // Una referencia estable: el mapa redibuja y reencuadra cuando cambian, no en cada render.
  const mapCandidates = useMemo(
    () => candidates.map((c) => ({ lat: c.latitude, lng: c.longitude, label: c.label })),
    [candidates],
  );
  const { selected, hasPermission } = useCompany();

  const zonesQuery = useQuery({
    queryKey: ["zones-for-location-form", companyId],
    queryFn: ({ signal }) => fetchZones({ companyId, size: 200, active: true, sort: "code,asc", signal }),
  });
  const zones = zonesQuery.data?.content ?? [];

  const {
    register, control, handleSubmit, setError, setValue, getValues,
    formState: { errors, isDirty, isSubmitting },
  } = useForm<LocationFormValues>({
    defaultValues: {
      code: location?.code ?? "",
      name: location?.name ?? "",
      type: location?.type ?? "STORE",
      roles: location?.roles ?? (presetRole ? [presetRole] : ["DESTINATION"]),
      zoneId: location?.zoneId ?? "",
      address: location?.address ?? "",
      addressReference: location?.addressReference ?? "",
      district: location?.district ?? "",
      province: location?.province ?? "",
      department: location?.department ?? "",
      // D1: una ubicación nueva nace en el país y el huso de la empresa activa, no en Perú.
      country: location?.country ?? companyDefaultCountry(selected),
      timeZone: location?.timeZone ?? companyDefaultTimeZone(selected),
      latitude: location?.latitude?.toString() ?? "",
      longitude: location?.longitude?.toString() ?? "",
      serviceTimeMinutes: location?.serviceTimeMinutes?.toString() ?? "0",
      externalSystem: location?.externalSystem ?? "",
      externalReference: location?.externalReference ?? "",
      contactName: location?.contactName ?? "",
      contactPhone: location?.contactPhone ?? "",
      deliveryInstructions: location?.deliveryInstructions ?? "",
      contactEmail: location?.contactEmail ?? "",
    },
  });

  // V75: el contacto de entrega es de un destino. Un lugar que solo es origen no lo muestra ni lo
  // guarda; uno que es origen y destino a la vez, sí.
  const isDestination = useWatch({ control, name: "roles" }).includes("DESTINATION");
  const watchedLatitude = useWatch({ control, name: "latitude" });
  const watchedLongitude = useWatch({ control, name: "longitude" });
  const mapLatitude = parseCoordinate(watchedLatitude);
  const mapLongitude = parseCoordinate(watchedLongitude);
  const initialMapSearchValue = location
    ? [location.address, location.district, location.province, location.country].filter(Boolean).join(", ")
    : "";

  /** Un punto puesto a mano (clic, arrastre, búsqueda libre o tecleado) es MANUAL. */
  function markManual() {
    setGeo({ source: "MANUAL", precision: null });
    setChosenCandidate(null);
  }

  function pickCandidate(candidate: GeocodeCandidate) {
    setValue("latitude", candidate.latitude.toFixed(6), { shouldDirty: true, shouldValidate: true });
    setValue("longitude", candidate.longitude.toFixed(6), { shouldDirty: true, shouldValidate: true });
    setGeo({ source: "GEOCODED", precision: candidate.precision });
    setChosenCandidate(candidate);
  }

  const validateLatitude: Validate<string, LocationFormValues> = (value, formValues) => {
    if (value.trim() === "") {
      return formValues.longitude.trim() === "" || t("Indica latitud y longitud, o deja ambas en blanco");
    }
    const parsed = Number(value);
    if (Number.isNaN(parsed)) return t("Debe ser un número");
    if (parsed < -90 || parsed > 90) return t("Debe estar entre {{min}} y {{max}}", { min: -90, max: 90 });
    return true;
  };

  const validateLongitude: Validate<string, LocationFormValues> = (value, formValues) => {
    if (value.trim() === "") {
      return formValues.latitude.trim() === "" || t("Indica latitud y longitud, o deja ambas en blanco");
    }
    const parsed = Number(value);
    if (Number.isNaN(parsed)) return t("Debe ser un número");
    if (parsed < -180 || parsed > 180) return t("Debe estar entre {{min}} y {{max}}", { min: -180, max: 180 });
    return true;
  };

  /** Refleja `ck_location_external_pair_complete`: una referencia sin sistema no deduplica nada. */
  const validateExternalPair: Validate<string, LocationFormValues> = (_value, formValues) =>
    (formValues.externalSystem.trim() === "") === (formValues.externalReference.trim() === "")
    || t("Indica el sistema y la referencia externa, o deja ambos en blanco");

  async function onSubmit(values: LocationFormValues) {
    setFormError(null);
    const destination = values.roles.includes("DESTINATION");
    const request: LocationRequest = {
      code: values.code.trim(),
      name: values.name.trim(),
      type: values.type,
      roles: values.roles,
      zoneId: values.zoneId || null,
      address: values.address.trim() || null,
      addressReference: values.addressReference.trim() || null,
      district: values.district.trim() || null,
      province: values.province.trim() || null,
      department: values.department.trim() || null,
      country: values.country.trim(),
      timeZone: values.timeZone.trim(),
      latitude: values.latitude.trim() === "" ? null : Number(values.latitude),
      longitude: values.longitude.trim() === "" ? null : Number(values.longitude),
      serviceTimeMinutes: values.serviceTimeMinutes.trim() === "" ? 0 : Number(values.serviceTimeMinutes),
      externalSystem: values.externalSystem.trim() || null,
      externalReference: values.externalReference.trim() || null,
      // Solo un destino guarda contacto: al dejar de serlo, se limpia en lugar de quedar oculto.
      contactName: destination ? values.contactName.trim() || null : null,
      contactPhone: destination ? values.contactPhone.trim() || null : null,
      deliveryInstructions: destination ? values.deliveryInstructions.trim() || null : null,
      contactEmail: destination ? values.contactEmail.trim() || null : null,
      ...(geo ? { geoSource: geo.source, geoPrecision: geo.precision } : {}),
    };

    try {
      if (isEdit) await updateLocation(companyId, location.id, request);
      else await createLocation(companyId, request);
      onSaved();
    } catch (error) {
      setFormError(applyApiFieldErrors(error as ApiError, KNOWN_FIELDS, setError, t("Corrige los campos marcados.")));
    }
  }

  const sections = [
    { id: "location-identification", label: t("Identificación") },
    { id: "location-roles", label: t("Uso operacional") },
    { id: "location-address", label: t("Dirección") },
    ...(isDestination ? [{ id: "location-contact", label: t("Contacto de entrega") }] : []),
    { id: "location-geo", label: t("Ubicación geográfica") },
    { id: "location-operation", label: t("Operación") },
    { id: "location-external", label: t("Identificación externa") },
    { id: "location-calendar", label: t("Calendario de servicio") },
  ];

  return (
    <FormDrawer
      open
      icon={<PlaceRounded />}
      title={isEdit ? t("Editar ubicación") : t("Nueva ubicación")}
      subtitle={isEdit
        ? [location.code, location.name].filter(Boolean).join(" · ")
        : t("Un lugar físico y los roles que cumple en la operación.")}
      titleAdornment={isEdit ? <ActiveBadge active={location.active} /> : undefined}
      footerStart={isEdit ? <FormMeta>{t("Actualizado el {{date}}", { date: fmtDateTime(location.updatedAt) })}</FormMeta> : undefined}
      size="lg"
      onClose={onClose}
      dirty={isDirty}
      closeOnBackdrop={!isSubmitting}
      footer={
        <>
          <Button onClick={onClose} disabled={isSubmitting} color="inherit" sx={{ color: "text.secondary" }}>{t("Cancelar")}</Button>
          <Button type="submit" form={FORM_ID} variant="contained" startIcon={<CheckRounded />} disabled={isSubmitting}>
            {isSubmitting ? t("Guardando...") : isEdit ? t("Guardar cambios") : t("Crear ubicación")}
          </Button>
        </>
      }
    >
      <SectionIndex sections={sections} />

      <Box component="form" id={FORM_ID} onSubmit={(event) => void handleSubmit(onSubmit)(event)} noValidate>
        {formError && <Alert severity="error" sx={{ mb: 1 }}>{formError}</Alert>}

        <FormSection
          id="location-identification"
          title={t("Identificación")}
          help={t("Qué es el lugar: su código, su nombre, su tipo y la zona a la que pertenece.")}
        >
          <FormRow template="180px minmax(0, 1fr)">
            <TextField
              label={t("Código")} required size="small" fullWidth
              error={Boolean(errors.code)} helperText={errors.code?.message}
              {...register("code", {
                required: t("Este campo es obligatorio"),
                maxLength: { value: 32, message: t("No puede superar los {{count}} caracteres", { count: 32 }) },
                pattern: { value: CODE_PATTERN, message: t("Solo letras, dígitos, guion bajo o guion") },
              })}
            />
            <TextField
              label={t("Nombre")} required size="small" fullWidth
              error={Boolean(errors.name)} helperText={errors.name?.message}
              {...register("name", {
                required: t("Este campo es obligatorio"),
                maxLength: { value: 200, message: t("No puede superar los {{count}} caracteres", { count: 200 }) },
              })}
            />
          </FormRow>
          <FormRow>
            <Controller
              control={control}
              name="type"
              rules={{ required: true }}
              render={({ field }) => (
                <TextField
                  select label={t("Tipo")} required size="small" fullWidth
                  value={field.value} onChange={(e) => field.onChange(e.target.value as LocationType)}
                  error={Boolean(errors.type)}
                >
                  {LOCATION_TYPES.map((type) => (
                    <MenuItem key={type} value={type}>{enumLabel("locationType", type)}</MenuItem>
                  ))}
                </TextField>
              )}
            />
            <Controller
              control={control}
              name="zoneId"
              render={({ field }) => (
                <TextField
                  select label={t("Zona")} size="small" fullWidth
                  value={field.value} onChange={(e) => field.onChange(e.target.value)}
                >
                  <MenuItem value="">{t("Sin zona")}</MenuItem>
                  {zones.map((zone) => (
                    <MenuItem key={zone.id} value={zone.id}>{zone.name}</MenuItem>
                  ))}
                </TextField>
              )}
            />
          </FormRow>
        </FormSection>

        <FormSection
          id="location-roles"
          title={t("Uso operacional")}
          help={t("Define cómo puede utilizarse este lugar en el transporte. Un mismo sitio puede ser origen y destino: la tienda recibe la entrega y despacha la devolución.")}
        >
          <Controller
            control={control}
            name="roles"
            render={({ field }) => (
              <FormRow>
                {LOCATION_ROLES.map((role) => {
                  const checked = field.value.includes(role);
                  return (
                    <OptionCard
                      key={role}
                      role="checkbox"
                      selected={checked}
                      onSelect={() => {
                        const next = !checked
                          ? [...field.value, role]
                          : field.value.filter((r) => r !== role);
                        field.onChange(next);
                      }}
                      title={role === "ORIGIN" ? t("Origen") : t("Destino")}
                      description={role === "ORIGIN" ? t("Desde aquí salen envíos") : t("Aquí se entregan pedidos")}
                    />
                  );
                })}
              </FormRow>
            )}
          />
        </FormSection>

        <FormSection
          id="location-address"
          title={t("Dirección")}
          help={t("Dónde está el lugar y en qué zona horaria opera.")}
        >
          <TextField
            label={t("Dirección")} size="small" fullWidth
            error={Boolean(errors.address)} helperText={errors.address?.message}
            {...register("address", {
              maxLength: { value: 300, message: t("No puede superar los {{count}} caracteres", { count: 300 }) },
            })}
          />
          <TextField
            label={t("Referencia")} size="small" fullWidth placeholder={t("p. ej. portón azul")}
            {...register("addressReference", {
              maxLength: { value: 300, message: t("No puede superar los {{count}} caracteres", { count: 300 }) },
            })}
          />
          <FormRow cols={3}>
            <TextField label={t("Distrito")} size="small" fullWidth {...register("district")} />
            <TextField label={t("Provincia")} size="small" fullWidth {...register("province")} />
            <TextField label={t("Departamento")} size="small" fullWidth {...register("department")} />
          </FormRow>
          <FormRow template="180px minmax(0, 1fr)">
            <TextField
              label={t("País")} required size="small" fullWidth
              error={Boolean(errors.country)} helperText={errors.country?.message}
              {...register("country", {
                required: t("Este campo es obligatorio"),
                maxLength: { value: 2, message: t("No puede superar los {{count}} caracteres", { count: 2 }) },
              })}
            />
            <Controller
              control={control}
              name="timeZone"
              rules={{
                required: t("Este campo es obligatorio"),
                validate: (value) => isValidTimeZone(value) || t("Debe ser una zona horaria IANA válida, por ejemplo America/Lima"),
              }}
              render={({ field }) => (
                <Autocomplete
                  freeSolo
                  size="small"
                  options={TIME_ZONES}
                  value={field.value}
                  onChange={(_e, next) => field.onChange(next ?? "")}
                  onInputChange={(_e, next) => field.onChange(next)}
                  renderInput={(params) => (
                    <TextField
                      {...params}
                      label={t("Zona horaria")}
                      required
                      placeholder="America/Lima"
                      error={Boolean(errors.timeZone)}
                      helperText={errors.timeZone?.message}
                    />
                  )}
                />
              )}
            />
          </FormRow>
        </FormSection>

        {isDestination && (
        <FormSection
          id="location-contact"
          title={t("Contacto de entrega")}
          help={t("Quién recibe aquí y qué debe saber el conductor al llegar. Lo ve el transportista en la parada del portal.")}
        >
          <FormRow>
            <TextField
              label={t("Persona de contacto")} size="small" fullWidth placeholder={t("p. ej. Rosa Pérez, jefa de bodega")}
              error={Boolean(errors.contactName)} helperText={errors.contactName?.message}
              {...register("contactName", {
                maxLength: { value: 120, message: t("No puede superar los {{count}} caracteres", { count: 120 }) },
              })}
            />
            <TextField
              label={t("Teléfono de contacto")} size="small" fullWidth placeholder="+593 99 123 4567"
              slotProps={{ htmlInput: { inputMode: "tel" } }}
              error={Boolean(errors.contactPhone)} helperText={errors.contactPhone?.message}
              {...register("contactPhone", {
                maxLength: { value: 40, message: t("No puede superar los {{count}} caracteres", { count: 40 }) },
                pattern: { value: /^[0-9+()\s-]*$/, message: t("Solo dígitos, espacios y los signos + - ( )") },
              })}
            />
          </FormRow>
          <TextField
            label={t("Correo para avisos al cliente")} size="small" fullWidth type="email"
            placeholder="recepcion@cliente.pe"
            slotProps={{ htmlInput: { inputMode: "email" } }}
            error={Boolean(errors.contactEmail)}
            helperText={errors.contactEmail?.message ?? t("Opcional. A esta dirección llegan los avisos por correo si el pedido no tiene uno propio.")}
            {...register("contactEmail", {
              maxLength: { value: 254, message: t("No puede superar los {{count}} caracteres", { count: 254 }) },
              validate: (value) => value.trim() === "" || /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(value.trim())
                || t("No parece un correo válido."),
            })}
          />
          <TextField
            label={t("Indicaciones de entrega")} size="small" fullWidth multiline minRows={2}
            placeholder={t("p. ej. Descargar por el portón trasero; recepción de 8:00 a 16:00")}
            error={Boolean(errors.deliveryInstructions)} helperText={errors.deliveryInstructions?.message}
            {...register("deliveryInstructions", {
              maxLength: { value: 500, message: t("No puede superar los {{count}} caracteres", { count: 500 }) },
            })}
          />
        </FormSection>
        )}

        <FormSection
          id="location-geo"
          title={t("Ubicación geográfica")}
          help={t("Marca el punto en el mapa o escribe las coordenadas. Las dos o ninguna.")}
        >
          {/* El mapa escribe en los mismos dos campos que se pueden teclear a mano: sin clave de
              API configurada desaparece y la entrada manual sigue intacta. */}
          <Box sx={{ display: "flex", alignItems: "center", gap: 1, mb: 1.5 }}>
            <GeoSourceBadge location={{
              latitude: mapLatitude,
              longitude: mapLongitude,
              geoSource: geo ? geo.source : location?.geoSource ?? null,
              geoPrecision: geo ? geo.precision : location?.geoPrecision ?? null,
            }} />
          </Box>
          {/* V79: el backend geocodifica la dirección del formulario y ofrece candidatos con su
              precisión; elegir uno rellena las coordenadas y el mapa de abajo los muestra. */}
          <GeocodeCandidatesPanel
            companyId={companyId}
            readAddress={() => {
              const values = getValues();
              return {
                address: values.address, district: values.district, province: values.province,
                department: values.department, country: values.country,
              };
            }}
            chosen={chosenCandidate}
            onPick={pickCandidate}
            onCandidatesChange={setCandidates}
            onUseNormalized={(normalization) => {
              // IA-5: las partes normalizadas al formulario; la referencia («frente al Jockey») va a
              // su campo si estaba vacío. Se guarda con «Guardar», como cualquier edición.
              const street = [normalization.street, normalization.number].filter(Boolean).join(" ");
              const options = { shouldDirty: true, shouldValidate: true } as const;
              if (street) setValue("address", street, options);
              if (normalization.district) setValue("district", normalization.district, options);
              if (normalization.city) setValue("province", normalization.city, options);
              if (normalization.region) setValue("department", normalization.region, options);
              if (normalization.reference && getValues("addressReference").trim() === "") {
                setValue("addressReference", normalization.reference, options);
              }
            }}
          />
          <LocationPickerMap
            latitude={mapLatitude}
            longitude={mapLongitude}
            initialSearchValue={initialMapSearchValue}
            candidates={mapCandidates}
            onCandidateSelect={(index) => { if (candidates[index]) pickCandidate(candidates[index]); }}
            onChange={(lat, lng) => {
              setValue("latitude", lat.toFixed(6), { shouldDirty: true, shouldValidate: true });
              setValue("longitude", lng.toFixed(6), { shouldDirty: true, shouldValidate: true });
              markManual();
            }}
          />
          <FormRow>
            <TextField
              label={t("Latitud")} size="small" fullWidth placeholder="-12.046374"
              error={Boolean(errors.latitude)} helperText={errors.latitude?.message}
              {...register("latitude", { validate: validateLatitude, onChange: markManual })}
            />
            <TextField
              label={t("Longitud")} size="small" fullWidth placeholder="-77.042793"
              error={Boolean(errors.longitude)} helperText={errors.longitude?.message}
              {...register("longitude", { validate: validateLongitude, onChange: markManual })}
            />
          </FormRow>
        </FormSection>

        <FormSection
          id="location-operation"
          title={t("Operación")}
          help={t("Cuánto tarda de ordinario atender una parada en este lugar.")}
        >
          <FormRow template="180px minmax(0, 1fr)">
            <TextField
              label={t("Tiempo de atención (min)")} size="small" fullWidth type="number"
              error={Boolean(errors.serviceTimeMinutes)} helperText={errors.serviceTimeMinutes?.message}
              {...register("serviceTimeMinutes", {
                validate: (value) => {
                  if (value.trim() === "") return true;
                  const parsed = Number(value);
                  if (Number.isNaN(parsed)) return t("Debe ser un número");
                  return parsed >= 0 || t("Debe ser cero o mayor");
                },
              })}
            />
          </FormRow>
        </FormSection>

        <FormSection
          id="location-external"
          title={t("Identificación externa")}
          help={t("El sistema y la referencia externa identifican esta ubicación ante una integración. Van juntos o ninguno.")}
        >
          <FormRow>
            <TextField
              label={t("Sistema externo")} size="small" fullWidth placeholder={t("p. ej. EWM, ERP")}
              error={Boolean(errors.externalSystem)} helperText={errors.externalSystem?.message}
              {...register("externalSystem", { validate: validateExternalPair })}
            />
            <TextField
              label={t("Referencia externa")} size="small" fullWidth
              error={Boolean(errors.externalReference)} helperText={errors.externalReference?.message}
              {...register("externalReference", { validate: validateExternalPair })}
            />
          </FormRow>
        </FormSection>
      </Box>

      {/* El calendario de servicio vive fuera del <form>: sus asociaciones se guardan por su
          cuenta contra la ubicación ya existente, y anidar un formulario dentro de otro haría
          que Enter en un desplegable enviara el formulario principal. La línea de arriba repone
          el separador que la última sección del formulario no lleva. */}
      <Box sx={{ borderTop: "1px solid", borderColor: "divider" }}>
        <FormSection
          id="location-calendar"
          title={t("Calendario de servicio")}
          help={t("Qué frecuencias atienden este lugar: los días en que se le puede dar servicio.")}
        >
          {isEdit ? (
            <LocationFrequencyPanel companyId={companyId} locationId={location.id} />
          ) : (
            <Typography variant="body2" color="text.secondary">
              {t("Guarda la ubicación primero para poder asociarle frecuencias.")}
            </Typography>
          )}
        </FormSection>
        {/* V94 (ADR-042): un origen (almacén) puede numerar sus envíos con su propio prefijo y contador. */}
        {isEdit && location.roles.includes("ORIGIN") && (
          <FormSection
            id="location-shipment-numbering"
            title={t("Numeración de envíos")}
            help={t("Prefijo propio de este almacén para los envíos que salen de él, con un contador independiente de los demás orígenes.")}
          >
            <OriginShipmentNumberingPanel companyId={companyId} originId={location.id}
              canManage={hasPermission("masterdata.location:manage")} />
          </FormSection>
        )}
      </Box>
    </FormDrawer>
  );
}
