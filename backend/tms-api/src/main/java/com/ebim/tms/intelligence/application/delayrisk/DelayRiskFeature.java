package com.ebim.tms.intelligence.application.delayrisk;

/**
 * What the delay model looks at (ADR-036). Every feature is categorical - a continuous fact
 * (minutes of slack, a leg's slowness) is bucketed first - so each value has a counted, smoothed
 * lateness rate a person can read back: "this carrier was late in this zone 40 % of the time".
 *
 * <p>{@code meaning} is the plain description the copilot prompt gives the model, so it never has
 * to guess what a factor code means.
 */
public enum DelayRiskFeature {
    CARRIER("Who runs the trip: the carrier (or our own fleet)."),
    CARRIER_ZONE("The carrier in this zone (the route's zone, else the destination)."),
    DESTINATION("The destination of the stop."),
    ROUTE("The master route the trip follows."),
    VEHICLE_TYPE("The type of vehicle."),
    WEEKDAY("The day of the week of the trip."),
    HOUR_BUCKET("When the stop's window closes: before 10:00, 10-13, 13-16 or after 16:00."),
    PLAN_SLACK("Minutes between the projected arrival (stamped ETA plus the trip's running delay) and the end "
            + "of the window: negative means it is already projected late."),
    RUNNING_DELAY("How late the trip is running against its plan right now."),
    OPEN_INCIDENTS("Whether the trip has an open incident."),
    LEG_SLOWNESS("How much slower than planned the legs into this destination have historically been.");

    private final String meaning;

    DelayRiskFeature(String meaning) {
        this.meaning = meaning;
    }

    public String meaning() {
        return meaning;
    }
}
