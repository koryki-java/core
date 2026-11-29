/*
 * Copyright 2025-2026 Johannes Zemlin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ai.koryki.catalog.types;

import com.fasterxml.jackson.annotation.JsonValue;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Storage declaration "wall-clock(zone)" of docs/TEMPORAL.md: the column holds timestamps written
 * as wall-clock values in a declared named zone (not the model zone), spelled {@code
 * "TIMESTAMP_WALLCLOCK:<zoneId>"} (e.g. {@code "TIMESTAMP_WALLCLOCK:America/New_York"}). Parsed and
 * cached by {@link TypeEncodingRegistry}.
 *
 * <p>There is deliberately no DATE counterpart: a date is a calendar day, not an instant, so it is
 * never converted between zones — the same rule OrionBelt and Apache Ossie apply. A former {@code
 * DATE_WALLCLOCK:<zoneId>} is rejected with a message that says so.
 */
public final class WallClockEncoding implements TypeEncoding {

    public static final String TIMESTAMP_PREFIX = "TIMESTAMP_WALLCLOCK:";

    /** The spelling that existed before the removal; kept only to explain the rejection. */
    private static final String REMOVED_DATE_PREFIX = "DATE_WALLCLOCK:";

    private final ZoneId zone;

    public WallClockEncoding(ZoneId zone) {
        this.zone = Objects.requireNonNull(zone);
    }

    /** Whether {@code name} is a wall-clock encoding. */
    public static boolean matches(String name) {
        return name.startsWith(TIMESTAMP_PREFIX) || name.startsWith(REMOVED_DATE_PREFIX);
    }

    public static WallClockEncoding parse(String name) {
        if (name.startsWith(REMOVED_DATE_PREFIX)) {
            throw new IllegalArgumentException(
                    "DATE_WALLCLOCK is no longer supported: a DATE is a calendar day and is never "
                            + "converted between time zones (docs/TEMPORAL.md). Declare the column as "
                            + "a plain DATE, or as a TIMESTAMP if it holds an instant: "
                            + name);
        }
        if (name.startsWith(TIMESTAMP_PREFIX)) {
            return new WallClockEncoding(ZoneId.of(name.substring(TIMESTAMP_PREFIX.length())));
        }
        throw new IllegalArgumentException("Not a wall-clock encoding: " + name);
    }

    public ZoneId getZone() {
        return zone;
    }

    @Override
    public TypeFamily family() {
        return CoreTypeFamily.TIMESTAMP;
    }

    @JsonValue
    @Override
    public String name() {
        return TIMESTAMP_PREFIX + zone.getId();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof WallClockEncoding other && zone.equals(other.zone);
    }

    @Override
    public int hashCode() {
        return zone.hashCode();
    }

    @Override
    public String toString() {
        return name();
    }
}
