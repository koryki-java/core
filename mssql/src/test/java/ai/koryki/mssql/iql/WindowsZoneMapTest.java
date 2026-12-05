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
package ai.koryki.mssql.iql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The table that turns an IANA zone into the Windows name {@code AT TIME ZONE} wants. A wrong name
 * for one zone needs the server to be found; a Windows name shared by two zones that do not have
 * the same rules does not, and that is checked here, offline: every zone that maps to one Windows
 * name must show the same offset at every instant of a year with daylight saving changes in it.
 */
class WindowsZoneMapTest {

    /** Every day of two years, so every zone's changes are crossed and none falls between. */
    private static final List<Instant> SAMPLES = samples();

    private static List<Instant> samples() {
        List<Instant> list = new ArrayList<>();
        for (Instant i = Instant.parse("2025-01-01T00:00:00Z");
                i.isBefore(Instant.parse("2027-01-01T00:00:00Z"));
                i = i.plus(1, ChronoUnit.DAYS)) {
            list.add(i);
        }
        return list;
    }

    @Test
    void everyKeyIsAnIanaZone() {
        for (String id : MssqlDialect.WINDOWS_ZONE.keySet()) {
            ZoneId.of(id); // throws for a misspelt or unknown id
        }
    }

    @Test
    void everyNameIsFilledIn() {
        for (Map.Entry<String, String> e : MssqlDialect.WINDOWS_ZONE.entrySet()) {
            assertFalse(e.getValue() == null || e.getValue().isBlank(), e.getKey());
        }
    }

    @Test
    void zonesThatShareAWindowsNameHaveTheSameRules() {
        Map<String, List<String>> byWindowsName = new TreeMap<>();
        MssqlDialect.WINDOWS_ZONE.forEach(
                (id, win) -> byWindowsName.computeIfAbsent(win, k -> new ArrayList<>()).add(id));

        for (Map.Entry<String, List<String>> group : byWindowsName.entrySet()) {
            List<String> ids = group.getValue();
            ZoneId first = ZoneId.of(ids.get(0));
            for (String other : ids.subList(1, ids.size())) {
                ZoneId zone = ZoneId.of(other);
                for (Instant at : SAMPLES) {
                    ZoneOffset expected = first.getRules().getOffset(at);
                    assertEquals(
                            expected,
                            zone.getRules().getOffset(at),
                            group.getKey()
                                    + ": "
                                    + other
                                    + " differs from "
                                    + ids.get(0)
                                    + " at "
                                    + at);
                }
            }
        }
    }
}
