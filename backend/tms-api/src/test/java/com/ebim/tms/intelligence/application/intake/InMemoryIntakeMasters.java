package com.ebim.tms.intelligence.application.intake;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** One company's masters in memory, searched the way the masterdata list endpoints search (contains). */
final class InMemoryIntakeMasters implements IntakeMasters {

    final List<Entry> origins = new ArrayList<>();
    final List<Entry> destinations = new ArrayList<>();
    final List<Entry> materials = new ArrayList<>();
    int searches;

    InMemoryIntakeMasters origin(String code, String name) {
        origins.add(new Entry(UUID.randomUUID(), code, name));
        return this;
    }

    InMemoryIntakeMasters destination(String code, String name) {
        destinations.add(new Entry(UUID.randomUUID(), code, name));
        return this;
    }

    InMemoryIntakeMasters material(String code, String description) {
        materials.add(new Entry(null, code, description));
        return this;
    }

    Entry destinationCoded(String code) {
        return destinations.stream().filter(entry -> entry.code().equals(code)).findFirst().orElseThrow();
    }

    @Override
    public Map<String, Entry> originsByCode(Collection<String> codes) {
        return byCode(origins, codes);
    }

    @Override
    public Map<String, Entry> destinationsByCode(Collection<String> codes) {
        return byCode(destinations, codes);
    }

    @Override
    public List<Entry> searchOrigins(String term, int limit) {
        return search(origins, term, limit);
    }

    @Override
    public List<Entry> searchDestinations(String term, int limit) {
        return search(destinations, term, limit);
    }

    @Override
    public List<Entry> origins(int limit) {
        return origins.stream().limit(limit).toList();
    }

    @Override
    public Map<String, Entry> materialsByCode(Collection<String> codes) {
        return byCode(materials, codes);
    }

    @Override
    public List<Entry> searchMaterials(String term, int limit) {
        return search(materials, term, limit);
    }

    private static Map<String, Entry> byCode(List<Entry> entries, Collection<String> codes) {
        Map<String, Entry> found = new LinkedHashMap<>();
        for (String code : codes) {
            entries.stream().filter(entry -> entry.code().equalsIgnoreCase(code)).findFirst()
                    .ifPresent(entry -> found.put(entry.code().toUpperCase(Locale.ROOT), entry));
        }
        return found;
    }

    private List<Entry> search(List<Entry> entries, String term, int limit) {
        searches++;
        String needle = term == null ? "" : term.toLowerCase(Locale.ROOT);
        return entries.stream()
                .filter(entry -> entry.code().toLowerCase(Locale.ROOT).contains(needle)
                        || TextSimilarity.normalize(entry.name()).contains(needle))
                .limit(limit).toList();
    }
}
