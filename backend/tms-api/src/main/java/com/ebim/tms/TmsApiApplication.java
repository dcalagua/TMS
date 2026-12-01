package com.ebim.tms;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the TMS by EBIM backend API.
 *
 * <p>All business operations flow React -&gt; Spring Boot -&gt; PostgreSQL/Supabase. This
 * application owns business authorization, tenancy resolution and every business rule;
 * Supabase owns the platform (PostgreSQL, PostGIS, Auth, RLS as defense in depth).
 */
@SpringBootApplication
public class TmsApiApplication {

    public static void main(String[] args) {
        // The JVM runs in UTC everywhere, as it already does on Render. `hibernate.jdbc.time_zone: UTC`
        // converts java.time values through the JVM default zone; on a laptop in America/Lima that shifted
        // a stored service window by five hours (found by the Valle Norte demo seed, 2026-11-30). Business
        // time zones are explicit (company settings, ADR-011); nothing should depend on the host's zone.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(TmsApiApplication.class, args);
    }
}
