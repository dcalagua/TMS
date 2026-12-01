package com.ebim.tms.planning.application;

import com.ebim.tms.planning.application.optimization.VrpProblem;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One site, one truck: the orders that go to the same place - the same customer, or the stalls of
 * a market and the shops of a mall that stand within {@link #SITE_RADIUS_KM} of each other - are
 * handed to the solver as one job, so it cannot spread a market across three trucks that each
 * park at its door.
 *
 * <p>Only when it can be served whole: the summed load must fit one vehicle of the fleet (with the
 * skills every order needs) and the windows must overlap. Otherwise the site's orders stay
 * separate jobs, exactly as before, and the solver may split them - which is then the right answer.
 */
final class SiteGrouping {

    /** How close two places must be, both ways, to count as one site. A market, not a block. */
    static final BigDecimal SITE_RADIUS_KM = new BigDecimal("0.100");

    private SiteGrouping() {
    }

    /**
     * The jobs grouped by site, in order of first appearance; inside a site, the jobs of one place
     * stay together. A place joins a site when it is within the radius of the site's first place
     * (its anchor) both ways, so a chain of near neighbours cannot stretch a site down a street.
     */
    static List<List<VrpProblem.Job>> sites(List<VrpProblem.Job> jobs, List<UUID> locations, TravelMatrix travel) {
        List<Integer> anchors = new ArrayList<>();
        List<List<VrpProblem.Job>> sites = new ArrayList<>();
        for (VrpProblem.Job job : jobs) {
            int site = -1;
            for (int index = 0; index < anchors.size() && site < 0; index++) {
                if (sameSite(anchors.get(index), job.locationIndex(), locations, travel)) {
                    site = index;
                }
            }
            if (site < 0) {
                anchors.add(job.locationIndex());
                sites.add(new ArrayList<>());
                site = sites.size() - 1;
            }
            sites.get(site).add(job);
        }
        // Stable: same place together, in the order the places first appeared.
        List<List<VrpProblem.Job>> ordered = new ArrayList<>(sites.size());
        for (List<VrpProblem.Job> site : sites) {
            List<Integer> firstSeen = site.stream().map(VrpProblem.Job::locationIndex).distinct().toList();
            List<VrpProblem.Job> sorted = new ArrayList<>(site);
            sorted.sort(Comparator.comparingInt(job -> firstSeen.indexOf(job.locationIndex())));
            ordered.add(sorted);
        }
        return ordered;
    }

    private static boolean sameSite(int anchor, int place, List<UUID> locations, TravelMatrix travel) {
        if (anchor == place) {
            return true;
        }
        UUID from = locations.get(anchor);
        UUID to = locations.get(place);
        return travel.knows(from, to) && travel.knows(to, from)
                && travel.distanceKm(from, to).compareTo(SITE_RADIUS_KM) <= 0
                && travel.distanceKm(to, from).compareTo(SITE_RADIUS_KM) <= 0;
    }

    /**
     * The site as one job at its first place: loads and service times summed, windows intersected,
     * skills united. Null when no single vehicle could take it or the windows do not overlap.
     */
    static VrpProblem.Job merge(List<VrpProblem.Job> site, List<VrpProblem.Vehicle> vehicles) {
        int dimensions = site.getFirst().demand().length;
        int[] demand = new int[dimensions];
        double service = 0;
        Double start = null;
        Double end = null;
        Set<String> skills = new HashSet<>();
        for (VrpProblem.Job job : site) {
            for (int d = 0; d < dimensions; d++) {
                demand[d] = (int) Math.min((long) demand[d] + job.demand()[d], Integer.MAX_VALUE / 4);
            }
            service += job.serviceMinutes();
            if (job.windowStart() != null) {
                start = start == null ? job.windowStart() : Math.max(start, job.windowStart());
            }
            if (job.windowEnd() != null) {
                end = end == null ? job.windowEnd() : Math.min(end, job.windowEnd());
            }
            skills.addAll(job.requiredSkills());
        }
        if (start != null && end != null && start > end) {
            return null;
        }
        boolean fits = vehicles.stream().anyMatch(vehicle -> vehicle.skills().containsAll(skills)
                && holds(vehicle.capacity(), demand));
        if (!fits) {
            return null;
        }
        VrpProblem.Job first = site.getFirst();
        return new VrpProblem.Job("site:" + first.id(), first.locationIndex(), demand, service, start, end, skills);
    }

    private static boolean holds(int[] capacity, int[] demand) {
        for (int d = 0; d < demand.length; d++) {
            if (demand[d] > capacity[d]) {
                return false;
            }
        }
        return true;
    }
}
