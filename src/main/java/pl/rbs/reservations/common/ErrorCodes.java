package pl.rbs.reservations.common;

/**
 * Kody błędów domenowych zwracane w polu {@code code} odpowiedzi Problem Details.
 */
public final class ErrorCodes {

    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
    public static final String CONCURRENT_MODIFICATION = "CONCURRENT_MODIFICATION";
    public static final String DATA_INTEGRITY = "DATA_INTEGRITY";

    public static final String USER_NOT_FOUND = "USER_NOT_FOUND";
    public static final String USER_BLOCKED = "USER_BLOCKED";
    public static final String KEYCLOAK_UNAVAILABLE = "KEYCLOAK_UNAVAILABLE";
    public static final String GROUP_NOT_FOUND = "GROUP_NOT_FOUND";

    public static final String RESOURCE_TYPE_NOT_FOUND = "RESOURCE_TYPE_NOT_FOUND";
    public static final String RESOURCE_TYPE_CODE_TAKEN = "RESOURCE_TYPE_CODE_TAKEN";
    public static final String RESOURCE_TYPE_IN_USE = "RESOURCE_TYPE_IN_USE";
    public static final String INVALID_ATTRIBUTE_SCHEMA = "INVALID_ATTRIBUTE_SCHEMA";
    public static final String INVALID_ATTRIBUTE_VALUE = "INVALID_ATTRIBUTE_VALUE";
    public static final String MISSING_ATTRIBUTE = "MISSING_ATTRIBUTE";
    public static final String UNKNOWN_ATTRIBUTE = "UNKNOWN_ATTRIBUTE";
    public static final String INVALID_ATTRIBUTE_FILTER = "INVALID_ATTRIBUTE_FILTER";

    public static final String RESOURCE_NOT_FOUND = "RESOURCE_NOT_FOUND";
    public static final String RESOURCE_INACTIVE = "RESOURCE_INACTIVE";
    public static final String INVALID_AVAILABILITY_WINDOW = "INVALID_AVAILABILITY_WINDOW";
    public static final String PHOTO_NOT_FOUND = "PHOTO_NOT_FOUND";
    public static final String UNSUPPORTED_MEDIA_TYPE = "UNSUPPORTED_MEDIA_TYPE";

    public static final String RESERVATION_NOT_FOUND = "RESERVATION_NOT_FOUND";
    public static final String RESERVATION_CONFLICT = "RESERVATION_CONFLICT";
    public static final String INVALID_TIME_RANGE = "INVALID_TIME_RANGE";
    public static final String RESERVATION_IN_PAST = "RESERVATION_IN_PAST";
    public static final String MIN_ADVANCE_VIOLATED = "MIN_ADVANCE_VIOLATED";
    public static final String MAX_DURATION_EXCEEDED = "MAX_DURATION_EXCEEDED";
    public static final String OUTSIDE_AVAILABILITY_WINDOW = "OUTSIDE_AVAILABILITY_WINDOW";
    public static final String GROUP_ACCESS_DENIED = "GROUP_ACCESS_DENIED";
    public static final String SLOT_HELD_FOR_WAITLIST = "SLOT_HELD_FOR_WAITLIST";
    public static final String INVALID_STATUS_TRANSITION = "INVALID_STATUS_TRANSITION";
    public static final String NOT_RESERVATION_OWNER = "NOT_RESERVATION_OWNER";
    public static final String RESERVATION_ALREADY_FINISHED = "RESERVATION_ALREADY_FINISHED";
    public static final String REJECT_REASON_REQUIRED = "REJECT_REASON_REQUIRED";
    public static final String CHECK_IN_NOT_OPEN = "CHECK_IN_NOT_OPEN";
    public static final String CHECK_IN_CLOSED = "CHECK_IN_CLOSED";

    public static final String INVALID_RRULE = "INVALID_RRULE";
    public static final String SERIES_TOO_LONG = "SERIES_TOO_LONG";
    public static final String SERIES_CONFLICT = "SERIES_CONFLICT";
    public static final String SERIES_NOT_FOUND = "SERIES_NOT_FOUND";

    public static final String WAITLIST_ENTRY_NOT_FOUND = "WAITLIST_ENTRY_NOT_FOUND";
    public static final String SLOT_AVAILABLE = "SLOT_AVAILABLE";
    public static final String ALREADY_ON_WAITLIST = "ALREADY_ON_WAITLIST";

    public static final String NOTIFICATION_NOT_FOUND = "NOTIFICATION_NOT_FOUND";
    public static final String ICAL_TOKEN_NOT_FOUND = "ICAL_TOKEN_NOT_FOUND";

    private ErrorCodes() {
    }
}
