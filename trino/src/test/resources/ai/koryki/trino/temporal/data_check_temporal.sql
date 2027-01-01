-- check_temporal in Trino's memory catalog, for ModelZoneTest. The bed of the temporal suite is read
-- through the MariaDB connector, where an instant arrives as a naive timestamp; the memory catalog
-- keeps it as timestamp with time zone. Columns follow ai/koryki/trino/databases/temporal/db.json,
-- rows follow the MariaDB script of the northwind repository.

DROP TABLE IF EXISTS check_temporal;

CREATE TABLE check_temporal (
    nr                     SMALLINT,
    time_time              TIME(0),
    time_sec_from_midnight INTEGER,
    ts_new_york            TIMESTAMP(0),                -- wall-clock America/New_York
    date_new_york          DATE,
    date_date              DATE,
    time_from_integer      INTEGER,
    time_from_string       VARCHAR(8),
    time_from_timestamp    TIMESTAMP(0),
    date_epoch_day         INTEGER,
    bool_from_int          INTEGER,
    uuid_binary            VARBINARY,
    uuid_string            VARCHAR(36),
    timestamp_zoned        TIMESTAMP(0) WITH TIME ZONE, -- INSTANT
    timestamp_unix_epoche  BIGINT,
    timestamp_java_epoche  BIGINT,
    timestamp_timestamp    TIMESTAMP(0),
    ts_diff_base           TIMESTAMP(0),
    ts_diff_intraday       TIMESTAMP(0),
    ts_diff_multiday       TIMESTAMP(0),
    money_scaled           BIGINT,
    interval_seconds       INTEGER,
    interval_millis        BIGINT
);

INSERT INTO check_temporal VALUES
(
    SMALLINT '1', TIME '12:30:50', 48640,
    TIMESTAMP '2024-03-15 14:30:50', DATE '2024-03-15', DATE '2024-04-12',
    123050, '12:30:50', TIMESTAMP '1970-01-01 12:30:50',
    19825, 1,
    X'550E8400E29B41D4A716446655440000', '550e8400-e29b-41d4-a716-446655440000',
    TIMESTAMP '2024-04-12 12:14:40 UTC', BIGINT '1712924080', BIGINT '1712924080000',
    TIMESTAMP '2024-04-12 12:14:40',
    TIMESTAMP '2024-06-01 09:00:00', TIMESTAMP '2024-06-01 12:20:30', TIMESTAMP '2024-06-03 11:00:00',
    BIGINT '1299', 7384, BIGINT '7384000'
),
(
    SMALLINT '2', TIME '23:59:59', 86399,
    TIMESTAMP '2025-12-31 23:59:59', DATE '2025-12-31', DATE '2025-12-31',
    235959, '23:59:59', TIMESTAMP '1970-01-01 23:59:59',
    20453, 0,
    X'6BA7B8109DAD11D180B400C04FD430C8', '6ba7b810-9dad-11d1-80b4-00c04fd430c8',
    TIMESTAMP '2025-12-31 23:59:59 UTC', BIGINT '1767225599', BIGINT '1767225599000',
    TIMESTAMP '2025-12-31 23:59:59',
    NULL, NULL, NULL,
    BIGINT '9999', 600, BIGINT '600000'
);

-- New York turned its clocks back on 2024-11-03: one wall-clock, two instants. nr 5 has none.
INSERT INTO check_temporal (nr, ts_new_york, date_new_york, timestamp_zoned) VALUES
    (SMALLINT '3', TIMESTAMP '2024-11-03 01:30:00', DATE '2024-11-03', TIMESTAMP '2024-11-03 05:30:00 UTC'),
    (SMALLINT '4', TIMESTAMP '2024-11-03 01:30:00', DATE '2024-11-03', TIMESTAMP '2024-11-03 06:30:00 UTC');

INSERT INTO check_temporal (nr) VALUES (SMALLINT '5');
