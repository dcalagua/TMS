package com.ebim.tms.intelligence.application.smartimport;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@code DRIVIN_ROUTES} preset: the headers a route export of Drivin (one row per stop) is likely
 * to carry, for the "Drivin vs EBIM" comparator. Like {@link ImportPreset#DRIVIN}, the vendor's column
 * names are not public, so this is a dictionary of the Spanish headers routing tools of that family
 * commonly use, matched on {@link CellValues#headerKey} - first exactly, then as a prefix ("Peso (kg)"
 * is {@code pesokg}, which starts with {@code peso}). The person reviews the result and may override
 * any line.
 */
public final class DrivinRoutesPreset {

    /** What the comparator reads from a route export. */
    public enum Field {
        ROUTE, VEHICLE, SEQUENCE, CUSTOMER_CODE, CUSTOMER_NAME, ADDRESS, DISTRICT, LATITUDE, LONGITUDE,
        COORDINATES, WINDOW_START, WINDOW_END, WINDOW, SERVICE_MINUTES, WEIGHT_KG, VOLUME_M3, ROUTE_KM,
        CAPACITY_KG, CAPACITY_M3, DEPOT_LATITUDE, DEPOT_LONGITUDE
    }

    static final Map<Field, List<String>> SYNONYMS = synonyms();

    private DrivinRoutesPreset() {
    }

    private static Map<Field, List<String>> synonyms() {
        Map<Field, List<String>> map = new EnumMap<>(Field.class);
        map.put(Field.ROUTE, List.of("ruta", "idruta", "codigoruta", "nombreruta", "route", "routeid", "viaje",
                "recorrido", "nroruta", "numeroruta"));
        map.put(Field.VEHICLE, List.of("vehiculo", "patente", "placa", "camion", "unidad", "vehicle", "plate",
                "matricula", "movil"));
        map.put(Field.SEQUENCE, List.of("secuencia", "orden", "ordenvisita", "nroparada", "numeroparada", "parada",
                "sequence", "stop", "posicion", "nvisita", "visita"));
        map.put(Field.CUSTOMER_CODE, List.of("codigocliente", "codcliente", "idcliente", "clientecodigo",
                "customercode", "codigo", "codigodestino"));
        map.put(Field.CUSTOMER_NAME, List.of("cliente", "nombrecliente", "nombre", "razonsocial", "customer",
                "name", "destinatario", "destino"));
        map.put(Field.ADDRESS, List.of("direccion", "direcciondeentrega", "domicilio", "address", "calle"));
        map.put(Field.DISTRICT, List.of("comuna", "distrito", "comunadistrito", "district", "ciudad"));
        map.put(Field.LATITUDE, List.of("latitud", "lat", "latitude", "latituddestino"));
        map.put(Field.LONGITUDE, List.of("longitud", "lon", "lng", "long", "longitude", "longituddestino"));
        map.put(Field.COORDINATES, List.of("coordenadas", "latlng", "latlon", "coordinates", "ubicacion"));
        map.put(Field.WINDOW_START, List.of("ventanainicio", "inicioventana", "horainicio", "ventanadesde",
                "horadesde", "desde", "windowstart", "inicio"));
        map.put(Field.WINDOW_END, List.of("ventanafin", "finventana", "horafin", "ventanahasta", "horahasta",
                "hasta", "windowend", "fin"));
        map.put(Field.WINDOW, List.of("ventana", "ventanahoraria", "horario", "ventanadeatencion", "timewindow"));
        map.put(Field.SERVICE_MINUTES, List.of("tiempodeservicio", "tiemposervicio", "tiempodeserviciomin",
                "servicio", "tiempodeatencion", "tiempoenparada", "servicetime", "duracionparada"));
        map.put(Field.WEIGHT_KG, List.of("peso", "pesokg", "kg", "kilos", "carga", "weight", "cargakg"));
        map.put(Field.VOLUME_M3, List.of("volumen", "volumenm3", "m3", "volume"));
        map.put(Field.ROUTE_KM, List.of("km", "kmruta", "kilometros", "distancia", "distanciakm", "kmplanificados",
                "kmrecorridos", "distanciaruta", "kmtotales", "kmtotal"));
        map.put(Field.CAPACITY_KG, List.of("capacidad", "capacidadkg", "capacidadvehiculo", "capacidadpeso",
                "capacidadton", "capacity"));
        map.put(Field.CAPACITY_M3, List.of("capacidadm3", "capacidadvolumen", "capacidadvolumenm3"));
        map.put(Field.DEPOT_LATITUDE, List.of("latitudorigen", "latorigen", "latituddeposito", "latitudcd",
                "latituddepot", "latitudsalida"));
        map.put(Field.DEPOT_LONGITUDE, List.of("longitudorigen", "lonorigen", "longituddeposito", "longitudcd",
                "longituddepot", "longitudsalida"));
        return map;
    }

    /**
     * Field -> column label for the {@code headers} of a file: exact matches first, then prefixes of at
     * least four letters; a column serves one field at most.
     */
    public static Map<Field, String> propose(List<String> headers) {
        Map<Field, String> mapping = new LinkedHashMap<>();
        Map<String, Boolean> used = new LinkedHashMap<>();
        for (Field field : Field.values()) {
            for (String header : headers) {
                if (!used.containsKey(header) && SYNONYMS.get(field).contains(CellValues.headerKey(header))) {
                    mapping.put(field, header);
                    used.put(header, true);
                    break;
                }
            }
        }
        for (Field field : Field.values()) {
            if (mapping.containsKey(field)) {
                continue;
            }
            outer:
            for (String header : headers) {
                if (used.containsKey(header)) {
                    continue;
                }
                String key = CellValues.headerKey(header);
                for (String synonym : SYNONYMS.get(field)) {
                    if (synonym.length() >= 4 && key.startsWith(synonym)) {
                        mapping.put(field, header);
                        used.put(header, true);
                        break outer;
                    }
                }
            }
        }
        return mapping;
    }

    /** Whether the column's header says its quantities are in tonnes ("Capacidad (ton)"). */
    static boolean inTonnes(String header) {
        String key = CellValues.headerKey(header);
        return key.endsWith("ton") || key.endsWith("toneladas") || key.endsWith("tn");
    }
}
