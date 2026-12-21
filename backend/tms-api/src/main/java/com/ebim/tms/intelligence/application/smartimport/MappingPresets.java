package com.ebim.tms.intelligence.application.smartimport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Deterministic mapping proposals from header names and cell shapes - no model. Used on its own when
 * AI is off, and after the model to fill whatever it left unmapped.
 *
 * <p>Headers are compared as {@link CellValues#headerKey keys} ("Código cliente" -> "codigocliente").
 * An exact synonym is a strong match; a header that merely contains a synonym of five letters or more
 * is a weak one. Each column feeds at most one field and each field reads at most one column, except
 * the three split pairs: a window ("08:00-12:00"), a "lat, lng" cell and a full name.
 */
public final class MappingPresets {

    private static final Map<String, List<String>> LOCATION = synonyms(
            "code", "codigo,codigocliente,codcliente,idcliente,clientecodigo,codigolocal,codigopunto,codigodestino,"
                    + "codigotienda,codigosucursal,cod,id,code,clienteid,nrocliente,numerocliente",
            "name", "nombre,nombrecliente,cliente,razonsocial,nombrefantasia,nombrelocal,local,tienda,sucursal,"
                    + "destino,name,descripcion,nombrepunto,nombredestino",
            "address", "direccion,direccioncliente,direccionentrega,direccioncompleta,domicilio,calle,address",
            "addressReference", "referencia,referenciadireccion,addressreference",
            "district", "comuna,distrito,comunadistrito,distritocomuna,municipio,localidad,district",
            "province", "provincia,ciudad,city,province",
            "department", "region,departamento,estado,state,department",
            "country", "pais,country",
            "latitude", "latitud,lat,latitude",
            "longitude", "longitud,lng,lon,long,longitude",
            "zoneCode", "zona,codigozona,sector,zone,zonecode",
            "serviceTimeMinutes", "tiempodeservicio,tiemposervicio,tiempoatencion,tiempodeatencion,tiempodescarga,"
                    + "duracionservicio,servicetime,servicetimeminutes,tiempoenpunto,tiempoparada",
            "windowStart", "ventanainicio,inicioventana,ventanadesde,horainicio,horadesde,horarioinicio,desde,"
                    + "apertura,iniciohorario,windowstart,ventanahorariainicio,horaapertura",
            "windowEnd", "ventanafin,finventana,ventanahasta,horafin,horahasta,horariofin,hasta,cierre,"
                    + "finhorario,windowend,ventanahorariafin,horacierre",
            "contactName", "contacto,nombrecontacto,personacontacto,contactname,recibe,receptor",
            "contactPhone", "telefono,telefonocontacto,celular,fono,movil,phone,contactphone,whatsapp,tel",
            "contactEmail", "email,correo,mail,correoelectronico,emailcontacto,contactemail",
            "deliveryInstructions", "observaciones,observacion,notas,nota,instrucciones,comentario,comentarios,"
                    + "indicaciones,obs,deliveryinstructions,instruccionesentrega",
            "type", "tipo,tipolocal,tipoubicacion,tipocliente,type",
            "roles", "rol,roles,uso",
            "externalReference", "iddrivin,idexterno,referenciaexterna,externalreference,externalid,idsistema");

    private static final Map<String, List<String>> VEHICLE = synonyms(
            "code", "codigo,codigovehiculo,idvehiculo,interno,numerointerno,nrointerno,movil,code,unidad",
            "licensePlate", "patente,placa,plate,matricula,dominio,licenseplate,patentevehiculo,placavehiculo",
            "vehicleTypeCode", "tipo,tipovehiculo,tipodevehiculo,codigotipo,vehicletype,vehicletypecode,clase,"
                    + "categoria,tipocamion",
            "carrierCode", "transportista,codigotransportista,empresatransportista,proveedor,carrier,carriercode,"
                    + "empresa",
            "maxWeightOverrideKg", "capacidadkg,capacidad,capacidadpeso,pesomaximo,cargamaxima,capacidadkilos,kg,"
                    + "capacidadtoneladas,toneladas,ton,pesomax,maxweightoverridekg,capacidadcarga",
            "maxVolumeOverrideM3", "capacidadm3,volumen,capacidadvolumen,m3,volumenmaximo,capacidadlitros,litros,"
                    + "maxvolumeoverridem3",
            "maxPalletsOverride", "pallets,palets,capacidadpallets,posiciones,tarimas,maxpalletsoverride",
            "availabilityStatus", "estado,disponibilidad,status,availabilitystatus",
            "externalReference", "iddrivin,idexterno,referenciaexterna,externalreference,externalid");

    private static final Map<String, List<String>> DRIVER = synonyms(
            "code", "codigo,codigoconductor,idconductor,legajo,code,codigochofer",
            "firstName", "nombre,nombres,firstname,primernombre",
            "lastName", "apellido,apellidos,lastname",
            "documentType", "tipodocumento,tipodoc,documenttype,tipoidentificacion",
            "documentNumber", "dni,rut,documento,numerodocumento,nrodocumento,nodocumento,cedula,ci,"
                    + "documentnumber,identificacion,numeroidentificacion",
            "phone", "telefono,celular,movil,phone,fono,whatsapp,tel",
            "licenseNumber", "licencia,numerolicencia,nrolicencia,brevete,licensenumber,licenciaconducir,"
                    + "licenciadeconducir",
            "licenseCategory", "categoria,categorialicencia,claselicencia,clase,licensecategory",
            "licenseExpiresOn", "vencimientolicencia,fechavencimiento,vencimiento,licenciavence,vencelicencia,"
                    + "validohasta,licenseexpireson,fechavencimientolicencia",
            "carrierCode", "transportista,empresa,carrier,carriercode,codigotransportista");

    private static final Map<String, List<String>> ORDER = synonyms(
            "externalReference", "pedido,numeropedido,nropedido,idpedido,orden,numeroorden,nroorden,codigoorden,"
                    + "externalreference,order,ordernumber,guia,numeroguia,documento",
            "originCode", "origen,codigoorigen,centrodistribucion,cd,bodega,almacen,deposito,origincode",
            "destinationCode", "codigocliente,codcliente,codigodestino,destino,destinationcode,idcliente,"
                    + "codigolocal,codigotienda",
            "customerName", "cliente,nombrecliente,razonsocial,customername",
            "customerReference", "oc,ordencompra,ordendecompra,referenciacliente,po,customerreference",
            "serviceDate", "fecha,fechaentrega,fechadeentrega,fechaservicio,fechadespacho,servicedate,date,dia",
            "priority", "prioridad,priority",
            "windowStart", "ventanainicio,inicioventana,horainicio,horadesde,desde,windowstart",
            "windowEnd", "ventanafin,finventana,horafin,horahasta,hasta,windowend",
            "declaredWeightKg", "peso,pesokg,kilos,kg,pesototal,declaredweightkg",
            "declaredVolumeM3", "volumen,m3,volumenm3,declaredvolumem3",
            "declaredPallets", "pallets,palets,declaredpallets",
            "materialCode", "sku,codigoproducto,codigomaterial,material,codigoarticulo,item,materialcode",
            "materialDescription", "descripcion,producto,descripcionproducto,articulo,materialdescription",
            "quantity", "cantidad,unidades,qty,quantity",
            "uom", "unidad,um,uom,unidadmedida,unidaddemedida",
            "unitWeightKg", "pesounitario,unitweightkg",
            "unitVolumeM3", "volumenunitario,unitvolumem3",
            "palletQuantity", "palletslinea,palletquantity");

    /** A single column holding both ends of the window. */
    private static final Set<String> COMBINED_WINDOW = Set.of("ventana", "ventanahoraria", "horario",
            "horarioatencion", "horariodeatencion", "ventanadeentrega", "ventanaentrega", "horarioentrega",
            "horariorecepcion", "timewindow", "rangohorario");
    private static final Set<String> COMBINED_COORDINATES = Set.of("coordenadas", "latlng", "latlon",
            "latitudlongitud", "ubicaciongps", "gps", "coordenadasgps", "ubicacion");
    private static final Set<String> FULL_NAME = Set.of("nombrecompleto", "conductor", "chofer",
            "nombreconductor", "nombrechofer", "nombreyapellido", "nombreyapellidos", "driver", "fullname");

    private MappingPresets() {
    }

    /**
     * The preset's proposal for {@code grid}: a line per field it could place, plus each required
     * field's default as a constant ({@link SmartImportSchema#defaults}).
     */
    public static List<ColumnMapping> suggest(SmartImportTarget target, SourceGrid grid, ImportPreset preset) {
        MappingConfidence strong = preset == ImportPreset.DRIVIN ? MappingConfidence.HIGH : MappingConfidence.MEDIUM;
        Map<String, List<String>> dictionary = dictionary(target);
        Map<String, TargetField> fields = SmartImportSchema.byKey(target);
        Map<String, ColumnMapping> chosen = new LinkedHashMap<>();
        Set<String> usedColumns = new HashSet<>();

        // 1. The split pairs, from the header first and then from the cells.
        for (String header : grid.headers()) {
            String key = CellValues.headerKey(header);
            if (fields.containsKey("windowStart") && COMBINED_WINDOW.contains(key)) {
                pair(chosen, usedColumns, header, "windowStart", ImportTransform.RANGE_START, "windowEnd",
                        ImportTransform.RANGE_END, strong);
            } else if (fields.containsKey("latitude") && COMBINED_COORDINATES.contains(key)
                    && mostly(grid, header, value -> CellValues.latLng(value).isPresent())) {
                pair(chosen, usedColumns, header, "latitude", ImportTransform.LATLNG_LAT, "longitude",
                        ImportTransform.LATLNG_LNG, strong);
            } else if (fields.containsKey("firstName") && FULL_NAME.contains(key)) {
                pair(chosen, usedColumns, header, "firstName", ImportTransform.SPLIT_FIRST_NAME, "lastName",
                        ImportTransform.SPLIT_LAST_NAME, strong);
            }
        }

        // 2. Single columns: every (field, header) candidate, best score first.
        record Candidate(String field, String header, int score, int order) {
        }
        List<Candidate> candidates = new ArrayList<>();
        for (int index = 0; index < grid.headers().size(); index++) {
            String header = grid.headers().get(index);
            String key = CellValues.headerKey(header);
            for (Map.Entry<String, List<String>> entry : dictionary.entrySet()) {
                int score = score(key, entry.getKey(), entry.getValue());
                if (score > 0) {
                    candidates.add(new Candidate(entry.getKey(), header, score, index));
                }
            }
        }
        candidates.sort(Comparator.comparingInt(Candidate::score).reversed().thenComparingInt(Candidate::order));
        for (Candidate candidate : candidates) {
            if (chosen.containsKey(candidate.field()) || usedColumns.contains(candidate.header())) {
                continue;
            }
            TargetField field = fields.get(candidate.field());
            if (field == null) {
                continue;
            }
            MappingConfidence confidence = candidate.score() >= 3 ? strong : MappingConfidence.LOW;
            ImportTransform transform = transformFor(field, candidate.header());
            chosen.put(candidate.field(), ColumnMapping.column(candidate.field(), candidate.header(), transform,
                    confidence, MappingSource.PRESET, null));
            usedColumns.add(candidate.header());
        }

        // 3. Cells that say what the header did not: a lone window column, a full name in "Nombre".
        if (fields.containsKey("windowStart") && !chosen.containsKey("windowStart") && !chosen.containsKey("windowEnd")) {
            grid.headers().stream()
                    .filter(header -> !usedColumns.contains(header))
                    .filter(header -> mostly(grid, header, value -> CellValues.timeRange(value).isPresent()))
                    .findFirst()
                    .ifPresent(header -> pair(chosen, usedColumns, header, "windowStart", ImportTransform.RANGE_START,
                            "windowEnd", ImportTransform.RANGE_END, MappingConfidence.MEDIUM));
        }
        if (target == SmartImportTarget.DRIVERS && chosen.containsKey("firstName") && !chosen.containsKey("lastName")) {
            String header = chosen.get("firstName").column();
            if (header != null && mostly(grid, header, value -> value.strip().split("\\s+").length >= 2)) {
                chosen.remove("firstName");
                usedColumns.remove(header);
                pair(chosen, usedColumns, header, "firstName", ImportTransform.SPLIT_FIRST_NAME, "lastName",
                        ImportTransform.SPLIT_LAST_NAME, MappingConfidence.MEDIUM);
            }
        }

        // 4. Defaults for what the file does not say.
        List<ColumnMapping> result = new ArrayList<>();
        for (TargetField field : SmartImportSchema.fields(target)) {
            ColumnMapping line = chosen.get(field.key());
            String fallback = SmartImportSchema.defaults(target).get(field.key());
            if (line == null && fallback != null) {
                result.add(ColumnMapping.constant(field.key(), fallback, MappingSource.PRESET));
            } else if (line != null) {
                result.add(fallback != null && line.constant() == null ? line.withConstant(fallback) : line);
            }
        }
        return result;
    }

    /** Fills the fields {@code proposal} left empty with the preset's lines for columns nobody took. */
    public static List<ColumnMapping> complete(SmartImportTarget target, List<ColumnMapping> proposal,
            List<ColumnMapping> preset) {
        Map<String, ColumnMapping> byField = new LinkedHashMap<>();
        Set<String> usedColumns = new HashSet<>();
        for (ColumnMapping line : proposal) {
            if (!line.isEmpty()) {
                byField.put(line.field(), line);
                if (line.column() != null) {
                    usedColumns.add(line.column());
                }
            }
        }
        for (ColumnMapping line : preset) {
            ColumnMapping existing = byField.get(line.field());
            if (existing == null && (line.column() == null || !usedColumns.contains(line.column())
                    || isSplit(line.transform()))) {
                byField.put(line.field(), line);
            } else if (existing != null && existing.constant() == null && line.constant() != null) {
                byField.put(line.field(), existing.withConstant(line.constant()));
            }
        }
        List<ColumnMapping> ordered = new ArrayList<>();
        for (TargetField field : SmartImportSchema.fields(target)) {
            Optional.ofNullable(byField.get(field.key())).ifPresent(ordered::add);
        }
        return ordered;
    }

    static boolean isSplit(ImportTransform transform) {
        return switch (transform) {
            case RANGE_START, RANGE_END, LATLNG_LAT, LATLNG_LNG, SPLIT_FIRST_NAME, SPLIT_LAST_NAME -> true;
            default -> false;
        };
    }

    /** 3: exact synonym or the field's own key; 2: contains a long synonym; 0: no match. */
    private static int score(String headerKey, String field, List<String> synonyms) {
        if (headerKey.isEmpty()) {
            return 0;
        }
        if (headerKey.equals(field.toLowerCase(java.util.Locale.ROOT)) || synonyms.contains(headerKey)) {
            return 3;
        }
        for (String synonym : synonyms) {
            if (synonym.length() >= 5 && headerKey.contains(synonym)) {
                return 2;
            }
        }
        return 0;
    }

    /** The unit a header announces ("Capacidad (ton)", "Tiempo servicio (seg)") and the case of codes. */
    private static ImportTransform transformFor(TargetField field, String header) {
        String key = CellValues.headerKey(header);
        if (field.unit() == QuantityUnit.KG) {
            if (key.contains("ton")) {
                return ImportTransform.TONNES_TO_KG;
            }
            if (key.contains("gramo") || key.endsWith("gr")) {
                return ImportTransform.GRAMS_TO_KG;
            }
        }
        if (field.unit() == QuantityUnit.M3) {
            if (key.contains("cm3")) {
                return ImportTransform.CM3_TO_M3;
            }
            if (key.contains("litro") || key.endsWith("lts") || key.endsWith("lt")) {
                return ImportTransform.LITRES_TO_M3;
            }
        }
        if (field.unit() == QuantityUnit.MIN) {
            if (key.contains("seg")) {
                return ImportTransform.SECONDS_TO_MINUTES;
            }
            if (key.contains("hora") || key.endsWith("hrs") || key.endsWith("hr")) {
                return ImportTransform.HOURS_TO_MINUTES;
            }
        }
        if ("district".equals(field.key())) {
            return ImportTransform.DISTRICT;
        }
        if ("licensePlate".equals(field.key())) {
            return ImportTransform.UPPERCASE;
        }
        return ImportTransform.NONE;
    }

    private static void pair(Map<String, ColumnMapping> chosen, Set<String> usedColumns, String header,
            String first, ImportTransform firstTransform, String second, ImportTransform secondTransform,
            MappingConfidence confidence) {
        if (chosen.containsKey(first) || chosen.containsKey(second) || usedColumns.contains(header)) {
            return;
        }
        chosen.put(first, ColumnMapping.column(first, header, firstTransform, confidence, MappingSource.PRESET, null));
        chosen.put(second, ColumnMapping.column(second, header, secondTransform, confidence, MappingSource.PRESET,
                null));
        usedColumns.add(header);
    }

    /** At least two thirds of the column's non-blank cells (in the first 50 rows) pass {@code test}. */
    static boolean mostly(SourceGrid grid, String header, Predicate<String> test) {
        int index = grid.indexOf(header);
        int seen = 0;
        int passed = 0;
        for (SourceGrid.Row row : grid.rows()) {
            String value = row.cell(index);
            if (value.isBlank()) {
                continue;
            }
            seen++;
            if (test.test(value)) {
                passed++;
            }
            if (seen >= 50) {
                break;
            }
        }
        return seen > 0 && passed * 3 >= seen * 2;
    }

    private static Map<String, List<String>> dictionary(SmartImportTarget target) {
        return switch (target) {
            case LOCATIONS, CUSTOMERS -> LOCATION;
            case VEHICLES -> VEHICLE;
            case DRIVERS -> DRIVER;
            case ORDERS -> ORDER;
        };
    }

    private static Map<String, List<String>> synonyms(String... pairs) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put(pairs[index], List.of(pairs[index + 1].split(",")));
        }
        return map;
    }
}
